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
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyFixedVsFloatingSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over constant-notional fixed-vs-floating cross-currency par swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code ConstNotionalCrossCurrencySwapRateHelper}.
 * <p>
 * Represents a par cross-currency swap exchanging a fixed-rate leg against a floating-rate leg in a different currency.
 * Since the swap is quoted at par, the FX spot cancels out and is not required. Both legs have the calendar and the
 * convention of the helper; the floating index has a calendar for its fixings only.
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
    /** Null for the global setting of {@link org.jquantlib.cashflow.IborCoupon}. */
    protected final Boolean useIndexedCoupons_;
    /** Null for the tenor of the index. */
    protected final Frequency floatPaymentFrequency_;
    protected final StubIndexSelection floatStubIndexSelection_;

    protected ConstNotionalCrossCurrencyFixedVsFloatingSwap xccySwap_;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< Quote > fixedRate, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg) {
        this(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, fixedFrequency, fixedDayCount, floatIndex,
                collateralCurve, collateralOnFixedLeg, 0);
    }

    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< Quote > fixedRate, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg, final int paymentLag) {
        this(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, fixedFrequency, fixedDayCount, floatIndex,
                collateralCurve, collateralOnFixedLeg, paymentLag, null);
    }

    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< Quote > fixedRate, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg, final int paymentLag, final Boolean useIndexedCoupons) {
        this(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, fixedFrequency, fixedDayCount, floatIndex,
                collateralCurve, collateralOnFixedLeg, paymentLag, useIndexedCoupons, null);
    }

    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< Quote > fixedRate, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg, final int paymentLag, final Boolean useIndexedCoupons,
            final Frequency floatPaymentFrequency) {
        this(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, fixedFrequency, fixedDayCount, floatIndex,
                collateralCurve, collateralOnFixedLeg, paymentLag, useIndexedCoupons, floatPaymentFrequency,
                new StubIndexSelection());
    }

    /**
     * @param fixedRate               quoted fixed rate
     * @param tenor                   swap tenor
     * @param fixingDays              settlement days
     * @param calendar                calendar of both legs
     * @param convention              business-day convention of both legs
     * @param endOfMonth              end-of-month flag
     * @param fixedFrequency          fixed-leg payment frequency
     * @param fixedDayCount           fixed-leg day counter
     * @param floatIndex              floating-leg index
     * @param collateralCurve         collateral discount curve
     * @param collateralOnFixedLeg    if true, the collateral curve discounts the fixed leg
     * @param paymentLag              payment lag of the coupons of both legs, in days. The notionals are exchanged on
     *                                the effective and on the maturity date
     * @param useIndexedCoupons       of the floating leg; null for the global setting of
     *                                {@link org.jquantlib.cashflow.IborCoupon}
     * @param floatPaymentFrequency   payment frequency of the floating leg. {@code null}, or its synonym
     *                                {@link Frequency#NoFrequency}, takes the tenor of the index; an overnight index
     *                                needs a frequency
     * @param floatStubIndexSelection the indexes of irregular coupons of the floating leg, if that is an Ibor leg; the
     *                                empty selection takes the index of the leg
     */
    public ConstNotionalCrossCurrencySwapRateHelper(final Handle< Quote > fixedRate, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final Frequency fixedFrequency, final DayCounter fixedDayCount,
            final IborIndex floatIndex, final Handle< YieldTermStructure > collateralCurve,
            final boolean collateralOnFixedLeg, final int paymentLag, final Boolean useIndexedCoupons,
            final Frequency floatPaymentFrequency, final StubIndexSelection floatStubIndexSelection) {

        super(fixedRate, tenor, fixingDays, calendar, convention, endOfMonth, collateralCurve, paymentLag);
        try ( final var construction = new HelperConstruction() ) {
            QL.require(floatIndex != null, "floating index required");

            fixedFrequency_ = fixedFrequency;
            fixedDayCount_ = fixedDayCount;
            floatIndex_ = floatIndex;
            collateralOnFixedLeg_ = collateralOnFixedLeg;
            useIndexedCoupons_ = useIndexedCoupons;
            floatPaymentFrequency_ = normalizedPaymentFrequency(floatPaymentFrequency);
            floatStubIndexSelection_ = floatStubIndexSelection;

            floatIndex_.addObserver(this);
            for ( final IborIndex candidate : floatStubIndexSelection_.indices() ) {
                candidate.addObserver(this);
            }

            initializeDates();
            construction.complete();
        }
    }

    // -------------------------------------------------------------------------
    // RelativeDateRateHelper interface
    // -------------------------------------------------------------------------

    @Override
    protected void initializeDates() {
        final double nominal = 1.0;
        final Schedule fixedSch = legSchedule(new Period(fixedFrequency_));
        final Schedule floatSch = floatingLegSchedule(floatIndex_, floatPaymentFrequency_);

        // the fixed leg's currency is not known to the helper, and need not be: the swap is quoted at par
        xccySwap_ = new ConstNotionalCrossCurrencyFixedVsFloatingSwap(VanillaSwap.Type.Payer, nominal, new Currency(),
                fixedSch, SAMPLE_FIXED_RATE, fixedDayCount_, convention_, paymentLag_, calendar_, nominal,
                floatIndex_.currency(), floatSch, floatIndex_, 0.0, convention_, paymentLag_, calendar_, false, false,
                Constants.NULL_NATURAL, false, 0, RateAveraging.Type.Compound, useIndexedCoupons_,
                floatStubIndexSelection_);
        xccySwap_.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(floatIndex_.currency(),
                floatingLegDiscountHandle(), new Currency(), fixedLegDiscountHandle(),
                new Handle< Quote >(new SimpleQuote(1.0)), true));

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
    // Accessors
    // -------------------------------------------------------------------------

    /** The swap whose fair rate is the quote. It pays the fixed leg, with unit notionals. */
    public ConstNotionalCrossCurrencyFixedVsFloatingSwap swap() {
        return xccySwap_;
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
