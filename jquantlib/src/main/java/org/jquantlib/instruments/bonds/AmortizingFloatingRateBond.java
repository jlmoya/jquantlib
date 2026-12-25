/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2008 Simon Ibbotson

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.
*/

package org.jquantlib.instruments.bonds;

import org.jquantlib.QL;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Bond;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Amortizing floating-rate bond (possibly capped and/or floored).
 *
 * Java port of QuantLib v1.42.1 {@code ql/instruments/bonds/amortizingfloatingratebond.{hpp,cpp}}.
 *
 * <p>The notional vector encodes the amortization schedule.
 *
 * @author Jose Moya
 */
public class AmortizingFloatingRateBond extends Bond {

    public AmortizingFloatingRateBond(final /* @Natural */ int settlementDays, final double[] notionals,
            final Schedule schedule, final IborIndex index, final DayCounter accrualDayCounter) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, BusinessDayConvention.Following,
                Constants.NULL_INTEGER, new Array(new double[] { 1.0 }), new Array(new double[] { 0.0 }), new Array(0),
                new Array(0), false, new Date());
    }

    /** No ex-coupon period, redemptions of 100 and no payment lag. */
    public AmortizingFloatingRateBond(final /* @Natural */ int settlementDays, final double[] notionals,
            final Schedule schedule, final IborIndex index, final DayCounter accrualDayCounter,
            final BusinessDayConvention paymentConvention, final /* @Natural */ int fixingDays, final Array gearings,
            final Array spreads, final Array caps, final Array floors, final boolean inArrears, final Date issueDate) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final /* @Natural */ int settlementDays, final double[] notionals,
            final Schedule schedule, final IborIndex index, final DayCounter accrualDayCounter,
            final BusinessDayConvention paymentConvention, final /* @Natural */ int fixingDays, final Array gearings,
            final Array spreads, final Array caps, final Array floors, final boolean inArrears, final Date issueDate,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth,
            final double[] redemptions, final int paymentLag) {
        super(settlementDays, schedule.calendar(), issueDate);
        maturityDate_ = schedule.endDate().clone();

        cashflows_ = new IborLeg(schedule, index).withNotionals(new Array(notionals))
                .withPaymentDayCounter(accrualDayCounter).withPaymentAdjustment(paymentConvention)
                .withFixingDays(fixingDays).withPaymentLag(paymentLag).withGearings(gearings).withSpreads(spreads)
                .withCaps(caps).withFloors(floors)
                .withExCouponPeriod(exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth)
                .inArrears(inArrears).Leg();

        addRedemptionsToCashflows(redemptions);

        QL.ensure(!cashflows().isEmpty(), "bond with no cashflows!");
        index.addObserver(this);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter,
            final BusinessDayConvention paymentConvention) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, Constants.NULL_NATURAL,
                new Array(new double[] { 1.0 }), new Array(new double[] { 0.0 }), new Array(0), new Array(0), false,
                new Date(), new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false,
                new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays,
                new Array(new double[] { 1.0 }), new Array(new double[] { 0.0 }), new Array(0), new Array(0), false,
                new Date(), new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false,
                new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                new Array(new double[] { 0.0 }), new Array(0), new Array(0), false, new Date(), new Period(),
                new Calendar(), BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, new Array(0), new Array(0), false, new Date(), new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, new Array(0), false, new Date(), new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, false, new Date(), new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, new Date(), new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears, final Date issueDate, final Period exCouponPeriod) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, exCouponPeriod, new Calendar(),
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears, final Date issueDate, final Period exCouponPeriod,
            final Calendar exCouponCalendar) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, exCouponPeriod, exCouponCalendar,
                BusinessDayConvention.Unadjusted, false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears, final Date issueDate, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponConvention) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, exCouponPeriod, exCouponCalendar, exCouponConvention,
                false, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears, final Date issueDate, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponConvention,
            final boolean exCouponEndOfMonth) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, exCouponPeriod, exCouponCalendar, exCouponConvention,
                exCouponEndOfMonth, new double[] { 100.0 }, 0);
    }

    public AmortizingFloatingRateBond(final int settlementDays, final double[] notionals, final Schedule schedule,
            final IborIndex index, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final int fixingDays, final Array gearings, final Array spreads, final Array caps, final Array floors,
            final boolean inArrears, final Date issueDate, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponConvention,
            final boolean exCouponEndOfMonth, final double[] redemptions) {
        this(settlementDays, notionals, schedule, index, accrualDayCounter, paymentConvention, fixingDays, gearings,
                spreads, caps, floors, inArrears, issueDate, exCouponPeriod, exCouponCalendar, exCouponConvention,
                exCouponEndOfMonth, redemptions, 0);
    }
}
