/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2008, 2011, 2015 Ferdinando Ametrano
 Copyright (C) 2007 Chris Kenyon
 Copyright (C) 2007 StatPro Italia srl
 Copyright (C) 2015 Paolo Mazzocchi

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.solvers1D.FiniteDifferenceNewtonSafe;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.BootstrapHelperSorter;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.util.DataFormatters;

import java.util.Arrays;
import java.util.List;

/**
 * Bootstraps an inflation curve one pillar after the other: C++ {@code IterativeBootstrap} with its default arguments.
 * <p>
 * The last solution is where the next one starts, and its data bound the search. If that fails, the curve is solved
 * again from scratch.
 *
 * @param <TS> the kind of curve the helpers need
 * @param <H>  the kind of helper
 */
abstract class IterativeInflationBootstrap< TS extends InflationTermStructure, H extends BootstrapHelper< TS > > {

    private final TS curve;
    private final List< H > instruments;
    private final InflationBootstrapTraits< TS > traits;
    private final double accuracy;
    private final Brent firstSolver = new Brent();
    private final FiniteDifferenceNewtonSafe solver = new FiniteDifferenceNewtonSafe();

    private boolean initialized = false;
    private boolean validCurve = false;
    private boolean loopRequired;
    private int firstAliveHelper = 0;
    private int alive = 0;

    private double[] times;
    private double[] data;
    private final Interpolator target;
    /** The interpolation in use: linear as long as the target cannot work on the few points solved so far. */
    private Interpolator interpolator;

    IterativeInflationBootstrap(final TS curve, final List< H > instruments,
            final InflationBootstrapTraits< TS > traits, final Interpolator interpolator, final double accuracy) {
        QL.require(!instruments.isEmpty(), "no bootstrap helpers given");
        this.curve = curve;
        this.instruments = instruments;
        this.traits = traits;
        this.target = interpolator;
        this.interpolator = interpolator;
        this.accuracy = accuracy;
        this.loopRequired = interpolator.global();
        for ( final H helper : instruments ) {
            helper.addObserver(curve);
        }
    }

    /** Gives the curve its nodes; the data are still changed in place afterwards. */
    abstract void setNodes(Date[] dates, double[] times, double[] data, Date maxDate);

    abstract void setInterpolation(Interpolation interpolation);

    private void initialize() {
        instruments.sort(new BootstrapHelperSorter<>());
        final int n = instruments.size();
        // skip expired helpers
        final Date firstDate = traits.initialDate(curve);
        QL.require(instruments.get(n - 1).pillarDate().gt(firstDate), "all instruments expired");
        firstAliveHelper = 0;
        while ( instruments.get(firstAliveHelper).pillarDate().le(firstDate) ) {
            ++firstAliveHelper;
        }
        alive = n - firstAliveHelper;
        QL.require(alive + 1 >= target.requiredPoints(), "not enough alive instruments: " + alive + " provided, "
                + (target.requiredPoints() - 1) + " required");

        final Date[] dates = new Date[alive + 1];
        times = new double[alive + 1];
        dates[0] = firstDate.clone();
        times[0] = curve.timeFromReference(firstDate);
        Date maxDate = firstDate;
        for ( int i = 1, j = firstAliveHelper; j < n; ++i, ++j ) {
            final H helper = instruments.get(j);
            dates[i] = helper.pillarDate().clone();
            times[i] = curve.timeFromReference(dates[i]);
            QL.require(!dates[i - 1].eq(dates[i]), "more than one instrument with pillar " + dates[i]);

            final Date latestRelevantDate = helper.latestRelevantDate();
            // helpers sorted by pillar must also be sorted by the latest relevant date
            QL.require(latestRelevantDate.gt(maxDate),
                    DataFormatters.ordinal(j + 1) + " instrument (pillar: " + dates[i] + ") has latestRelevantDate ("
                            + latestRelevantDate + ") before or equal to previous instrument's latestRelevantDate ("
                            + maxDate + ")");
            maxDate = Date.max(dates[i], latestRelevantDate);

            // a helper that looks past its pillar depends on the next pillar as well
            if ( dates[i].lt(latestRelevantDate) ) {
                loopRequired = true;
            }
        }

        if ( !validCurve || data.length != alive + 1 ) {
            data = new double[alive + 1];
            Arrays.fill(data, traits.initialValue(curve));
            validCurve = false;
        }
        setNodes(dates, times, data, maxDate.clone());
        initialized = true;
    }

    void calculate() {
        // the reference date of these curves is fixed, so once is enough
        if ( !initialized ) {
            initialize();
        }

        for ( int j = firstAliveHelper; j < instruments.size(); ++j ) {
            final H helper = instruments.get(j);
            QL.require(helper.quoteIsValid(),
                    DataFormatters.ordinal(j + 1) + " instrument (maturity: " + helper.maturityDate() + ", pillar: "
                            + helper.pillarDate() + ") has an invalid quote");
            helper.setTermStructure(curve);
        }

        final int maxIterations = traits.maxIterations() - 1;
        boolean validData = validCurve;
        double[] previousData = null;
        for ( int iteration = 0; ; ++iteration ) {
            if ( loopRequired && validData ) {
                previousData = data.clone();
            }
            for ( int i = 1; i <= alive; ++i ) {
                final H helper = instruments.get(firstAliveHelper + i - 1);
                try {
                    solve(i, helper, validData);
                } catch ( final SolverFailure e ) {
                    if ( validCurve ) {
                        // the previous solution might have been a bad guess
                        validCurve = false;
                        initialized = false;
                        calculate();
                        return;
                    }
                    throw new LibraryException(
                            DataFormatters.ordinal(iteration + 1) + " iteration: failed at " + DataFormatters.ordinal(i)
                                    + " alive instrument, pillar " + helper.pillarDate() + ", maturity "
                                    + helper.maturityDate() + ", reference date " + traits.initialDate(curve) + ": "
                                    + e.getMessage(), e.getCause());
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
            QL.require(iteration != maxIterations, "convergence not reached after " + iteration
                    + " iterations; last improvement " + change + ", required accuracy " + accuracy);
            validData = true;
        }
        validCurve = true;
    }

    /** Leaves in the data the last value tried, which is not always the one the solver returns. */
    private void solve(final int i, final H helper, final boolean validData) {
        final double min = traits.minValueAfter(i, data, validData);
        final double max = traits.maxValueAfter(i, data, validData);
        double guess = traits.guess(i, data, validData);
        if ( guess >= max ) {
            guess = max - (max - min) / 5.0;
        } else if ( guess <= min ) {
            guess = min + (max - min) / 5.0;
        }

        if ( !validData ) {
            extendInterpolation(i + 1);
        }
        final int nodes = validData ? alive + 1 : i + 1;
        final Ops.DoubleOp error = x -> {
            traits.updateGuess(data, x, i);
            interpolate(interpolator, nodes, true);
            return helper.quoteError();
        };
        try {
            if ( validData ) {
                solver.solve(error, accuracy, guess, min, max);
            } else {
                firstSolver.solve(error, accuracy, guess, min, max);
            }
        } catch ( final RuntimeException e ) {
            throw new SolverFailure(e);
        }
    }

    private void extendInterpolation(final int nodes) {
        interpolator = target;
        try {
            interpolate(interpolator, nodes, false);
        } catch ( final RuntimeException e ) {
            if ( !target.global() ) {
                throw e;
            }
            interpolator = new Linear();
            interpolate(interpolator, nodes, false);
        }
    }

    /** An interpolation here copies its points, so that it is built again whenever they change. */
    private void interpolate(final Interpolator with, final int nodes, final boolean update) {
        final Interpolation interpolation = Interpolation.interpolateWithoutUpdate(with, new Array(times, nodes),
                new Array(data, nodes));
        if ( update ) {
            interpolation.update();
        }
        setInterpolation(interpolation);
    }

    private static final class SolverFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private SolverFailure(final RuntimeException cause) {
            super(cause.getMessage(), cause);
        }
    }
}
