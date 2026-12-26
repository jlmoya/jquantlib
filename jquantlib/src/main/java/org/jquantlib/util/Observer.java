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

import java.util.ArrayList;
import java.util.List;

/**
 * This interface is intended to provide more flexibility to complex object models when multiple inheritance is needed.
 *
 * <p>
 * This class is based on the work done by Martin Fischer, with only minor changes. See references below.
 *
 * @author Martin Fischer (original author)
 * @author Richard Gomes
 * @see <a href="http://www.jroller.com/martin_fischer/entry/a_generic_java_observer_pattern">Martin Fischer: Observer
 * and Observable interfaces</a>
 * @see <a href="http://jdj.sys-con.com/read/35878.htm">Improved
 * Observer/Observable</a>
 * @see Observable
 */
public interface Observer {

    /**
     * This method is called whenever the observed object is changed.
     *
     * @param o
     * @param arg
     */
    void update();

    /** An observer whose subscriptions can be shared with another observer. */
    interface WithSources extends Observer {
        /** Remove subscriptions from a snapshot since each deletion also removes its source. */
        default void unregisterWithAll() {
            for ( final Observable source : sources().snapshot() ) {
                source.deleteObserver(this);
            }
        }

        Sources sources();
    }

    /**
     * The sources of one observer. Only observers that share their subscriptions need this list.
     * {@link DefaultObservable} records a source once, when it adds a new observer by identity.
     */
    final class Sources {
        private final List< Observable > sources = new ArrayList<>(4);

        synchronized void add(final Observable source) {
            sources.add(source);
        }

        synchronized void remove(final Observable source) {
            sources.removeIf(o -> o == source);
        }

        private synchronized List< Observable > snapshot() {
            return List.copyOf(sources);
        }
    }

    /**
     * Subscribe to the sources the other observer has now. Changes to either observer's subscriptions are independent
     * afterwards (QuantLib v1.44.1, ql/patterns/observable.hpp:247-252).
     */
    default void registerWithObservables(final WithSources other) {
        if ( other == null ) {
            return;
        }
        for ( final Observable source : other.sources().snapshot() ) {
            source.addObserver(this);
        }
    }

    /**
     * Explicitly update this instance and any nested observers. If notifications are disabled (see
     * {@link ObservableSettings}), a call to this method still propagates updates to nested observers. The default
     * implementation simply delegates to {@link #update()}.
     *
     * <p>Mirrors C++ {@code Observer::deepUpdate()} from
     * {@code ql/patterns/observable.hpp}. Subclasses such as {@code StrippedOptionletAdapter} override this to first
     * call {@code deepUpdate()} on each nested observable, then call {@link #update()} on themselves.
     */
    default void deepUpdate() {
        update();
    }

}
