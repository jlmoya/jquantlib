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
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Convertible floating-rate bond.
 * <p>
 * Most methods inherited from {@link org.jquantlib.instruments.Bond} (such as yield or the yield-based prices) refer to
 * the underlying plain-vanilla bond and do not take convertibility and callability into account.
 *
 * @author Daniel Kong
 * @author Zahid Hussain
 */
public class ConvertibleFloatingRateBond extends ConvertibleBond {

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, index, fixingDays, spreads, dayCounter,
                schedule, 100.0);
    }

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule, final double redemption) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, index, fixingDays, spreads, dayCounter,
                schedule, redemption, new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false);
    }

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule, final double redemption, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponConvention,
            final boolean exCouponEndOfMonth) {
        super(exercise, conversionRatio, callability, issueDate, settlementDays, schedule, redemption);

        // notional forcibly set to 100
        this.cashflows_ = new IborLeg(schedule, index).withPaymentDayCounter(dayCounter).withNotionals(100.0)
                .withPaymentAdjustment(schedule.businessDayConvention()).withFixingDays(fixingDays)
                .withSpreads(new Array(spreads))
                .withExCouponPeriod(exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth).Leg();

        addRedemptionsToCashflows(new double[] { redemption });

        QL.ensure(redemptions_.size() == 1, "multiple redemptions created");

        index.addObserver(this);
    }

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule, final double redemption, final Period exCouponPeriod) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, index, fixingDays, spreads,
                dayCounter, schedule, redemption, exCouponPeriod, new Calendar(), BusinessDayConvention.Unadjusted,
                false);
    }

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule, final double redemption, final Period exCouponPeriod,
            final Calendar exCouponCalendar) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, index, fixingDays, spreads,
                dayCounter, schedule, redemption, exCouponPeriod, exCouponCalendar, BusinessDayConvention.Unadjusted,
                false);
    }

    public ConvertibleFloatingRateBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final IborIndex index, final int fixingDays, final double[] spreads, final DayCounter dayCounter,
            final Schedule schedule, final double redemption, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponConvention) {
        this(exercise, conversionRatio, callability, issueDate, settlementDays, index, fixingDays, spreads,
                dayCounter, schedule, redemption, exCouponPeriod, exCouponCalendar, exCouponConvention, false);
    }
}
