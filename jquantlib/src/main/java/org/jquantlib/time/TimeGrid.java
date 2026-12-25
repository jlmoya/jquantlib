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
import java.util.Collections;
import java.util.List;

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
     * Time grid with mandatory time points only: no points are added, except zero if the smallest time is positive.
     *
     * @param mandatoryPoints mandatory time points, in any order; points that repeat another one are dropped
     */
    public TimeGrid(final List</*@Time*/ Double > mandatoryPoints) {
        final List< Double > distinct = distinct(mandatoryPoints);
        final List< Double > grid = new ArrayList<>();
        if ( distinct.get(0) > 0.0 ) {
            grid.add(0.0);
        }
        grid.addAll(distinct);
        this.mandatoryTimes = toArray(distinct);
        this.times = toArray(grid);
        this.dt = differences(this.times);
    }

    /**
     * Time grid with mandatory time points only.
     *
     * @see #TimeGrid(List)
     */
    public TimeGrid(@Time @NonNegative final Array mandatoryTimes) {
        this(toList(mandatoryTimes));
    }

    /**
     * Time grid with mandatory time points and a target number of steps.
     * <p>
     * Points with a regular spacing are added between the mandatory ones, to reach approximately {@code steps} steps.
     *
     * @param mandatoryPoints mandatory time points, in any order; points that repeat another one are dropped
     * @param steps           target number of steps; if 0, the step is the smallest distance between two mandatory
     *                        points, or between zero and the first one
     */
    public TimeGrid(final List</*@Time*/ Double > mandatoryPoints, final /*@NonNegative*/ int steps) {
        final List< Double > distinct = distinct(mandatoryPoints);

        double dtMax;
        if ( steps == 0 ) {
            dtMax = Double.POSITIVE_INFINITY;
            double previous = 0.0;
            for ( final double t : distinct ) {
                if ( t != 0.0 ) {
                    dtMax = Math.min(dtMax, t - previous);
                }
                previous = t;
            }
            QL.require(dtMax < Double.POSITIVE_INFINITY, "not enough distinct points in time grid");
        } else {
            dtMax = distinct.get(distinct.size() - 1) / steps;
        }

        final List< Double > grid = new ArrayList<>();
        double periodBegin = 0.0;
        grid.add(periodBegin);
        for ( final double periodEnd : distinct ) {
            if ( periodEnd != 0.0 ) {
                // the nearest integer, at least 1
                final long nSteps = Math.max(Math.round((periodEnd - periodBegin) / dtMax), 1L);
                final double step = (periodEnd - periodBegin) / nSteps;
                for ( long n = 1; n <= nSteps; n++ ) {
                    grid.add(periodBegin + n * step);
                }
            }
            periodBegin = periodEnd;
        }
        this.mandatoryTimes = toArray(distinct);
        this.times = toArray(grid);
        this.dt = differences(this.times);
    }

    /** Sorts the points and drops those that are close enough to the last one kept. */
    private static List< Double > distinct(final List< Double > points) {
        QL.require(!points.isEmpty(), "empty time sequence");
        final List< Double > sorted = new ArrayList<>(points);
        Collections.sort(sorted);
        // We seem to assume that the grid begins at 0.
        QL.require(sorted.get(0) >= 0.0, "negative times not allowed");
        final List< Double > distinct = new ArrayList<>();
        for ( final double t : sorted ) {
            if ( distinct.isEmpty() || !Closeness.isCloseEnough(distinct.get(distinct.size() - 1), t) ) {
                distinct.add(t);
            }
        }
        return distinct;
    }

    private static List< Double > toList(final Array values) {
        final List< Double > list = new ArrayList<>(values.size());
        for ( int i = 0; i < values.size(); i++ ) {
            list.add(values.get(i));
        }
        return list;
    }

    private static Array toArray(final List< Double > values) {
        final Array array = new Array(values.size());
        for ( int i = 0; i < array.size(); i++ ) {
            array.set(i, values.get(i));
        }
        return array;
    }

    private static Array differences(final Array times) {
        final Array dt = new Array(times.size() - 1);
        for ( int i = 0; i < dt.size(); i++ ) {
            dt.set(i, times.get(i + 1) - times.get(i));
        }
        return dt;
    }

    public @NonNegative int index(@Time @NonNegative final double t) /* @ReadOnly */ {
        final @NonNegative int i = closestIndex(t);
        if ( Closeness.isCloseEnough(t, times.get(i)) )
            return i;
        else if ( t < front() )
            throw new LibraryException(
                    "using inadequate time grid: all nodes are later than the required time t = " + t
                            + " (earliest node is t1 = " + times.first() + ")");
        else if ( t > back() )
            throw new LibraryException(
                    "using inadequate time grid: all nodes are earlier than the required time t = " + t
                            + " (latest node is t1 = " + back() + ")");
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
            throw new LibraryException(
                    "using inadequate time grid: the nodes closest to the required time t = " + t + " are t1 = "
                            + times.get(j) + " and t2 = " + times.get(k));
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
