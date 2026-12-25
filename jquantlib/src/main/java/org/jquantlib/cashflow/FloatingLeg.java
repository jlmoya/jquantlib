/*
Copyright (C) 2009 Ueli Hofstetter
Copyright (C) 2009 John Martin
Copyright (C) 2010 Zahid Hussein
Copyright (C) 2011 Richard Gomes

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
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005 StatPro Italia srl
 Copyright (C) 2006, 2007 Cristina Duminuco
 Copyright (C) 2006, 2007 Giorgio Facchinetti
 Copyright (C) 2006 Mario Pucci
 Copyright (C) 2007 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;

/**
 * Cash flow vector builder
 *
 * @author Ueli Hofstetter
 * @author John Martin
 * @author Zahid Hussain
 * @author Richard Gomes
 */
public class FloatingLeg< InterestRateIndexType extends InterestRateIndex > extends Leg {

    private static final long serialVersionUID = 1L;

    /** Makes a coupon without cap and floor, for example {@code IborCoupon::new}. */
    @FunctionalInterface
    public interface FloatingCouponFactory< InterestRateIndexType > {
        FloatingRateCoupon coupon(Date paymentDate, double nominal, Date startDate, Date endDate, int fixingDays,
                InterestRateIndexType index, double gearing, double spread, Date refPeriodStart, Date refPeriodEnd,
                DayCounter dayCounter, boolean isInArrears, Date exCouponDate,
                BusinessDayConvention fixingConvention);
    }

    /** Makes a coupon with a cap or a floor, for example {@code CappedFlooredIborCoupon::new}. */
    @FunctionalInterface
    public interface CappedFlooredCouponFactory< InterestRateIndexType > {
        FloatingRateCoupon coupon(Date paymentDate, double nominal, Date startDate, Date endDate, int fixingDays,
                InterestRateIndexType index, double gearing, double spread, double cap, double floor,
                Date refPeriodStart, Date refPeriodEnd, DayCounter dayCounter, boolean isInArrears, Date exCouponDate,
                BusinessDayConvention fixingConvention);
    }

    /**
     * @param paymentCalendar the empty one takes the calendar of the schedule
     * @param exCouponPeriod the ex-coupon dates are this period before the payment dates; there are none if it is empty
     * @param exCouponCalendar the empty one takes the calendar of the schedule
     */
    public FloatingLeg(final FloatingCouponFactory< InterestRateIndexType > floatingCoupon,
            final CappedFlooredCouponFactory< InterestRateIndexType > cappedFlooredCoupon, final Schedule schedule,
            final Array nominals, final InterestRateIndexType index, final DayCounter paymentDayCounter,
            final BusinessDayConvention paymentAdj, final Array fixingDays, final Array gearings, final Array spreads,
            final Array caps, final Array floors, final boolean isInArrears, final boolean isZero,
            final int paymentLag, final Calendar paymentCalendar, final Period exCouponPeriod,
            final Calendar exCouponCalendar, final BusinessDayConvention exCouponAdjustment,
            final boolean exCouponEndOfMonth, final BusinessDayConvention fixingConvention) {
        super(Math.max(schedule.size() - 1, 0));

        final int n = schedule.size() - 1;
        QL.require(!nominals.empty(), "no notional given");
        checkSize(nominals, n, "nominals");
        checkSize(gearings, n, "gearings");
        checkSize(spreads, n, "spreads");
        checkSize(caps, n, "caps");
        checkSize(floors, n, "floors");
        QL.require(!isZero || !isInArrears, "in-arrears and zero features are not compatible");

        // the following is not always correct
        final Calendar calendar = schedule.calendar();
        final Calendar payCalendar = paymentCalendar.empty() ? calendar : paymentCalendar;
        final Calendar exCalendar = exCouponCalendar.empty() ? calendar : exCouponCalendar;
        final Date lastPaymentDate =
                payCalendar.advance(schedule.date(n), paymentLag, TimeUnit.Days, paymentAdj, false);

        for ( int i = 0; i < n; ++i ) {
            final Date start = schedule.date(i);
            final Date end = schedule.date(i + 1);
            final Date paymentDate = isZero
                    ? lastPaymentDate
                    : payCalendar.advance(end, paymentLag, TimeUnit.Days, paymentAdj, false);
            final boolean irregular = schedule.hasIsRegular() && schedule.hasTenor() && !schedule.isRegular(i + 1);
            final BusinessDayConvention bdc = schedule.businessDayConvention();
            final Date refStart = i == 0 && irregular ? calendar.adjust(end.sub(schedule.tenor()), bdc) : start;
            final Date refEnd = i == n - 1 && irregular ? calendar.adjust(start.add(schedule.tenor()), bdc) : end;
            final Date exCouponDate = exCouponPeriod.length() == 0
                    ? new Date()
                    : exCalendar.advance(paymentDate, exCouponPeriod.negative(), exCouponAdjustment,
                            exCouponEndOfMonth);

            final double nominal = get(nominals, i, 1.0);
            final double gearing = get(gearings, i, 1.0);
            if ( gearing == 0.0 ) { // fixed coupon
                add(new FixedRateCoupon(nominal, paymentDate, effectiveFixedRate(spreads, caps, floors, i),
                        paymentDayCounter, start, end, refStart, refEnd, exCouponDate));
                continue;
            }
            final int couponFixingDays = (int) get(fixingDays, i, index.fixingDays());
            final double spread = get(spreads, i, 0.0);
            if ( noOption(caps, floors, i) ) {
                add(floatingCoupon.coupon(paymentDate, nominal, start, end, couponFixingDays, index, gearing, spread,
                        refStart, refEnd, paymentDayCounter, isInArrears, exCouponDate, fixingConvention));
            } else {
                add(cappedFlooredCoupon.coupon(paymentDate, nominal, start, end, couponFixingDays, index, gearing,
                        spread, get(caps, i, Constants.NULL_RATE), get(floors, i, Constants.NULL_RATE), refStart,
                        refEnd, paymentDayCounter, isInArrears, exCouponDate, fixingConvention));
            }
        }
    }

    private static void checkSize(final Array values, final int n, final String name) {
        QL.require(values.size() <= n, "too many " + name + " (" + values.size() + "), only " + n + " required");
    }

    private static double get(final Array v, final int i, final double defaultValue) {
        return v.empty() ? defaultValue : v.get(Math.min(i, v.size() - 1));
    }

    private static /* @Rate */ double effectiveFixedRate(final Array spreads, final Array caps, final Array floors,
            final int i) {
        double result = get(spreads, i, 0.0);
        final double floor = get(floors, i, Constants.NULL_RATE);
        if ( floor != Constants.NULL_RATE ) {
            result = CppMath.max(floor, result);
        }
        final double cap = get(caps, i, Constants.NULL_RATE);
        if ( cap != Constants.NULL_RATE ) {
            result = CppMath.min(cap, result);
        }
        return result;
    }

    private static boolean noOption(final Array caps, final Array floors, final int i) {
        return get(caps, i, Constants.NULL_RATE) == Constants.NULL_RATE
                && get(floors, i, Constants.NULL_RATE) == Constants.NULL_RATE;
    }

}
