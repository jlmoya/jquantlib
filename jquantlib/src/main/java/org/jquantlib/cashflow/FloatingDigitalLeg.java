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
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

/**
 * A leg of digital coupons, the common part of the builders of such legs.
 * <p>
 * Port of the function template {@code FloatingDigitalLeg} of C++ QuantLib v1.43
 * ({@code ql/cashflows/cashflowvectors.hpp}).
 */
public class FloatingDigitalLeg< InterestRateIndexType extends InterestRateIndex,
        FloatingCouponType extends FloatingRateCoupon > extends Leg {

    private static final long serialVersionUID = 1L;

    /** Makes the coupon without the option, for example {@code IborCoupon::new}. */
    @FunctionalInterface
    public interface UnderlyingCouponFactory< InterestRateIndexType, FloatingCouponType > {
        FloatingCouponType coupon(Date paymentDate, double nominal, Date startDate, Date endDate, int fixingDays,
                InterestRateIndexType index, double gearing, double spread, Date refPeriodStart, Date refPeriodEnd,
                DayCounter dayCounter, boolean isInArrears);
    }

    /** Adds the option to a coupon, for example {@code DigitalIborCoupon::new}. */
    @FunctionalInterface
    public interface DigitalCouponFactory< FloatingCouponType > {
        DigitalCoupon coupon(FloatingCouponType underlying, double callStrike, Position callPosition,
                boolean isCallATMIncluded, double callDigitalPayoff, double putStrike, Position putPosition,
                boolean isPutATMIncluded, double putDigitalPayoff, DigitalReplication replication,
                boolean nakedOption);
    }

    public FloatingDigitalLeg(
            final UnderlyingCouponFactory< InterestRateIndexType, FloatingCouponType > underlyingCoupon,
            final DigitalCouponFactory< FloatingCouponType > digitalCoupon, final Schedule schedule,
            final Array nominals, final InterestRateIndexType index, final DayCounter paymentDayCounter,
            final BusinessDayConvention paymentAdj, final Array fixingDays, final Array gearings, final Array spreads,
            final boolean isInArrears, final Array callStrikes, final Position callPosition,
            final boolean isCallATMIncluded, final Array callDigitalPayoffs, final Array putStrikes,
            final Position putPosition, final boolean isPutATMIncluded, final Array putDigitalPayoffs,
            final DigitalReplication replication, final boolean nakedOption) {
        super(Math.max(schedule.size() - 1, 0));

        final int n = schedule.size() - 1;
        QL.require(!nominals.empty(), "no notional given");
        checkSize(nominals, n, "nominals");
        checkSize(gearings, n, "gearings");
        checkSize(spreads, n, "spreads");
        checkSize(callStrikes, n, "call rates");
        checkSize(putStrikes, n, "put rates");

        // the following is not always correct
        final Calendar calendar = schedule.calendar();

        for ( int i = 0; i < n; ++i ) {
            final Date start = schedule.date(i);
            final Date end = schedule.date(i + 1);
            final Date paymentDate = calendar.adjust(end, paymentAdj);
            final boolean irregular = schedule.hasIsRegular() && schedule.hasTenor() && !schedule.isRegular(i + 1);
            final BusinessDayConvention bdc = schedule.businessDayConvention();
            final Date refStart = i == 0 && irregular ? calendar.adjust(end.sub(schedule.tenor()), bdc) : start;
            final Date refEnd = i == n - 1 && irregular ? calendar.adjust(start.add(schedule.tenor()), bdc) : end;

            final double nominal = DigitalLegUtil.get(nominals, i, 1.0);
            final double gearing = DigitalLegUtil.get(gearings, i, 1.0);
            if ( gearing == 0.0 ) { // fixed coupon; without spreads its rate is one in C++ too
                add(new FixedRateCoupon(nominal, paymentDate, DigitalLegUtil.get(spreads, i, 1.0), paymentDayCounter,
                        start, end, refStart, refEnd));
                continue;
            }
            final FloatingCouponType underlying = underlyingCoupon.coupon(paymentDate, nominal, start, end,
                    (int) DigitalLegUtil.get(fixingDays, i, index.fixingDays()), index, gearing,
                    DigitalLegUtil.get(spreads, i, 0.0), refStart, refEnd, paymentDayCounter, isInArrears);
            add(digitalCoupon.coupon(underlying, DigitalLegUtil.get(callStrikes, i, Constants.NULL_REAL),
                    callPosition, isCallATMIncluded, DigitalLegUtil.get(callDigitalPayoffs, i, Constants.NULL_REAL),
                    DigitalLegUtil.get(putStrikes, i, Constants.NULL_REAL), putPosition, isPutATMIncluded,
                    DigitalLegUtil.get(putDigitalPayoffs, i, Constants.NULL_REAL), replication, nakedOption));
        }
    }

    private static void checkSize(final Array values, final int n, final String name) {
        QL.require(values.size() <= n, "too many " + name + " (" + values.size() + "), only " + n + " required");
    }

}
