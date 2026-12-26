/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2021 Marcin Rybacki
 Copyright (C) 2025 Uzair Beg

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

/*! \file crosscurrencyratehelpers.hpp/.cpp
    \brief constant-notional fixed-vs-floating cross-currency swap rate helper
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyFixedVsFloatingSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over constant-notional fixed-vs-floating cross-currency par swaps.
 * <p>
 * Port of C++ QuantLib v1.43 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code ConstNotionalCrossCurrencySwapRateHelper}.
 * <p>
 * Represents a par cross-currency swap exchanging a fixed-rate leg against a floating-rate leg in a different currency.
 * Since the swap is quoted at par, the FX spot cancels out and is not required.
 */
public class ConstNotionalCrossCurrencySwapRateHelper extends CrossCurrencySwapRateHelperBase {

    /** Sample fixed rate used when building the fixed leg (see C++ source). */
    private static final double SAMPLE_FIXED_RATE = 0.01;

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    protected final Frequency fixedFrequency_;
    protected final DayCounter fixedDayCount_;
    protected final IborIndex floatIndex_;
    protected final boolean collateralOnFixedLeg_;

    protected ConstNotionalCrossCurrencyFixedVsFloatingSwap xccySwap_;

    // -------------------------------------------------------------------------
    // Constructor
    // -------------------------------------------------------------------------

    /**
     * @param fixedRate            quoted fixed rate
     * @param tenor                swap tenor
     * @param fixingDays           fixing lag in days
     * @param calendar             calendar
     * @param convention           business-day convention
     * @param endOfMonth           end-of-month flag
     * @param fixedFrequency       fixed-leg payment frequency
     * @param fixedDayCount        fixed-leg day counter
     * @param floatIndex           floating-leg ibor index
     * @param collateralCurve      collateral discount curve
     * @param collateralOnFixedLeg if true, collateral curve discounts the fixed leg
     * @param paymentLag           payment lag in days (typically 0)
     */
    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< org.jquantlib.quotes.Quote > fixedRate,
            final Period tenor, final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg, final int paymentLag) {

        super(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, collateralCurve, paymentLag);

        QL.require(floatIndex != null, "floating index required");

        fixedFrequency_ = fixedFrequency;
        fixedDayCount_ = fixedDayCount;
        floatIndex_ = floatIndex;
        collateralOnFixedLeg_ = collateralOnFixedLeg;

        floatIndex_.addObserver(this);

        initializeDates();
    }

    /**
     * Constructor with zero payment lag.
     */
    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< org.jquantlib.quotes.Quote > fixedRate,
            final Period tenor, final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg) {

        this(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, fixedFrequency, fixedDayCount, floatIndex,
                collateralCurve, collateralOnFixedLeg, 0);
    }

    // -------------------------------------------------------------------------
    // RelativeDateRateHelper interface
    // -------------------------------------------------------------------------

    @Override
    protected void initializeDates() {
        final Period floatFreqPeriod;
        if ( floatIndex_.tenor().frequency() == Frequency.NoFrequency ) {
            QL.require(!(floatIndex_ instanceof OvernightIndex), "Require payment frequency for overnight indices.");
            floatFreqPeriod = floatIndex_.tenor();
        } else {
            floatFreqPeriod = new Period(floatIndex_.tenor().frequency());
        }

        final double nominal = 1.0;
        final Schedule fixedSch = CrossCurrencyBasisSwapRateHelperBase.legSchedule(evaluationDate, tenor_,
                new Period(fixedFrequency_), fixingDays_, calendar_, convention_, endOfMonth_);
        final Schedule floatSch = CrossCurrencyBasisSwapRateHelperBase.legSchedule(evaluationDate, tenor_,
                floatFreqPeriod, fixingDays_, floatIndex_.fixingCalendar(), floatIndex_.businessDayConvention(),
                endOfMonth_);

        // the fixed leg's currency is not known to the helper, and need not be: the swap is quoted at par
        xccySwap_ = new ConstNotionalCrossCurrencyFixedVsFloatingSwap(VanillaSwap.Type.Payer, nominal, new Currency(),
                fixedSch, SAMPLE_FIXED_RATE, fixedDayCount_, convention_, paymentLag_, calendar_, nominal,
                floatIndex_.currency(), floatSch, floatIndex_, 0.0, floatIndex_.businessDayConvention(), paymentLag_,
                calendar_);
        xccySwap_.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(floatIndex_.currency(),
                floatingLegDiscountHandle(), new Currency(), fixedLegDiscountHandle(),
                new Handle< Quote >(new SimpleQuote(1.0)), true, new Date(), new Date(), new Date()));

        initializeDatesFromLegs(xccySwap_.leg(0), xccySwap_.leg(1));
    }

    // -------------------------------------------------------------------------
    // Protected helpers
    // -------------------------------------------------------------------------

    protected Handle< YieldTermStructure > fixedLegDiscountHandle() {
        return collateralOnFixedLeg_ ? collateralHandle_ : termStructureHandle_;
    }

    protected Handle< YieldTermStructure > floatingLegDiscountHandle() {
        return collateralOnFixedLeg_ ? termStructureHandle_ : collateralHandle_;
    }

    // -------------------------------------------------------------------------
    // BootstrapHelper interface
    // -------------------------------------------------------------------------

    @Override
    public double impliedQuote() {
        QL.require(!termStructureHandle_.empty(), "term structure not set");
        QL.require(!collateralHandle_.empty(), "collateral term structure not set");

        // we didn't register as observers - force calculation
        xccySwap_.deepUpdate();
        return xccySwap_.fairRate();
    }

    // -------------------------------------------------------------------------
    // PolymorphicVisitable
    // -------------------------------------------------------------------------

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< ConstNotionalCrossCurrencySwapRateHelper > v =
                (pv != null) ? pv.visitor(ConstNotionalCrossCurrencySwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
