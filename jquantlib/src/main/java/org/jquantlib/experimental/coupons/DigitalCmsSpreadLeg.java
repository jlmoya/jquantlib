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
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

package org.jquantlib.experimental.coupons;

import org.jquantlib.cashflow.DigitalReplication;
import org.jquantlib.cashflow.FloatingDigitalLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Schedule;

/**
 * Helper class building a sequence of digital CMS-spread coupons.
 * <p>
 * Port of C++ QuantLib v1.43 {@code DigitalCmsSpreadLeg} in
 * {@code ql/experimental/coupons/digitalcmsspreadcoupon.hpp/cpp}.
 *
 * @author Peter Caspers (C++ original)
 */
public class DigitalCmsSpreadLeg {

    private final Schedule schedule_;
    private final SwapSpreadIndex index_;
    private Array notionals_ = new Array(0);
    private DayCounter paymentDayCounter_ = new DayCounter();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private Array fixingDays_ = new Array(0);
    private Array gearings_ = new Array(0);
    private Array spreads_ = new Array(0);
    private boolean inArrears_ = false;
    private Array callStrikes_ = new Array(0);
    private Array callPayoffs_ = new Array(0);
    private Position longCallOption_ = Position.Long;
    private boolean callATM_ = false;
    private Array putStrikes_ = new Array(0);
    private Array putPayoffs_ = new Array(0);
    private Position longPutOption_ = Position.Long;
    private boolean putATM_ = false;
    private DigitalReplication replication_;
    private boolean nakedOption_ = false;

    //
    // public constructor
    //

    public DigitalCmsSpreadLeg(final Schedule schedule, final SwapSpreadIndex index) {
        this.schedule_ = schedule;
        this.index_ = index;
    }

    //
    // builder methods
    //

    public DigitalCmsSpreadLeg withNotionals(final double notional) {
        notionals_ = new Array(1).fill(notional);
        return this;
    }

    public DigitalCmsSpreadLeg withNotionals(final Array notionals) {
        notionals_ = notionals.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withPaymentDayCounter(final DayCounter dc) {
        paymentDayCounter_ = dc;
        return this;
    }

    public DigitalCmsSpreadLeg withPaymentAdjustment(final BusinessDayConvention bdc) {
        paymentAdjustment_ = bdc;
        return this;
    }

    public DigitalCmsSpreadLeg withFixingDays(final int fixingDays) {
        fixingDays_ = new Array(1).fill(fixingDays);
        return this;
    }

    public DigitalCmsSpreadLeg withFixingDays(final Array fixingDays) {
        fixingDays_ = fixingDays.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withGearings(final double gearing) {
        gearings_ = new Array(1).fill(gearing);
        return this;
    }

    public DigitalCmsSpreadLeg withGearings(final Array gearings) {
        gearings_ = gearings.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withSpreads(final double spread) {
        spreads_ = new Array(1).fill(spread);
        return this;
    }

    public DigitalCmsSpreadLeg withSpreads(final Array spreads) {
        spreads_ = spreads.clone();
        return this;
    }

    public DigitalCmsSpreadLeg inArrears() {
        return inArrears(true);
    }

    public DigitalCmsSpreadLeg inArrears(final boolean flag) {
        inArrears_ = flag;
        return this;
    }

    public DigitalCmsSpreadLeg withCallStrikes(final double strike) {
        callStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalCmsSpreadLeg withCallStrikes(final Array strikes) {
        callStrikes_ = strikes.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withLongCallOption(final Position position) {
        longCallOption_ = position;
        return this;
    }

    public DigitalCmsSpreadLeg withCallATM() {
        return withCallATM(true);
    }

    public DigitalCmsSpreadLeg withCallATM(final boolean flag) {
        callATM_ = flag;
        return this;
    }

    public DigitalCmsSpreadLeg withCallPayoffs(final double payoff) {
        callPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalCmsSpreadLeg withCallPayoffs(final Array payoffs) {
        callPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withPutStrikes(final double strike) {
        putStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalCmsSpreadLeg withPutStrikes(final Array strikes) {
        putStrikes_ = strikes.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withLongPutOption(final Position position) {
        longPutOption_ = position;
        return this;
    }

    public DigitalCmsSpreadLeg withPutATM() {
        return withPutATM(true);
    }

    public DigitalCmsSpreadLeg withPutATM(final boolean flag) {
        putATM_ = flag;
        return this;
    }

    public DigitalCmsSpreadLeg withPutPayoffs(final double payoff) {
        putPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalCmsSpreadLeg withPutPayoffs(final Array payoffs) {
        putPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalCmsSpreadLeg withReplication(final DigitalReplication replication) {
        replication_ = replication;
        return this;
    }

    public DigitalCmsSpreadLeg withNakedOption() {
        return withNakedOption(true);
    }

    public DigitalCmsSpreadLeg withNakedOption(final boolean nakedOption) {
        nakedOption_ = nakedOption;
        return this;
    }

    public Leg Leg() {
        return new FloatingDigitalLeg<>(CmsSpreadCoupon::new, DigitalCmsSpreadCoupon::new, schedule_, notionals_, index_,
                paymentDayCounter_, paymentAdjustment_, fixingDays_, gearings_, spreads_, inArrears_, callStrikes_,
                longCallOption_, callATM_, callPayoffs_, putStrikes_, longPutOption_, putATM_, putPayoffs_,
                replication_, nakedOption_);
    }

}
