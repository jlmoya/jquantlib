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
    \brief constant-notional cross-currency basis swap rate helper
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyBasisSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over constant-notional cross-currency basis swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code ConstNotionalCrossCurrencyBasisSwapRateHelper}.
 * <p>
 * Both notionals (base and quote currency) remain constant throughout the lifetime of the swap.
 */
public class ConstNotionalCrossCurrencyBasisSwapRateHelper extends CrossCurrencyBasisSwapRateHelperBase {

    private static final double BASIS_POINT = 1.0e-4;

    private ConstNotionalCrossCurrencyBasisSwap swap_;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, null);
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency, 0);
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, null);
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, null);
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency, final Boolean useIndexedCoupons) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, useIndexedCoupons, false);
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency, final Boolean useIndexedCoupons,
            final boolean paymentLagOnNotionalExchanges) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, useIndexedCoupons, paymentLagOnNotionalExchanges,
                new StubIndexSelection());
    }

    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency, final Boolean useIndexedCoupons,
            final boolean paymentLagOnNotionalExchanges, final StubIndexSelection baseStubIndexSelection) {
        this(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, useIndexedCoupons, paymentLagOnNotionalExchanges,
                baseStubIndexSelection, new StubIndexSelection());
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
     * @param paymentFrequency                   payment frequency of the base-currency leg. {@code null}, or its
     *                                           synonym {@link Frequency#NoFrequency}, takes the tenor of the
     *                                           base-currency index
     * @param paymentLag                         payment lag of the coupons of both legs, in days
     * @param quoteCurrencyPaymentFrequency      payment frequency of the quote-currency leg. {@code null}, or
     *                                           {@link Frequency#NoFrequency}, takes {@code paymentFrequency}, and if
     *                                           that is unset as well the tenor of the quote-currency index
     * @param useIndexedCoupons                  of both legs; null for the global setting of
     *                                           {@link org.jquantlib.cashflow.IborCoupon}
     * @param paymentLagOnNotionalExchanges      whether the notionals are exchanged with the payment lag of the
     *                                           coupons. Otherwise they are exchanged on the effective and on the
     *                                           maturity date
     * @param baseStubIndexSelection             the indexes of irregular coupons of the base-currency leg, if that is
     *                                           an Ibor leg. They must have forward curves of their own. The empty
     *                                           selection takes the index of the leg
     * @param quoteStubIndexSelection            the same for the quote-currency leg
     */
    public ConstNotionalCrossCurrencyBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency, final Boolean useIndexedCoupons,
            final boolean paymentLagOnNotionalExchanges, final StubIndexSelection baseStubIndexSelection,
            final StubIndexSelection quoteStubIndexSelection) {

        super(basis, tenor, fixingDays, calendar, convention, endOfMonth, baseCurrencyIndex, quoteCurrencyIndex,
                collateralCurve, isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg, paymentFrequency,
                paymentLag, quoteCurrencyPaymentFrequency, useIndexedCoupons, paymentLagOnNotionalExchanges,
                baseStubIndexSelection, quoteStubIndexSelection);
        try ( final var construction = new HelperConstruction() ) {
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
        swap_ = new ConstNotionalCrossCurrencyBasisSwap(1.0, baseCcyIdx_.currency(), baseCcySchedule_, baseCcyIdx_, 0.0,
                1.0, 1.0, quoteCcyIdx_.currency(), quoteCcySchedule_, quoteCcyIdx_, 0.0, 1.0, paymentLag_, paymentLag_,
                false, none, false, 0, compound, false, none, false, 0, compound, false, useIndexedCoupons_,
                paymentLagOnNotionalExchanges_, baseStubIndexSelection_, quoteStubIndexSelection_);
        swap_.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(quoteCcyIdx_.currency(),
                quoteCcyLegDiscountHandle(), baseCcyIdx_.currency(), baseCcyLegDiscountHandle(),
                new Handle< Quote >(new SimpleQuote(1.0)), true));
    }

    /**
     * The par swap of the helper: it pays the base-currency leg, with unit notionals, without spreads and with a spot
     * FX rate of one. Its fair spread on the basis leg is the quote.
     */
    public ConstNotionalCrossCurrencyBasisSwap swap() {
        return swap_;
    }

    // -------------------------------------------------------------------------
    // BootstrapHelper interface
    // -------------------------------------------------------------------------

    @Override
    public double impliedQuote() {
        QL.require(!termStructureHandle_.empty(), "term structure not set");
        QL.require(!collateralHandle_.empty(), "collateral term structure not set");

        final double[] baseResult = npvbpsConstNotionalLeg(baseCcyIborLeg_, baseCcyLegDiscountHandle());
        final double[] quoteResult = npvbpsConstNotionalLeg(quoteCcyIborLeg_, quoteCcyLegDiscountHandle());

        final double npvBase = baseResult[0];
        final double bpsBase = baseResult[1];
        final double npvQuote = quoteResult[0];
        final double bpsQuote = quoteResult[1];

        final double bps = isBasisOnFxBaseCurrencyLeg_ ? -bpsBase : bpsQuote;
        QL.require(Math.abs(bps) > 0.0, "null BPS");

        return -(npvQuote - npvBase) / bps;
    }

    /**
     * NPV and BPS of a leg with its notional exchanges. The BPS is not scaled by a basis point: the formula of
     * {@link #impliedQuote()} relies on that.
     */
    private double[] npvbpsConstNotionalLeg(final Leg leg, final Handle< YieldTermStructure > discountCurveHandle) {
        final YieldTermStructure discountCurve = discountCurveHandle.currentLink();
        final Date referenceDate = discountCurve.referenceDate();
        final double[] npvbps = CashFlows.npvbps(leg, discountCurve, true, referenceDate, referenceDate);
        double npv = npvbps[0];
        npv += (-1.0) * discountCurve.discount(initialNotionalExchangeDate_);
        npv += discountCurve.discount(finalNotionalExchangeDate_);
        return new double[] { npv, npvbps[1] / BASIS_POINT };
    }

    // -------------------------------------------------------------------------
    // PolymorphicVisitable
    // -------------------------------------------------------------------------

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< ConstNotionalCrossCurrencyBasisSwapRateHelper > v = (pv != null)
                ? pv.visitor(ConstNotionalCrossCurrencyBasisSwapRateHelper.class)
                : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
