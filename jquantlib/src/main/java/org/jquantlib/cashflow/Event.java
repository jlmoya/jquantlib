/*
 Copyright (C) 2007 Richard Gomes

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
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;
import org.jquantlib.util.*;

import java.util.List;

/**
 * This class is the base class for all financial events.
 *
 * @author Richard Gomes
 */
public abstract class Event implements Observable, PolymorphicVisitable {

    //
    // protected constructors
    //

    /**
     * Implements multiple inheritance via delegate pattern to an inner class.
     *
     * <p>Phase 2x A.4: switched to {@link
     * org.jquantlib.util.WeakReferenceObservable} so that observers from completed tests don't accumulate on the
     * cash-flow event's observer list and cascade on every Settings.setEvaluationDate.
     *
     * @see Observable
     * @see DefaultObservable
     */
    private final Observable delegatedObservable;

    //
    // public abstract methods
    //

    protected Event() {
        this.delegatedObservable = new WeakReferenceObservable(this);
    }

    /** @param observable keeps the observers of this event and notifies them */
    Event(final Observable observable) {
        this.delegatedObservable = observable;
    }

    //
    // public methods
    //

    /**
     * Keeps the date at which the event occurs
     */
    public abstract Date date() /* @ReadOnly */;

    /** Whether the event has occurred at the evaluation date, see {@link #hasOccurred(Date, Boolean)}. */
    public boolean hasOccurred() /* @ReadOnly */ {
        return hasOccurred(new Date(), null);
    }

    /** Whether the event has occurred at the given date, see {@link #hasOccurred(Date, Boolean)}. */
    public boolean hasOccurred(final Date refDate) /* @ReadOnly */ {
        return hasOccurred(refDate, null);
    }

    /**
     * Returns true if the event has already occurred at the given date.
     *
     * @param refDate the date; the evaluation date if it is null or the null date
     * @param includeRefDate whether an event of that very date has not occurred yet; if null, the setting
     * {@link Settings#includeReferenceDateEvents()} decides
     */
    public boolean hasOccurred(final Date refDate, final Boolean includeRefDate) /* @ReadOnly */ {
        final Settings settings = new Settings();
        final Date d = (refDate == null || refDate.isNull()) ? settings.evaluationDate() : refDate;
        final boolean includeRefDateEvent =
                includeRefDate != null ? includeRefDate.booleanValue() : settings.includeReferenceDateEvents();
        int order = date().compareTo(d);
        if ( order == 0 ) {
            // on the same day the time of day decides, as with the high-resolution dates of C++
            order = Long.compare(date().timeOfDayNanos(), d.timeOfDayNanos());
        }
        return includeRefDateEvent ? order < 0 : order <= 0;
    }

    //
    // implements Observable
    //

    @Override
    public void addObserver(final Observer observer) {
        delegatedObservable.addObserver(observer);
    }

    @Override
    public int countObservers() {
        return delegatedObservable.countObservers();
    }

    @Override
    public void deleteObserver(final Observer observer) {
        delegatedObservable.deleteObserver(observer);
    }

    @Override
    public void notifyObservers() {
        delegatedObservable.notifyObservers();
    }

    @Override
    public void notifyObservers(final Object arg) {
        delegatedObservable.notifyObservers(arg);
    }

    @Override
    public void deleteObservers() {
        delegatedObservable.deleteObservers();
    }

    @Override
    public List< Observer > getObservers() {
        return delegatedObservable.getObservers();
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< Event > v = (pv != null) ? pv.visitor(this.getClass()) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            throw new LibraryException("not an event visitor");
        }
    }

}
