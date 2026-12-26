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

package org.jquantlib.util;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

/**
 * Implementation of Observable that holds references to Observers as WeakReferences.
 *
 * @author Martin Fischer (original author)
 * @author Richard Gomes
 * @author Srinivas Hasti
 * @note This implementation notifies the observers in a synchronous fashion. Note that this can cause trouble if you
 * notify observers while in a transactional context because the notification is then done also in the transaction.
 *
 * <p>
 * This class is based on the work done by Martin Fischer. See references below.
 * @see <a href="http://www.jroller.com/martin_fischer/entry/a_generic_java_observer_pattern"> Martin Fischer: Observer
 * and Observable interfaces</a>
 * @see <a href="http://jdj.sys-con.com/read/35878.htm">Improved Observer/Observable</a>
 * @see Observable
 * @see Observer
 * @see DefaultObservable
 */
public class WeakReferenceObservable extends DefaultObservable {

    private static final int FIRST_SWEEP = 16;

    /** The number of observers at which the next registration first removes those that were collected. */
    private int nextSweep = FIRST_SWEEP;

    public WeakReferenceObservable(final Observable observable) {
        super(observable);
    }

    /**
     * Without a sweep here the observers of an object that lives long and seldom changes, such as the evaluation date,
     * would only grow. The limit follows the number of living observers, so that the sweeps cost little.
     */
    @Override
    public synchronized void addObserver(final Observer observer) {
        if ( countObservers() >= nextSweep ) {
            compact();
            nextSweep = Math.max(FIRST_SWEEP, 2 * countObservers());
        }
        super.addObserver(observer);
    }

    /** Removes the collected observers first. */
    @Override
    public void notifyObservers(final Object arg) {
        compact();
        super.notifyObservers(arg);
    }

    /** Removes the observers that were garbage-collected. */
    public void compact() {
        removeEntriesIf(entry -> unwrap(entry) == null);
    }

    //
    // overrides DefaultObservable
    //

    @Override
    protected Object entry(final Observer observer) {
        return new WeakEntry(observer, null);
    }

    @Override
    protected Observer unwrap(final Object entry) {
        return ((WeakEntry) entry).get();
    }

    //
    // inner classes
    //

    /** Keeps its hash code, so that it is found and removed also after its observer was collected. */
    static final class WeakEntry extends WeakReference< Observer > {

        private final int hash;

        /** @param queue where the entry comes when its observer was collected; may be null */
        WeakEntry(final Observer observer, final ReferenceQueue< ? super Observer > queue) {
            super(observer, queue);
            this.hash = System.identityHashCode(observer);
        }

        @Override
        public boolean equals(final Object other) {
            if ( this == other ) {
                return true;
            }
            final Observer observer = get();
            return observer != null && other instanceof final WeakEntry entry && entry.refersTo(observer);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

}
