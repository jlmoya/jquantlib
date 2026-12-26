/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.time;

import java.util.ArrayList;
import java.util.List;

/**
 * Copies of dates. A date is a value in C++, but a {@link Date} can be changed: whoever keeps one that was given, or hands
 * out one of its own, passes it through here. A copy of {@code null} is {@code null}.
 */
public final class Dates {

    private Dates() {
        // static methods only
    }

    public static Date copy(final Date date) {
        return date == null ? null : date.clone();
    }

    public static Date[] copy(final Date[] dates) {
        if ( dates == null ) {
            return null;
        }
        final Date[] copy = new Date[dates.length];
        for ( int i = 0; i < copy.length; ++i ) {
            copy[i] = copy(dates[i]);
        }
        return copy;
    }

    /** The list is a new one too, and can be changed. */
    public static List< Date > copy(final List< Date > dates) {
        if ( dates == null ) {
            return null;
        }
        final List< Date > copy = new ArrayList<>(dates.size());
        for ( final Date date : dates ) {
            copy.add(copy(date));
        }
        return copy;
    }
}
