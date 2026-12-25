/*
Copyright (C) 2011 Richard Gomes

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
package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.AbstractSolver1D;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.solvers1D.FiniteDifferenceNewtonSafe;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.Traits;
import org.jquantlib.time.Date;

import java.util.Arrays;
import java.util.List;

import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.ordinal;

/**
 * Finds the nodes of a curve one after the other, so that each helper gives its quote: C++ {@code IterativeBootstrap}.
 * <p>
 * The last solution is where the next one starts, and its data bound the search. If that fails, the curve is solved
 * again from scratch. A curve works with its own copy.
 */
public final class IterativeBootstrap implements Bootstrap< PiecewiseYieldCurve > {

    private static final double NONE = Constants.NULL_REAL;

    private final double accuracy;
    private final double minValue;
    private final double maxValue;
    private final int maxAttempts;
    private final double maxFactor;
    private final double minFactor;
    private final boolean dontThrow;
    private final int dontThrowSteps;
    private final Brent firstSolver = new Brent();
    private final FiniteDifferenceNewtonSafe solver = new FiniteDifferenceNewtonSafe();

    private BootstrapCurve< ? > curve;
    private boolean initialized = false;
    private boolean validCurve = false;
    private boolean loopRequired = false;
    private int firstAliveHelper = 0;
    private int alive = 0;
    private Date[] dates;
    private double[] times;
    private double[] data;
    /** The interpolation of the nodes solved so far; it reads them from {@code times} and {@code data}. */
    private Interpolation interpolation;

    /** With the accuracy of the curve and the bounds of its traits. */
    public IterativeBootstrap() {
        this(NONE);
    }

    public IterativeBootstrap(final double accuracy) {
        this(accuracy, NONE, NONE);
    }

    public IterativeBootstrap(final double accuracy, final double minValue, final double maxValue) {
        this(accuracy, minValue, maxValue, 1, 2.0, 2.0);
    }

    public IterativeBootstrap(final double accuracy, final double minValue, final double maxValue,
            final int maxAttempts, final double maxFactor, final double minFactor) {
        this(accuracy, minValue, maxValue, maxAttempts, maxFactor, minFactor, false, 10,
                AbstractSolver1D.MAX_FUNCTION_EVALUATIONS);
    }

    /**
     * {@link Constants#NULL_REAL} leaves the accuracy to the curve and the bounds to its traits.
     *
     * @param accuracy       accuracy of the search and of the convergence loop
     * @param minValue       lower bound of every node
     * @param maxValue       upper bound of every node
     * @param maxAttempts    attempts for each node in each iteration; more than one means retries with wider bounds
     * @param maxFactor      how much a retry moves the upper bound
     * @param minFactor      how much a retry moves the lower bound
     * @param dontThrow      whether a node that cannot be found gets the value with the smallest error
     * @param dontThrowSteps the number of steps between the bounds in the search for that value
     * @param maxEvaluations the most evaluations in one search
     */
    public IterativeBootstrap(final double accuracy, final double minValue, final double maxValue,
            final int maxAttempts, final double maxFactor, final double minFactor, final boolean dontThrow,
            final int dontThrowSteps, final int maxEvaluations) {
        if ( !(maxFactor >= 1.0) ) {
            throw new LibraryException(
                    "Expected that maxFactor would be at least 1.0 but got " + number(maxFactor));
        }
        if ( !(minFactor >= 1.0) ) {
            throw new LibraryException(
                    "Expected that minFactor would be at least 1.0 but got " + number(minFactor));
        }
        this.accuracy = accuracy;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.maxAttempts = maxAttempts;
        this.maxFactor = maxFactor;
        this.minFactor = minFactor;
        this.dontThrow = dontThrow;
        this.dontThrowSteps = dontThrowSteps;
        firstSolver.setMaxEvaluations(maxEvaluations);
        solver.setMaxEvaluations(maxEvaluations);
    }

    @Override
    public IterativeBootstrap copy() {
        return new IterativeBootstrap(accuracy, minValue, maxValue, maxAttempts, maxFactor, minFactor, dontThrow,
                dontThrowSteps, solver.getMaxEvaluations());
    }

    @Override
    public void setup(final PiecewiseYieldCurve ts) {
        setup(new YieldNodes(ts));
    }

    public < H extends BootstrapHelper< ? > > void setup(final BootstrapCurve< H > curve) {
        QL.require(!curve.instruments().isEmpty(), "no bootstrap helpers given");
        this.curve = curve;
        this.loopRequired = curve.interpolator().global();
        curve.instruments().forEach(curve::observe);
        // the helpers may be invalid now and valid later, when the curve is needed
    }

    @Override
    public void calculate() {
        calculate(curve);
    }

    private < H extends BootstrapHelper< ? > > void initialize(final BootstrapCurve< H > curve) {
        final List< H > helpers = curve.instruments();
        helpers.sort((a, b) -> a.pillarDate().compareTo(b.pillarDate()));
        final int n = helpers.size();
        // skip expired helpers
        final Date firstDate = curve.initialDate().clone();
        QL.require(helpers.get(n - 1).pillarDate().gt(firstDate), "all instruments expired");
        firstAliveHelper = 0;
        while ( helpers.get(firstAliveHelper).pillarDate().le(firstDate) ) {
            ++firstAliveHelper;
        }
        alive = n - firstAliveHelper;
        final int required = curve.interpolator().requiredPoints();
        if ( alive + 1 < required ) {
            throw new LibraryException(
                    "not enough alive instruments: " + alive + " provided, " + (required - 1) + " required");
        }

        dates = new Date[alive + 1];
        dates[0] = firstDate;
        if ( times == null || times.length != alive + 1 ) {
            times = new double[alive + 1];
        } // else the interpolation of the last solution goes on with the new times
        times[0] = curve.timeFromReference(firstDate);
        Date maxDate = firstDate;
        for ( int i = 1, j = firstAliveHelper; j < n; ++i, ++j ) {
            final H helper = helpers.get(j);
            dates[i] = helper.pillarDate().clone();
            times[i] = curve.timeFromReference(dates[i]);
            if ( dates[i - 1].eq(dates[i]) ) {
                throw new LibraryException("more than one instrument with pillar " + dates[i]);
            }
            final Date latestRelevantDate = helper.latestRelevantDate();
            // helpers sorted by pillar must also be sorted by the latest relevant date
            if ( latestRelevantDate.le(maxDate) ) {
                throw new LibraryException(ordinal(j + 1) + " instrument (pillar: " + dates[i]
                        + ") has latestRelevantDate (" + latestRelevantDate
                        + ") before or equal to previous instrument's latestRelevantDate (" + maxDate + ")");
            }
            maxDate = Date.max(dates[i], latestRelevantDate);
            // a helper that looks past its pillar depends on the next pillar as well
            if ( dates[i].lt(latestRelevantDate) ) {
                loopRequired = true;
            }
        }

        if ( !validCurve || data.length != alive + 1 ) {
            // only the first one counts, but an interpolation may check them all
            data = new double[alive + 1];
            Arrays.fill(data, curve.initialValue());
            validCurve = false;
        }
        curve.setNodes(dates, times, data, maxDate.clone());
        initialized = true;
    }

    private < H extends BootstrapHelper< ? > > void calculate(final BootstrapCurve< H > curve) {
        // helpers can move with the evaluation date
        if ( !initialized || curve.isMoving() ) {
            initialize(curve);
        }

        final List< H > helpers = curve.instruments();
        for ( int j = firstAliveHelper; j < helpers.size(); ++j ) {
            final H helper = helpers.get(j);
            if ( !helper.quoteIsValid() ) {
                throw new LibraryException(ordinal(j + 1) + " instrument (maturity: " + helper.maturityDate()
                        + ", pillar: " + helper.pillarDate() + ") has an invalid quote");
            }
            curve.link(helper);
        }

        final double accuracy = this.accuracy == NONE ? curve.accuracy() : this.accuracy;
        final int maxIterations = curve.maxIterations() - 1;
        // the last solution may be a guess for this one
        boolean validData = validCurve;
        double[] previousData = null;
        for ( int iteration = 0; ; ++iteration ) {
            if ( loopRequired && validData ) {
                previousData = data.clone();
            }
            for ( int i = 1; i <= alive; ++i ) {
                if ( !solve(curve, iteration, i, accuracy, validData) ) {
                    // the last solution might have been a bad guess
                    validCurve = false;
                    initialized = false;
                    calculate(curve);
                    return;
                }
            }
            if ( !loopRequired ) {
                break;
            }

            double change = 0.0;
            if ( validData ) {
                for ( int i = 1; i <= alive; ++i ) {
                    change = Math.max(change, Math.abs(data[i] - previousData[i]));
                }
                if ( change <= accuracy ) {
                    break;
                }
            }
            if ( iteration == maxIterations ) {
                if ( dontThrow ) {
                    break;
                }
                throw new LibraryException("convergence not reached after " + iteration
                        + " iterations; last improvement " + number(change) + ", required accuracy "
                        + number(accuracy));
            }
            validData = true;
        }
        validCurve = true;
    }

    /**
     * Finds node {@code i}. The data keep the last value tried, which is not always the one the solver returns.
     *
     * @return false if it failed with the last solution as a guess
     */
    private < H extends BootstrapHelper< ? > > boolean solve(final BootstrapCurve< H > curve, final int iteration,
            final int i, final double accuracy, final boolean validData) {
        final H helper = curve.instruments().get(firstAliveHelper + i - 1);
        final Ops.DoubleOp error = x -> {
            curve.updateGuess(data, x, i);
            interpolation.update();
            return helper.quoteError();
        };
        double min = minValue == NONE ? curve.minValueAfter(i, data, times, validData) : minValue;
        double max = maxValue == NONE ? curve.maxValueAfter(i, data, times, validData) : maxValue;
        for ( int attempt = 1; ; ++attempt ) {
            double guess = curve.guess(i, data, times, validData);
            if ( guess >= max ) {
                guess = max - (max - min) / 5.0;
            } else if ( guess <= min ) {
                guess = min + (max - min) / 5.0;
            }
            if ( !validData ) {
                extendInterpolation(curve, i + 1);
            }
            try {
                if ( validData ) {
                    solver.solve(error, accuracy, guess, min, max);
                } else {
                    firstSolver.solve(error, accuracy, guess, min, max);
                }
                return true;
            } catch ( final RuntimeException e ) {
                if ( validCurve ) {
                    return false;
                }
                if ( attempt < maxAttempts ) {
                    // a negative minimum grows, a positive one shrinks towards 0; the maximum does the opposite
                    min = min < 0.0 ? min * minFactor : min / minFactor;
                    max = max > 0.0 ? max * maxFactor : max / maxFactor;
                    continue;
                }
                if ( !dontThrow ) {
                    throw new LibraryException(ordinal(iteration + 1) + " iteration: failed at " + ordinal(i)
                            + " alive instrument, pillar " + helper.pillarDate() + ", maturity "
                            + helper.maturityDate() + ", reference date " + dates[0] + ": " + e.getMessage(), e);
                }
                data[i] = smallestError(error, min, max);
                interpolation.update();
                return true;
            }
        }
    }

    private void extendInterpolation(final BootstrapCurve< ? > curve, final int nodes) {
        final Interpolator interpolator = curve.interpolator();
        final Array x = new Array(times, nodes);
        final Array y = new Array(data, nodes);
        try {
            interpolation = Interpolation.interpolateWithoutUpdate(interpolator, x, y);
        } catch ( final RuntimeException e ) {
            if ( !interpolator.global() ) {
                throw e; // no chance to fix it in a later iteration
            }
            // the interpolation cannot work on so few points yet
            interpolation = Interpolation.interpolateWithoutUpdate(new Linear(), x, y);
        }
        curve.setInterpolation(interpolation);
    }

    private double smallestError(final Ops.DoubleOp error, final double min, final double max) {
        QL.require(min < max, "Expected xMin to be less than xMax");
        final double step = (max - min) / dontThrowSteps;
        double x = min;
        double result = x;
        double smallest = Math.abs(error.op(x));
        for ( int i = 0; i < dontThrowSteps; ++i ) {
            x += step;
            final double size = Math.abs(error.op(x));
            if ( size < smallest ) {
                result = x;
                smallest = size;
            }
        }
        return result;
    }

    private static final class YieldNodes implements BootstrapCurve< RateHelper > {

        private final PiecewiseYieldCurve ts;
        private final Traits traits;

        private YieldNodes(final PiecewiseYieldCurve ts) {
            this.ts = ts;
            this.traits = ts.traits();
        }

        @Override
        public List< RateHelper > instruments() {
            return Arrays.asList(ts.instruments());
        }

        @Override
        public Interpolator interpolator() {
            return ts.interpolator();
        }

        @Override
        public double accuracy() {
            return ts.accuracy();
        }

        @Override
        public boolean isMoving() {
            return ts.isMoving();
        }

        @Override
        public double timeFromReference(final Date date) {
            return ts.timeFromReference(date);
        }

        @Override
        public void observe(final RateHelper helper) {
            helper.addObserver(ts);
        }

        @Override
        public void link(final RateHelper helper) {
            helper.setTermStructure(ts);
        }

        @Override
        public void setNodes(final Date[] dates, final double[] times, final double[] data, final Date maxDate) {
            ts.setDates(dates);
            ts.setTimes(times);
            ts.setData(data);
            ts.setMaxDate(maxDate);
        }

        @Override
        public void setInterpolation(final Interpolation interpolation) {
            ts.setInterpolation(interpolation);
        }

        @Override
        public Date initialDate() {
            return traits.initialDate(ts);
        }

        @Override
        public double initialValue() {
            return traits.initialValue(ts);
        }

        @Override
        public double guess(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.guess(i, ts, validData);
        }

        @Override
        public double minValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.minValueAfter(i, data, validData, times);
        }

        @Override
        public double maxValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.maxValueAfter(i, data, validData, times);
        }

        @Override
        public void updateGuess(final double[] data, final double value, final int i) {
            traits.updateGuess(data, value, i);
        }

        @Override
        public int maxIterations() {
            return traits.maxIterations();
        }
    }
}
