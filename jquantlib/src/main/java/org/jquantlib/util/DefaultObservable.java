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

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

// --------------------------------------------------------
// This class is based on the work done by Martin Fischer.
// See references in JavaDoc
//--------------------------------------------------------

/**
 * Default implementation of an {@link Observable}.
 * <p>
 * This implementation notifies the observers in a synchronous fashion. Note that this can cause trouble if you notify
 * the observers while in a transactional context because once the notification is done it cannot be rolled back.
 *
 * <p>As in C++, whose observers are a set of pointers, an observer that registers twice is told once, and two observers
 * that are equal are still two. They are told in the order of their registration.
 *
 * <p>Thread-safety: every mutation and read of the observers is synchronized on this instance, and
 * {@link #notifyObservers(Object)} dispatches over a one-shot snapshot taken under that lock. This makes the observer
 * registry safe under concurrent access (e.g. a shared {@link org.jquantlib.quotes.Quote} updated from several threads).
 *
 * @author Richard Gomes
 * @author Srinivas Hasti
 * @see <a href="http://www.jroller.com/martin_fischer/entry/a_generic_java_observer_pattern"> Martin Fischer: Observer
 * and Observable interfaces</a>
 * @see <a href="http://jdj.sys-con.com/read/35878.htm">Improved Observer/Observable</a>
 * @see Observable
 * @see Observer
 * @see WeakReferenceObservable
 */
public class DefaultObservable implements Observable {

    final private static String OBSERVABLE_IS_NULL = "observable is null";
    static final String CANNOT_NOTIFY_OBSERVERS = "could not notify one or more observers";

    //
    // private final fields
    //

    private final Observable observable;

    //
    // private fields
    //

    /** What {@link #entry(Observer)} makes of the observers. Most observables, such as dates, never have any. */
    private Set< Object > entries = Collections.emptySet();

    //
    // public constructors
    //

    public DefaultObservable(final Observable observable) {
        QL.require(observable != null, DefaultObservable.OBSERVABLE_IS_NULL);
        this.observable = observable;
    }

    //
    // public methods
    //

    @Override
    public synchronized void addObserver(final Observer observer) {
        if ( entries.isEmpty() ) {
            entries = new LinkedHashSet<>(4);
        }
        if ( entries.add(entry(observer)) && observer instanceof final Observer.WithSources tracked ) {
            tracked.sources().add(this);
        }
    }

    @Override
    public synchronized int countObservers() {
        return entries.size();
    }

    /** A copy, so that it can be iterated while observers come and go. */
    @Override
    public synchronized List< Observer > getObservers() {
        return entries.stream().map(this::unwrap).filter(Objects::nonNull).toList();
    }

    @Override
    public void deleteObserver(final Observer observer) {
        synchronized ( this ) {
            if ( entries.remove(entry(observer)) && observer instanceof final Observer.WithSources tracked ) {
                tracked.sources().remove(this);
            }
        }
        ObservableSettings.instance().unregisterDeferredObserver(observer);
    }

    @Override
    public synchronized void deleteObservers() {
        for ( final Object entry : entries ) {
            if ( unwrap(entry) instanceof final Observer.WithSources tracked ) {
                tracked.sources().remove(this);
            }
        }
        entries.clear();
    }

    /** Removes the entries that match, see {@link #entry(Observer)}. */
    protected synchronized void removeEntriesIf(final Predicate< Object > filter) {
        entries.removeIf(filter);
    }

    @Override
    public void notifyObservers() {
        notifyObservers(null);
    }

    @Override
    public void notifyObservers(final Object arg) {
        // Honor the global ObservableSettings toggle (C++ ObservableSettings::
        // updatesEnabled/updatesDeferred). When disabled, dispatch is
        // suppressed; when deferred, register the observers for replay on
        // the subsequent enableUpdates() call.
        final ObservableSettings settings = ObservableSettings.instance();
        final Object[] snapshot;
        synchronized ( this ) {
            if ( entries.isEmpty() ) {
                return;
            }
            // One snapshot, taken under the lock, so a concurrent mutation — or an
            // observer that (de)registers inside its own update() — cannot perturb
            // this dispatch pass.
            snapshot = entries.toArray();
        }
        // Dispatch OUTSIDE the lock: update() runs arbitrary user code and may
        // re-enter this observable; holding the monitor across it would risk
        // deadlock and needlessly serialise unrelated work.
        if ( !settings.updatesEnabled() ) {
            if ( settings.updatesDeferred() ) {
                for ( final Object entry : snapshot ) {
                    final Observer target = unwrap(entry);
                    if ( target != null ) {
                        settings.registerDeferredObserver(target);
                    }
                }
            }
            return;
        }
        Exception exception = null;
        for ( final Object entry : snapshot ) {
            final Observer target = unwrap(entry);
            if ( target == null || !isRegistered(entry) ) {
                // collected, or removed by an observer that was told before
                continue;
            }
            try {
                wrappedNotify(target, observable, arg);
            } catch ( final Exception e ) {
                // Quite a dilemma. If we don't catch the exception,
                // other observers will not receive the notification
                // and might be left in an incorrect state. If we do
                // catch it and continue the loop (as we do here) we
                // lose the exception. The least evil might be to try
                // and notify all observers, while raising an
                // exception if something bad happened.
                exception = e;
            }
        }
        if ( exception != null ) {
            throw new LibraryException(CANNOT_NOTIFY_OBSERVERS + ": " + exception.getMessage(), exception);
        }
    }

    //
    // protected methods
    //

    /**
     * What is kept for an observer: an object that is equal to another one if both stand for the same observer.
     * {@link WeakReferenceObservable} makes another one.
     */
    protected Object entry(final Observer observer) {
        return new Entry(observer);
    }

    /** The observer that an entry stands for; null if it is no longer there. */
    protected Observer unwrap(final Object entry) {
        return ((Entry) entry).observer();
    }

    /**
     * This method is intended to encapsulate the notification semantics, in order to let extended classes to implement
     * their own version. Possible implementations are:
     * <li>remote notification;</li>
     * <li>notification via SwingUtilities.invokeLater</li>
     * <li>others...</li>
     *
     * <p>
     * The default notification simply does
     * <pre>
     * observer.update(observable, arg);
     * </pre>
     *
     * @param observer
     * @param observable
     * @param arg
     */
    protected void wrappedNotify(final Observer observer, final Observable observable, final Object arg) {
        observer.update();
    }

    //
    // private methods
    //

    private synchronized boolean isRegistered(final Object entry) {
        return entries.contains(entry);
    }

    //
    // package private inner classes
    //

    /** Compares observers as C++ does with their pointers. */
    record Entry(Observer observer) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof final Entry entry && observer == entry.observer;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(observer);
        }
    }

}
