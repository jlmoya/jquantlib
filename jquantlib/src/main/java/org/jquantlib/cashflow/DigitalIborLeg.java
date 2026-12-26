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
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Schedule;

/**
 * Helper class building a sequence of digital Ibor-rate coupons.
 * <p>
 * Port of C++ QuantLib v1.43 {@code DigitalIborLeg} in
 * {@code ql/cashflows/digitaliborcoupon.hpp/cpp}.
 *
 * @author Cristina Duminuco (C++ original)
 * @author Giorgio Facchinetti (C++ original)
 */
public class DigitalIborLeg {

    private final Schedule schedule_;
    private final IborIndex index_;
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

    public DigitalIborLeg(final Schedule schedule, final IborIndex index) {
        this.schedule_ = schedule;
        this.index_ = index;
    }

    //
    // builder methods (mirror digitaliborcoupon.cpp:57-191)
    //

    public DigitalIborLeg withNotionals(final double notional) {
        notionals_ = new Array(1).fill(notional);
        return this;
    }

    public DigitalIborLeg withNotionals(final Array notionals) {
        notionals_ = notionals.clone();
        return this;
    }

    public DigitalIborLeg withPaymentDayCounter(final DayCounter dc) {
        paymentDayCounter_ = dc;
        return this;
    }

    public DigitalIborLeg withPaymentAdjustment(final BusinessDayConvention bdc) {
        paymentAdjustment_ = bdc;
        return this;
    }

    public DigitalIborLeg withFixingDays(final int fixingDays) {
        fixingDays_ = new Array(1).fill(fixingDays);
        return this;
    }

    public DigitalIborLeg withFixingDays(final Array fixingDays) {
        fixingDays_ = fixingDays.clone();
        return this;
    }

    public DigitalIborLeg withGearings(final double gearing) {
        gearings_ = new Array(1).fill(gearing);
        return this;
    }

    public DigitalIborLeg withGearings(final Array gearings) {
        gearings_ = gearings.clone();
        return this;
    }

    public DigitalIborLeg withSpreads(final double spread) {
        spreads_ = new Array(1).fill(spread);
        return this;
    }

    public DigitalIborLeg withSpreads(final Array spreads) {
        spreads_ = spreads.clone();
        return this;
    }

    public DigitalIborLeg inArrears(final boolean flag) {
        inArrears_ = flag;
        return this;
    }

    /** Convenience overload mirroring C++ default {@code inArrears(bool flag = true)}. */
    public DigitalIborLeg inArrears() {
        return inArrears(true);
    }

    public DigitalIborLeg withCallStrikes(final double strike) {
        callStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalIborLeg withCallStrikes(final Array strikes) {
        callStrikes_ = strikes.clone();
        return this;
    }

    public DigitalIborLeg withLongCallOption(final Position position) {
        longCallOption_ = position;
        return this;
    }

    public DigitalIborLeg withCallATM(final boolean flag) {
        callATM_ = flag;
        return this;
    }

    public DigitalIborLeg withCallATM() {
        return withCallATM(true);
    }

    public DigitalIborLeg withCallPayoffs(final double payoff) {
        callPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalIborLeg withCallPayoffs(final Array payoffs) {
        callPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalIborLeg withPutStrikes(final double strike) {
        putStrikes_ = new Array(1).fill(strike);
        return this;
    }

    public DigitalIborLeg withPutStrikes(final Array strikes) {
        putStrikes_ = strikes.clone();
        return this;
    }

    public DigitalIborLeg withLongPutOption(final Position position) {
        longPutOption_ = position;
        return this;
    }

    public DigitalIborLeg withPutATM(final boolean flag) {
        putATM_ = flag;
        return this;
    }

    public DigitalIborLeg withPutATM() {
        return withPutATM(true);
    }

    public DigitalIborLeg withPutPayoffs(final double payoff) {
        putPayoffs_ = new Array(1).fill(payoff);
        return this;
    }

    public DigitalIborLeg withPutPayoffs(final Array payoffs) {
        putPayoffs_ = payoffs.clone();
        return this;
    }

    public DigitalIborLeg withReplication(final DigitalReplication replication) {
        replication_ = replication;
        return this;
    }

    public DigitalIborLeg withNakedOption(final boolean nakedOption) {
        nakedOption_ = nakedOption;
        return this;
    }

    public DigitalIborLeg withNakedOption() {
        return withNakedOption(true);
    }

    //
    // build the leg
    //

    public Leg Leg() {
        return new FloatingDigitalLeg<>(IborCoupon::new, DigitalIborCoupon::new, schedule_, notionals_, index_,
                paymentDayCounter_, paymentAdjustment_, fixingDays_, gearings_, spreads_, inArrears_, callStrikes_,
                longCallOption_, callATM_, callPayoffs_, putStrikes_, longPutOption_, putATM_, putPayoffs_,
                replication_, nakedOption_);
    }

}
