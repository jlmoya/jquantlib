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
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

package org.jquantlib.experimental.coupons;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FloatingLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Helper class building a sequence of capped/floored CMS-spread coupons.
 * <p>
 * Port of C++ QuantLib v1.43 {@code CmsSpreadLeg} in {@code ql/experimental/coupons/cmsspreadcoupon.hpp/cpp}.
 *
 * @author Peter Caspers (C++ original)
 */
public class CmsSpreadLeg {

    private final Schedule schedule_;
    private final SwapSpreadIndex swapSpreadIndex_;
    private Array notionals_ = new Array(0);
    private DayCounter paymentDayCounter_ = new DayCounter();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private Array fixingDays_ = new Array(0);
    private Array gearings_ = new Array(0);
    private Array spreads_ = new Array(0);
    private Array caps_ = new Array(0);
    private Array floors_ = new Array(0);
    private boolean inArrears_ = false;
    private boolean zeroPayments_ = false;

    //
    // public constructor
    //

    public CmsSpreadLeg(final Schedule schedule, final SwapSpreadIndex swapSpreadIndex) {
        QL.require(swapSpreadIndex != null, "no index provided");
        this.schedule_ = schedule;
        this.swapSpreadIndex_ = swapSpreadIndex;
    }

    //
    // builder methods (matching C++ withXxx fluent API)
    //

    public CmsSpreadLeg withNotionals(final double notional) {
        notionals_ = new Array(1).fill(notional);
        return this;
    }

    public CmsSpreadLeg withNotionals(final Array notionals) {
        notionals_ = notionals.clone();
        return this;
    }

    public CmsSpreadLeg withPaymentDayCounter(final DayCounter dayCounter) {
        paymentDayCounter_ = dayCounter;
        return this;
    }

    public CmsSpreadLeg withPaymentAdjustment(final BusinessDayConvention convention) {
        paymentAdjustment_ = convention;
        return this;
    }

    public CmsSpreadLeg withFixingDays(final int fixingDays) {
        fixingDays_ = new Array(1).fill(fixingDays);
        return this;
    }

    public CmsSpreadLeg withFixingDays(final Array fixingDays) {
        fixingDays_ = fixingDays.clone();
        return this;
    }

    public CmsSpreadLeg withGearings(final double gearing) {
        gearings_ = new Array(1).fill(gearing);
        return this;
    }

    public CmsSpreadLeg withGearings(final Array gearings) {
        gearings_ = gearings.clone();
        return this;
    }

    public CmsSpreadLeg withSpreads(final double spread) {
        spreads_ = new Array(1).fill(spread);
        return this;
    }

    public CmsSpreadLeg withSpreads(final Array spreads) {
        spreads_ = spreads.clone();
        return this;
    }

    public CmsSpreadLeg withCaps(final double cap) {
        caps_ = new Array(1).fill(cap);
        return this;
    }

    public CmsSpreadLeg withCaps(final Array caps) {
        caps_ = caps.clone();
        return this;
    }

    public CmsSpreadLeg withFloors(final double floor) {
        floors_ = new Array(1).fill(floor);
        return this;
    }

    public CmsSpreadLeg withFloors(final Array floors) {
        floors_ = floors.clone();
        return this;
    }

    public CmsSpreadLeg inArrears() {
        return inArrears(true);
    }

    public CmsSpreadLeg inArrears(final boolean flag) {
        inArrears_ = flag;
        return this;
    }

    public CmsSpreadLeg withZeroPayments() {
        return withZeroPayments(true);
    }

    public CmsSpreadLeg withZeroPayments(final boolean flag) {
        zeroPayments_ = flag;
        return this;
    }

    public Leg Leg() {
        return new FloatingLeg<>(CmsSpreadCoupon::new, CappedFlooredCmsSpreadCoupon::new, schedule_, notionals_,
                swapSpreadIndex_, paymentDayCounter_, paymentAdjustment_, fixingDays_, gearings_, spreads_, caps_,
                floors_, inArrears_, zeroPayments_, 0, new Calendar(), new Period(), new Calendar(),
                BusinessDayConvention.Unadjusted, false, BusinessDayConvention.Preceding);
    }
}
