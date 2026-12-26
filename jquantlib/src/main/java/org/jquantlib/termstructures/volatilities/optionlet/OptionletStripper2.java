/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2010 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.optionlet;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.Ops;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolCurve;
import org.jquantlib.time.Period;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Helper class to extend an {@link OptionletStripper1} object stripping additional optionlet (i.e. caplet/floorlet)
 * volatilities (a.k.a. forward-forward volatilities) from the (cap/floor) At-The-Money term volatilities of a
 * {@link CapFloorTermVolCurve}. The volatility type, the displacement and the payment lag are those of that object.
 *
 * <p>Port of C++ QuantLib v1.44.1
 * {@code ql/termstructures/volatility/optionlet/optionletstripper2.{hpp,cpp}}.
 */
public class OptionletStripper2 extends OptionletStripper {

    private static final double MAX_SPREAD = 0.1;

    //
    // private fields
    //

    private final OptionletStripper1 stripper1_;
    private final Handle< CapFloorTermVolCurve > atmCapFloorTermVolCurve_;
    private final DayCounter dc_;
    private final int nOptionExpiries_;
    private final List< Double > atmCapFloorStrikes_;
    private final List< Double > atmCapFloorPrices_;
    private final List< CapFloor > caps_;
    private List< Double > spreadsVolImplied_;
    private int maxEvaluations_ = 10000;
    private double accuracy_ = 1.0e-6;

    //
    // public constructor
    //

    public OptionletStripper2(final OptionletStripper1 optionletStripper1,
            final Handle< CapFloorTermVolCurve > atmCapFloorTermVolCurve) {
        super(optionletStripper1.termVolSurface(), optionletStripper1.iborIndex(), new Handle< YieldTermStructure >(),
                optionletStripper1.volatilityType(), optionletStripper1.displacement(),
                optionletStripper1.optionletFrequency(), optionletStripper1.paymentLag());
        this.stripper1_ = optionletStripper1;
        this.atmCapFloorTermVolCurve_ = atmCapFloorTermVolCurve;
        this.dc_ = stripper1_.termVolSurface().dayCounter();
        this.nOptionExpiries_ = atmCapFloorTermVolCurve.currentLink().optionTenors().size();
        this.atmCapFloorStrikes_ = newFilledList(nOptionExpiries_, 0.0);
        this.atmCapFloorPrices_ = newFilledList(nOptionExpiries_, 0.0);
        this.spreadsVolImplied_ = newFilledList(nOptionExpiries_, 0.0);
        this.caps_ = new ArrayList<>(Collections.nCopies(nOptionExpiries_, null));

        stripper1_.addObserver(this);
        atmCapFloorTermVolCurve_.addObserver(this);

        QL.require(dc_.equals(atmCapFloorTermVolCurve.currentLink().dayCounter()), "different day counters provided");
    }

    //
    // LazyObject interface
    //

    private static < T > List< T > newFilledList(final int n, final T initial) {
        final List< T > out = new ArrayList<>(n);
        for ( int i = 0; i < n; ++i ) {
            out.add(initial);
        }
        return out;
    }

    private static int lowerBound(final List< Double > a, final double v) {
        int lo = 0, hi = a.size();
        while ( lo < hi ) {
            final int mid = (lo + hi) >>> 1;
            if ( a.get(mid) < v ) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    //
    // public inspectors
    //

    private static < T > void copyList(final List< T > src, final List< T > dst) {
        // The protected dst lists are pre-allocated to the right size by
        // OptionletStripper's ctor — copy element-wise.
        for ( int i = 0; i < dst.size(); ++i ) {
            dst.set(i, src.get(i));
        }
    }

    @Override
    protected void performCalculations() {
        // copy stripper1 data through into our protected mutable state
        copyList(stripper1_.optionletFixingDates(), optionletDates_);
        copyList(stripper1_.optionletPaymentDates(), optionletPaymentDates_);
        copyList(stripper1_.optionletAccrualPeriods(), optionletAccrualPeriods_);
        copyList(stripper1_.optionletFixingTimes(), optionletTimes_);
        copyList(stripper1_.atmOptionletRates(), atmOptionletRate_);
        for ( int i = 0; i < optionletTimes_.size(); ++i ) {
            optionletStrikes_.set(i, new ArrayList<>(stripper1_.optionletStrikes(i)));
            optionletVolatilities_.set(i, new ArrayList<>(stripper1_.optionletVolatilities(i)));
        }

        final List< Period > optionExpiriesTenors = atmCapFloorTermVolCurve_.currentLink().optionTenors();
        final double[] optionExpiriesTimes = atmCapFloorTermVolCurve_.currentLink().optionTimes();
        final Handle< YieldTermStructure > forwarding = iborIndex_.termStructure();
        // how many optionlets each cap adjusts, from the first one on
        final int[] capOptionletCounts = new int[nOptionExpiries_];

        for ( int j = 0; j < nOptionExpiries_; ++j ) {
            final double atmOptionVol = atmCapFloorTermVolCurve_.currentLink()
                    .volatility(optionExpiriesTimes[j], 33.3333); // dummy strike
            final Leg leg = makeCapFloorLeg(optionExpiriesTenors.get(j));
            if ( isOvernightIndex() && !(leg.size() <= optionletVolatilities_.size()) ) {
                throw new LibraryException("ATM cap/floor for expiry " + optionExpiriesTenors.get(j)
                        + " extends beyond the source optionlet surface");
            }
            capOptionletCounts[j] = Math.min(leg.size(), optionletVolatilities_.size());
            if ( ((FloatingRateCoupon) leg.get(0)).fixingDate().lt(optionletDates_.get(0)) ) {
                // the volatility of that coupon comes from the first two optionlets
                QL.require(optionletVolatilities_.size() >= 2, "cannot extrapolate an ATM cap/floor fixing before "
                        + "the first optionlet date from fewer than two optionlet nodes");
                capOptionletCounts[j] = Math.max(capOptionletCounts[j], 2);
            }
            final double strike = CashFlows.atmRate(leg, forwarding.currentLink(), false,
                    forwarding.currentLink().referenceDate(), null, null);
            final CapFloor cap = new CapFloor(CapFloor.Type.Cap, leg, List.of(strike));
            cap.setPricingEngine(makeCapFloorQuoteEngine(forwarding,
                    new Handle< Quote >(new SimpleQuote(atmOptionVol))));
            caps_.set(j, cap);
            atmCapFloorStrikes_.set(j, strike);
            atmCapFloorPrices_.set(j, cap.NPV());
        }

        final Handle< OptionletVolatilityStructure > adapter = new Handle<>(new StrippedOptionletAdapter(stripper1_));
        adapter.currentLink().enableExtrapolation();
        spreadsVolImplied_ = spreadsVolImplied(adapter);

        for ( int j = 0; j < nOptionExpiries_; ++j ) {
            final double strike = atmCapFloorStrikes_.get(j);
            for ( int i = 0; i < capOptionletCounts[j]; ++i ) {
                final double unadjustedVol = adapter.currentLink().volatility(optionletTimes_.get(i), strike);
                final int insertIndex = lowerBound(optionletStrikes_.get(i), strike);
                optionletStrikes_.get(i).add(insertIndex, strike);
                optionletVolatilities_.get(i).add(insertIndex, unadjustedVol + spreadsVolImplied_.get(j));
            }
        }
    }

    private List< Double > spreadsVolImplied(final Handle< OptionletVolatilityStructure > baseVolatility) {
        final Brent solver = new Brent();
        final List< Double > result = newFilledList(nOptionExpiries_, 0.0);
        for ( int j = 0; j < nOptionExpiries_; ++j ) {
            final CapFloor cap = caps_.get(j);
            final double strike = atmCapFloorStrikes_.get(j);
            double minBaseVol = Constants.QL_MAX_REAL;
            for ( final CashFlow cashflow : cap.floatingLeg() ) {
                minBaseVol = CppMath.min(minBaseVol, baseVolatility.currentLink()
                        .volatility(((FloatingRateCoupon) cashflow).fixingDate(), strike, true));
            }
            final Period expiry = atmCapFloorTermVolCurve_.currentLink().optionTenors().get(j);
            if ( !(minBaseVol != Constants.QL_MAX_REAL) ) {
                throw new LibraryException("empty cap/floor leg for option expiry " + expiry);
            }
            if ( !(minBaseVol >= 0.0) ) {
                throw new LibraryException("negative optionlet volatility at ATM strike " + number(strike));
            }

            final SimpleQuote spreadQuote = new SimpleQuote(-1.0);
            cap.setPricingEngine(makeCapFloorPricingEngine(iborIndex_.termStructure(),
                    new Handle<>(new SpreadedOptionletVolatility(baseVolatility, new Handle< Quote >(spreadQuote)))));
            final double target = atmCapFloorPrices_.get(j);
            final Ops.DoubleOp f = spread -> {
                if ( spread != spreadQuote.value() ) {
                    spreadQuote.setValue(spread);
                }
                return cap.NPV() - target;
            };

            solver.setMaxEvaluations(maxEvaluations_);
            final double valueAtZero = f.op(0.0);
            if ( Closeness.isClose(valueAtZero, 0.0) ) {
                result.set(j, 0.0);
            } else if ( valueAtZero > 0.0 ) {
                final double minSpread = -minBaseVol;
                if ( !(minBaseVol > 0.0) || !(f.op(minSpread) <= 0.0) ) {
                    throw new LibraryException("ATM cap/floor price for option expiry " + expiry
                            + " is below the minimum attainable price");
                }
                result.set(j, solver.solve(f, accuracy_, 0.5 * minSpread, minSpread, 0.0));
            } else {
                if ( !(f.op(MAX_SPREAD) >= 0.0) ) {
                    throw new LibraryException("ATM cap/floor price for option expiry " + expiry
                            + " requires a volatility spread greater than " + number(MAX_SPREAD));
                }
                result.set(j, solver.solve(f, accuracy_, 0.5 * MAX_SPREAD, 0.0, MAX_SPREAD));
            }
        }
        return result;
    }

    public List< Double > spreadsVol() {
        calculate();
        return spreadsVolImplied_;
    }

    public List< Double > atmCapFloorStrikes() {
        calculate();
        return atmCapFloorStrikes_;
    }

    //
    // helpers
    //

    public List< Double > atmCapFloorPrices() {
        calculate();
        return atmCapFloorPrices_;
    }

    public void setMaxEvaluations(final int n) {
        this.maxEvaluations_ = n;
    }

    public void setAccuracy(final double a) {
        this.accuracy_ = a;
    }
}
