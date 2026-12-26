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

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

/*! \file crosscurrencyratehelpers.hpp/.cpp
    \brief cross-currency basis swap rate helpers — intermediate base class
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Abstract intermediate base for cross-currency basis swap rate helpers.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code CrossCurrencyBasisSwapRateHelperBase}.
 * <p>
 * Holds the base- and quote-currency floating legs and exposes the discount handle selectors used by derived classes.
 */
public abstract class CrossCurrencyBasisSwapRateHelperBase extends CrossCurrencySwapRateHelperBase {

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    protected final boolean isFxBaseCurrencyCollateralCurrency_;
    protected final boolean isBasisOnFxBaseCurrencyLeg_;
    /** Of the base-currency leg; {@code null} for the tenor of its index. */
    protected final Frequency paymentFrequency_;
    /** Of the quote-currency leg; {@code null} for {@link #paymentFrequency_}. */
    protected final Frequency quoteCcyPaymentFrequency_;
    /** Null for the global setting of {@link org.jquantlib.cashflow.IborCoupon}. */
    protected final Boolean useIndexedCoupons_;
    protected final StubIndexSelection baseStubIndexSelection_;
    protected final StubIndexSelection quoteStubIndexSelection_;
    protected final IborIndex baseCcyIdx_;
    protected final IborIndex quoteCcyIdx_;
    protected Schedule baseCcySchedule_;
    protected Schedule quoteCcySchedule_;
    /** Base-currency floating leg. */
    protected Leg baseCcyIborLeg_;
    /** Quote-currency floating leg. */
    protected Leg quoteCcyIborLeg_;

    // -------------------------------------------------------------------------
    // Constructor
    // -------------------------------------------------------------------------

    protected CrossCurrencyBasisSwapRateHelperBase(final Handle< Quote > basis, final Period tenor,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final IborIndex baseCurrencyIndex, final IborIndex quoteCurrencyIndex,
            final Handle< YieldTermStructure > collateralCurve, final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg, final Frequency paymentFrequency, final int paymentLag,
            final Frequency quoteCurrencyPaymentFrequency, final Boolean useIndexedCoupons,
            final boolean paymentLagOnNotionalExchanges, final StubIndexSelection baseStubIndexSelection,
            final StubIndexSelection quoteStubIndexSelection) {

        super(basis, tenor, fixingDays, calendar, convention, endOfMonth, collateralCurve, paymentLag,
                paymentLagOnNotionalExchanges);
        try ( final var construction = new HelperConstruction() ) {
            baseCcyIdx_ = baseCurrencyIndex;
            quoteCcyIdx_ = quoteCurrencyIndex;
            isFxBaseCurrencyCollateralCurrency_ = isFxBaseCurrencyCollateralCurrency;
            isBasisOnFxBaseCurrencyLeg_ = isBasisOnFxBaseCurrencyLeg;
            paymentFrequency_ = normalizedPaymentFrequency(paymentFrequency);
            quoteCcyPaymentFrequency_ = normalizedPaymentFrequency(quoteCurrencyPaymentFrequency);
            useIndexedCoupons_ = useIndexedCoupons;
            baseStubIndexSelection_ = baseStubIndexSelection;
            quoteStubIndexSelection_ = quoteStubIndexSelection;

            baseCcyIdx_.addObserver(this);
            quoteCcyIdx_.addObserver(this);
            for ( final IborIndex candidate : baseStubIndexSelection_.indices() ) {
                candidate.addObserver(this);
            }
            for ( final IborIndex candidate : quoteStubIndexSelection_.indices() ) {
                candidate.addObserver(this);
            }

            // not initializeDates(): the fields of the derived class are not set yet
            initializeLegs();
            construction.complete();
        }
    }

    // -------------------------------------------------------------------------
    // RelativeDateRateHelper interface
    // -------------------------------------------------------------------------

    /** Derived classes build their swap after this. */
    @Override
    protected void initializeDates() {
        initializeLegs();
    }

    private void initializeLegs() {
        baseCcySchedule_ = floatingLegSchedule(baseCcyIdx_, paymentFrequency_);
        baseCcyIborLeg_ = buildFloatingLeg(baseCcySchedule_, baseCcyIdx_, baseStubIndexSelection_);

        quoteCcySchedule_ = floatingLegSchedule(quoteCcyIdx_,
                quoteCcyPaymentFrequency_ != null ? quoteCcyPaymentFrequency_ : paymentFrequency_);
        quoteCcyIborLeg_ = buildFloatingLeg(quoteCcySchedule_, quoteCcyIdx_, quoteStubIndexSelection_);

        initializeDatesFromLegs(baseCcyIborLeg_, quoteCcyIborLeg_);
    }

    private Leg buildFloatingLeg(final Schedule schedule, final IborIndex index,
            final StubIndexSelection stubIndexSelection) {
        if ( index instanceof final OvernightIndex overnightIndex ) {
            return new OvernightLeg(schedule, overnightIndex).withNotionals(1.0).withPaymentLag(paymentLag_).leg();
        }
        return new IborLeg(schedule, index).withNotionals(1.0).withPaymentLag(paymentLag_)
                .withIndexedCoupons(useIndexedCoupons_).withStubIndexSelection(stubIndexSelection).Leg();
    }

    // -------------------------------------------------------------------------
    // Protected helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the discount handle for the base-currency leg. Mirrors C++
     * {@code CrossCurrencyBasisSwapRateHelperBase::baseCcyLegDiscountHandle}.
     */
    protected Handle< YieldTermStructure > baseCcyLegDiscountHandle() {
        return isFxBaseCurrencyCollateralCurrency_ ? collateralHandle_ : termStructureHandle_;
    }

    /**
     * Returns the discount handle for the quote-currency leg. Mirrors C++
     * {@code CrossCurrencyBasisSwapRateHelperBase::quoteCcyLegDiscountHandle}.
     */
    protected Handle< YieldTermStructure > quoteCcyLegDiscountHandle() {
        return isFxBaseCurrencyCollateralCurrency_ ? termStructureHandle_ : collateralHandle_;
    }
}
