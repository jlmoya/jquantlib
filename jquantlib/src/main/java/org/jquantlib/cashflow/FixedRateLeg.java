package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.time.*;

public class FixedRateLeg extends Leg {

    private final Schedule schedule_;
    private final DayCounter rateDayCounter_;
    private double[] notionals_ = {};
    private InterestRate[] couponRates_ = {};
    private DayCounter firstPeriodDayCounter_ = new DayCounter();
    private DayCounter lastPeriodDayCounter_ = new DayCounter();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private Calendar paymentCalendar_;
    private int paymentLag_;
    private Period exCouponPeriod_ = new Period();
    private Calendar exCouponCalendar_ = new Calendar();
    private BusinessDayConvention exCouponAdjustment_ = BusinessDayConvention.Following;
    private boolean exCouponEndOfMonth_;

    public FixedRateLeg(final Schedule schedule) {
        this(schedule, new DayCounter());
    }

    /** @param rateDayCounter the day counter of coupon rates that are given without one */
    public FixedRateLeg(final Schedule schedule, final DayCounter rateDayCounter) {
        this.schedule_ = schedule;
        this.rateDayCounter_ = rateDayCounter;
        this.paymentCalendar_ = schedule.calendar();
    }

    public FixedRateLeg withNotionals(/* Real */final double notional) {
        this.notionals_ = new double[] { notional };
        return this;
    }

    public FixedRateLeg withNotionals(final double[]/*List<Double>*/ notionals) {
        this.notionals_ = notionals;
        return this;
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double couponRate) {
        return withCouponRates(couponRate, rateDayCounter_);
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double couponRate, final DayCounter dayCounter) {
        return withCouponRates(couponRate, dayCounter, Compounding.Simple, Frequency.Annual);
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double couponRate, final DayCounter dayCounter,
            final Compounding comp, final Frequency freq) {
        return withCouponRates(new double[] { couponRate }, dayCounter, comp, freq);
    }

    public FixedRateLeg withCouponRates(final double couponRate, final DayCounter dayCounter, final Compounding comp) {
        return withCouponRates(couponRate, dayCounter, comp, Frequency.Annual);
    }

    public FixedRateLeg withCouponRates(final InterestRate couponRate) {
        couponRates_ = new InterestRate[] { couponRate };
        return this;
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double[] couponRates) {
        return withCouponRates(couponRates, rateDayCounter_);
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double[] couponRates, final DayCounter dayCounter) {
        return withCouponRates(couponRates, dayCounter, Compounding.Simple, Frequency.Annual);
    }

    public FixedRateLeg withCouponRates(/* @Rate */final double[] couponRates, final DayCounter dayCounter,
            final Compounding comp, final Frequency freq) {
        couponRates_ = new InterestRate[couponRates.length];
        for ( int i = 0; i < couponRates.length; i++ ) {
            couponRates_[i] = new InterestRate(couponRates[i], dayCounter, comp, freq);
        }
        return this;
    }

    public FixedRateLeg withCouponRates(final double[] couponRates, final DayCounter dayCounter,
            final Compounding comp) {
        return withCouponRates(couponRates, dayCounter, comp, Frequency.Annual);
    }

    public FixedRateLeg withCouponRates(final InterestRate[] couponRates) {
        couponRates_ = couponRates;
        return this;
    }

    public FixedRateLeg withPaymentAdjustment(final BusinessDayConvention convention) {
        paymentAdjustment_ = convention;
        return this;
    }

    public FixedRateLeg withFirstPeriodDayCounter(final DayCounter dayCounter) {
        firstPeriodDayCounter_ = dayCounter;
        return this;
    }

    public FixedRateLeg withLastPeriodDayCounter(final DayCounter dayCounter) {
        lastPeriodDayCounter_ = dayCounter;
        return this;
    }

    /** The calendar of the payment dates; that of the schedule if it is not given. */
    public FixedRateLeg withPaymentCalendar(final Calendar calendar) {
        this.paymentCalendar_ = calendar;
        return this;
    }

    /** Business days from the end of a period to its payment date. */
    public FixedRateLeg withPaymentLag(final int lag) {
        this.paymentLag_ = lag;
        return this;
    }

    /** The ex-coupon date of each coupon is this period before its payment date. */
    public FixedRateLeg withExCouponPeriod(final Period period, final Calendar cal,
            final BusinessDayConvention convention, final boolean endOfMonth) {
        this.exCouponPeriod_ = period;
        this.exCouponCalendar_ = cal;
        this.exCouponAdjustment_ = convention;
        this.exCouponEndOfMonth_ = endOfMonth;
        return this;
    }

    public FixedRateLeg withExCouponPeriod(final Period period, final Calendar cal,
            final BusinessDayConvention convention) {
        return withExCouponPeriod(period, cal, convention, false);
    }

    public Leg Leg() {
        QL.require(couponRates_.length > 0, "no coupon rates given");
        QL.require(notionals_.length > 0, "no notional given");

        final Leg leg = new Leg();
        final int n = schedule_.size() - 1;
        final BusinessDayConvention bdc = schedule_.businessDayConvention();

        // first period might be short or long
        final Date start = schedule_.date(0);
        final Date end = schedule_.date(1);
        final Date refStart = schedule_.hasTenor() && schedule_.hasIsRegular() && !schedule_.isRegular(1)
                ? schedule_.calendar().advance(end, schedule_.tenor().negative(), bdc, schedule_.endOfMonth())
                : start;
        leg.add(coupon(0, start, end, refStart, end, firstPeriodDayCounter_));

        // regular periods
        for ( int i = 1; i < n - 1; ++i ) {
            leg.add(coupon(i, schedule_.date(i), schedule_.date(i + 1), schedule_.date(i), schedule_.date(i + 1),
                    new DayCounter()));
        }

        if ( n > 1 ) {
            // last period might be short or long
            final Date lastStart = schedule_.date(n - 1);
            final Date lastEnd = schedule_.date(n);
            final Date refEnd = schedule_.hasIsRegular() && schedule_.isRegular(n) || !schedule_.hasTenor()
                    ? lastEnd
                    : schedule_.calendar().advance(lastStart, schedule_.tenor(), bdc, schedule_.endOfMonth());
            leg.add(coupon(n - 1, lastStart, lastEnd, lastStart, refEnd, lastPeriodDayCounter_));
        }
        return leg;
    }

    /** @param dayCounter replaces that of the rate unless it is empty */
    private FixedRateCoupon coupon(final int i, final Date start, final Date end, final Date refStart,
            final Date refEnd, final DayCounter dayCounter) {
        final InterestRate rate = couponRates_[Math.min(i, couponRates_.length - 1)];
        final double nominal = notionals_[Math.min(i, notionals_.length - 1)];
        final Date paymentDate = paymentCalendar_.advance(end, paymentLag_, TimeUnit.Days, paymentAdjustment_, false);
        final Date exCouponDate = exCouponPeriod_.length() == 0
                ? new Date()
                : exCouponCalendar_.advance(paymentDate, exCouponPeriod_.negative(), exCouponAdjustment_,
                        exCouponEndOfMonth_);
        return new FixedRateCoupon(paymentDate, nominal,
                dayCounter.empty()
                        ? rate
                        : new InterestRate(rate.rate(), dayCounter, rate.compounding(), rate.frequency()),
                start, end, refStart, refEnd, exCouponDate);
    }

}
