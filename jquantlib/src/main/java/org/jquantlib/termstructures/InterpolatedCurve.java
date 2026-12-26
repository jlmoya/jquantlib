/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.time.Date;

/** What the interpolated curves have in common; in C++ they inherit it from the class of this name. */
public final class InterpolatedCurve {

    private InterpolatedCurve() {
        // static methods only
    }

    /** The reference date of a curve that starts with its first node. */
    public static Date firstOf(final Date[] dates) {
        QL.require(dates.length > 0, "not enough input dates given");
        return dates[0].clone();
    }

    /** The times of the nodes; refuses dates in the wrong order and dates with the same time. */
    public static double[] times(final Date[] dates, final Date referenceDate, final DayCounter dayCounter) {
        final double[] times = new double[dates.length];
        times[0] = dayCounter.yearFraction(referenceDate, dates[0]);
        for ( int i = 1; i < dates.length; ++i ) {
            if ( !dates[i].gt(dates[i - 1]) ) {
                throw new LibraryException("dates not sorted: " + dates[i] + " passed after " + dates[i - 1]);
            }
            times[i] = dayCounter.yearFraction(referenceDate, dates[i]);
            if ( Closeness.isClose(times[i], times[i - 1]) ) {
                throw new LibraryException("two passed dates (" + dates[i - 1] + " and " + dates[i]
                        + ") correspond to the same time under this curve's day count convention (" + dayCounter + ")");
            }
        }
        return times;
    }
}
