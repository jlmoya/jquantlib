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
 Copyright (C) 2005, 2006 StatPro Italia srl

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

package org.jquantlib.util;

import java.util.List;

import org.jquantlib.time.Date;

/**
 * Observable and assignable proxy to concrete value
 * <p>
 * Observers are notified on every assignment. Dates are copied on input and output so that
 * changes to a local date cannot bypass assignment (v1.44.1 utilities/observablevalue.hpp:32-40,75-118).
 *
 * @author Srinivas Hasti
 */

public class ObservableValue< T > implements Observable {

    //
    // private fields
    //

    /**
     * Implements multiple inheritance via delegate pattern to an inner class.
     *
     * <p>Uses {@link WeakReferenceObservable} so
     * that observers from completed tests don't accumulate on the observable value's observer list and cascade on every
     * {@code Settings.setEvaluationDate}.
     */
    private final Observable delegatedObservable = new WeakReferenceObservable(this);

    //
    // public constructors
    //
    private T value;

    public ObservableValue(final T value) {
        this.value = copy(value);
    }

    public ObservableValue(final ObservableValue< T > observable) {
        this(observable.value);
    }

    @SuppressWarnings("unchecked")
    private static <T> T copy(final T value) {
        if ( value instanceof Date date ) {
            // A plain Date.clone() shares observers. Adding zero keeps the time of
            // day and creates a new delegate. Subclasses control their own copies.
            if ( date.getClass() != Date.class ) {
                return (T) date.clone();
            }
            return (T) (date.isNull() ? new Date() : date.add(0));
        }
        return value;
    }

    public void assign(final T value) {
        this.value = copy(value);
        delegatedObservable.notifyObservers();
    }

    public void assign(final ObservableValue< T > observable) {
        assign(observable.value);
    }

    //
    // implements Observable
    //

    public T value() {
        return copy(value);
    }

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

}
