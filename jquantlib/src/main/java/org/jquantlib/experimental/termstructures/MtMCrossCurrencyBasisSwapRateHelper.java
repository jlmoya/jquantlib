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
    \brief mark-to-market cross-currency basis swap rate helper
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.experimental.fx.DiscountingMtMCrossCurrencyBasisSwapEngine;
import org.jquantlib.experimental.fx.MtMCrossCurrencyBasisSwap;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over mark-to-market cross-currency basis swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code MtMCrossCurrencyBasisSwapRateHelper}.
 * <p>
 * At the start of each accrual period the notional on the resetting leg is reset to reflect changes in the FX rate,
 * reducing counterparty and FX risk.
 */
public class MtMCrossCurrencyBasisSwapRateHelper extends CrossCurrencyBasisSwapRateHelperBase {

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    private final boolean isFxBaseCurrencyLegResettable_;
    private final int fxResetFixingDays_;
    private final Calendar fxResetFixingCalendar_;
    private MtMCrossCurrencyBasisSwap swap_;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, null);
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, 0);
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, null);
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCurrencyPaymentFrequency, 0);
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency,
            final int fxResetFixingDays) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCurrencyPaymentFrequency,
                fxResetFixingDays, new Calendar());
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency,
            final int fxResetFixingDays, final Calendar fxResetFixingCalendar) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCurrencyPaymentFrequency,
                fxResetFixingDays, fxResetFixingCalendar, null);
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency,
            final int fxResetFixingDays, final Calendar fxResetFixingCalendar, final Boolean useIndexedCoupons) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCurrencyPaymentFrequency,
                fxResetFixingDays, fxResetFixingCalendar, useIndexedCoupons, new StubIndexSelection());
    }

    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency,
            final int fxResetFixingDays, final Calendar fxResetFixingCalendar, final Boolean useIndexedCoupons,
            final StubIndexSelection baseStubIndexSelection) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCurrencyPaymentFrequency,
                fxResetFixingDays, fxResetFixingCalendar, useIndexedCoupons, baseStubIndexSelection,
                new StubIndexSelection());
    }

    /**
     * @param basis                              quoted basis spread
     * @param tenor                              swap tenor
     * @param fixingDays                         settlement days
     * @param calendar                           calendar
     * @param convention                         business-day convention
     * @param endOfMonth                         end-of-month flag
     * @param baseCurrencyIndex                  index of the base-currency leg
     * @param quoteCurrencyIndex                 index of the quote-currency leg
     * @param collateralCurve                    collateral discount curve
     * @param isFxBaseCurrencyCollateralCurrency true if the FX base currency is the collateral currency
     * @param isBasisOnFxBaseCurrencyLeg         true if the basis is quoted on the base-currency leg
     * @param isFxBaseCurrencyLegResettable      true if the base-currency leg is the one with the resetting notional
     * @param paymentFrequency                   payment frequency of the base-currency leg. {@code null}, or its
     *                                           synonym {@link Frequency#NoFrequency}, takes the tenor of the
     *                                           base-currency index
     * @param paymentLag                         payment lag of the coupons of both legs, in days. The notionals are
     *                                           exchanged on the effective and on the maturity date
     * @param quoteCurrencyPaymentFrequency      payment frequency of the quote-currency leg. {@code null}, or
     *                                           {@link Frequency#NoFrequency}, takes {@code paymentFrequency}, and if
     *                                           that is unset as well the tenor of the quote-currency index
     * @param fxResetFixingDays                  business days from an FX fixing to the start of its accrual period
     * @param fxResetFixingCalendar              calendar of these days. If there are any, the empty calendar stands for
     *                                           {@code calendar}
     * @param useIndexedCoupons                  of both legs; null for the global setting of
     *                                           {@link org.jquantlib.cashflow.IborCoupon}
     * @param baseStubIndexSelection             the indexes of irregular coupons of the base-currency leg, if that is
     *                                           an Ibor leg. They must have forward curves of their own. The empty
     *                                           selection takes the index of the leg
     * @param quoteStubIndexSelection            the same for the quote-currency leg
     */
    public MtMCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency, final int paymentLag, final Frequency quoteCurrencyPaymentFrequency,
            final int fxResetFixingDays, final Calendar fxResetFixingCalendar, final Boolean useIndexedCoupons,
            final StubIndexSelection baseStubIndexSelection, final StubIndexSelection quoteStubIndexSelection) {

        super(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, useIndexedCoupons, false, baseStubIndexSelection,
                quoteStubIndexSelection);
        try ( final var construction = new HelperConstruction() ) {
            isFxBaseCurrencyLegResettable_ = isFxBaseCurrencyLegResettable;
            fxResetFixingDays_ = fxResetFixingDays;
            fxResetFixingCalendar_ = fxResetFixingCalendar;
            buildSwap();
            construction.complete();
        }
    }

    // -------------------------------------------------------------------------
    // RelativeDateRateHelper interface
    // -------------------------------------------------------------------------

    @Override
    protected void initializeDates() {
        super.initializeDates();
        buildSwap();
    }

    private void buildSwap() {
        final int none = Constants.NULL_NATURAL;
        final RateAveraging.Type compound = RateAveraging.Type.Compound;
        swap_ = new MtMCrossCurrencyBasisSwap(MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency, 1.0,
                baseCcyIdx_.currency(), baseCcySchedule_, baseCcyIdx_, 0.0, 1.0, 1.0, quoteCcyIdx_.currency(),
                quoteCcySchedule_, quoteCcyIdx_, 0.0, 1.0, isFxBaseCurrencyLegResettable_, fxResetFixingDays_,
                fxResetFixingCalendar_, paymentLag_, paymentLag_, convention_, convention_, false, none, false, 0,
                compound, false, none, false, 0, compound, false, useIndexedCoupons_, baseStubIndexSelection_,
                quoteStubIndexSelection_);
        swap_.setPricingEngine(new DiscountingMtMCrossCurrencyBasisSwapEngine(quoteCcyIdx_.currency(),
                quoteCcyLegDiscountHandle(), baseCcyIdx_.currency(), baseCcyLegDiscountHandle(),
                new Handle< Quote >(new SimpleQuote(1.0)), true));
    }

    // -------------------------------------------------------------------------
    // BootstrapHelper interface
    // -------------------------------------------------------------------------

    @Override
    public double impliedQuote() {
        QL.require(!termStructureHandle_.empty(), "term structure not set");
        QL.require(!collateralHandle_.empty(), "collateral term structure not set");

        // we didn't register as observers - force calculation
        swap_.deepUpdate();
        return isBasisOnFxBaseCurrencyLeg_ ? swap_.fairFxBaseSpread() : swap_.fairFxQuoteSpread();
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    /**
     * The par swap of the helper: it pays the base-currency leg, with unit notionals, without spreads and with a spot
     * FX rate of one. Its fair spread on the basis leg is the quote.
     */
    public MtMCrossCurrencyBasisSwap swap() {
        return swap_;
    }

    public int fxResetFixingDays() {
        return fxResetFixingDays_;
    }

    public Calendar fxResetFixingCalendar() {
        return fxResetFixingCalendar_;
    }

    // -------------------------------------------------------------------------
    // PolymorphicVisitable
    // -------------------------------------------------------------------------

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< MtMCrossCurrencyBasisSwapRateHelper > v =
                (pv != null) ? pv.visitor(MtMCrossCurrencyBasisSwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
