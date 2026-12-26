/*
 Copyright (C) 2009 Daniel Kong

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
package org.jquantlib.instruments.bonds;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Convertible fixed-coupon bond.
 * <p>
 * Most methods inherited from {@link org.jquantlib.instruments.Bond} (such as yield or the yield-based prices) refer to
 * the underlying plain-vanilla bond and do not take convertibility and callability into account.
 *
 * @author Daniel Kong
 */
public class ConvertibleFixedCouponBond extends ConvertibleBond {

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, coupons, dayCounter, schedule, 100.0);
    }

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule, final double redemption) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, coupons, dayCounter, schedule,
                redemption, new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule, final double redemption,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth) {
        super(exercise, conversionRatio, callability, issueDate, settlementDays, schedule, redemption);

        // notional forcibly set to 100
        this.cashflows_ = new FixedRateLeg(schedule, dayCounter).withNotionals(100.0).withCouponRates(coupons)
                .withPaymentAdjustment(schedule.businessDayConvention())
                .withExCouponPeriod(exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth).Leg();

        addRedemptionsToCashflows(new double[] { redemption });

        QL.ensure(redemptions_.size() == 1, "multiple redemptions created");
    }

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule, final double redemption,
            final Period exCouponPeriod) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, coupons, dayCounter, schedule,
                redemption, exCouponPeriod, new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule, final double redemption,
            final Period exCouponPeriod, final Calendar exCouponCalendar) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, coupons, dayCounter, schedule,
                redemption, exCouponPeriod, exCouponCalendar, BusinessDayConvention.Unadjusted, false);
    }

    public ConvertibleFixedCouponBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final double[] coupons, final DayCounter dayCounter, final Schedule schedule, final double redemption,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, coupons, dayCounter, schedule,
                redemption, exCouponPeriod, exCouponCalendar, exCouponConvention, false);
    }
}
