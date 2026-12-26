/*
 Copyright (C) 2026 JQuantLib team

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
 Copyright (C) 2026 Zain Mughal

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.instruments;

import org.jquantlib.cashflow.MultipleResetsLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Swap with a fixed leg and a multiple-resets floating leg.
 *
 * <p>The floating leg contains coupons whose rate is determined by
 * compounding or averaging {@code resetsPerCoupon} consecutive Ibor fixings during each accrual period.
 */
public class MultipleResetsSwap extends FixedVsFloatingSwap {

    private final Schedule fullResetSchedule_;
    private final int resetsPerCoupon_;
    private final RateAveraging.Type averagingMethod_;

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, fullResetSchedule, iborIndex, resetsPerCoupon, 0.0,
                RateAveraging.Type.Compound, null, 0, new Calendar());
    }

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon, final double spread,
            final RateAveraging.Type averagingMethod, final BusinessDayConvention paymentConvention,
            final int paymentLag, final Calendar paymentCalendar) {
        super(type, nominals(nominal, fixedSchedule.size() - 1), fixedSchedule, fixedRate, fixedDayCount,
                nominals(nominal, (fullResetSchedule.size() - 1) / resetsPerCoupon),
                couponSchedule(fullResetSchedule, resetsPerCoupon), iborIndex, spread, iborIndex.dayCounter(),
                paymentConvention, paymentLag, paymentCalendar);
        this.fullResetSchedule_ = fullResetSchedule;
        this.resetsPerCoupon_ = resetsPerCoupon;
        this.averagingMethod_ = averagingMethod;

        if ( !((fullResetSchedule_.size() - 1) % resetsPerCoupon_ == 0) ) {
            throw new LibraryException("number of reset periods (" + (fullResetSchedule_.size() - 1)
                    + ") is not a multiple of resetsPerCoupon (" + resetsPerCoupon_ + ")");
        }

        setFloatingLeg(new MultipleResetsLeg(fullResetSchedule_, iborIndex(), resetsPerCoupon_)
                .withNotionals(nominal).withRateSpreads(spread).withAveragingMethod(averagingMethod_)
                .withPaymentAdjustment(paymentConvention()).withPaymentLag(paymentLag)
                .withPaymentCalendar(paymentCalendar.empty() ? fullResetSchedule_.calendar() : paymentCalendar)
                .Leg());
    }

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon, final double spread) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, fullResetSchedule, iborIndex, resetsPerCoupon,
                spread, RateAveraging.Type.Compound, (BusinessDayConvention) null, 0, new Calendar());
    }

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon, final double spread,
            final RateAveraging.Type averagingMethod) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, fullResetSchedule, iborIndex, resetsPerCoupon,
                spread, averagingMethod, (BusinessDayConvention) null, 0, new Calendar());
    }

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon, final double spread,
            final RateAveraging.Type averagingMethod, final BusinessDayConvention paymentConvention) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, fullResetSchedule, iborIndex, resetsPerCoupon,
                spread, averagingMethod, paymentConvention, 0, new Calendar());
    }

    public MultipleResetsSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule fullResetSchedule,
            final IborIndex iborIndex, final int resetsPerCoupon, final double spread,
            final RateAveraging.Type averagingMethod, final BusinessDayConvention paymentConvention,
            final int paymentLag) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, fullResetSchedule, iborIndex, resetsPerCoupon,
                spread, averagingMethod, paymentConvention, paymentLag, new Calendar());
    }

    private static double[] nominals(final double nominal, final int n) {
        final double[] nominals = new double[n];
        Arrays.fill(nominals, nominal);
        return nominals;
    }

    /** The dates at which the floating coupons start and end. */
    private static Schedule couponSchedule(final Schedule fullResetSchedule, final int resetsPerCoupon) {
        final List<Date> dates = new ArrayList<>();
        for ( int i = 0; i < fullResetSchedule.size(); i += resetsPerCoupon ) {
            dates.add(fullResetSchedule.date(i));
        }
        return new Schedule(dates);
    }

    public Schedule fullResetSchedule() {
        return fullResetSchedule_;
    }

    public int resetsPerCoupon() {
        return resetsPerCoupon_;
    }

    public RateAveraging.Type averagingMethod() {
        return averagingMethod_;
    }

    @Override
    protected void setupFloatingArguments(final ArgumentsImpl args) {
        setupFloatingCoupons(args);
    }

    @Override
    public String toString() {
        return type().toString();
    }
}
