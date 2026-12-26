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
 */

/*
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006 StatPro Italia srl
 Copyright (C) 2011, 2012 Ferdinando Ametrano
 Copyright (C) 2013 Chris Higgs
 Copyright (C) 2015 Klaus Spanderen
*/

package org.jquantlib.util;

import org.jquantlib.lang.exceptions.LibraryException;

import java.lang.ref.ReferenceQueue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Global repository for run-time observable settings.
 *
 * <p>Java port of C++ QuantLib {@code ObservableSettings}
 * (ql/patterns/observable.hpp). Mirrors the same two-mode toggle as the
 * C++ implementation. Thread-safety: the deferred-observers queue is
 * synchronized so that concurrent
 * {@link org.jquantlib.util.DefaultObservable#notifyObservers()} calls
 * across threads do not race on the {@link LinkedHashSet}. This matches
 * the spirit of the C++ {@code QL_ENABLE_THREAD_SAFE_OBSERVER_PATTERN}
 * variant - the JVM still provides automatic GC + a strong memory
 * model, but multi-threaded code that toggles the global deferred mode
 * (e.g. the test {@code testMultiThreadingGlobalSettings}) requires the
 * deferred queue itself to be safely published across threads.
 *
 * <p>Two-state toggle:
 * <ul>
 *   <li>{@link #disableUpdates(boolean)} with {@code deferred=false}:
 *       observers' {@code update()} calls are dropped silently while
 *       updates are disabled.</li>
 *   <li>{@link #disableUpdates(boolean)} with {@code deferred=true}:
 *       observers' {@code update()} calls are recorded and replayed in
 *       a single batch when {@link #enableUpdates()} is called.</li>
 * </ul>
 *
 * <p>Hooked into the notification flow by {@code DefaultObservable.notifyObservers}.
 *
 * @author JQuantLib migration contributors
 */
public final class ObservableSettings {

    private static final ObservableSettings INSTANCE = new ObservableSettings();
    /**
     * A linked set, so that deferred updates come in the order in which they were asked for. It does not keep an
     * observer that nobody else holds: in C++ the destructor of an observer takes it out.
     *
     * <p>All access is synchronized on this object: see
     * {@link #registerDeferredObserver(Observer)},
     * {@link #unregisterDeferredObserver(Observer)} and the snapshot
     * block inside {@link #enableUpdates()}.
     */
    private final Set< WeakReferenceObservable.WeakEntry > deferredObservers = new LinkedHashSet<>();
    /** The ones that {@link #enableUpdates()} has still to update; guarded by the same object. */
    private final Set< WeakReferenceObservable.WeakEntry > waitingObservers = new HashSet<>();
    /** The entries of both sets whose observers were collected; they are removed at the next registration. */
    private final ReferenceQueue< Observer > collectedObservers = new ReferenceQueue<>();
    private volatile boolean updatesEnabled = true;
    private volatile boolean updatesDeferred = false;
    private volatile boolean runningDeferredUpdates = false;

    private ObservableSettings() {
        // singleton
    }

    /** Returns the global singleton instance. */
    public static ObservableSettings instance() {
        return INSTANCE;
    }

    /**
     * Disable notification dispatch.
     *
     * @param deferred when {@code true}, observers that would have been notified are added to a deferred queue and
     *                 dispatched once, in registration order, when {@link #enableUpdates()} is called. When
     *                 {@code false}, notifications are dropped.
     */
    public void disableUpdates(final boolean deferred) {
        this.updatesEnabled = false;
        this.updatesDeferred = deferred;
    }

    /** Convenience: {@code disableUpdates(false)}. */
    public void disableUpdates() {
        disableUpdates(false);
    }

    /**
     * Re-enable notification dispatch. If updates were deferred and any observers accumulated, fire each accumulated
     * observer exactly once (deduplicated by identity), in insertion order.
     */
    public void enableUpdates() {
        this.updatesEnabled = true;
        this.updatesDeferred = false;

        final List< WeakReferenceObservable.WeakEntry > snapshot;
        synchronized ( deferredObservers ) {
            if ( deferredObservers.isEmpty() ) {
                return;
            }
            // Take snapshot then clear, so a re-entrant disable/enable inside
            // an observer update() doesn't re-process the in-flight set.
            snapshot = new ArrayList<>(deferredObservers);
            waitingObservers.addAll(snapshot);
            deferredObservers.clear();
        }

        runningDeferredUpdates = true;
        RuntimeException exception = null;
        AssertionError assertion = null;
        try {
            for ( final WeakReferenceObservable.WeakEntry entry : snapshot ) {
                synchronized ( deferredObservers ) {
                    if ( !waitingObservers.remove(entry) ) {
                        // unregistered by an observer that was updated before
                        continue;
                    }
                }
                final Observer observer = entry.get();
                if ( observer == null ) {
                    continue;
                }
                try {
                    observer.update();
                } catch ( final RuntimeException e ) {
                    exception = e;
                } catch ( final AssertionError e ) {
                    // A non-standard throw leaves the last what() intact
                    // (v1.44.1 patterns/observable.cpp:43-57). VM errors still escape.
                    assertion = e;
                }
            }
        } finally {
            runningDeferredUpdates = false;
        }
        if ( exception != null || assertion != null ) {
            final String message = exception == null ? "" : exception.getMessage();
            throw new LibraryException(DefaultObservable.CANNOT_NOTIFY_OBSERVERS + ": " + message,
                    assertion == null ? exception : assertion);
        }
    }

    public boolean updatesEnabled() {
        return updatesEnabled;
    }

    public boolean updatesDeferred() {
        return updatesDeferred;
    }

    public boolean runningDeferredUpdates() {
        return runningDeferredUpdates;
    }

    /**
     * Package-private hook used by {@code DefaultObservable.notifyObservers} to record an observer that would have been
     * notified while updates are deferred. No-op when not in deferred mode.
     */
    void registerDeferredObserver(final Observer observer) {
        if ( updatesDeferred && observer != null ) {
            synchronized ( deferredObservers ) {
                removeCollectedObservers();
                deferredObservers.add(new WeakReferenceObservable.WeakEntry(observer, collectedObservers));
            }
        }
    }

    /**
     * Package-private hook used by observables that drop an observer. As in C++ its deferred update is dropped too, also
     * if another observable asked for it.
     */
    void unregisterDeferredObserver(final Observer observer) {
        if ( updatesDeferred || runningDeferredUpdates ) {
            final WeakReferenceObservable.WeakEntry entry = new WeakReferenceObservable.WeakEntry(observer, null);
            synchronized ( deferredObservers ) {
                deferredObservers.remove(entry);
                waitingObservers.remove(entry);
            }
        }
    }

    private void removeCollectedObservers() {
        for ( Object entry = collectedObservers.poll(); entry != null; entry = collectedObservers.poll() ) {
            deferredObservers.remove(entry);
            waitingObservers.remove(entry);
        }
    }

}
