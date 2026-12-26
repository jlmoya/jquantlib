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
    \brief FX and cross-currency basis swap rate helpers — base class
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.RelativeDateRateHelper;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;

/**
 * Abstract base for cross-currency swap rate helpers.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/crosscurrencyratehelpers.hpp}
 * {@code CrossCurrencySwapRateHelperBase}.
 * <p>
 * Provides the common fields, the schedules of the legs, and the {@link #setTermStructure} and
 * {@link #initializeDatesFromLegs} helpers.
 */
public abstract class CrossCurrencySwapRateHelperBase extends RelativeDateRateHelper {

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    protected final Period tenor_;
    protected final int fixingDays_;
    protected final Calendar calendar_;
    protected final BusinessDayConvention convention_;
    protected final boolean endOfMonth_;
    /** Of the coupons, in days. */
    protected final int paymentLag_;
    /** Whether the notional exchanges have the payment lag of the coupons. */
    protected final boolean paymentLagOnNotionalExchanges_;

    protected final Handle< YieldTermStructure > collateralHandle_;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle_ = new RelinkableHandle<>(null);

    /** Date of the initial notional exchange. */
    protected Date initialNotionalExchangeDate_;
    /** Date of the final notional exchange. */
    protected Date finalNotionalExchangeDate_;

    // -------------------------------------------------------------------------
    // Constructor
    // -------------------------------------------------------------------------

    protected CrossCurrencySwapRateHelperBase(final Handle< Quote > quote, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final Handle< YieldTermStructure > collateralCurve, final int paymentLag) {
        this(quote, tenor, fixingDays, calendar, convention, endOfMonth, collateralCurve, paymentLag, false);
    }

    protected CrossCurrencySwapRateHelperBase(final Handle< Quote > quote, final Period tenor, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final Handle< YieldTermStructure > collateralCurve, final int paymentLag,
            final boolean paymentLagOnNotionalExchanges) {

        super(quote);
        try ( final var construction = new HelperConstruction() ) {
            tenor_ = tenor;
            fixingDays_ = fixingDays;
            calendar_ = calendar;
            convention_ = convention;
            endOfMonth_ = endOfMonth;
            paymentLag_ = paymentLag;
            paymentLagOnNotionalExchanges_ = paymentLagOnNotionalExchanges;
            collateralHandle_ = collateralCurve;

            // the handle, not its current link: the link may be empty now, or change later
            collateralHandle_.addObserver(this);
            construction.complete();
        }
    }

    // -------------------------------------------------------------------------
    // Protected helpers
    // -------------------------------------------------------------------------

    /** {@link Frequency#NoFrequency} is a synonym for an unset frequency, which is null. */
    static Frequency normalizedPaymentFrequency(final Frequency frequency) {
        return frequency == Frequency.NoFrequency ? null : frequency;
    }

    /** The schedule of a leg of the swap that starts {@code fixingDays} after the evaluation date. */
    protected Schedule legSchedule(final Period frequency) {
        QL.require(tenor_.ge(frequency), "XCCY instrument tenor should not be smaller than coupon frequency.");

        final Date referenceDate = calendar_.adjust(evaluationDate);
        final Date start = calendar_.advance(referenceDate, fixingDays_, TimeUnit.Days, convention_);
        return new MakeSchedule(start, start.add(tenor_), frequency, calendar_, convention_).endOfMonth(endOfMonth_)
                .backwards().schedule();
    }

    /**
     * The schedule of a floating leg. The calendar and the convention are those of the helper; the index has a calendar
     * for its fixings only.
     *
     * @param paymentFrequency null for the tenor of the index. An overnight index has none, and is refused
     */
    protected Schedule floatingLegSchedule(final IborIndex index, final Frequency paymentFrequency) {
        QL.require(paymentFrequency != null || !(index instanceof OvernightIndex),
                "Require payment frequency for overnight indices.");
        return legSchedule(paymentFrequency == null ? index.tenor() : new Period(paymentFrequency));
    }

    /**
     * Sets the helper's dates and the notional exchange dates from the two legs of the swap. Mirrors C++
     * {@code CrossCurrencySwapRateHelperBase::initializeDatesFromLegs}.
     */
    protected void initializeDatesFromLegs(final Leg firstLeg, final Leg secondLeg) {
        final CashFlows cf = CashFlows.getInstance();

        earliestDate = Date.min(cf.startDate(firstLeg), cf.startDate(secondLeg));
        maturityDate = Date.max(cf.maturityDate(firstLeg), cf.maturityDate(secondLeg));

        final int exchangeLag = paymentLagOnNotionalExchanges_ ? paymentLag_ : 0;
        initialNotionalExchangeDate_ = calendar_.advance(earliestDate, exchangeLag, TimeUnit.Days, convention_);
        finalNotionalExchangeDate_ = calendar_.advance(maturityDate, exchangeLag, TimeUnit.Days, convention_);

        final Date lastPaymentDate = Date.max(firstLeg.last().date(), secondLeg.last().date());

        latestRelevantDate = latestDate = Date.max(maturityDate, lastPaymentDate);
    }

    // -------------------------------------------------------------------------
    // Override setTermStructure
    // -------------------------------------------------------------------------

    @Override
    public void setTermStructure(final YieldTermStructure t) {
        termStructureHandle_.linkTo(t, false /* do not register as observer */);
        super.setTermStructure(t);
    }
}
