/*
 Copyright (C) 2009 Ueli Hofstetter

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
 Copyright (C) 2007, 2008 Ferdinando Ametrano
 Copyright (C) 2004 Jeff Yu
 Copyright (C) 2004 M-Dimension Consulting Inc.
 Copyright (C) 2005 StatPro Italia srl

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

package org.jquantlib.instruments.bonds;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.*;

/**
 * Fixed-rate bond
 *
 * @author Ueli Hofstetter
 * @category instruments
 *
 */
public class FixedRateBond extends Bond {

    protected Frequency frequency_;
    protected DayCounter dayCounter_;
    protected DayCounter firstPeriodDayCounter_ = new DayCounter();

    /**
     *
     * @param settlementDays
     * @param faceAmount
     * @param schedule
     * @param coupons
     * @param accrualDayCounter
     * @param paymentConvention default: Following
     * @param redemption        default: 100
     * @param issueDate         default: new Date()
     */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            /*Real*/final double redemption, final Date issueDate) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption, issueDate,
                null /* paymentCalendar */, new Period(), null /* exCouponCalendar */, BusinessDayConvention.Following,
                false);
    }

    /** No day counter of its own for the first period. */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            /*Real*/final double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth,
                new DayCounter());
    }

    /**
     * @param paymentCalendar       {@code null} or an empty calendar for the one of the schedule
     * @param firstPeriodDayCounter an empty day counter for {@code accrualDayCounter}
     */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            /*Real*/final double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth,
            final DayCounter firstPeriodDayCounter) {

        super(settlementDays, (paymentCalendar == null || paymentCalendar.empty())
                ? schedule.calendar() : paymentCalendar, issueDate);

        frequency_ = schedule.hasTenor() ? schedule.tenor().frequency() : Frequency.NoFrequency;
        dayCounter_ = accrualDayCounter;
        firstPeriodDayCounter_ = firstPeriodDayCounter;
        maturityDate_ = schedule.endDate().clone();

        final FixedRateLeg leg = new FixedRateLeg(schedule, accrualDayCounter).withNotionals(faceAmount)
                .withCouponRates(coupons).withPaymentCalendar(calendar_).withPaymentAdjustment(paymentConvention);
        if ( !firstPeriodDayCounter.empty() ) {
            leg.withFirstPeriodDayCounter(firstPeriodDayCounter);
        }
        if ( exCouponPeriod != null && exCouponPeriod.length() != 0 ) {
            leg.withExCouponPeriod(exCouponPeriod, (exCouponCalendar == null) ? new Calendar() : exCouponCalendar,
                    exCouponConvention, exCouponEndOfMonth);
        }
        cashflows_ = leg.Leg();

        addRedemptionsToCashflows(new double[] { redemption });

        QL.ensure(!cashflows().isEmpty(), "bond with no cashflows!");
        QL.ensure(redemptions_.size() == 1, "multiple redemptions created");
    }

    public FixedRateBond(final int settlementDays, final double faceAmount, final Schedule schedule,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final double redemption, final Date issueDate, final Calendar paymentCalendar) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption,
                issueDate, paymentCalendar, new Period(), new Calendar(), BusinessDayConvention.Unadjusted, false,
                new DayCounter());
    }

    public FixedRateBond(final int settlementDays, final double faceAmount, final Schedule schedule,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption,
                issueDate, paymentCalendar, exCouponPeriod, new Calendar(), BusinessDayConvention.Unadjusted, false,
                new DayCounter());
    }

    public FixedRateBond(final int settlementDays, final double faceAmount, final Schedule schedule,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption,
                issueDate, paymentCalendar, exCouponPeriod, exCouponCalendar, BusinessDayConvention.Unadjusted, false,
                new DayCounter());
    }

    public FixedRateBond(final int settlementDays, final double faceAmount, final Schedule schedule,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            final double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention) {
        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption,
                issueDate, paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention, false,
                new DayCounter());
    }

    /**
     * C'tor with default: issueDate = new Date()
     */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention,
            /*Real*/final double redemption) {

        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, redemption,
                new Date());
    }

    /**
     * C'tor with default: redemption = 100 issueDate  = new Date()
     */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter, final BusinessDayConvention paymentConvention) {

        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, paymentConvention, 100.0, new Date());
    }

    /**
     * C'tor with default: paymentConvention = Following redemption = 100 issueDate  = new Date()
     */
    public FixedRateBond(/*@Natural*/final int settlementDays,
            /*@Real*/final double faceAmount, final Schedule schedule, final double[] coupons,
            final DayCounter accrualDayCounter) {

        this(settlementDays, faceAmount, schedule, coupons, accrualDayCounter, BusinessDayConvention.Following, 100.0,
                new Date());
    }

    /**
     *
     * @param settlementDays
     * @param calendar
     * @param faceAmount
     * @param startDate
     * @param maturityDate
     * @param tenor
     * @param coupons
     * @param accrualDayCounter
     * @param accrualConvention default: Following
     * @param paymentConvention default: Following
     * @param redemption        default: 100
     * @param issueDate         default: Date()
     * @param stubDate          default: Date()
     * @param rule              default: Backward
     * @param endOfMonth        default: false
     */
    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention,
            /*@Real*/ final double redemption, final Date issueDate, final Date stubDate,
            final DateGeneration.Rule rule, final boolean endOfMonth) {

        super(settlementDays, calendar, issueDate);

        frequency_ = tenor.frequency();
        dayCounter_ = accrualDayCounter;
        maturityDate_ = maturityDate.clone();

        Date firstDate = new Date();
        Date nextToLastDate = new Date();
        switch ( rule ) {
        case Backward:
            firstDate = new Date();
            nextToLastDate = stubDate.clone();
            break;
        case Forward:
            firstDate = stubDate.clone();
            nextToLastDate = new Date();
            break;
        case Zero:
        case ThirdWednesday:
        case Twentieth:
        case TwentiethIMM:
            throw new LibraryException(reportFalseDateGenerationRule(stubDate, rule));
        default:
            throw new LibraryException("unknown DateGeneration.Rule");
        }

        final Schedule schedule = new Schedule(startDate, maturityDate_, tenor, calendar_, accrualConvention,
                accrualConvention, rule, endOfMonth, firstDate, nextToLastDate);

        cashflows_ = new FixedRateLeg(schedule, accrualDayCounter).withNotionals(faceAmount).withCouponRates(coupons)
                .withPaymentCalendar(calendar_).withPaymentAdjustment(paymentConvention).Leg();

        addRedemptionsToCashflows(new double[] { redemption });

        QL.ensure(!cashflows().isEmpty(), "bond with no cashflows!");
        QL.ensure(redemptions_.size() == 1, "multiple redemptions created");
    }

    /* C'tor with default:
     * endOfMonth = false
     */
    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention,
            /*@Real*/ final double redemption, final Date issueDate, final Date stubDate,
            final DateGeneration.Rule rule) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, paymentConvention, redemption, issueDate, stubDate, rule, false);
    }
    /* C'tor with default:
     * DateGeneration::Rule rule = DateGeneration::Backward,
     * endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention,
            /*@Real*/ final double redemption, final Date issueDate, final Date stubDate) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, paymentConvention, redemption, issueDate, stubDate, DateGeneration.Rule.Backward,
                false);
    }

    /* C'tor with default:
     * 	stubDate = Date()
     * 	rule = DateGeneration.Rule.Backward,
     * 	endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention,
            /*@Real*/ final double redemption, final Date issueDate) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, paymentConvention, redemption, issueDate, new Date(), DateGeneration.Rule.Backward,
                false);
    }
    /* C'tor with default:
     * 	issueDate = new Date()
     * 	stubDate = new Date()
     * 	rule = DateGeneration.Rule.Backward,
     * 	endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention,
            /*@Real*/ final double redemption) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, paymentConvention, redemption, new Date(), new Date(), DateGeneration.Rule.Backward,
                false);
    }

    /**
     * C'tor with default: redemption = 100.0, issueDate = new Date() stubDate = new Date() rule =
     * DateGeneration.Rule.Backward, endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention,
            final BusinessDayConvention paymentConvention) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, paymentConvention, 100.0, new Date(), new Date(), DateGeneration.Rule.Backward,
                false);
    }

    /* C'tor with default:
     * 	paymentConvention = BusinessDayConvention.Following,
     * 	redemption = 100.0,
     * 	issueDate = new Date()
     * 	stubDate = new Date()
     * 	rule = DateGeneration.Rule.Backward,
     * 	endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter, final BusinessDayConvention accrualConvention) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                accrualConvention, BusinessDayConvention.Following, 100.0, new Date(), new Date(),
                DateGeneration.Rule.Backward, false);
    }

    /* C'tor with default:
     * 	accrualConvention = BusinessDayConvention.Following,
     * 	paymentConvention = BusinessDayConvention.Following,
     * 	redemption = 100.0,
     * 	issueDate = new Date()
     * 	stubDate = new Date()
     * 	rule = DateGeneration.Rule.Backward,
     * 	endOfMonth = false
     */

    public FixedRateBond(/*@Natural*/final int settlementDays, final Calendar calendar,
            /*@Real*/ final double faceAmount, final Date startDate, final Date maturityDate, final Period tenor,
            final double[] coupons, final DayCounter accrualDayCounter) {

        this(settlementDays, calendar, faceAmount, startDate, maturityDate, tenor, coupons, accrualDayCounter,
                BusinessDayConvention.Following, BusinessDayConvention.Following, 100.0, new Date(), new Date(),
                DateGeneration.Rule.Backward, false);
    }

    public Frequency frequency() {
        return frequency_;
    }

    public DayCounter dayCounter() {
        return dayCounter_;
    }

    public DayCounter firstPeriodDayCounter() {
        return firstPeriodDayCounter_;
    }

    private String reportFalseDateGenerationRule(final Date stubDate, final DateGeneration.Rule rule) {
        final String sb = "stub date (" + stubDate + ") not allowed with DateGeneration.Rule (" + rule + ")";
        return sb;
    }

}
