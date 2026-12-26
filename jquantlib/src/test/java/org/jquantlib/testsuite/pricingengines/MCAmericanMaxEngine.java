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
*/

package org.jquantlib.testsuite.pricingengines;

import org.jquantlib.QL;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.methods.montecarlo.*;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.MCLongstaffSchwartzEngine;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.time.TimeGrid;

/**
 * Monte-Carlo American max-of-N option pricing engine using Longstaff-Schwartz regression.
 *
 * <p>Port of {@code MCAmericanMaxEngine<RNG>} in {@code test-suite/mclongstaffschwartzengine.cpp}.
 *
 * <p>Uses the production {@link MCLongstaffSchwartzEngine.Simulation} with a multi-asset path pricer.
 *
 * <p>Specialised to {@code RNG = PseudoRandom} (Mersenne-Twister), the only one that the C++ test uses.
 *
 * <p>The option container is {@link org.jquantlib.instruments.VanillaOption}
 * (carries only payoff + exercise); the multi-asset processes live on the engine itself (mirrors C++ where
 * {@code VanillaOption americanMaxOption(payoff, exercise)} is set with an
 * {@code MCAmericanMaxEngine<PseudoRandom>(processes, ...)}).
 *
 * @author JQuantLib
 */
public class MCAmericanMaxEngine extends GenericEngine< OneAssetOption.Arguments, OneAssetOption.Results >
        implements OneAssetOption.Engine {

    //
    // protected fields
    //

    protected final StochasticProcessArray processes_;
    protected final int timeSteps_;
    protected final int timeStepsPerYear_;
    protected final boolean brownianBridge_;
    protected final boolean antitheticVariate_;
    protected final boolean controlVariate_;
    protected final int requiredSamples_;
    protected final double requiredTolerance_;
    protected final int maxSamples_;
    protected final long seed_;
    protected final int nCalibrationSamples_;

    protected LongstaffSchwartzMultiPathPricer pathPricer_;
    protected McSimulation< MultiPath > simulation_;

    //
    // constructor
    //

    /**
     * Mirrors C++
     * {@code MCAmericanMaxEngine(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate,
     * controlVariate, requiredSamples, requiredTolerance, maxSamples, seed, nCalibrationSamples = Null<Size>())}.
     *
     * <p>{@code nCalibrationSamples == NULL_SAMPLES} → C++ default 2048.
     */
    public MCAmericanMaxEngine(final StochasticProcessArray processes, final int timeSteps, final int timeStepsPerYear,
            final boolean brownianBridge, final boolean antitheticVariate, final boolean controlVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int nCalibrationSamples) {
        super(new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        MCLongstaffSchwartzEngine.checkTimeSteps(timeSteps, timeStepsPerYear);

        this.processes_ = processes;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.brownianBridge_ = brownianBridge;
        this.antitheticVariate_ = antitheticVariate;
        this.controlVariate_ = controlVariate;
        this.requiredSamples_ = requiredSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.maxSamples_ = maxSamples;
        this.seed_ = seed;
        this.nCalibrationSamples_ = (nCalibrationSamples == McSimulation.NULL_SAMPLES) ? 2048 : nCalibrationSamples;
        this.processes_.addObserver(this);
    }

    //
    // helpers
    //

    /** Mirrors C++ {@code TimeGrid timeGrid()}. */
    protected TimeGrid timeGrid() {
        return MCLongstaffSchwartzEngine.timeGrid(processes_, ((OneAssetOption.ArgumentsImpl) arguments_).exercise, timeSteps_, timeStepsPerYear_);
    }

    /** Build a Gaussian-driven {@link MultiPathGenerator} for the underlying processes. */
    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator(final long seed) {
        return MCLongstaffSchwartzEngine.multiPathGenerator(processes_, timeGrid(), brownianBridge_,
                false, seed);
    }

    /** Build the LSM multi-path pricer (calibration phase). */
    protected LongstaffSchwartzMultiPathPricer lsmPathPricer() {
        final OneAssetOption.ArgumentsImpl a = (OneAssetOption.ArgumentsImpl) arguments_;
        // Resolve the risk-free curve from the first underlying process.
        final StochasticProcess1D first = processes_.process(0);
        QL.require(first instanceof GeneralizedBlackScholesProcess, "generalized Black-Scholes process required");
        final GeneralizedBlackScholesProcess process = (GeneralizedBlackScholesProcess) first;

        final AmericanMaxPathPricer earlyPricer = new AmericanMaxPathPricer(a.payoff);
        return new LongstaffSchwartzMultiPathPricer(this.timeGrid(), earlyPricer, process.riskFreeRate().currentLink());
    }

    @Override
    public void calculate() {
        pathPricer_ = lsmPathPricer();
        final var simulation = new MCLongstaffSchwartzEngine.Simulation<>(antitheticVariate_, controlVariate_,
                pathPricer_, () -> pathGenerator(seed_), this::timeGrid);
        simulation_ = simulation;
        simulation.calibrateAndPrice(pathGenerator(MCLongstaffSchwartzEngine.SEED_CALIBRATION_NOT_GIVEN),
                antitheticVariate_, nCalibrationSamples_, requiredTolerance_, requiredSamples_, maxSamples_,
                false, (OneAssetOption.ResultsImpl) results_);
    }
}
