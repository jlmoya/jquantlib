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
 Copyright (C) 2006 Klaus Spanderen
 Copyright (C) 2007 StatPro Italia srl
 Copyright (C) 2015, 2016 Peter Caspers
 Copyright (C) 2015 Thema Consulting SA
*/

package org.jquantlib.pricingengines;

import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.methods.montecarlo.*;
import org.jquantlib.pricingengines.vanilla.MCVanillaEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.time.TimeGrid;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Longstaff-Schwartz Monte Carlo engine for early-exercise options.
 *
 * <p>Java port of {@code QuantLib v1.42.1
 * ql/pricingengines/mclongstaffschwartzengine.hpp} (Phase 5h.5-MC-AME WI-4). Pinned commit
 * {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}.
 *
 * <p>References: Francis Longstaff, Eduardo Schwartz, 2001.
 * <i>Valuing American Options by Simulation: A Simple Least-Squares
 * Approach</i>, Review of Financial Studies 14(1), 113-147.
 *
 * <p>The option-specific engines retain their argument and result types. They share
 * {@link Simulation} for the calibration and pricing of both single and multiple paths.
 *
 * @author JQuantLib
 */
public abstract class MCLongstaffSchwartzEngine extends MCVanillaEngine {

    //
    // protected fields (mirror C++ exactly)
    //

    /**
     * The seed of the calibration when none is given: C++ compares the argument, {@code Null<Size>()} by default, with
     * {@code Null<Real>()}, so that {@code Null<Size>()} is itself taken as the seed whatever the seed of the pricing is.
     */
    public static final long SEED_CALIBRATION_NOT_GIVEN = McSimulation.NULL_SAMPLES;

    protected final int nCalibrationSamples_;
    protected final boolean brownianBridgeCalibration_;
    protected final boolean antitheticVariateCalibration_;
    protected final long seedCalibration_;
    protected final boolean lowDiscrepancyCalibration_;

    /** Lazy-built shared LSM path pricer (built once per calculate() call). */
    protected LongstaffSchwartzPathPricer< Path, Double > pathPricer_;
    /** Calibration-phase MC model. */
    protected MonteCarloModel< Path > mcModelCalibration_;

    //
    // constructor
    //

    /**
     * Mirrors C++
     * {@code MCLongstaffSchwartzEngine(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate,
     * controlVariate, requiredSamples, requiredTolerance, maxSamples, seed, nCalibrationSamples,
     * brownianBridgeCalibration, antitheticVariateCalibration, seedCalibration)}.
     *
     * <p>{@code nCalibrationSamples == NULL_SAMPLES} → use the C++ default 2048.
     * A {@code seedCalibration} that is not given is {@link #SEED_CALIBRATION_NOT_GIVEN}.
     */
    protected MCLongstaffSchwartzEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final boolean controlVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed, final int nCalibrationSamples,
            final Boolean brownianBridgeCalibration, final Boolean antitheticVariateCalibration,
            final long seedCalibration) {
        this(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, controlVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, nCalibrationSamples, brownianBridgeCalibration,
                antitheticVariateCalibration, seedCalibration, false, false);
    }

    /**
     * @param lowDiscrepancy whether the pricing uses a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of
     *            pseudo-random numbers; there is no error estimate then
     * @param lowDiscrepancyCalibration the same choice for the calibration, C++'s {@code RNG_Calibration}
     */
    protected MCLongstaffSchwartzEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final boolean controlVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed, final int nCalibrationSamples,
            final Boolean brownianBridgeCalibration, final Boolean antitheticVariateCalibration,
            final long seedCalibration, final boolean lowDiscrepancy, final boolean lowDiscrepancyCalibration) {
        super(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, controlVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, lowDiscrepancy);

        this.nCalibrationSamples_ = (nCalibrationSamples == McSimulation.NULL_SAMPLES) ? 2048 : nCalibrationSamples;
        this.brownianBridgeCalibration_ = (brownianBridgeCalibration != null)
                ? brownianBridgeCalibration.booleanValue()
                : brownianBridge;
        this.antitheticVariateCalibration_ = (antitheticVariateCalibration != null)
                ? antitheticVariateCalibration.booleanValue()
                : antitheticVariate;
        this.seedCalibration_ = seedCalibration;
        this.lowDiscrepancyCalibration_ = lowDiscrepancyCalibration;
    }

    //
    // hooks for subclasses
    //

    /**
     * Subclasses build the LSM path pricer (with its calibration book-keeping). Mirrors C++
     * {@code virtual ext::shared_ptr<LongstaffSchwartzPathPricer<path_type>> lsmPathPricer() const = 0}.
     */
    protected abstract LongstaffSchwartzPathPricer< Path, Double > lsmPathPricer();

    //
    // McSimulation-shaped helpers
    //

    /**
     * Mirrors C++ {@code TimeGrid timeGrid()}: insert the option exercise dates into the time grid (American → just the
     * last date; Bermudan → each interior date).
     */
    @Override
    protected TimeGrid timeGrid() {
        return timeGrid(process_, ((OneAssetOption.ArgumentsImpl) arguments_).exercise, timeSteps_, timeStepsPerYear_);
    }

    /** The time grid of C++ {@code MCLongstaffSchwartzEngine::timeGrid} for any process. */
    public static TimeGrid timeGrid(final StochasticProcess process, final Exercise exercise, final int timeSteps,
            final int timeStepsPerYear) {
        final List< Double > requiredTimes = new ArrayList<>();
        if ( exercise.type() == Exercise.Type.American ) {
            requiredTimes.add(process.time(exercise.lastDate()));
        } else {
            for ( int i = 0; i < exercise.size(); ++i ) {
                final double t = process.time(exercise.date(i));
                if ( t > 0.0 ) {
                    requiredTimes.add(t);
                }
            }
        }
        if ( timeSteps != McSimulation.NULL_SAMPLES ) {
            return buildTimeGrid(requiredTimes, timeSteps);
        } else if ( timeStepsPerYear != McSimulation.NULL_SAMPLES ) {
            final int steps = (int) (timeStepsPerYear * requiredTimes.get(requiredTimes.size() - 1));
            return buildTimeGrid(requiredTimes, Math.max(steps, 1));
        } else {
            throw new LibraryException("time steps not specified");
        }
    }

    /**
     * Builds a TimeGrid from required-times + steps. The TimeGrid in the code-base supports two patterns: a single
     * end-time/steps and a mandatory-times-list constructor. Use the second form to honour Bermudan exercise dates.
     */
    private static TimeGrid buildTimeGrid(final List< Double > requiredTimes, final int steps) {
        if ( requiredTimes.size() == 1 ) {
            return new TimeGrid(requiredTimes.get(0), steps);
        }
        return new TimeGrid(requiredTimes, steps);
    }

    /**
     * Build a Gaussian-driven {@link PathGenerator} for the calibration stage. Mirrors C++
     * {@code pathGeneratorCalibration} construction in {@link #calculate()}.
     */
    protected MonteCarloModel.PathGeneratorAdapter< Path > pathGeneratorCalibration() {
        final TimeGrid grid = timeGrid();
        final int dimensions = process_.factors() * (grid.size() - 1);
        final RandomSequenceGeneratorIntf generator = lowDiscrepancyCalibration_
                ? LowDiscrepancy.makeSequenceGenerator(dimensions, seedCalibration_)
                : PseudoRandom.makeSequenceGenerator(dimensions, seedCalibration_);
        final PathGenerator< RandomSequenceGeneratorIntf > gen = new PathGenerator<>(process_, grid, generator,
                brownianBridgeCalibration_);
        return new MonteCarloModel.PathGeneratorAdapterImpl(gen);
    }

    /**
     * The shared LSM path pricer is built once per calculate() call (in {@link #calculate}) and re-used for both
     * calibration and pricing phases.
     */
    @Override
    protected PathPricer< Path > pathPricer() {
        QL.require(pathPricer_ != null, "path pricer unknown");
        return pathPricer_;
    }

    /** The two passes of QuantLib v1.44.1 mclongstaffschwartzengine.hpp:179-207. */
    public static class Simulation<P> extends McSimulation<P> {
        private final LongstaffSchwartzPathPricer<P, ?> pricer;
        private final Supplier<MonteCarloModel.PathGeneratorAdapter<P>> generator;
        private final Supplier<TimeGrid> grid;

        public Simulation(final boolean antithetic, final boolean control,
                final LongstaffSchwartzPathPricer<P, ?> pricer,
                final Supplier<MonteCarloModel.PathGeneratorAdapter<P>> generator, final Supplier<TimeGrid> grid) {
            super(antithetic, control);
            this.pricer = pricer;
            this.generator = generator;
            this.grid = grid;
        }

        @Override
        protected PathPricer<P> pathPricer() {
            return pricer;
        }

        @Override
        protected MonteCarloModel.PathGeneratorAdapter<P> pathGenerator() {
            return generator.get();
        }

        @Override
        protected TimeGrid timeGrid() {
            return grid.get();
        }

        protected void calibrate(final MonteCarloModel<P> calibration, final int samples) {
            calibration.addSamples(samples);
            pricer.calibrate();
        }

        public void calibrateAndPrice(final MonteCarloModel.PathGeneratorAdapter<P> calibrationGenerator,
                final boolean antitheticCalibration, final int calibrationSamples, final double tolerance,
                final int samples, final int maxSamples, final boolean lowDiscrepancy, final Instrument.ResultsImpl results) {
            final MonteCarloModel<P> calibration = new MonteCarloModel<>(calibrationGenerator, pricer,
                    new Statistics(), antitheticCalibration);
            calibrate(calibration, calibrationSamples);
            calculate(tolerance, samples, maxSamples);
            results.value = sampleAccumulator().mean();
            results.additionalResults().put("exerciseProbability", pricer.exerciseProbability());
            if (!lowDiscrepancy) {
                results.errorEstimate = errorEstimate();
            }
        }
    }

    /** Multi-variate engines share the step constraints of the single-variate engine. */
    public static void checkTimeSteps(final int timeSteps, final int timeStepsPerYear) {
        QL.require(timeSteps != McSimulation.NULL_SAMPLES || timeStepsPerYear != McSimulation.NULL_SAMPLES,
                "no time steps provided");
        QL.require(timeSteps == McSimulation.NULL_SAMPLES || timeStepsPerYear == McSimulation.NULL_SAMPLES,
                "both time steps and time steps per year were provided");
        QL.require(timeSteps != 0, "timeSteps must be positive, 0 not allowed");
        QL.require(timeStepsPerYear != 0, "timeStepsPerYear must be positive, 0 not allowed");
    }

    public static MonteCarloModel.PathGeneratorAdapter<MultiPath> multiPathGenerator(
            final StochasticProcessArray processes, final TimeGrid grid, final boolean brownianBridge,
            final boolean lowDiscrepancy, final long seed) {
        final int dimensions = processes.factors() * (grid.size() - 1);
        final RandomSequenceGeneratorIntf generator = lowDiscrepancy
                ? LowDiscrepancy.makeSequenceGenerator(dimensions, seed)
                : PseudoRandom.makeSequenceGenerator(dimensions, seed);
        return new MonteCarloModel.MultiPathGeneratorAdapterImpl(
                new MultiPathGenerator<>(processes, grid, generator, brownianBridge));
    }

    @Override
    public void calculate() {
        pathPricer_ = lsmPathPricer();
        final Simulation<Path> simulation = new Simulation<>(antitheticVariate_, controlVariate_,
                pathPricer_, this::pathGenerator, this::timeGrid) {
            @Override
            protected void calibrate(final MonteCarloModel<Path> calibration, final int samples) {
                // Existing engine subclasses can inspect this model during calibration and pricing.
                mcModelCalibration_ = calibration;
                super.calibrate(calibration, samples);
            }

            @Override
            protected PathPricer<Path> pathPricer() {
                return MCLongstaffSchwartzEngine.this.pathPricer();
            }

            @Override
            protected PathPricer< Path > controlPathPricer() {
                return MCLongstaffSchwartzEngine.this.controlPathPricer();
            }

            @Override
            protected double controlVariateValue() {
                return MCLongstaffSchwartzEngine.this.controlVariateValue();
            }
        };
        simulation_ = simulation;
        simulation.calibrateAndPrice(pathGeneratorCalibration(), antitheticVariateCalibration_,
                nCalibrationSamples_, requiredTolerance_, requiredSamples_, maxSamples_, lowDiscrepancy_,
                (OneAssetOption.ResultsImpl) results_);
    }

    /** Override in subclasses that supply a control-variate pricer. */
    protected PathPricer< Path > controlPathPricer() {
        return null;
    }

    /** Override in subclasses that supply a control-variate value. */
    protected double controlVariateValue() {
        return Constants.NULL_REAL;
    }
}
