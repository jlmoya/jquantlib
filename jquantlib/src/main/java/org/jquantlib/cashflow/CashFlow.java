/*
 Copyright (C) 2008 Srinivas Hasti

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

package org.jquantlib.cashflow;

import org.jquantlib.Settings;
import org.jquantlib.time.Date;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for cash flows.
 * <p>
 * As in C++, a cash flow is a {@link LazyObject} as well as an {@link Event}; Java has one base class only, so it holds
 * one. A flow whose amount or rate calls {@link #calculate()} keeps the result until something that it observes changes,
 * and passes on the first change after a calculation only. A flow that never calls it, such as a fixed amount, passes on
 * nothing.
 *
 * @author Srinivas Hasti
 */
public abstract class CashFlow extends Event implements Observer, Comparable< CashFlow > {

    private final Calculation calculation;
    private final List< Observable > observables = new ArrayList<>(3);

    protected CashFlow() {
        this(new Calculation());
    }

    private CashFlow(final Calculation calculation) {
        super(calculation);
        this.calculation = calculation;
        calculation.flow = this;
    }

    /** The {@link LazyObject} of a cash flow. It has the observers of the flow. */
    private static final class Calculation extends LazyObject {

        private CashFlow flow;

        @Override
        protected void performCalculations() {
            flow.performCalculations();
        }

        private void run() {
            calculate();
        }
    }

    //
    // public abstract methods
    //

    /**
     * @return amount of the cash flow. The amount is not discounted, i.e., it is the actual amount paid at the cash
     * flow date.
     */
    public abstract double amount();

    /**
     * Mirror of C++ {@code CashFlow::exCouponDate()} (ql/cashflow.hpp:66). Default implementation returns a
     * null/default {@link Date}, meaning "the cashflow has no ex-coupon date". Subclasses such as {@link Coupon}
     * override this. Phase 5e.5b-CFC-d-93.
     */
    public Date exCouponDate() {
        return new Date();
    }

    /**
     * Mirror of C++ {@code CashFlow::tradingExCoupon(refDate)} (ql/cashflow.cpp:51-61). Returns {@code true} iff the
     * cashflow has a non-null ex-coupon date that is on or before {@code refDate} (or the
     * {@link Settings#evaluationDate()} when {@code refDate} is null/default). Phase 5e.5b-CFC-d-93.
     */
    public boolean tradingExCoupon(final Date refDate) {
        final Date ecd = exCouponDate();
        if ( ecd == null || ecd.isNull() ) {
            return false;
        }
        final Date ref = (refDate != null && !refDate.isNull()) ? refDate : new Settings().evaluationDate();
        return ecd.le(ref);
    }

    /** Overload — uses today's evaluation date. */
    public boolean tradingExCoupon() {
        return tradingExCoupon(null);
    }

    //
    // overrides Event::hasOccurred to honor C++ semantics
    //

    /**
     * Mirrors C++ {@code CashFlow::hasOccurred(refDate, includeRefDate)} (cashflow.cpp v1.42.1 lines 27-49). Adds the
     * {@link Settings#includeTodaysCashFlows()} override to the base {@link Event#hasOccurred(Date, Boolean)}
     * behavior.
     *
     * <p>Boolean parameter mirrors C++ {@code ext::optional<bool>}:
     * {@code null} means "use {@link Settings#includeReferenceDateEvents()}".
     *
     * <p>If {@code refDate} equals the current evaluation date (or is
     * null/default), the {@code includeTodaysCashFlows} setting (when non-null) overrides the {@code includeRefDate}
     * parameter.
     */
    @Override
    public boolean hasOccurred(final Date refDate, Boolean includeRefDate) /* @ReadOnly */ {
        // Easy and quick handling of most cases (cashflow.cpp:30-37):
        // when refDate is set and unambiguously before/after the cash-flow
        // date, return without touching settings.
        if ( refDate != null && !refDate.isNull() ) {
            final Date cf = date();
            if ( refDate.lt(cf) ) {
                return false;
            }
            if ( cf.lt(refDate) ) {
                return true;
            }
        }

        // refDate equals (or is null/default-construed as) the evaluation
        // date — apply the includeTodaysCashFlows override (cashflow.cpp:39-47).
        final Settings settings = new Settings();
        if ( refDate == null || refDate.isNull() || refDate.equals(settings.evaluationDate()) ) {
            final Boolean includeToday = settings.includeTodaysCashFlows();
            if ( includeToday != null ) {
                includeRefDate = includeToday;
            }
        }
        return super.hasOccurred(refDate, includeRefDate);
    }

    //
    // implements Observer
    //

    @Override
    public void update() {
        calculation.update();
    }

    /** Observes an object, and keeps it for {@link #observables()} and {@link #unregisterWithAll()}. */
    protected final void registerWith(final Observable observable) {
        observables.add(observable);
        observable.addObserver(this);
    }

    /** Ends {@link #registerWith(Observable)}. */
    protected final void unregisterWith(final Observable observable) {
        observables.removeIf(o -> o == observable);
        observable.deleteObserver(this);
    }

    /** The flow observes nothing any more: what it has calculated stays until {@link #update()} is called. */
    public final void unregisterWithAll() {
        for ( final Observable observable : observables ) {
            observable.deleteObserver(this);
        }
        observables.clear();
    }

    /** What the flow observes. */
    public final List< Observable > observables() {
        return List.copyOf(observables);
    }

    //
    // the interface of LazyObject
    //

    /** Works out what the flow keeps, if it is not known; see {@link LazyObject#calculate()}. */
    protected final void calculate() {
        calculation.run();
    }

    /** What {@link #calculate()} works out. A flow that keeps nothing does not override it. */
    protected void performCalculations() {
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
    public void alwaysForwardNotifications() {
        calculation.alwaysForwardNotifications();
    }

    /** See {@link LazyObject#forwardFirstNotificationOnly()}. */
    public final void forwardFirstNotificationOnly() {
        calculation.forwardFirstNotificationOnly();
    }

    //
    // implements Comparable
    //

    /** The date alone decides, as in C++; no amount is calculated. */
    @Override
    public int compareTo(final CashFlow c2) {
        return date().compareTo(c2.date());
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< CashFlow > v = (pv != null) ? pv.visitor(this.getClass()) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
