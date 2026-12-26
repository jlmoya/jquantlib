/*
Copyright (C) 2009 Ueli Hofstetter
Copyright (C) 2009 John Martin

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
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2007 StatPro Italia srl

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
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.time.*;

/**
 * Helper class building a sequence of capped/floored ibor-rate coupons
 *
 * @author Ueli Hofstetter
 * @author John Martin
 */
public class IborLeg {

    private final Schedule schedule_;
    private final IborIndex index_;
    private Array notionals_ = new Array(0);
    private DayCounter paymentDayCounter_ = new DayCounter();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private Array fixingDays_ = new Array(0);
    private Array gearings_ = new Array(0);
    private Array spreads_ = new Array(0);
    private Array caps_ = new Array(0);
    private Array floors_ = new Array(0);
    private boolean inArrears_;
    private boolean zeroPayments_;
    private Calendar paymentCalendar_ = new Calendar();
    private int paymentLag_;
    private Period exCouponPeriod_ = new Period();
    private Calendar exCouponCalendar_ = new Calendar();
    private BusinessDayConvention exCouponAdjustment_ = BusinessDayConvention.Unadjusted;
    private boolean exCouponEndOfMonth_;
    private BusinessDayConvention fixingConvention_ = BusinessDayConvention.Preceding;
    /** {@code null} takes what {@link IborCoupon.Settings} says. */
    private Boolean useIndexedCoupons_;
    private StubIndexSelection stubIndexSelection_ = new StubIndexSelection();

    public IborLeg(final Schedule schedule, final IborIndex index) {
        schedule_ = schedule;
        index_ = index;
        QL.require(index != null, "no index provided");
    }

    public final IborLeg withNotionals(/* @Real */final double notional) {
        notionals_ = new Array(new double[] { notional });// std::vector<Real>(1,notional);
        return this;
    }

    public final IborLeg withNotionals(final Array notionals) {
        notionals_ = notionals;
        return this;
    }

    public final IborLeg withPaymentDayCounter(final DayCounter dayCounter) {
        paymentDayCounter_ = dayCounter;
        return this;
    }

    public final IborLeg withPaymentAdjustment(final BusinessDayConvention convention) {
        paymentAdjustment_ = convention;
        return this;
    }

    public final IborLeg withFixingDays(/* @Natural */final double fixingDays) {
        fixingDays_ = new Array(new double[] { fixingDays });// std::vector<Natural>(1,fixingDays);
        return this;
    }

    public final IborLeg withFixingDays(final Array fixingDays) {
        fixingDays_ = fixingDays;
        return this;
    }

    public IborLeg withGearings(/* @Real */final double gearing) {
        gearings_ = new Array(new double[] { gearing });
        return this;
    }

    public IborLeg withGearings(final Array gearings) {
        gearings_ = gearings;
        return this;
    }

    public IborLeg withSpreads(/* @Spread */final double spread) {
        spreads_ = new Array(new double[] { spread });
        return this;
    }

    public IborLeg withSpreads(final Array spreads) {
        spreads_ = spreads;
        return this;
    }

    public IborLeg withCaps(/* @Rate */final double cap) {
        caps_ = new Array(1).fill(cap);
        return this;
    }

    public IborLeg withCaps(final Array caps) {
        caps_ = caps;
        return this;
    }

    public IborLeg withFloors(/* @Rate */final double floor) {
        floors_ = new Array(1).fill(floor);
        return this;
    }

    public IborLeg withFloors(final Array floors) {
        floors_ = floors;
        return this;
    }

    public IborLeg inArrears(final boolean flag) {
        inArrears_ = flag;
        return this;
    }

    /**
     * Phase 5d.5-Bonds-b — convenience overload mirroring C++ default {@code IborLeg::inArrears(bool flag = true)}
     * (ql/cashflows/iborcoupon.hpp:155).
     */
    public IborLeg inArrears() {
        return inArrears(true);
    }

    public IborLeg withZeroPayments(final boolean flag) {
        zeroPayments_ = flag;
        return this;
    }

    /**
     * Phase 5d.5-Bonds-b — overload mirroring C++ default flag=true
     * ({@code IborLeg::withZeroPayments(bool flag = true)}).
     */
    public IborLeg withZeroPayments() {
        return withZeroPayments(true);
    }

    /**
     * Phase 5d.5-Bonds-b — mirror of C++ {@code IborLeg::withPaymentLag(Integer lag)} (ql/cashflows/iborcoupon.cpp).
     * Number of business days to advance from the period-end before applying the payment adjustment.
     */
    public IborLeg withPaymentLag(final int lag) {
        paymentLag_ = lag;
        return this;
    }

    /**
     * Phase 5d.5-Bonds-b — mirror of C++ {@code IborLeg::withPaymentCalendar(const Calendar&)}.  Overrides the calendar
     * used for payment-date advancement; defaults to schedule.calendar().
     */
    public IborLeg withPaymentCalendar(final Calendar cal) {
        paymentCalendar_ = cal;
        return this;
    }

    /**
     * The ex-coupon date of each coupon is this period before its payment date. Mirror of C++
     * {@code IborLeg::withExCouponPeriod(Period, Calendar, BusinessDayConvention, bool endOfMonth = false)}.
     */
    public IborLeg withExCouponPeriod(final Period period, final Calendar cal, final BusinessDayConvention convention,
            final boolean endOfMonth) {
        exCouponPeriod_ = period;
        exCouponCalendar_ = cal;
        exCouponAdjustment_ = convention;
        exCouponEndOfMonth_ = endOfMonth;
        return this;
    }

    public IborLeg withExCouponPeriod(final Period period, final Calendar cal, final BusinessDayConvention convention) {
        return withExCouponPeriod(period, cal, convention, false);
    }

    /** Moves the fixing dates to business days of the index; {@code Preceding} if it is not given. */
    public IborLeg withFixingConvention(final BusinessDayConvention convention) {
        fixingConvention_ = convention;
        return this;
    }

    public IborLeg withIndexedCoupons(final Boolean flag) {
        useIndexedCoupons_ = flag;
        return this;
    }

    public IborLeg withIndexedCoupons() {
        return withIndexedCoupons(true);
    }

    public IborLeg withAtParCoupons(final boolean flag) {
        useIndexedCoupons_ = !flag;
        return this;
    }

    public IborLeg withAtParCoupons() {
        return withAtParCoupons(true);
    }

    /**
     * Sets the indexes that the coupons of irregular periods fix on. It needs indexed coupons without caps, floors and
     * arrears; the empty selection leaves the leg as it is.
     */
    public IborLeg withStubIndexSelection(final StubIndexSelection selection) {
        stubIndexSelection_ = selection;
        return this;
    }

    public Leg Leg() /* @ReadOnly */ {
        final Leg cashflows = new FloatingLeg<>(IborCoupon::new, CappedFlooredIborCoupon::new, schedule_, notionals_,
                index_, paymentDayCounter_, paymentAdjustment_, fixingDays_, gearings_, spreads_, caps_, floors_,
                inArrears_, zeroPayments_, paymentLag_, paymentCalendar_, exCouponPeriod_, exCouponCalendar_,
                exCouponAdjustment_, exCouponEndOfMonth_, fixingConvention_);

        if ( !stubIndexSelection_.empty() ) {
            selectStubIndexes(cashflows);
        }

        if ( caps_.empty() && floors_.empty() && !inArrears_ ) {
            PricerSetter.setCouponPricer(cashflows,
                    new BlackIborCouponPricer(new Handle< OptionletVolatilityStructure >(),
                            BlackIborCouponPricer.TimingAdjustment.Black76,
                            new Handle< Quote >(new SimpleQuote(1.0)), useIndexedCoupons_));
        }
        return cashflows;
    }

    private void selectStubIndexes(final Leg leg) {
        QL.require(caps_.empty() && floors_.empty(),
                "stub index conventions are not supported for capped/floored Ibor legs");
        QL.require(!inArrears_, "stub index conventions are not supported for in-arrears Ibor legs");
        QL.require(useIndexedCoupons_ != null
                        ? useIndexedCoupons_ : !IborCoupon.Settings.getInstance().usingAtParCoupons(),
                "stub index conventions require indexed coupons");
        QL.require(schedule_.hasIsRegular(),
                "schedule does not provide regularity information for stub index selection");

        for ( int i = 0; i < leg.size(); ++i ) {
            // without a gearing the coupon is a fixed one and stays
            if ( !schedule_.isRegular(i + 1) && leg.get(i) instanceof final IborCoupon c ) {
                leg.set(i, new StubIborCoupon(c.date(), c.nominal(), c.accrualStartDate(), c.accrualEndDate(),
                        c.fixingDays(), stubIndexSelection_, c.gearing(), c.spread(), c.referencePeriodStart(),
                        c.referencePeriodEnd(), c.dayCounter(), c.isInArrears(), c.exCouponDate(),
                        c.fixingConvention()));
            }
        }
    }

}
