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
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.termstructures.Bootstrap;
import org.jquantlib.termstructures.BootstrapCurve;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.GlobalGuess;
import org.jquantlib.time.Date;

/**
 * Global bootstrap: finds all nodes of a curve at the same time with an optimizer, Levenberg-Marquardt by default, rather
 * than one after the other.
 *
 * <p>Java port of QuantLib v1.44.1 {@code GlobalBootstrap<Curve>} ({@code ql/termstructures/globalbootstrap.hpp:106-495}).
 * It works for a {@link PiecewiseYieldCurve} and, like {@link org.jquantlib.termstructures.IterativeBootstrap}, for each
 * {@link BootstrapCurve}: a {@link org.jquantlib.termstructures.credit.PiecewiseDefaultCurve}, a
 * {@link org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve} or a
 * {@link org.jquantlib.termstructures.inflation.PiecewiseYoYInflationCurve}.
 *
 * <h3>Algorithm</h3>
 * <ol>
 *   <li>The first time, and each time if the reference date of the curve moves: collect the instruments whose pillar
 *       is after the reference date and build the sorted dates from their pillars and the additional dates. The curve
 *       reaches as far as its instruments need.</li>
 *   <li>Start from the {@link InitialGuess} of the caller, or else from the guess of the traits for the whole curve,
 *       which is the present curve if it holds a solution with the same number of nodes. Traits without one guess node
 *       by node.</li>
 *   <li>Minimize {@code [quoteError() * weight of each instrument] ++ additionalPenalties}. The variables are the nodes,
 *       transformed if the traits constrain them, and after them the {@link AdditionalBootstrapVariables}.</li>
 * </ol>
 *
 * <p>When a parent is wired via {@link #setParentBootstrapper(MultiCurveBootstrap)}, {@link #calculate()} delegates to
 * {@link MultiCurveBootstrap#runMultiCurveBootstrap()}, which drives this instance through the
 * {@link MultiCurveBootstrapContributor} protocol. A single curve goes through the same methods.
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
    private final List< BootstrapHelper< ? > > additionalHelpers;
    private final AdditionalDatesProvider additionalDatesProvider;
    private final AdditionalPenalties additionalPenalties;
    private final AdditionalBootstrapVariables additionalVariables;
    private final double[] instrumentWeights;
    private final InitialGuess initialGuess;

    private Curve ts;
    private BootstrapCurve< BootstrapHelper< ? > > curve;
    private boolean initialized = false;
    private boolean validCurve = false;
    private MultiCurveBootstrap parentBootstrapper = null;

    // set by initialize() and kept until the next one
    private final List< BootstrapHelper< ? > > aliveInstruments = new ArrayList<>();
    private final List< Double > aliveInstrumentWeights = new ArrayList<>();
    private final List< BootstrapHelper< ? > > aliveAdditionalHelpers = new ArrayList<>();
    private double[] times = null;
    private double[] data = null;
    /** Reads the nodes from {@code times} and {@code data}. */
    private Interpolation interpolation = null;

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

    /**
     * Gives the optimizer a place to start: one value of the curve for each node but the first. C++ calls it
     * {@code InitialGuessFn}.
     */
    public interface InitialGuess {

        /** @param data the present nodes if the curve holds a solution, otherwise empty */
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
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, null);
    }

    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights, final InitialGuess initialGuess) {
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, null, null, null, null, initialGuess);
    }

    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights,
            final List< ? extends BootstrapHelper< ? > > additionalHelpers,
            final AdditionalDatesProvider additionalDatesProvider,
            final AdditionalPenalties additionalPenalties) {
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, additionalHelpers,
                additionalDatesProvider, additionalPenalties, null);
    }

    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights,
            final List< ? extends BootstrapHelper< ? > > additionalHelpers,
            final AdditionalDatesProvider additionalDatesProvider,
            final AdditionalPenalties additionalPenalties,
            final AdditionalBootstrapVariables additionalVariables) {
        this(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, additionalHelpers,
                additionalDatesProvider, additionalPenalties, additionalVariables, null);
    }

    /**
     * All but the first argument are optional: {@link Constants#NULL_REAL} leaves the accuracy to the curve, and null
     * stands for the default optimizer and end criteria, for equal weights, and for nothing in addition to the
     * instruments. Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/globalbootstrap.hpp:120-128}.
     */
    public GlobalBootstrap(final Class< ? > typeCurve, final double accuracy,
            final OptimizationMethod optimizer, final EndCriteria endCriteria,
            final double[] instrumentWeights,
            final List< ? extends BootstrapHelper< ? > > additionalHelpers,
            final AdditionalDatesProvider additionalDatesProvider,
            final AdditionalPenalties additionalPenalties,
            final AdditionalBootstrapVariables additionalVariables,
            final InitialGuess initialGuess) {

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
        this.initialGuess = initialGuess;
    }

    //
    // Bootstrap<Curve>
    //

    @Override
    public GlobalBootstrap< Curve > copy() {
        return new GlobalBootstrap<>(typeCurve, accuracy, optimizer, endCriteria, instrumentWeights, additionalHelpers,
                additionalDatesProvider, additionalPenalties, additionalVariables, initialGuess);
    }

    @Override
    public void setup(final Curve ts) {
        QL.ensure(ts != null, "TermStructure cannot be null");
        this.ts = ts;
        setup(new YieldNodes(ts));
    }

    @Override
    @SuppressWarnings("unchecked")
    public < H extends BootstrapHelper< ? > > void setup(final BootstrapCurve< H > curve) {
        // the helpers all come from this curve, and the additional ones must be of the same kind
        this.curve = (BootstrapCurve< BootstrapHelper< ? > >) curve;
        final List< BootstrapHelper< ? > > instruments = this.curve.instruments();
        instruments.forEach(this.curve::observe);
        additionalHelpers.forEach(this.curve::observe);

        QL.require(instrumentWeights == null || instrumentWeights.length == instruments.size(),
                "GlobalBootstrap: number of instrument weights (" + (instrumentWeights == null ? 0
                        : instrumentWeights.length) + ") must match number of instruments ("
                        + instruments.size() + ")");
        // the helpers may be invalid now and valid later, when the curve is needed
    }

    @Override
    public void calculate() {

        if ( parentBootstrapper != null ) {
            // Multi-curve path: delegate to the parent coordinator, which drives this contributor through the
            // 5-method MultiCurveBootstrapContributor protocol below. Mirrors C++ globalbootstrap.hpp:470-477.
            parentBootstrapper.runMultiCurveBootstrap();
            return;
        }

        final double effectiveAccuracy = accuracy != Constants.NULL_REAL ? accuracy : curve.accuracy();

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
        final Date firstDate = curve.initialDate();
        final List< BootstrapHelper< ? > > instruments = curve.instruments();

        aliveInstruments.clear();
        aliveInstrumentWeights.clear();
        for ( int i = 0; i < instruments.size(); ++i ) {
            if ( instruments.get(i).pillarDate().gt(firstDate) ) {
                aliveInstruments.add(instruments.get(i));
                aliveInstrumentWeights.add(instrumentWeights == null ? 1.0 : instrumentWeights[i]);
            }
        }
        aliveAdditionalHelpers.clear();
        for ( final BootstrapHelper< ? > helper : additionalHelpers ) {
            if ( helper.pillarDate().gt(firstDate) ) {
                aliveAdditionalHelpers.add(helper);
            }
        }

        // sorted and unique dates, without the additional ones that have expired
        final List< Date > sorted = new ArrayList<>();
        sorted.add(firstDate);
        for ( final BootstrapHelper< ? > helper : aliveInstruments ) {
            sorted.add(helper.pillarDate());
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
                unique.add(d.clone());
            }
        }
        final int nDates = unique.size();
        final int required = curve.interpolator().requiredPoints();
        QL.require(nDates >= required, "GlobalBootstrap: not enough curve points (" + nDates
                + ") for interpolation requiring at least " + required);

        final Date[] dates = unique.toArray(new Date[nDates]);
        if ( times == null || times.length != nDates ) {
            times = new double[nDates];
        } // else the interpolation of the last solution goes on with the new times
        for ( int i = 0; i < nDates; ++i ) {
            times[i] = curve.timeFromReference(dates[i]);
        }

        // the curve must reach as far as its instruments need
        Date maxDate = dates[nDates - 1];
        for ( final BootstrapHelper< ? > helper : aliveInstruments ) {
            maxDate = Date.max(maxDate, helper.latestRelevantDate());
        }
        for ( final BootstrapHelper< ? > helper : aliveAdditionalHelpers ) {
            maxDate = Date.max(maxDate, helper.latestRelevantDate());
        }

        // the present data are the next guess, unless there is no solution yet or the nodes changed in number
        if ( !validCurve || data.length != nDates ) {
            data = new double[nDates];
            Arrays.fill(data, curve.initialValue());
            validCurve = false;
        }
        curve.setNodes(dates, times, data, maxDate.clone());
        initialized = true;
    }

    /**
     * Prepares the curve and its instruments and returns where the optimizer starts: one value per node after the first,
     * followed by those of the additional variables. Mirrors C++ QuantLib v1.44.1
     * {@code ql/termstructures/globalbootstrap.hpp:351-402}.
     */
    @Override
    public Array setupCostFunction() {

        // In a multi-curve bootstrap only the first curve was asked to calculate itself. The others must not start
        // another bootstrap when their instruments use them.
        curve.setCalculated();

        // With a fixed reference date the dates stay, even if the instruments move with the evaluation date.
        if ( !initialized || curve.isMoving() ) {
            initialize();
        }

        for ( final BootstrapHelper< ? > helper : aliveInstruments ) {
            QL.require(helper.quoteIsValid(),
                    "instrument (maturity: " + helper.maturityDate() + ", pillar: " + helper.pillarDate()
                            + ") has an invalid quote");
            curve.link(helper);
        }
        for ( final BootstrapHelper< ? > helper : aliveAdditionalHelpers ) {
            QL.require(helper.quoteIsValid(),
                    "additional instrument (maturity: " + helper.maturityDate() + ") has an invalid quote");
            curve.link(helper);
        }
        // linking the instruments to the curve notifies the observers of the curve, and a MultiCurve passes it back
        curve.setCalculated();

        if ( !validCurve ) {
            interpolation = Interpolation.interpolateWithoutUpdate(curve.interpolator(), new Array(times),
                    new Array(data));
            curve.setInterpolation(interpolation);
        }

        final Array guess = makeInitialGuess();
        if ( additionalVariables == null ) {
            return guess;
        }
        final Array additionalGuesses = additionalVariables.initialize(validCurve);
        final Array result = new Array(guess.size() + additionalGuesses.size());
        for ( int i = 0; i < guess.size(); ++i ) {
            result.set(i, guess.get(i));
        }
        for ( int i = 0; i < additionalGuesses.size(); ++i ) {
            result.set(guess.size() + i, additionalGuesses.get(i));
        }
        return result;
    }

    /** Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/globalbootstrap.hpp:404-436}. */
    private Array makeInitialGuess() {
        GlobalGuess guess = initialGuess != null
                ? new GlobalGuess(initialGuess.evaluate(times, validCurve ? data : new double[0]), true)
                : curve.globalGuess(data, times, validCurve);
        if ( guess == null ) {
            guess = new GlobalGuess(guessNodeByNode(), true);
        }
        final Array values = guess.values();
        if ( guess.needsTransform() ) {
            for ( int i = 0; i < values.size(); ++i ) {
                values.set(i, curve.transformInverse(values.get(i), i + 1, times));
            }
        }
        return values;
    }

    private Array guessNodeByNode() {
        // The guess for a node can depend on the interpolation. As in C++, that does not follow the guesses made here.
        if ( !validCurve ) {
            interpolation.update();
        }
        final Array values = new Array(times.length - 1);
        for ( int i = 0; i < values.size(); ++i ) {
            // the data are updated along the way since the next guess can depend on them
            curve.updateGuess(data, curve.guess(i + 1, data, times, validCurve), i + 1);
            values.set(i, data[i + 1]);
        }
        return values;
    }

    /** Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/globalbootstrap.hpp:438-453}. */
    @Override
    public void setCostFunctionArgument(final Array x) {
        final int nPillars = times.length - 1;
        for ( int i = 0; i < nPillars; ++i ) {
            curve.updateGuess(data, curve.transformDirect(x.get(i), i + 1, times), i + 1);
        }
        interpolation.update();
        if ( additionalVariables != null ) {
            final Array suffix = new Array(x.size() - nPillars);
            for ( int i = 0; i < suffix.size(); ++i ) {
                suffix.set(i, x.get(nPillars + i));
            }
            additionalVariables.update(suffix);
        }
    }

    /** Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/globalbootstrap.hpp:455-467}. */
    @Override
    public Array evaluateCostFunction() {
        Array addErrors = null;
        int addSize = 0;
        if ( additionalPenalties != null ) {
            addErrors = additionalPenalties.evaluate(times, data);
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
