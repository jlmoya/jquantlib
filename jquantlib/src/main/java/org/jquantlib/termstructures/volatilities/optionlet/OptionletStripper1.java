/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007, 2008 Ferdinando Ametrano
 Copyright (C) 2007 François du Vignaud
 Copyright (C) 2007 Katiuscia Manzoni
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2015 Peter Caspers
 Copyright (C) 2015 Michael von den Driesch

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.optionlet;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

import java.util.List;

import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.rate;

/**
 * Helper class to strip optionlet (i.e. caplet/floorlet) volatilities (a.k.a. forward-forward volatilities) from the
 * (cap/floor) term volatilities of a {@link CapFloorTermVolSurface}.
 *
 * <p>Port of C++ QuantLib v1.44.1
 * {@code ql/termstructures/volatility/optionlet/optionletstripper1.{hpp,cpp}}.
 */
public class OptionletStripper1 extends OptionletStripper {

    //
    // private fields
    //

    private final boolean floatingSwitchStrike_;
    private final double accuracy_;
    private final int maxIter_;
    private final boolean dontThrow_;
    private final Matrix capFloorPrices_;
    private final Matrix optionletPrices_;
    private final Matrix capFloorVols_;
    private final Matrix optionletStDevs_;
    private final Matrix capletVols_;
    private double switchStrike_;

    //
    // public constructors
    //

    public OptionletStripper1(final CapFloorTermVolSurface termVolSurface, final IborIndex index,
            final double switchStrike, final double accuracy, final int maxIter,
            final Handle< YieldTermStructure > discount, final VolatilityType type, final double displacement,
            final boolean dontThrow, final Period optionletFrequency) {
        this(termVolSurface, index, switchStrike, accuracy, maxIter, discount, type, displacement, dontThrow,
                optionletFrequency, 0);
    }

    /**
     * @param switchStrike       below it floors are stripped and above it caps; {@link Constants#NULL_REAL} for the
     *                           average of the rates at the money
     * @param dontThrow          an optionlet that no volatility explains gets a volatility of zero
     * @param optionletFrequency null for the tenor of the index; an overnight index needs one
     * @param paymentLag         business days between the end of an accrual period and its payment
     */
    public OptionletStripper1(final CapFloorTermVolSurface termVolSurface, final IborIndex index,
            final double switchStrike, final double accuracy, final int maxIter,
            final Handle< YieldTermStructure > discount, final VolatilityType type, final double displacement,
            final boolean dontThrow, final Period optionletFrequency, final int paymentLag) {
        super(termVolSurface, index, discount, type, displacement, optionletFrequency, paymentLag);
        this.floatingSwitchStrike_ = (switchStrike == Constants.NULL_REAL);
        this.switchStrike_ = switchStrike;
        this.accuracy_ = accuracy;
        this.maxIter_ = maxIter;
        this.dontThrow_ = dontThrow;

        this.capFloorPrices_ = new Matrix(nOptionletTenors_, nStrikes_);
        this.optionletPrices_ = new Matrix(nOptionletTenors_, nStrikes_);
        this.capletVols_ = new Matrix(nOptionletTenors_, nStrikes_);
        this.capFloorVols_ = new Matrix(nOptionletTenors_, nStrikes_);

        // C++ comment: "guess is only used for shifted lognormal vols"
        final double firstGuess = 0.14;
        this.optionletStDevs_ = new Matrix(nOptionletTenors_, nStrikes_);
        for ( int i = 0; i < nOptionletTenors_; ++i ) {
            for ( int j = 0; j < nStrikes_; ++j ) {
                optionletStDevs_.set(i, j, firstGuess);
            }
        }
    }

    /** Convenience: ATM switch strike, default tolerances, ShiftedLognormal. */
    public OptionletStripper1(final CapFloorTermVolSurface termVolSurface, final IborIndex index) {
        this(termVolSurface, index, Constants.NULL_REAL, 1.0e-6, 100, new Handle< YieldTermStructure >(),
                VolatilityType.ShiftedLognormal, 0.0, false, null);
    }

    //
    // LazyObject interface
    //

    @Override
    protected void performCalculations() {
        final Date referenceDate = termVolSurface_.referenceDate();
        final DayCounter dc = termVolSurface_.dayCounter();
        final Leg fullOvernightLeg = isOvernightIndex()
                ? makeCapFloorLeg(capFloorLengths_.get(capFloorLengths_.size() - 1))
                : null;
        // neither the strike nor the discount curve matter for the dates
        final PricingEngine dummy = new BlackCapFloorEngine(iborIndex_.termStructure(), 0.20, dc);
        for ( int i = 0; i < nOptionletTenors_; ++i ) {
            final CapFloor temp = makeCapFloor(CapFloor.Type.Cap, i, 0.04, dummy, fullOvernightLeg);
            final FloatingRateCoupon lFRC = temp.lastFloatingRateCoupon();
            optionletDates_.set(i, lFRC.fixingDate());
            optionletPaymentDates_.set(i, lFRC.date());
            optionletAccrualPeriods_.set(i, lFRC.accrualPeriod());
            optionletTimes_.set(i, dc.yearFraction(referenceDate, optionletDates_.get(i)));
            atmOptionletRate_.set(i, isOvernightIndex() ? lFRC.adjustedFixing() : lFRC.indexFixing());
        }

        if ( floatingSwitchStrike_ ) {
            double sum = 0.0;
            for ( int i = 0; i < nOptionletTenors_; ++i ) {
                sum += atmOptionletRate_.get(i);
            }
            switchStrike_ = sum / nOptionletTenors_;
        }

        final Handle< YieldTermStructure > discountCurve = (discount_ == null || discount_.empty())
                ? iborIndex_.termStructure()
                : discount_;

        final double[] strikes = termVolSurface_.strikes();

        final SimpleQuote volQuote = new SimpleQuote(0.0);
        final PricingEngine capFloorEngine = makeCapFloorQuoteEngine(discountCurve, new Handle< Quote >(volQuote));

        for ( int j = 0; j < nStrikes_; ++j ) {
            // using out-of-the-money options
            final CapFloor.Type capFloorType = strikes[j] < switchStrike_ ? CapFloor.Type.Floor : CapFloor.Type.Cap;
            final Option.Type optionletType = strikes[j] < switchStrike_ ? Option.Type.Put : Option.Type.Call;

            double previousCapFloorPrice = 0.0;
            for ( int i = 0; i < nOptionletTenors_; ++i ) {
                capFloorVols_.set(i, j, termVolSurface_.volatility(capFloorLengths_.get(i), strikes[j], true));
                volQuote.setValue(capFloorVols_.get(i, j));
                final CapFloor capFloor = makeCapFloor(capFloorType, i, strikes[j], capFloorEngine, fullOvernightLeg);
                final double price = capFloor.NPV();
                capFloorPrices_.set(i, j, price);
                optionletPrices_.set(i, j, price - previousCapFloorPrice);
                previousCapFloorPrice = price;
                final double d = discountCurve.currentLink().discount(optionletPaymentDates_.get(i));
                final double optionletAnnuity = optionletAccrualPeriods_.get(i) * d;
                try {
                    if ( volatilityType_ == VolatilityType.ShiftedLognormal ) {
                        final double stdDev = BlackFormula.blackFormulaImpliedStdDev(optionletType, strikes[j],
                                atmOptionletRate_.get(i), optionletPrices_.get(i, j), optionletAnnuity,
                                displacement_, optionletStDevs_.get(i, j), accuracy_, maxIter_);
                        optionletStDevs_.set(i, j, stdDev);
                    } else if ( volatilityType_ == VolatilityType.Normal ) {
                        final double stdDev =
                                Math.sqrt(optionletTimes_.get(i)) * BlackFormula.bachelierBlackFormulaImpliedVol(
                                        optionletType, strikes[j], atmOptionletRate_.get(i), optionletTimes_.get(i),
                                        optionletPrices_.get(i, j), optionletAnnuity);
                        optionletStDevs_.set(i, j, stdDev);
                    } else {
                        throw new LibraryException("Unknown volatility type: " + volatilityType_);
                    }
                } catch ( final RuntimeException e ) {
                    if ( dontThrow_ ) {
                        optionletStDevs_.set(i, j, 0.0);
                    } else {
                        throw new LibraryException("could not bootstrap optionlet:" + "\n type:    " + optionletType
                                + "\n strike:  " + rate(strikes[j]) + "\n atm:     " + rate(atmOptionletRate_.get(i))
                                + "\n price:   " + number(optionletPrices_.get(i, j)) + "\n annuity: "
                                + number(optionletAnnuity) + "\n expiry:  " + optionletDates_.get(i) + "\n error:   "
                                + e.getMessage(), e);
                    }
                }
                optionletVolatilities_.get(i).set(j, optionletStDevs_.get(i, j) / Math.sqrt(optionletTimes_.get(i)));
            }
        }
    }

    /** The caps of an overnight index share their coupons. */
    private CapFloor makeCapFloor(final CapFloor.Type type, final int optionletIndex, final double strike,
            final PricingEngine engine, final Leg fullOvernightLeg) {
        final Leg leg;
        if ( isOvernightIndex() ) {
            QL.require(optionletIndex < fullOvernightLeg.size(), "optionlet index out of range");
            leg = new Leg();
            leg.addAll(fullOvernightLeg.subList(0, optionletIndex + 1));
        } else {
            leg = makeCapFloorLeg(capFloorLengths_.get(optionletIndex));
        }
        final CapFloor capFloor = new CapFloor(type, leg, List.of(strike));
        capFloor.setPricingEngine(engine);
        return capFloor;
    }

    //
    // public inspectors
    //

    public Matrix capletVols() {
        calculate();
        return capletVols_;
    }

    public Matrix capFloorPrices() {
        calculate();
        return capFloorPrices_;
    }

    public Matrix capFloorVolatilities() {
        calculate();
        return capFloorVols_;
    }

    public Matrix optionletPrices() {
        calculate();
        return optionletPrices_;
    }

    public double switchStrike() {
        if ( floatingSwitchStrike_ ) {
            calculate();
        }
        return switchStrike_;
    }
}
