/*
 Copyright (C) 2008 Richard Gomes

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
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2007 StatPro Italia srl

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;

/**
 * Flat interest-rate curve
 *
 * <p>In C++ the curve is a lazy object too, and here it holds one. It reads its quote when a discount factor is asked for,
 * and tells its observers of a change twice if one was asked for since the last change, else once.
 *
 * @author Richard Gomes
 * @category yieldtermstructures
 */
public class FlatForward extends AbstractYieldTermStructure {

    private final Handle< ? extends Quote > forward;
    private final Compounding compounding;
    private final Frequency frequency;
    private InterestRate rate = new InterestRate();

    private final Calculation calculation = new Calculation();
    /** A field, as the observers are held weakly. */
    private final Observer forwarder = this::notifyObservers;

    //
    // public constructors
    //

    public FlatForward(final Date referenceDate, final Handle< ? extends Quote > forward, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        super(referenceDate, new Calendar(), dayCounter);
        this.compounding = compounding;
        this.frequency = frequency;
        this.forward = forward;
        this.forward.addObserver(this);
        calculation.addObserver(forwarder);
    }

    public FlatForward(final Date referenceDate, final Handle< ? extends Quote > forward, final DayCounter dayCounter,
            final Compounding compounding) {
        this(referenceDate, forward, dayCounter, compounding, Frequency.Annual);
    }

    public FlatForward(final Date referenceDate, final Handle< ? extends Quote > forward, final DayCounter dayCounter) {
        this(referenceDate, forward, dayCounter, Compounding.Continuous);
    }

    // --------------------------------------------

    public FlatForward(final Date referenceDate, final /*@Rate*/ double forward, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        super(referenceDate, new Calendar(), dayCounter);
        this.forward = new Handle< SimpleQuote >(new SimpleQuote(forward));
        this.compounding = compounding;
        this.frequency = frequency;
        calculation.addObserver(forwarder);
    }

    public FlatForward(final Date referenceDate, final /*@Rate*/ double forward, final DayCounter dayCounter,
            final Compounding compounding) {
        this(referenceDate, forward, dayCounter, compounding, Frequency.Annual);
    }

    public FlatForward(final Date referenceDate, final /*@Rate*/ double forward, final DayCounter dayCounter) {
        this(referenceDate, forward, dayCounter, Compounding.Continuous);
    }

    // --------------------------------------------

    public FlatForward(final int settlementDays, final Calendar calendar, final Handle< ? extends Quote > forward,
            final DayCounter dayCounter, final Compounding compounding, final Frequency frequency) {
        super(settlementDays, calendar, dayCounter);
        this.compounding = compounding;
        this.frequency = frequency;
        this.forward = forward;
        this.forward.addObserver(this);
        calculation.addObserver(forwarder);
    }

    public FlatForward(final int settlementDays, final Calendar calendar, final Handle< ? extends Quote > forward,
            final DayCounter dayCounter) {
        this(settlementDays, calendar, forward, dayCounter, Compounding.Continuous);
    }

    public FlatForward(final int settlementDays, final Calendar calendar, final Handle< ? extends Quote > forward,
            final DayCounter dayCounter, final Compounding compounding) {
        this(settlementDays, calendar, forward, dayCounter, compounding, Frequency.Annual);
    }

    // --------------------------------------------

    public FlatForward(final int settlementDays, final Calendar calendar, final /*@Rate*/ double forward,
            final DayCounter dayCounter, final Compounding compounding, final Frequency frequency) {
        super(settlementDays, calendar, dayCounter);
        this.forward = new Handle< Quote >(new SimpleQuote(forward));
        this.compounding = compounding;
        this.frequency = frequency;
        calculation.addObserver(forwarder);
    }

    public FlatForward(final int settlementDays, final Calendar calendar, final /*@Rate*/ double forward,
            final DayCounter dayCounter) {
        this(settlementDays, calendar, forward, dayCounter, Compounding.Continuous);
    }

    public FlatForward(final int settlementDays, final Calendar calendar, final /*@Rate*/ double forward,
            final DayCounter dayCounter, final Compounding compounding) {
        this(settlementDays, calendar, forward, dayCounter, compounding, Frequency.Annual);
    }

    //
    // public methods
    //

    public final Compounding compounding() {
        return compounding;
    }

    public final Frequency compoundingFrequency() {
        return frequency;
    }

    //
    // the lazy object
    //

    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            rate = new InterestRate(forward.currentLink().value(), dayCounter(), compounding, frequency);
        }

        private void run() {
            calculate();
        }
    }

    public boolean isCalculated() {
        return calculation.isCalculated();
    }

    public void setCalculated(final boolean calculated) {
        calculation.setCalculated(calculated);
    }

    public void recalculate() {
        calculation.recalculate();
    }

    public void freeze() {
        calculation.freeze();
    }

    public void unfreeze() {
        calculation.unfreeze();
    }

    public void alwaysForwardNotifications() {
        calculation.alwaysForwardNotifications();
    }

    public void forwardFirstNotificationOnly() {
        calculation.forwardFirstNotificationOnly();
    }

    //
    // overrides YieldTermStructure
    //

    @Override
    protected final /*@DiscountFactor*/ double discountImpl(final /*@Time*/ double t) {
        calculation.run();
        return rate.discountFactor(t);
    }

    //
    // overrides TermStructure
    //

    @Override
    public final Date maxDate() {
        return Date.maxDate();
    }

    //
    // implements Observer interface
    //

    @Override
    public void update() {
        calculation.update();
        super.update();
    }

}
