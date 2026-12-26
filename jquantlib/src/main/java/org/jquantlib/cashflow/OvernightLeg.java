/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2009 Roland Lichters
 Copyright (C) 2009 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.time.*;
import org.jquantlib.time.calendars.WeekendsOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper class building a sequence of overnight-indexed coupons, fluent Java translation of C++ {@code OvernightLeg}.
 * <p>
 * Port of C++ QuantLib v1.43 {@code ql/cashflows/overnightindexedcoupon.hpp/cpp} {@code OvernightLeg}.
 *
 * @author JQuantLib migration team
 * @category cashflows
 */
public class OvernightLeg {

    private final Schedule schedule_;
    private final OvernightIndex overnightIndex_;
    private List< Double > notionals_ = new ArrayList<>();
    private DayCounter paymentDayCounter_ = new DayCounter();
    private Calendar paymentCalendar_;
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private int paymentLag_ = 0;
    private List< Double > gearings_ = new ArrayList<>();
    private List< Double > spreads_ = new ArrayList<>();
    private boolean telescopicValueDates_ = false;
    private RateAveraging.Type averagingMethod_ = RateAveraging.Type.Compound;
    private int lookbackDays_ = Constants.NULL_NATURAL;
    private int lockoutDays_ = 0;
    private boolean applyObservationShift_ = false;
    private boolean compoundSpreadDaily_ = false;
    /** {@code null} = no rate rounding; mirrors C++ {@code ext::optional<Integer> roundingPrecision_}. */
    private Integer roundingPrecision_ = null;
    private List< Double > caps_ = new ArrayList<>();
    private List< Double > floors_ = new ArrayList<>();
    private boolean nakedOption_ = false;
    private boolean dailyCapFloor_ = false;
    private boolean inArrears_ = true;
    /** {@code null}: the rate is observed over the whole period. */
    private Period lastRecentPeriod_ = null;
    private Calendar lastRecentPeriodCalendar_ = new Calendar();
    private List< Date > paymentDates_ = new ArrayList<>();
    private OvernightIndexedCouponPricer couponPricer_ = null;

    public OvernightLeg(final Schedule schedule, final OvernightIndex overnightIndex) {
        QL.require(overnightIndex != null, "no index provided");
        this.schedule_ = schedule;
        this.overnightIndex_ = overnightIndex;
        // C++ leaves paymentCalendar_ default-constructed (empty) and resolves it in
        // operator Leg() — see leg(). Seeding it from the schedule here would be
        // equivalent for a schedule that carries a calendar but would lose the
        // WeekendsOnly fallback for one that does not.
        this.paymentCalendar_ = new Calendar();
    }

    private static double pickValueOrDefault(final List< Double > vec, final int index, final double dflt) {
        if ( vec.isEmpty() ) {
            return dflt;
        }
        return vec.get(index >= vec.size() ? vec.size() - 1 : index);
    }

    public OvernightLeg withNotionals(final double notional) {
        notionals_ = new ArrayList<>();
        notionals_.add(notional);
        return this;
    }

    public OvernightLeg withNotionals(final List< Double > notionals) {
        notionals_ = new ArrayList<>(notionals);
        return this;
    }

    public OvernightLeg withPaymentDayCounter(final DayCounter dc) {
        paymentDayCounter_ = dc;
        return this;
    }

    public OvernightLeg withPaymentAdjustment(final BusinessDayConvention convention) {
        paymentAdjustment_ = convention;
        return this;
    }

    public OvernightLeg withPaymentCalendar(final Calendar cal) {
        paymentCalendar_ = cal;
        return this;
    }

    public OvernightLeg withPaymentLag(final int lag) {
        paymentLag_ = lag;
        return this;
    }

    public OvernightLeg withGearings(final double gearing) {
        gearings_ = new ArrayList<>();
        gearings_.add(gearing);
        return this;
    }

    public OvernightLeg withGearings(final List< Double > gearings) {
        gearings_ = new ArrayList<>(gearings);
        return this;
    }

    public OvernightLeg withSpreads(final double spread) {
        spreads_ = new ArrayList<>();
        spreads_.add(spread);
        return this;
    }

    public OvernightLeg withSpreads(final List< Double > spreads) {
        spreads_ = new ArrayList<>(spreads);
        return this;
    }

    public OvernightLeg withTelescopicValueDates(final boolean v) {
        telescopicValueDates_ = v;
        return this;
    }

    public OvernightLeg withAveragingMethod(final RateAveraging.Type avg) {
        averagingMethod_ = avg;
        return this;
    }

    public OvernightLeg withLookbackDays(final int lookbackDays) {
        lookbackDays_ = lookbackDays;
        return this;
    }

    public OvernightLeg withLockoutDays(final int lockoutDays) {
        lockoutDays_ = lockoutDays;
        return this;
    }

    /**
     * Compound the spread daily along with the overnight rate, rather than adding it to the compounded rate at the end
     * of the accrual period. Mirrors C++ {@code OvernightLeg::compoundingSpreadDaily(bool)}
     * ({@code ql/cashflows/overnightindexedcoupon.hpp:229}).
     */
    public OvernightLeg compoundingSpreadDaily(final boolean compoundSpreadDaily) {
        compoundSpreadDaily_ = compoundSpreadDaily;
        return this;
    }

    public OvernightLeg compoundingSpreadDaily() {
        return compoundingSpreadDaily(true);
    }

    public OvernightLeg withObservationShift(final boolean shift) {
        applyObservationShift_ = shift;
        return this;
    }

    public OvernightLeg withObservationShift() {
        return withObservationShift(true);
    }

    /**
     * Rounds the coupon rate to {@code roundingPrecision} decimal places before computing the coupon amount.
     * <p>
     * Mirror of C++ {@code OvernightLeg::withRoundingPrecision(Integer)} (overnightindexedcoupon.cpp:494-497), new in
     * v1.43.
     */
    public OvernightLeg withRoundingPrecision(final int roundingPrecision) {
        roundingPrecision_ = Integer.valueOf(roundingPrecision);
        return this;
    }

    public OvernightLeg withCaps(final double cap) {
        caps_ = new ArrayList<>();
        caps_.add(cap);
        return this;
    }

    public OvernightLeg withCaps(final List< Double > caps) {
        caps_ = new ArrayList<>(caps);
        return this;
    }

    public OvernightLeg withFloors(final double floor) {
        floors_ = new ArrayList<>();
        floors_.add(floor);
        return this;
    }

    public OvernightLeg withFloors(final List< Double > floors) {
        floors_ = new ArrayList<>(floors);
        return this;
    }

    public OvernightLeg withNakedOption(final boolean naked) {
        nakedOption_ = naked;
        return this;
    }

    public OvernightLeg withDailyCapFloor(final boolean dailyCapFloor) {
        dailyCapFloor_ = dailyCapFloor;
        return this;
    }

    public OvernightLeg withDailyCapFloor() {
        return withDailyCapFloor(true);
    }

    /**
     * With {@code false} the rate of a coupon is observed over the period before it.
     */
    public OvernightLeg inArrears(final boolean inArrears) {
        inArrears_ = inArrears;
        return this;
    }

    /**
     * Observes the rate only over a last part of the period, for example its last week; {@code null} for all of it.
     */
    public OvernightLeg withLastRecentPeriod(final Period lastRecentPeriod) {
        lastRecentPeriod_ = lastRecentPeriod;
        return this;
    }

    public OvernightLeg withLastRecentPeriodCalendar(final Calendar lastRecentPeriodCalendar) {
        lastRecentPeriodCalendar_ = lastRecentPeriodCalendar;
        return this;
    }

    /**
     * Explicit payment dates, one for each period, instead of the payment lag and calendar.
     */
    public OvernightLeg withPaymentDates(final List< Date > paymentDates) {
        paymentDates_ = new ArrayList<>(paymentDates);
        paymentDates_.replaceAll(Date::clone);
        return this;
    }

    public OvernightLeg withCouponPricer(final OvernightIndexedCouponPricer couponPricer) {
        couponPricer_ = couponPricer;
        return this;
    }

    /**
     * Build the leg.
     */
    public Leg leg() {
        QL.require(!notionals_.isEmpty(), "no notional given");
        if ( couponPricer_ != null ) {
            if ( averagingMethod_ == RateAveraging.Type.Compound ) {
                QL.require(couponPricer_ instanceof CompoundingOvernightIndexedCouponPricer,
                        "Wrong coupon pricer provided, provide a CompoundingOvernightIndexedCouponPricer");
            } else {
                QL.require(couponPricer_ instanceof ArithmeticAveragedOvernightIndexedCouponPricer,
                        "Wrong coupon pricer provided, provide a ArithmeticAveragedOvernightIndexedCouponPricer");
            }
        }

        // The WeekendsOnly rung is for a schedule and a payment calendar that are both empty.
        Calendar calendar = schedule_.calendar();
        Calendar paymentCalendar = paymentCalendar_;
        if ( calendar.empty() ) {
            calendar = paymentCalendar;
        }
        if ( calendar.empty() ) {
            calendar = new WeekendsOnly();
        }
        if ( paymentCalendar.empty() ) {
            paymentCalendar = calendar;
        }

        final int n = schedule_.size() - 1;
        QL.require(paymentDates_.isEmpty() || paymentDates_.size() == n,
                "Expected the number of explicit payment dates (" + paymentDates_.size()
                        + ") to equal the number of calculation periods (" + n + ")");

        final Leg cashflows = new Leg();
        for ( int i = 0; i < n; ++i ) {
            final Date start = schedule_.date(i);
            final Date end = schedule_.date(i + 1);
            final Date paymentDate = paymentDates_.isEmpty()
                    ? paymentCalendar.advance(end, paymentLag_, TimeUnit.Days, paymentAdjustment_, false)
                    : paymentDates_.get(i);
            final boolean irregular = schedule_.hasIsRegular() && !schedule_.isRegular(i + 1);
            final Date refStart = i == 0 && irregular
                    ? calendar.adjust(end.sub(schedule_.tenor()), paymentAdjustment_) : start;
            final Date refEnd = i == n - 1 && irregular
                    ? calendar.adjust(start.add(schedule_.tenor()), paymentAdjustment_) : end;

            final double nominal = pickValueOrDefault(notionals_, i, 1.0);
            final double gearing = pickValueOrDefault(gearings_, i, 1.0);
            if ( Closeness.isCloseEnough(gearing, 0.0) ) {
                cashflows.add(new FixedRateCoupon(paymentDate, nominal, effectiveFixedRate(i), paymentDayCounter_,
                        start, end, refStart, refEnd));
                continue;
            }

            final Date rateEnd = inArrears_ ? end : start;
            final OvernightIndexedCoupon coupon = new OvernightIndexedCoupon(paymentDate, nominal, start, end,
                    overnightIndex_, gearing, pickValueOrDefault(spreads_, i, 0.0), refStart, refEnd,
                    paymentDayCounter_, telescopicValueDates_, averagingMethod_, lookbackDays_, lockoutDays_,
                    applyObservationShift_, compoundSpreadDaily_, rateStart(i, rateEnd, calendar), rateEnd,
                    new Date() /* exCouponDate */, roundingPrecision_);
            if ( couponPricer_ != null ) {
                coupon.setPricer(couponPricer_);
            }
            final double cap = pickValueOrDefault(caps_, i, Constants.NULL_REAL);
            final double floor = pickValueOrDefault(floors_, i, Constants.NULL_REAL);
            if ( cap == Constants.NULL_REAL && floor == Constants.NULL_REAL ) {
                cashflows.add(coupon);
            } else {
                final CappedFlooredOvernightIndexedCoupon cfCpn = new CappedFlooredOvernightIndexedCoupon(coupon, cap,
                        floor, nakedOption_, dailyCapFloor_);
                if ( couponPricer_ != null ) {
                    cfCpn.setPricer(couponPricer_);
                }
                cashflows.add(cfCpn);
            }
        }
        return cashflows;
    }

    /**
     * First day of the observation: that of the period or of the one before it, or the start of the last recent period.
     */
    private Date rateStart(final int i, final Date rateEnd, final Calendar calendar) {
        if ( lastRecentPeriod_ != null ) {
            return (lastRecentPeriodCalendar_.empty() ? calendar : lastRecentPeriodCalendar_)
                    .advance(rateEnd, lastRecentPeriod_.negative());
        }
        if ( inArrears_ ) {
            return schedule_.date(i);
        }
        if ( i > 0 ) {
            return schedule_.date(i - 1);
        }
        // there is no period before the first one: go back by the tenor or, without one, by as many days
        final Date start = schedule_.date(0);
        final Date previous = schedule_.hasTenor() && schedule_.tenor().length() != 0
                ? start.sub(schedule_.tenor())
                : start.sub((int) schedule_.date(1).sub(start));
        return calendar.adjust(previous, BusinessDayConvention.Preceding);
    }

    /** The rate without the index: the spread within the cap and the floor. */
    private double effectiveFixedRate(final int i) {
        double result = pickValueOrDefault(spreads_, i, 0.0);
        final double floor = pickValueOrDefault(floors_, i, Constants.NULL_REAL);
        if ( floor != Constants.NULL_REAL ) {
            result = Math.max(floor, result);
        }
        final double cap = pickValueOrDefault(caps_, i, Constants.NULL_REAL);
        if ( cap != Constants.NULL_REAL ) {
            result = Math.min(cap, result);
        }
        return result;
    }
}
