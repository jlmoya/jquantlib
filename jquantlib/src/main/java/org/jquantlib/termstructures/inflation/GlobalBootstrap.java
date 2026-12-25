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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
/*
 Copyright (C) 2019 SoftSolutions! S.r.l.
 Copyright (C) 2025 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.*;
import org.jquantlib.time.Date;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Global bootstrap strategy for {@link PiecewiseZeroInflationCurve} — solves all pillar values simultaneously rather
 * than one helper at a time.
 *
 * <p>Java port of QuantLib v1.42.1 {@code GlobalBootstrap<Curve>} template
 * ({@code ql/termstructures/globalbootstrap.{hpp,cpp}}), specialized for {@link PiecewiseZeroInflationCurve}.
 *
 * <h3>Algorithm</h3>
 * <ol>
 *   <li>The first time: collect the helpers whose pillar is after the base date and build the dates from the base date
 *       and their pillars (sorted, deduplicated).</li>
 *   <li>Start from the present curve if it holds a solution, otherwise from {@link InflationTraits#guess}.</li>
 *   <li>Minimize the quote errors of the helpers, where {@code data[i+1] = x[i]} (and {@code data[0] = x[0]} per
 *       {@link InflationTraits#updateGuess updateGuess}).</li>
 * </ol>
 *
 * <h3>Differences from the C++ original</h3>
 * <ul>
 *   <li>Specialized to {@link PiecewiseZeroInflationCurve} — the C++ form is a
 *       fully-generic class template applicable to yield curves too. The Java
 *       yield-curve bootstrap framework has its own
 *       {@link org.jquantlib.termstructures.IterativeBootstrap}; reuse there
 *       is out of scope.</li>
 *   <li>{@code additionalHelpers}, {@code additionalDates},
 *       {@code additionalPenalties}, {@code additionalVariables},
 *       {@code instrumentWeights} and the {@code MultiCurveBootstrap}
 *       parent path are not ported — none are exercised by the inflation
 *       test surface in v1.42.1.</li>
 * </ul>
 *
 * <h3>Why a pillar-vs-pillar simultaneous solve?</h3>
 * <p>Iterative bootstrap can be unstable in cases where helpers depend on
 * neighbouring pillars (e.g. CPI::Linear with overlapping observation
 * windows). The simultaneous LM solve treats all curves as a coupled system
 * and converges on a self-consistent set of pillar values, deduplicating
 * pillars that collide on the same date.
 *
 * @see PiecewiseZeroInflationCurve
 * @see InflationTraits
 */
public final class GlobalBootstrap {

    //
    // private fields
    //

    private final OptimizationMethod optimizer;
    private final EndCriteria endCriteria;
    private final InflationTraits traits = new InflationTraits();

    private PiecewiseZeroInflationCurve< ? > ts = null;
    private List< ZeroCouponInflationSwapHelper > aliveInstruments = null;
    private boolean initialized = false;
    private boolean validCurve = false;

    //
    // public constructors
    //

    /** Default optimizer / criteria — accuracy 1e-12. */
    public GlobalBootstrap() {
        this(1.0e-12);
    }

    /** Default optimizer / criteria with custom accuracy. */
    public GlobalBootstrap(final double accuracy) {
        this(accuracy, null, null);
    }

    /** Full constructor — explicit optimizer + end criteria; as in C++, the accuracy only matters if one is missing. */
    public GlobalBootstrap(final double accuracy, final OptimizationMethod optimizer, final EndCriteria endCriteria) {
        this.optimizer = optimizer != null ? optimizer : new LevenbergMarquardt(accuracy, accuracy, accuracy);
        this.endCriteria = endCriteria != null ? endCriteria
                : new EndCriteria(1000, 10, accuracy, accuracy, accuracy);
    }

    //
    // public API
    //

    /**
     * Run the global-bootstrap solve on the supplied piecewise inflation curve. Mirrors C++
     * {@code GlobalBootstrap<Curve>::calculate()}. The solution is where the next solve of the same curve starts.
     *
     * @param curve       the piecewise inflation curve to bootstrap
     * @param instruments the bootstrap helpers, in any order
     */
    public void calculate(final PiecewiseZeroInflationCurve< ? > curve,
            final List< ZeroCouponInflationSwapHelper > instruments) {
        QL.require(curve != null, "null piecewise inflation curve");
        QL.require(instruments != null && !instruments.isEmpty(), "no helpers provided to GlobalBootstrap");

        if ( curve != ts ) {
            ts = curve;
            initialized = false;
            validCurve = false;
        }
        // the reference date of an inflation curve is fixed, so once is enough
        if ( !initialized ) {
            initialize(instruments);
        }

        for ( final ZeroCouponInflationSwapHelper h : aliveInstruments ) {
            QL.require(h.quoteIsValid(), "instrument has an invalid quote (pillar: " + h.pillarDate() + ")");
            h.setTermStructure(ts);
        }

        final double[] data = ts.data();
        final Array guess = new Array(data.length - 1);
        for ( int i = 1; i < data.length; ++i ) {
            traits.updateGuess(data, traits.guess(i, data, validCurve), i);
            guess.set(i - 1, data[i]);
        }

        final Problem problem = new Problem(new GlobalBootstrapCostFunction(), new NoConstraint(), guess);
        final EndCriteria.Type endType = optimizer.minimize(problem, endCriteria);
        // As in C++, the residuals are not checked: with more helpers than pillars they need not vanish.
        QL.require(EndCriteria.succeeded(endType),
                "global bootstrap failed to minimize to required accuracy: " + endType);
        validCurve = true;

        // Final data already mutated via cost-function side effects.
        ts.overrideBaseRateForGlobalBootstrap(ts.data()[0]);
    }

    /** Finds the helpers in use and sets up the dates, times and first data of the curve. */
    private void initialize(final List< ZeroCouponInflationSwapHelper > instruments) {
        final Date baseDate = traits.initialDate(ts);
        aliveInstruments = new ArrayList<>();
        final List< Date > sorted = new ArrayList<>();
        for ( final ZeroCouponInflationSwapHelper h : instruments ) {
            if ( h.pillarDate().gt(baseDate) ) {
                aliveInstruments.add(h);
                sorted.add(h.pillarDate());
            }
        }
        sorted.sort(Date::compareTo);

        // Helpers with CPI::Linear can share a pillar.
        final List< Date > unique = new ArrayList<>();
        unique.add(baseDate);
        for ( final Date d : sorted ) {
            if ( !unique.get(unique.size() - 1).eq(d) ) {
                unique.add(d);
            }
        }
        final int nDates = unique.size();
        QL.require(nDates >= ts.interpolator().requiredPoints(),
                "GlobalBootstrap: not enough curve points (" + nDates
                        + ") for interpolation requiring at least " + ts.interpolator().requiredPoints());

        final double[] times = new double[nDates];
        for ( int i = 0; i < nDates; ++i ) {
            times[i] = ts.timeFromReference(unique.get(i));
        }

        // The pillar may be the left node of CPI::Linear; the curve must reach the right one too.
        Date maxDate = unique.get(nDates - 1);
        for ( final ZeroCouponInflationSwapHelper h : aliveInstruments ) {
            maxDate = Date.max(maxDate, h.latestRelevantDate());
        }

        final double[] data = new double[nDates];
        Arrays.fill(data, traits.initialValue(ts));
        ts.installGlobalBootstrapState(unique.toArray(new Date[nDates]), times, data, maxDate);
        initialized = true;
    }

    /**
     * Cost function that evaluates one helper.quoteError() per dimension. Each LM step writes the candidate {@code x}
     * into the curve's data slots via {@link InflationTraits#updateGuess updateGuess}.
     */
    private final class GlobalBootstrapCostFunction extends CostFunction {

        @Override
        public double value(final Array x) {
            final Array v = values(x);
            double sum = 0.0;
            for ( int i = 0; i < v.size(); ++i ) {
                sum += v.get(i) * v.get(i);
            }
            return Math.sqrt(sum / v.size());
        }

        @Override
        public Array values(final Array x) {
            final double[] data = ts.data();
            for ( int i = 0; i < x.size(); ++i ) {
                traits.updateGuess(data, x.get(i), i + 1);
            }
            ts.refreshInterpolationForGlobalBootstrap();

            final Array result = new Array(aliveInstruments.size());
            for ( int i = 0; i < result.size(); ++i ) {
                result.set(i, aliveInstruments.get(i).quoteError());
            }
            return result;
        }
    }
}
