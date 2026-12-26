/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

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

package org.jquantlib.termstructures.yieldcurves;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.termstructures.Bootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.time.Date;

/**
 * Global bootstrap for yield curves — solves all pillar values simultaneously via Levenberg-Marquardt rather than
 * pillar-by-pillar root finding.
 *
 * <p>Java port of QuantLib v1.42.1 {@code GlobalBootstrap<Curve>} template
 * ({@code ql/termstructures/globalbootstrap.{hpp,cpp}}) specialised for {@link PiecewiseYieldCurve}. Like the inflation
 * sibling at {@code org.jquantlib.termstructures.inflation.GlobalBootstrap}, this is a non-template Java class because
 * the C++ template-parameter {@code Curve} is resolved at runtime via {@link PiecewiseYieldCurve}'s class-token
 * constructor pattern.
 *
 * <h3>Algorithm</h3>
 * <ol>
 *   <li>The first time, and each time if the reference date of the curve moves: collect the instruments whose pillar
 *       is after the reference date and build the sorted dates from their pillars and the additional dates.</li>
 *   <li>Start from the present curve if it holds a solution with the same number of nodes, otherwise from
 *       {@link Traits#guess(int, PiecewiseCurve, boolean)}, pillar by pillar.</li>
 *   <li>Minimize {@code [quoteError() * weight of each instrument] ++ additionalPenalties}.</li>
 * </ol>
 *
 * <h3>Differences from the C++ original</h3>
 * <ul>
 *   <li>The C++ traits expose {@code transformDirect}/{@code transformInverse}: identity for ZeroYield and ForwardRate;
 *       {@code exp/log} for Discount. The Java {@link Traits} interface does not expose these. To preserve the
 *       expected positivity invariants on discount-curve fits, this port detects {@link Discount}-typed traits and
 *       internally applies {@code exp(x)} when writing to the curve and {@code log(x)} when reading from it
 *       (identity for {@link ZeroYield}/{@link ForwardRate}).</li>
 *   <li>When a parent is wired via {@link #setParentBootstrapper(MultiCurveBootstrap)}, {@link #calculate()}
 *       delegates to {@link MultiCurveBootstrap#runMultiCurveBootstrap()}, which drives this instance through the
 *       {@link MultiCurveBootstrapContributor} protocol. A single curve goes through the same methods.</li>
 *   <li>{@link AdditionalBootstrapVariables} (model-parameter optimisation) is ported as of Phase 1.1-A-562-sqv;
 *       see {@link SimpleQuoteVariables} for the concrete implementation. When non-null, the variables-supplied
 *       guesses are appended to the curve-pillar guesses and {@link AdditionalBootstrapVariables#update(Array)}
 *       is invoked on every cost-function call.</li>
 *   <li>Curve nodes are placed at {@code pillarDate()} and the curve's max date is extended to cover every alive
 *       helper's {@code latestRelevantDate()}, mirroring C++ v1.43 {@code globalbootstrap.hpp:250-306}.</li>
 * </ul>
 *
 * @see PiecewiseYieldCurve
 * @see Traits
 */
public class GlobalBootstrap< Curve extends PiecewiseYieldCurve > implements Bootstrap< Curve >, MultiCurveBootstrapContributor {

    //
    // private fields
    //

    private final Class< ? > typeCurve;
    private final double accuracy;
    private final OptimizationMethod optimizer;
    private final EndCriteria endCriteria;
    private final List< RateHelper > additionalHelpers;
    private final AdditionalDatesProvider additionalDatesProvider;
    private final AdditionalPenalties additionalPenalties;
    private final AdditionalBootstrapVariables additionalVariables;
    private final double[] instrumentWeights;

    private Curve ts;
    private boolean initialized = false;
    private boolean validCurve = false;
    private MultiCurveBootstrap parentBootstrapper = null;

    // set by initialize() and kept until the next one
    private final List< RateHelper > aliveInstruments = new ArrayList<>();
    private final List< Double > aliveInstrumentWeights = new ArrayList<>();
    private final List< RateHelper > aliveAdditionalHelpers = new ArrayList<>();
    private double[] times = null;

    //
    // SAM interfaces — Java stand-ins for the C++ std::function callbacks.
    //

    /** Provider for additional pillar dates beyond those of rate helpers. */
    public interface AdditionalDatesProvider {
        List< Date > get();
    }

    /**
     * Additional penalty terms appended to the residual vector. C++ form: {@code Array(times, data)}; the Java port
     * passes them as primitive double[] for consistency with the rest of the package.
     */
    public interface AdditionalPenalties {
        Array evaluate(double[] times, double[] data);
    }

    //
    // public constructors
    //

    /** With the default accuracy, optimizer and end criteria. */
    public GlobalBootstrap() {
        this(PiecewiseCurve.class);
    }

    public GlobalBootstrap(final Class< ? > typeCurve) {
        this(typeCurve, Constants.NULL_REAL);
    }

    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy) {
        this(typeCurve, accuracy, null, null, null);
    }

    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights) {
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, null, null, null);
    }

    /**
     * Full constructor. {@code additionalHelpers}, {@code additionalDatesProvider}, {@code additionalPenalties},
     * {@code instrumentWeights} are optional and may be {@code null}. Equivalent to invoking the
     * {@link #GlobalBootstrap(Class, double, OptimizationMethod, EndCriteria, double[], List,
     * AdditionalDatesProvider, AdditionalPenalties, AdditionalBootstrapVariables)} overload with
     * {@code additionalVariables = null}.
     */
    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights,
            final List< RateHelper > additionalHelpers,
            final AdditionalDatesProvider additionalDatesProvider,
            final AdditionalPenalties additionalPenalties) {
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, additionalHelpers,
                additionalDatesProvider, additionalPenalties, null);
    }

    /**
     * Full constructor with {@link AdditionalBootstrapVariables} support. Mirrors C++
     * {@code GlobalBootstrap<Curve>(additionalHelpers, additionalDates, additionalPenalties, accuracy,
     * optimizer, endCriteria, additionalVariables, instrumentWeights)} at
     * {@code ql/termstructures/globalbootstrap.hpp:116}.
     */
    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights,
            final List< RateHelper > additionalHelpers,
            final AdditionalDatesProvider additionalDatesProvider,
            final AdditionalPenalties additionalPenalties,
            final AdditionalBootstrapVariables additionalVariables) {

        QL.require(typeCurve != null, "GlobalBootstrap: typeCurve is null");
        this.typeCurve = typeCurve;
        this.accuracy = accuracy;
        // Defer optimizer / endCriteria default construction until accuracy from the curve is known (setup()).
        this.optimizer = optimizer;
        this.endCriteria = endCriteria;
        this.additionalHelpers = additionalHelpers == null ? new ArrayList<>() : new ArrayList<>(additionalHelpers);
        this.additionalDatesProvider = additionalDatesProvider;
        this.additionalPenalties = additionalPenalties;
        this.additionalVariables = additionalVariables;
        this.instrumentWeights = instrumentWeights == null ? null : instrumentWeights.clone();
    }

    //
    // Bootstrap<Curve>
    //

    @Override
    public void setup(final Curve ts) {
        QL.ensure(ts != null, "TermStructure cannot be null");
        this.ts = ts;

        // Register the curve as observer of the helpers + additional helpers.
        final RateHelper[] instruments = ts.instruments();
        for ( final RateHelper rh : instruments ) {
            rh.addObserver(ts);
        }
        for ( final RateHelper rh : additionalHelpers ) {
            rh.addObserver(ts);
        }

        QL.require(instrumentWeights == null || instrumentWeights.length == instruments.length,
                "GlobalBootstrap: number of instrument weights (" + (instrumentWeights == null ? 0
                        : instrumentWeights.length) + ") must match number of instruments ("
                        + instruments.length + ")");
    }

    @Override
    public void calculate() {

        if ( parentBootstrapper != null ) {
            // Multi-curve path: delegate to the parent coordinator, which drives this contributor through the
            // 5-method MultiCurveBootstrapContributor protocol below. Mirrors C++ globalbootstrap.hpp:405-412.
            parentBootstrapper.runMultiCurveBootstrap();
            return;
        }

        final double effectiveAccuracy = accuracy != Constants.NULL_REAL ? accuracy : ts.accuracy();

        // Late default construction of optimiser & criteria — mirrors C++ which honours the curve's accuracy_.
        final OptimizationMethod opt = optimizer != null ? optimizer
                : new LevenbergMarquardt(effectiveAccuracy, effectiveAccuracy, effectiveAccuracy);
        final EndCriteria ec = endCriteria != null ? endCriteria
                : new EndCriteria(1000, 10, effectiveAccuracy, effectiveAccuracy, effectiveAccuracy);

        final Array guess = setupCostFunction();
        final Problem problem = new Problem(new GlobalCostFunction(), new NoConstraint(), guess);
        final EndCriteria.Type endType = opt.minimize(problem, ec);
        // As in C++, the residuals are not checked: with more instruments than pillars they need not vanish.
        QL.require(EndCriteria.succeeded(endType),
                "global bootstrap failed to minimize to required accuracy: " + endType);

        validCurve = true;
    }

    //
    // MultiCurveBootstrapContributor
    //

    @Override
    public void setParentBootstrapper(final MultiCurveBootstrap parent) {
        this.parentBootstrapper = parent;
    }

    @Override
    public void setToValid() {
        this.validCurve = true;
    }

    /**
     * Read-only accessor for the term-structure this bootstrap operates on. Used by
     * {@link MultiCurveBootstrap} to re-arm the curve's {@code calculated} flag during the
     * LM iteration when observer chains cascade through {@link MultiCurve#update()} and
     * inadvertently invalidate the bootstrap state. Phase 1.3 closure (D5-A-MCSpread).
     */
    public Curve ts() {
        return ts;
    }

    /** Finds the instruments in use, the dates and times of the curve, and whether its data can be the first guess. */
    private void initialize() {
        final Traits traits = ts.traits();
        final Interpolator interpolator = ts.interpolator();
        final RateHelper[] instruments = ts.instruments();
        final Date firstDate = traits.initialDate(ts);

        aliveInstruments.clear();
        aliveInstrumentWeights.clear();
        for ( int i = 0; i < instruments.length; ++i ) {
            if ( instruments[i].pillarDate().gt(firstDate) ) {
                aliveInstruments.add(instruments[i]);
                aliveInstrumentWeights.add(instrumentWeights == null ? 1.0 : instrumentWeights[i]);
            }
        }
        aliveAdditionalHelpers.clear();
        for ( final RateHelper rh : additionalHelpers ) {
            if ( rh.pillarDate().gt(firstDate) ) {
                aliveAdditionalHelpers.add(rh);
            }
        }

        // sorted and unique dates, without the additional ones that have expired
        final List< Date > sorted = new ArrayList<>();
        sorted.add(firstDate);
        for ( final RateHelper rh : aliveInstruments ) {
            sorted.add(rh.pillarDate());
        }
        final List< Date > additionalDates = additionalDatesProvider == null ? null : additionalDatesProvider.get();
        if ( additionalDates != null ) {
            for ( final Date d : additionalDates ) {
                if ( d.gt(firstDate) ) {
                    sorted.add(d);
                }
            }
        }
        sorted.sort(Date::compareTo);
        final List< Date > unique = new ArrayList<>();
        for ( final Date d : sorted ) {
            if ( unique.isEmpty() || !d.eq(unique.get(unique.size() - 1)) ) {
                unique.add(d);
            }
        }
        final int nDates = unique.size();
        QL.require(nDates >= interpolator.requiredPoints(),
                "GlobalBootstrap: not enough curve points (" + nDates
                        + ") for interpolation requiring at least " + interpolator.requiredPoints());

        final Date[] dates = unique.toArray(new Date[nDates]);
        times = new double[nDates];
        for ( int i = 0; i < nDates; ++i ) {
            times[i] = ts.timeFromReference(dates[i]);
        }
        ts.setDates(dates);
        ts.setTimes(times);

        // the curve must reach as far as its instruments need
        Date maxDate = dates[nDates - 1];
        for ( final RateHelper rh : aliveInstruments ) {
            maxDate = Date.max(maxDate, rh.latestRelevantDate());
        }
        for ( final RateHelper rh : aliveAdditionalHelpers ) {
            maxDate = Date.max(maxDate, rh.latestRelevantDate());
        }
        ts.setMaxDate(maxDate);

        // the present data are the next guess, unless there is no solution yet or the nodes changed in number
        if ( !validCurve || ts.data().length != nDates ) {
            final double[] data = new double[nDates];
            Arrays.fill(data, traits.initialValue(ts));
            ts.setData(data);
            validCurve = false;
        }
        initialized = true;
    }

    /**
     * Mirror of C++ {@code GlobalBootstrap<Curve>::setupCostFunction()}: prepares the curve and its instruments and
     * returns the optimiser's initial guess, one value per pillar followed by those of the additional variables.
     */
    @Override
    public Array setupCostFunction() {

        // Mirror C++ globalbootstrap.hpp:324 — `ts_->setCalculated(true)`.
        // For multi-curve bootstrap, calculate() is never triggered for non-main
        // contributors, so we have to manually mark the curve as calculated.
        // For single-curve bootstrap, LazyObject.calculate() has already done
        // this; calling setCalculated(true) again is a no-op. Without this,
        // observer-cycles (e.g. SwapRateHelper.impliedQuote → swap.recalculate →
        // notifyObservers → curve.update() → calculated=false → curve.maxDate()
        // → calculate() → bootstrap re-entry → StackOverflowError) are not
        // broken. See cpp:globalbootstrap.hpp:319-324.
        ts.setCalculated(true);

        // With a fixed reference date the dates stay, even if the instruments move with the evaluation date.
        if ( !initialized || ts.isMoving() ) {
            initialize();
        }

        for ( final RateHelper rh : aliveInstruments ) {
            QL.require(rh.quoteIsValid(),
                    "instrument (maturity: " + rh.maturityDate() + ", pillar: " + rh.pillarDate()
                            + ") has an invalid quote");
            rh.setTermStructure(ts);
        }
        for ( final RateHelper rh : aliveAdditionalHelpers ) {
            QL.require(rh.quoteIsValid(),
                    "additional instrument (maturity: " + rh.maturityDate() + ") has an invalid quote");
            rh.setTermStructure(ts);
        }
        // linking the instruments to the curve notifies the observers of the curve, and a MultiCurve passes it back
        ts.setCalculated(true);

        // C++ keeps the interpolation of a valid curve, whose iterators see the new times; here they are a new array.
        final double[] data = ts.data();
        ts.setInterpolation(ts.interpolator().interpolate(new Array(times), new Array(data)));

        final Traits traits = ts.traits();
        final Array additionalGuesses = additionalVariables != null ? additionalVariables.initialize(validCurve)
                : new Array(0);
        final int nPillars = times.length - 1;
        final Array guess = new Array(nPillars + additionalGuesses.size());
        for ( int i = 0; i < nPillars; ++i ) {
            // the data are updated along the way since the next guess can depend on them
            traits.updateGuess(data, traits.guess(i + 1, ts, validCurve), i + 1);
            guess.set(i, transformInverse(data[i + 1], i + 1));
        }
        for ( int i = 0; i < additionalGuesses.size(); ++i ) {
            guess.set(nPillars + i, additionalGuesses.get(i));
        }
        return guess;
    }

    /** Mirror of C++ {@code GlobalBootstrap<Curve>::setCostFunctionArgument()} (globalbootstrap.hpp:378-389). */
    @Override
    public void setCostFunctionArgument(final Array x) {
        final Traits traits = ts.traits();
        final double[] data = ts.data();
        final int nPillars = times.length - 1;
        for ( int i = 0; i < nPillars; ++i ) {
            traits.updateGuess(data, transformDirect(x.get(i), i + 1), i + 1);
        }
        ts.interpolation().update();
        if ( additionalVariables != null ) {
            final Array suffix = new Array(x.size() - nPillars);
            for ( int i = 0; i < suffix.size(); ++i ) {
                suffix.set(i, x.get(nPillars + i));
            }
            additionalVariables.update(suffix);
        }
    }

    /** Mirror of C++ {@code GlobalBootstrap<Curve>::evaluateCostFunction()} (globalbootstrap.hpp:391-403). */
    @Override
    public Array evaluateCostFunction() {
        Array addErrors = null;
        int addSize = 0;
        if ( additionalPenalties != null ) {
            addErrors = additionalPenalties.evaluate(times, ts.data());
            addSize = addErrors == null ? 0 : addErrors.size();
        }
        final int n = aliveInstruments.size();
        final Array result = new Array(n + addSize);
        for ( int i = 0; i < n; ++i ) {
            result.set(i, aliveInstruments.get(i).quoteError() * aliveInstrumentWeights.get(i));
        }
        for ( int i = 0; i < addSize; ++i ) {
            result.set(n + i, addErrors.get(i));
        }
        return result;
    }

    //
    // helpers
    //

    /** From the optimiser's unconstrained variable to the curve value of pillar {@code i}. */
    private double transformDirect(final double x, final int i) {
        final Traits traits = ts.traits();
        if ( traits instanceof Discount ) {
            return JQuantMath.exp(x);
        }
        return traits instanceof SimpleZeroYield ? JQuantMath.exp(x) + SimpleZeroYield.transformOffset(times[i]) : x;
    }

    /** Inverse of {@link #transformDirect(double, int)}. */
    private double transformInverse(final double x, final int i) {
        final Traits traits = ts.traits();
        if ( traits instanceof Discount ) {
            return JQuantMath.log(x);
        }
        return traits instanceof SimpleZeroYield ? JQuantMath.log(x - SimpleZeroYield.transformOffset(times[i])) : x;
    }

    /** One value per instrument in use, then the additional penalties. */
    private final class GlobalCostFunction extends CostFunction {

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
            setCostFunctionArgument(x);
            return evaluateCostFunction();
        }
    }
}
