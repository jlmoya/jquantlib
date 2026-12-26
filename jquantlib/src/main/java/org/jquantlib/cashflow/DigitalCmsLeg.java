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
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

package org.jquantlib.cashflow;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Schedule;

/**
 * Helper class building a sequence of digital CMS-rate coupons.
 * <p>
 * Port of C++ QuantLib v1.43 {@code DigitalCmsLeg} in
 * {@code ql/cashflows/digitalcmscoupon.hpp/cpp}.
 *
 * @author Cristina Duminuco (C++ original)
 * @author Giorgio Facchinetti (C++ original)
 */
public class DigitalCmsLeg {

    private final Schedule schedule_;
    private final SwapIndex index_;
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

    public DigitalCmsLeg(final Schedule schedule, final SwapIndex index) {
        this.schedule_ = schedule;
        this.index_ = index;
    }

    //
    // builder methods (mirror digitalcmscoupon.cpp:57-191)
    //

    public DigitalCmsLeg withNotionals(final double notional) {
        notionals_ = new Array(1).fill(notional);
        return this;
    }

    public DigitalCmsLeg withNotionals(final Array notionals) {
        notionals_ = notionals.clone();
        return this;
    }

    public DigitalCmsLeg withPaymentDayCounter(final DayCounter dc) {
        paymentDayCounter_ = dc;
        return this;
    }

    public DigitalCmsLeg withPaymentAdjustment(final BusinessDayConvention bdc) {
        paymentAdjustment_ = bdc;
        return this;
    }

    public DigitalCmsLeg withFixingDays(final int fixingDays) {
        fixingDays_ = new Array(1).fill(fixingDays);
        return this;
    }

    public DigitalCmsLeg withFixingDays(final Array fixingDays) {
        fixingDays_ = fixingDays.clone();
        return this;
    }

    public DigitalCmsLeg withGearings(final double gearing) {
        gearings_ = new Array(1).fill(gearing);
        return this;
    }

    public DigitalCmsLeg withGearings(final Array gearings) {
        gearings_ = gearings.clone();
        return this;
    }

    public DigitalCmsLeg withSpreads(final double spread) {
        spreads_ = new Array(1).fill(spread);
        return this;
    }

    public DigitalCmsLeg withSpreads(final Array spreads) {
        spreads_ = spreads.clone();
        return this;
    }

    public DigitalCmsLeg inArrears(final boolean flag) {
        inArrears_ = flag;
        return this;
    }

    /** Convenience overload mirroring C++ default {@code inArrears(bool flag = true)}. */
    public DigitalCmsLeg inArrears() {
        return inArrears(true);
    }

    public DigitalCmsLeg withCallStrikes(final double strike) {
        callStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalCmsLeg withCallStrikes(final Array strikes) {
        callStrikes_ = strikes.clone();
        return this;
    }

    public DigitalCmsLeg withLongCallOption(final Position position) {
        longCallOption_ = position;
        return this;
    }

    public DigitalCmsLeg withCallATM(final boolean flag) {
        callATM_ = flag;
        return this;
    }

    public DigitalCmsLeg withCallATM() {
        return withCallATM(true);
    }

    public DigitalCmsLeg withCallPayoffs(final double payoff) {
        callPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalCmsLeg withCallPayoffs(final Array payoffs) {
        callPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalCmsLeg withPutStrikes(final double strike) {
        putStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalCmsLeg withPutStrikes(final Array strikes) {
        putStrikes_ = strikes.clone();
        return this;
    }

    public DigitalCmsLeg withLongPutOption(final Position position) {
        longPutOption_ = position;
        return this;
    }

    public DigitalCmsLeg withPutATM(final boolean flag) {
        putATM_ = flag;
        return this;
    }

    public DigitalCmsLeg withPutATM() {
        return withPutATM(true);
    }

    public DigitalCmsLeg withPutPayoffs(final double payoff) {
        putPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalCmsLeg withPutPayoffs(final Array payoffs) {
        putPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalCmsLeg withReplication(final DigitalReplication replication) {
        replication_ = replication;
        return this;
    }

    public DigitalCmsLeg withNakedOption(final boolean nakedOption) {
        nakedOption_ = nakedOption;
        return this;
    }

    public DigitalCmsLeg withNakedOption() {
        return withNakedOption(true);
    }

    //
    // build the leg
    //

    public Leg Leg() {
        return new FloatingDigitalLeg<>(CmsCoupon::new, DigitalCmsCoupon::new, schedule_, notionals_, index_,
                paymentDayCounter_, paymentAdjustment_, fixingDays_, gearings_, spreads_, inArrears_, callStrikes_,
                longCallOption_, callATM_, callPayoffs_, putStrikes_, longPutOption_, putATM_, putPayoffs_,
                replication_, nakedOption_);
    }

}
