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
 Copyright (C) 2009 Chris Kenyon

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Helper class building a sequence of capped/floored year-on-year inflation coupons. A single value given to a method
 * holds for all periods.
 * <p>
 * Port of C++ {@code QuantLib::yoyInflationLeg} ({@code ql/cashflows/yoyinflationcoupon.hpp}).
 */
public class YoYInflationLeg {

    private final Schedule schedule_;
    private final Calendar paymentCalendar_;
    private final YoYInflationIndex index_;
    private final Period observationLag_;
    private final CPI.InterpolationType interpolation_;
    private double[] notionals_ = {};
    private DayCounter paymentDayCounter_ = new DayCounter();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.ModifiedFollowing;
    private int[] fixingDays_ = {};
    private double[] gearings_ = {};
    private double[] spreads_ = {};
    private double[] caps_ = {};
    private double[] floors_ = {};

    public YoYInflationLeg(final Schedule schedule, final Calendar paymentCalendar, final YoYInflationIndex index,
            final Period observationLag, final CPI.InterpolationType interpolation) {
        this.schedule_ = schedule;
        this.paymentCalendar_ = paymentCalendar;
        this.index_ = index;
        this.observationLag_ = observationLag;
        this.interpolation_ = interpolation;
    }

    public YoYInflationLeg withNotionals(final double... notionals) {
        this.notionals_ = notionals.clone();
        return this;
    }

    public YoYInflationLeg withPaymentDayCounter(final DayCounter dayCounter) {
        this.paymentDayCounter_ = dayCounter;
        return this;
    }

    public YoYInflationLeg withPaymentAdjustment(final BusinessDayConvention convention) {
        this.paymentAdjustment_ = convention;
        return this;
    }

    public YoYInflationLeg withFixingDays(final int... fixingDays) {
        this.fixingDays_ = fixingDays.clone();
        return this;
    }

    public YoYInflationLeg withGearings(final double... gearings) {
        this.gearings_ = gearings.clone();
        return this;
    }

    public YoYInflationLeg withSpreads(final double... spreads) {
        this.spreads_ = spreads.clone();
        return this;
    }

    public YoYInflationLeg withCaps(final double... caps) {
        this.caps_ = caps.clone();
        return this;
    }

    public YoYInflationLeg withFloors(final double... floors) {
        this.floors_ = floors.clone();
        return this;
    }

    /**
     * Build the leg. It has a pricer only when there are neither caps nor floors; those need a pricer with a
     * volatility.
     */
    public Leg leg() {
        final int n = schedule_.size() - 1;
        QL.require(!paymentDayCounter_.empty(), "no payment daycounter given");
        QL.require(notionals_.length > 0, "no notional given");
        checkSize(notionals_, n, "nominals");
        checkSize(gearings_, n, "gearings");
        checkSize(spreads_, n, "spreads");
        checkSize(caps_, n, "caps");
        checkSize(floors_, n, "floors");

        final Leg leg = new Leg();
        for ( int i = 0; i < n; ++i ) {
            final Date start = schedule_.date(i);
            final Date end = schedule_.date(i + 1);
            final Date paymentDate = paymentCalendar_.adjust(end, paymentAdjustment_);
            final boolean irregular = schedule_.hasIsRegular() && !schedule_.isRegular(i + 1);
            final Date refStart = i == 0 && irregular ? schedule_.calendar()
                    .adjust(end.sub(schedule_.tenor()), schedule_.businessDayConvention()) : start;
            final Date refEnd = i == n - 1 && irregular ? schedule_.calendar()
                    .adjust(start.add(schedule_.tenor()), schedule_.businessDayConvention()) : end;

            final double nominal = CPILeg.get(notionals_, i, 1.0);
            final double gearing = CPILeg.get(gearings_, i, 1.0);
            final double spread = CPILeg.get(spreads_, i, 0.0);
            if ( gearing == 0.0 ) {
                leg.add(new FixedRateCoupon(paymentDate, nominal,
                        CPILeg.effectiveFixedRate(spreads_, caps_, floors_, i), paymentDayCounter_, start, end, refStart,
                        refEnd));
                continue;
            }
            final int fixingDays = fixingDays_.length == 0 ? 0 : fixingDays_[Math.min(i, fixingDays_.length - 1)];
            if ( CPILeg.noOption(caps_, floors_, i) ) {
                leg.add(new YoYInflationCoupon(paymentDate, nominal, start, end, fixingDays, index_, observationLag_,
                        interpolation_, paymentDayCounter_, gearing, spread, refStart, refEnd));
            } else {
                leg.add(new CappedFlooredYoYInflationCoupon(paymentDate, nominal, start, end, fixingDays, index_,
                        observationLag_, interpolation_, paymentDayCounter_, gearing, spread,
                        CPILeg.get(caps_, i, Constants.NULL_REAL), CPILeg.get(floors_, i, Constants.NULL_REAL), refStart,
                        refEnd));
            }
        }

        if ( caps_.length == 0 && floors_.length == 0 ) {
            PricerSetter.setCouponPricer(leg, new YoYInflationCouponPricer());
        }
        return leg;
    }

    private static void checkSize(final double[] values, final int n, final String name) {
        QL.require(values.length <= n, "too many " + name + " (" + values.length + "), only " + n + " required");
    }
}
