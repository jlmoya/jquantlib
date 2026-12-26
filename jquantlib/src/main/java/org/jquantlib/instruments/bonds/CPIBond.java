/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2010, 2011 Chris Kenyon

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.instruments.bonds;

import org.jquantlib.QL;
import org.jquantlib.cashflow.*;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.instruments.Bond;
import org.jquantlib.time.*;

/**
 * Zero-inflation-indexed-ratio-with-base bond.
 *
 * <p>If there is only one date in the schedule it is a zero bond returning an
 * inflated notional.
 *
 * <p>Mirrors C++ v1.42.1 {@code QuantLib::CPIBond}
 * ({@code ql/instruments/bonds/cpibond.{hpp,cpp}}).
 *
 * @author JQuantLib migration team (Phase 2v Track B.1)
 */
public class CPIBond extends Bond {

    //
    // protected fields (mirrors C++ protected members)
    //

    protected Frequency frequency_;
    protected DayCounter dayCounter_;
    protected boolean growthOnly_;
    protected double baseCPI_;
    protected Period observationLag_;
    protected ZeroInflationIndex cpiIndex_;

    //
    // public constructors
    //
    protected CPI.InterpolationType observationInterpolation_;

    /**
     * Primary constructor — mirrors C++ {@code CPIBond} non-deprecated overload (no {@code growthOnly} parameter;
     * defaults to {@code false}).
     */
    public CPIBond(final /* @Natural */ int settlementDays, final /* @Real */ double faceAmount,
            final /* @Real */ double baseCPI, final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth) {
        this(settlementDays, faceAmount, /* growthOnly */ false, baseCPI, observationLag, cpiIndex,
                observationInterpolation, schedule, coupons, accrualDayCounter, paymentConvention, issueDate,
                paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule,
                coupons, accrualDayCounter, paymentConvention, issueDate, new Calendar(), new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule,
                coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule,
                coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod, final Calendar exCouponCalendar) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule,
                coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                exCouponCalendar, BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule,
                coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                exCouponCalendar, exCouponConvention, false);
    }

    /**
     * Convenience constructor with C++ defaults: {@code paymentConvention = ModifiedFollowing},
     * {@code issueDate = Date()}, default {@code paymentCalendar} (use schedule's calendar), no ex-coupon period.
     */
    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI, final Period observationLag,
            final ZeroInflationIndex cpiIndex, final CPI.InterpolationType observationInterpolation,
            final Schedule schedule, final double[] coupons, final DayCounter accrualDayCounter,
            final BusinessDayConvention paymentConvention) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule, coupons,
                accrualDayCounter, paymentConvention, /* issueDate */ new Date(),
                /* paymentCalendar */ new Calendar(),
                /* exCouponPeriod */ new Period(),
                /* exCouponCalendar */ new Calendar(),
                /* exCouponConvention */ BusinessDayConvention.Unadjusted,
                /* exCouponEndOfMonth */ false);
    }

    /**
     * Convenience constructor with C++ defaults including {@code paymentConvention = ModifiedFollowing}.
     */
    public CPIBond(final int settlementDays, final double faceAmount, final double baseCPI, final Period observationLag,
            final ZeroInflationIndex cpiIndex, final CPI.InterpolationType observationInterpolation,
            final Schedule schedule, final double[] coupons, final DayCounter accrualDayCounter) {
        this(settlementDays, faceAmount, baseCPI, observationLag, cpiIndex, observationInterpolation, schedule, coupons,
                accrualDayCounter, BusinessDayConvention.ModifiedFollowing);
    }

    //
    // public inspectors (mirrors C++ inline accessors)
    //

    /**
     * Deprecated overload with explicit {@code growthOnly} parameter — mirrors C++ {@code CPIBond} deprecated ctor
     * (deprecated in QuantLib 1.40 in favor of the overload without {@code growthOnly}).
     *
     * @deprecated Use the overload without the {@code growthOnly} parameter.
     */
    @Deprecated
    public CPIBond(final /* @Natural */ int settlementDays, final /* @Real */ double faceAmount,
            final boolean growthOnly, final /* @Real */ double baseCPI, final Period observationLag,
            final ZeroInflationIndex cpiIndex, final CPI.InterpolationType observationInterpolation,
            final Schedule schedule, final double[] coupons, final DayCounter accrualDayCounter,
            final BusinessDayConvention paymentConvention, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth) {
        // C++ Bond(settlementDays,
        //         paymentCalendar == Calendar() ? schedule.calendar() : paymentCalendar,
        //         issueDate)
        super(settlementDays,
                (paymentCalendar == null || paymentCalendar.empty()) ? schedule.calendar() : paymentCalendar,
                issueDate);

        this.frequency_ = schedule.tenor().frequency();
        this.dayCounter_ = accrualDayCounter;
        this.growthOnly_ = growthOnly;
        this.baseCPI_ = baseCPI;
        this.observationLag_ = observationLag;
        this.cpiIndex_ = cpiIndex;
        this.observationInterpolation_ = observationInterpolation;

        this.maturityDate_ = schedule.endDate().clone();

        this.cashflows_ = new CPILeg(schedule, cpiIndex_, baseCPI_, observationLag_).withNotionals(faceAmount)
                .withFixedRates(coupons).withPaymentDayCounter(accrualDayCounter)
                .withPaymentAdjustment(paymentConvention).withPaymentCalendar(calendar_)
                .withObservationInterpolation(observationInterpolation_).withSubtractInflationNominal(growthOnly_)
                .withExCouponPeriod(exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth).Leg();

        // mirrors C++ calculateNotionalsFromCashflows()
        calculateNotionalsFromCashflows();

        // mirrors C++ redemptions_.push_back(cashflows_.back())
        redemptions_.add(cashflows_.last());

        // mirrors C++ registerWith(cpiIndex_) + per-cashflow registerWith
        if ( cpiIndex_ != null ) {
            cpiIndex_.addObserver(this);
        }
        for ( final CashFlow cf : cashflows_ ) {
            cf.addObserver(this);
        }
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, BusinessDayConvention.ModifiedFollowing, new Date(),
                new Calendar(), new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, new Date(), new Calendar(), new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, issueDate, new Calendar(), new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod, final Calendar exCouponCalendar) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                exCouponCalendar, BusinessDayConvention.Unadjusted, false);
    }

    public CPIBond(final int settlementDays, final double faceAmount, final boolean growthOnly, final double baseCPI,
            final Period observationLag, final ZeroInflationIndex cpiIndex,
            final CPI.InterpolationType observationInterpolation, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention, final Date issueDate,
            final Calendar paymentCalendar, final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention) {
        this(settlementDays, faceAmount, growthOnly, baseCPI, observationLag, cpiIndex, observationInterpolation,
                schedule, coupons, accrualDayCounter, paymentConvention, issueDate, paymentCalendar, exCouponPeriod,
                exCouponCalendar, exCouponConvention, false);
    }

    public Frequency frequency() {
        return frequency_;
    }

    public DayCounter dayCounter() {
        return dayCounter_;
    }

    public boolean growthOnly() {
        return growthOnly_;
    }

    public double baseCPI() {
        return baseCPI_;
    }

    public Period observationLag() {
        return observationLag_;
    }

    public ZeroInflationIndex cpiIndex() {
        return cpiIndex_;
    }

    public CPI.InterpolationType observationInterpolation() {
        return observationInterpolation_;
    }
}
