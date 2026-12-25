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

package org.jquantlib.time;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.NonNegative;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.matrixutilities.Array;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * TimeGrid class.
 *
 * @author Dominik Holenstein
 */
// Investigate and see whether we can use it for negative ones as well.
public class TimeGrid {

    //
    // private fields
    //
    private final Array times;
    private final Array dt;
    private final Array mandatoryTimes;

    //
    // Constructors
    //

    public TimeGrid() {
        this.times = new Array(0);
        this.dt = new Array(0);
        this.mandatoryTimes = new Array(0);
    }

    /**
     * Regularly spaced time-grid
     *
     * @param end
     * @param steps
     */
    public TimeGrid(@Time @NonNegative final double end, @NonNegative final int steps) {

        // THIS COMMENT COMES FROM QuantLib/C++ code
        //
        // We seem to assume that the grid begins at 0.
        // Let's enforce the assumption for the time being
        // (even though I'm not sure that I agree.)
        QL.require(end > 0.0, "negative times not allowed"); // QA:[RG]::verified

        /*@Time*/
        final double dt = end / steps;
        this.times = new Array(steps + 1);
        for ( int i = 0; i <= steps; i++ ) {
            times.set(i, dt * i);
        }
        this.mandatoryTimes = new Array(1).fill(end);
        this.dt = new Array(steps).fill(dt);
    }

    /**
     * Time grid with mandatory time points.
     * <p>
     * Mandatory points are guaranteed to belong to the grid. No additional points are added.
     *
     * @param mandatoryPoints the times, in any order; not empty and not negative
     */
    public TimeGrid(final List</*@Time*/ Double > mandatoryPoints) {
        this(unique(mandatoryPoints.stream().mapToDouble(Double::doubleValue).toArray()));
    }

    /** Time grid with mandatory time points, without additional ones. */
    public TimeGrid(@Time @NonNegative final Array mandatoryTimes) {
        this(unique(values(mandatoryTimes)));
    }

    /**
     * Time grid with mandatory time points.
     * <p>
     * Mandatory points are guaranteed to belong to the grid. Additional points are then added with regular spacing
     * between pairs of mandatory times in order to reach the desired number of steps. Without a number of steps the
     * smallest distance between mandatory times, the first one counted from 0, is the spacing.
     *
     * @param mandatoryPoints the times, in any order; not empty and not negative
     * @param steps           the desired number of steps, or 0
     */
    public TimeGrid(final List</*@Time*/ Double > mandatoryPoints, final /*@NonNegative*/ int steps) {
        this(unique(mandatoryPoints.stream().mapToDouble(Double::doubleValue).toArray()), steps);
    }

    private TimeGrid(final double[] mandatoryTimes) {
        this.mandatoryTimes = new Array(mandatoryTimes);
        // the grid begins at 0
        final int first = mandatoryTimes[0] > 0.0 ? 1 : 0;
        this.times = new Array(mandatoryTimes.length + first);
        for ( int i = 0; i < mandatoryTimes.length; i++ ) {
            this.times.set(i + first, mandatoryTimes[i]);
        }
        this.dt = differences(times);
    }

    private TimeGrid(final double[] mandatoryTimes, final int steps) {
        this.mandatoryTimes = new Array(mandatoryTimes);
        /*@Time*/
        double dtMax;
        if ( steps == 0 ) {
            dtMax = mandatoryTimes[0] == 0.0 ? Double.POSITIVE_INFINITY : mandatoryTimes[0];
            for ( int i = 1; i < mandatoryTimes.length; i++ ) {
                dtMax = Math.min(dtMax, mandatoryTimes[i] - mandatoryTimes[i - 1]);
            }
            QL.require(dtMax < Double.POSITIVE_INFINITY, "not enough distinct points in time grid");
        } else {
            dtMax = mandatoryTimes[mandatoryTimes.length - 1] / steps;
        }

        final List< Double > grid = new ArrayList<>();
        double periodBegin = 0.0;
        grid.add(periodBegin);
        for ( final double periodEnd : mandatoryTimes ) {
            if ( periodEnd != 0.0 ) {
                // the nearest integer, at least 1
                final long nSteps = Math.max(Math.round((periodEnd - periodBegin) / dtMax), 1);
                final double dt = (periodEnd - periodBegin) / nSteps;
                for ( int n = 1; n <= nSteps; n++ ) {
                    grid.add(periodBegin + n * dt);
                }
            }
            periodBegin = periodEnd;
        }
        this.times = new Array(grid.stream().mapToDouble(Double::doubleValue).toArray());
        this.dt = differences(times);
    }

    private static double[] values(final Array array) {
        final double[] result = new double[array.size()];
        for ( int i = 0; i < result.length; i++ ) {
            result[i] = array.get(array.begin() + i);
        }
        return result;
    }

    /** Sorts the times and leaves out those close to the one before. */
    private static double[] unique(final double[] times) {
        QL.require(times.length > 0, "empty time sequence");
        Arrays.sort(times);
        // We seem to assume that the grid begins at 0. Let's enforce the assumption for the time being
        // (even though I'm not sure that I agree.)
        QL.require(times[0] >= 0.0, "negative times not allowed");
        int size = 1;
        for ( final double t : times ) {
            if ( !Closeness.isCloseEnough(times[size - 1], t) ) {
                times[size++] = t;
            }
        }
        return Arrays.copyOf(times, size);
    }

    private static Array differences(final Array times) {
        final Array result = new Array(times.size() - 1);
        for ( int i = 0; i < result.size(); i++ ) {
            result.set(i, times.get(i + 1) - times.get(i));
        }
        return result;
    }

    public @NonNegative int index(@Time @NonNegative final double t) /* @ReadOnly */ {
        final @NonNegative int i = closestIndex(t);
        if ( Closeness.isCloseEnough(t, times.get(i)) )
            return i;
        else if ( t < front() )
            throw new LibraryException("using inadequate time grid: all nodes are later than the required time t = "
                    + number(t, 12) + " (earliest node is t1 = " + number(times.first(), 12) + ")");
        else if ( t > back() )
            throw new LibraryException("using inadequate time grid: all nodes are earlier than the required time t = "
                    + number(t, 12) + " (latest node is t1 = " + number(back(), 12) + ")");
        else {
            /*@NonNegative*/
            int j, k;
            if ( t > times.get(i) ) {
                j = i;
                k = i + 1;
            } else {
                j = i - 1;
                k = i;
            }
            throw new LibraryException("using inadequate time grid: the nodes closest to the required time t = "
                    + number(t, 12) + " are t1 = " + number(times.get(j), 12) + " and t2 = " + number(times.get(k), 12));
        }
    }

    public @NonNegative int closestIndex(@Time @NonNegative final double t) /* @ReadOnly */ {
        final int size = times.size();
        final int result = times.lowerBound(t);

        if ( result == 0 )
            return 0;
        else if ( result == size )
            return size - 1;
        else {
            final @Time double dt1 = times.get(result) - t;
            final @Time double dt2 = t - times.get(result - 1);
            if ( dt1 < dt2 )
                return result;
            else
                return result - 1;
        }
    }

    /**
     * @return the time on the grid closest to the given t
     */
    public @Time double closestTime(@Time @NonNegative final double t) /*@Readonly*/ {
        return times.get(closestIndex(t));
    }

    public final Array mandatoryTimes() /*@Readonly*/ {
        return mandatoryTimes.clone();
    }

    public double dt(final int i) /*@Readonly*/ {
        return dt.get(i);
    }

    public double get(final int i) /*@Readonly*/ {
        return times.get(i);
    }

    public double at(final int i) /*@Readonly*/ {
        return times.get(i);
    }

    public int size() /*@Readonly*/ {
        return times.size();
    }

    public boolean empty() /*@Readonly*/ {
        return times.size() == 0;
    }

    public double begin() /*@Readonly*/ {
        return times.first();
    }

    public double end() /*@Readonly*/ {
        return times.last();
    }

    public double front() /*@Readonly*/ {
        return times.first();
    }

    public double back() /*@Readonly*/ {
        return times.last();
    }

}
