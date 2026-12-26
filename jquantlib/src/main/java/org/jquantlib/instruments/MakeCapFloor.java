/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2006, 2007 Ferdinando Ametrano
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper class for instantiating standard market cap and floor.
 *
 * <p>Port of C++ QuantLib v1.44.1
 * {@code ql/instruments/makecapfloor.{hpp,cpp}}.
 *
 * <h3>Java port deviations from C++ v1.44.1</h3>
 * <ul>
 *  <li>{@code operator CapFloor()} / {@code operator shared_ptr<CapFloor>()}
 *      → {@link #value()} (matches the JQuantLib {@code MakeVanillaSwap}
 *      / {@code MakeSwaption} idiom).</li>
 *  <li>The {@code MakeVanillaSwap} field is mutated in place (Java's
 *      method-chaining returns this); behavior matches C++.</li>
 *  <li>{@code Null<Rate>()} → {@link Constants#NULL_REAL}.</li>
 * </ul>
 */
public class MakeCapFloor {

    //
    // private fields
    //

    private final CapFloor.Type capFloorType_;
    private final MakeVanillaSwap makeVanillaSwap_;
    /** The null rate asks for the strike at the money. */
    private double strike_ = Constants.NULL_REAL;
    private boolean firstCapletExcluded_ = true;
    private boolean asOptionlet_ = false;
    private PricingEngine engine_;

    //
    // public constructors
    //

    public MakeCapFloor(final CapFloor.Type capFloorType, final Period tenor, final IborIndex iborIndex) {
        this.capFloorType_ = capFloorType;
        // setting the fixed leg tenor avoids that MakeVanillaSwap throws
        // because of an unknown fixed leg default tenor for a currency,
        // notice that only the floating leg of the swap is used anyway
        this.makeVanillaSwap_ = new MakeVanillaSwap(tenor, iborIndex).withFixedRate(0.0).withFixedLegTenor(
                new Period(1, TimeUnit.Years)).withFixedLegDayCount(new Actual365Fixed());
    }

    /** C++ v1.44 deprecates this one in favour of {@link #withStrike(double)}. */
    public MakeCapFloor(final CapFloor.Type capFloorType, final Period tenor, final IborIndex iborIndex,
            final double strike) {
        this(capFloorType, tenor, iborIndex, strike, new Period(0, TimeUnit.Days));
    }

    /** C++ v1.44 deprecates this one in favour of {@link #withStrike(double)} and {@link #withForwardStart(Period)}. */
    public MakeCapFloor(final CapFloor.Type capFloorType, final Period tenor, final IborIndex iborIndex,
            final double strike, final Period forwardStart) {
        this(capFloorType, tenor, iborIndex);
        withStrike(strike);
        withForwardStart(forwardStart);
    }

    //
    // operator-style accessor (mirrors C++ operator CapFloor()/shared_ptr<CapFloor>())
    //

    private static Leg removeFirst(final Leg leg) {
        final Leg out = new Leg(leg.size() - 1);
        for ( int i = 1; i < leg.size(); ++i ) {
            out.add(leg.get(i));
        }
        return out;
    }

    //
    // builder methods (chainable)
    //

    private static Leg lastOnly(final Leg leg) {
        final Leg out = new Leg(1);
        out.add(leg.get(leg.size() - 1));
        return out;
    }

    public CapFloor value() {
        final VanillaSwap swap = makeVanillaSwap_.value();
        Leg leg = swap.floatingLeg();

        if ( firstCapletExcluded_ && !leg.isEmpty() ) {
            leg = removeFirst(leg);
        }
        if ( asOptionlet_ && leg.size() > 1 ) {
            leg = lastOnly(leg);
        }

        final List< Double > strikeVector = new ArrayList<>(1);
        double s = strike_;
        if ( s == Constants.NULL_REAL ) {
            // temporary patch... should be fixed for every CapFloor::Engine
            final Handle< YieldTermStructure > discountCurve;
            if ( engine_ instanceof BlackCapFloorEngine ) {
                discountCurve = ((BlackCapFloorEngine) engine_).termStructure();
            } else if ( engine_ instanceof BachelierCapFloorEngine ) {
                discountCurve = ((BachelierCapFloorEngine) engine_).termStructure();
            } else {
                throw new LibraryException(
                        "cannot calculate ATM without a BlackCapFloorEngine or BachelierCapFloorEngine");
            }
            s = CashFlows.atmRate(leg, discountCurve.currentLink(), false, discountCurve.currentLink().referenceDate(),
                    null, null);
        }
        strikeVector.add(s);

        final CapFloor capFloor = new CapFloor(capFloorType_, leg, strikeVector);
        capFloor.setPricingEngine(engine_);
        return capFloor;
    }

    public MakeCapFloor withNominal(final double n) {
        makeVanillaSwap_.withNominal(n);
        return this;
    }

    /** The null rate, which is the default, asks for the strike at the money. */
    public MakeCapFloor withStrike(final double k) {
        this.strike_ = k;
        return this;
    }

    /** Time from the spot date to the start. Without one the first caplet, whose fixing is known, is left out. */
    public MakeCapFloor withForwardStart(final Period f) {
        makeVanillaSwap_.withForwardStart(f);
        this.firstCapletExcluded_ = f.equals(new Period(0, TimeUnit.Days));
        return this;
    }

    public MakeCapFloor withEffectiveDate(final Date effectiveDate, final boolean firstCapletExcluded) {
        makeVanillaSwap_.withEffectiveDate(effectiveDate);
        this.firstCapletExcluded_ = firstCapletExcluded;
        return this;
    }

    public MakeCapFloor withTenor(final Period t) {
        makeVanillaSwap_.withFloatingLegTenor(t);
        return this;
    }

    public MakeCapFloor withCalendar(final Calendar cal) {
        makeVanillaSwap_.withFloatingLegCalendar(cal);
        return this;
    }

    public MakeCapFloor withConvention(final BusinessDayConvention bdc) {
        makeVanillaSwap_.withFloatingLegConvention(bdc);
        return this;
    }

    public MakeCapFloor withTerminationDateConvention(final BusinessDayConvention bdc) {
        makeVanillaSwap_.withFloatingLegTerminationDateConvention(bdc);
        return this;
    }

    public MakeCapFloor withRule(final DateGeneration.Rule r) {
        makeVanillaSwap_.withFloatingLegRule(r);
        return this;
    }

    public MakeCapFloor withEndOfMonth(final boolean flag) {
        makeVanillaSwap_.withFloatingLegEndOfMonth(flag);
        return this;
    }

    public MakeCapFloor withEndOfMonth() {
        return withEndOfMonth(true);
    }

    public MakeCapFloor withFirstDate(final Date d) {
        makeVanillaSwap_.withFloatingLegFirstDate(d);
        return this;
    }

    public MakeCapFloor withNextToLastDate(final Date d) {
        makeVanillaSwap_.withFloatingLegNextToLastDate(d);
        return this;
    }

    public MakeCapFloor withDayCount(final DayCounter dc) {
        makeVanillaSwap_.withFloatingLegDayCount(dc);
        return this;
    }

    /** Only keep the last coupon (turns the cap/floor into a single optionlet). */
    public MakeCapFloor asOptionlet(final boolean b) {
        this.asOptionlet_ = b;
        return this;
    }

    //
    // helpers
    //

    /** Only keep the last coupon. */
    public MakeCapFloor asOptionlet() {
        return asOptionlet(true);
    }

    public MakeCapFloor withPricingEngine(final PricingEngine engine) {
        this.engine_ = engine;
        return this;
    }
}
