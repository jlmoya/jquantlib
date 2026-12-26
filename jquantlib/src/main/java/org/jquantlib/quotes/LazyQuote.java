/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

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
package org.jquantlib.quotes;

import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;

/**
 * A quote that is also a {@link LazyObject}, as some quotes of C++ are: it calculates its value when it is asked for it,
 * and again only after a change. There is one set of observers for both.
 */
abstract class LazyQuote extends Quote implements Observer {

    private final Calculation calculation;

    LazyQuote() {
        this(new Calculation());
    }

    private LazyQuote(final Calculation calculation) {
        super(calculation);
        this.calculation = calculation;
        calculation.quote = this;
    }

    /** The {@link LazyObject} of a quote. It has the observers of the quote. */
    private static final class Calculation extends LazyObject {

        private LazyQuote quote;

        @Override
        protected void performCalculations() {
            quote.performCalculations();
        }

        private void run() {
            calculate();
        }
    }

    /** What {@link #calculate()} works out. */
    protected abstract void performCalculations();

    /** Works out the value, if it is not known; see {@link LazyObject#calculate()}. */
    protected final void calculate() {
        calculation.run();
    }

    @Override
    public void update() {
        calculation.update();
    }

    /** See {@link LazyObject#isCalculated()}. */
    public final boolean isCalculated() {
        return calculation.isCalculated();
    }

    /** See {@link LazyObject#setCalculated(boolean)}. */
    public final void setCalculated(final boolean calculated) {
        calculation.setCalculated(calculated);
    }

    /** See {@link LazyObject#recalculate()}. */
    public final void recalculate() {
        calculation.recalculate();
    }

    /** See {@link LazyObject#freeze()}. */
    public final void freeze() {
        calculation.freeze();
    }

    /** See {@link LazyObject#unfreeze()}. */
    public final void unfreeze() {
        calculation.unfreeze();
    }

    /** See {@link LazyObject#alwaysForwardNotifications()}. */
    public final void alwaysForwardNotifications() {
        calculation.alwaysForwardNotifications();
    }

    /** See {@link LazyObject#forwardFirstNotificationOnly()}. */
    public final void forwardFirstNotificationOnly() {
        calculation.forwardFirstNotificationOnly();
    }
}
