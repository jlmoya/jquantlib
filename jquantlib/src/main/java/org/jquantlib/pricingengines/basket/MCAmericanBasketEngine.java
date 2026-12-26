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
 Copyright (C) 2004 Neil Firth
 Copyright (C) 2006 Klaus Spanderen
 Copyright (C) 2007, 2008 StatPro Italia srl
*/

package org.jquantlib.pricingengines.basket;

import org.jquantlib.QL;
import org.jquantlib.exercise.EarlyExercise;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.MultiAssetOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.methods.montecarlo.*;
import org.jquantlib.pricingengines.MCLongstaffSchwartzEngine;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.time.TimeGrid;

/**
 * Monte-Carlo American basket-option pricing engine using Longstaff-Schwartz regression.
 *
 * <p>Java port of C++ template
 * {@code MCAmericanBasketEngine<RNG = PseudoRandom>} from
 * {@code QuantLib v1.42.1 ql/pricingengines/basket/mcamericanbasketengine.{hpp,cpp}} (Phase 4i.5b WI-2). Pinned commit
 * {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}.
 *
 * <p>Uses the production {@link MCLongstaffSchwartzEngine.Simulation} with a multi-asset path pricer.
 *
 * <p>The template argument {@code RNG} is an argument of the constructor; the calibration uses the same kind of numbers
 * as the pricing.
 *
 * <p>Per-path pricer is {@link AmericanBasketPathPricer} — uses
 * {@link LsmBasisSystem#multiPathBasisSystem} (dim=numAssets) plus the scaled basket payoff functional as the
 * regression basis.
 *
 * <p>{@code nCalibrationSamples == NULL_SAMPLES} → C++ default 2048.
 *
 * @author JQuantLib
 */
public class MCAmericanBasketEngine extends BasketOption.Engine {

    //
    // protected fields
    //

    protected final StochasticProcessArray processes_;
    protected final int timeSteps_;
    protected final int timeStepsPerYear_;
    protected final boolean brownianBridge_;
    protected final boolean antitheticVariate_;
    protected final int requiredSamples_;
    protected final double requiredTolerance_;
    protected final int maxSamples_;
    protected final long seed_;
    protected final boolean lowDiscrepancy_;
    protected final int nCalibrationSamples_;
    protected final int polynomialOrder_;
    protected final LsmBasisSystem.PolynomialType polynomialType_;

    protected LongstaffSchwartzMultiPathPricer pathPricer_;
    protected McSimulation< MultiPath > simulation_;

    //
    // constructors
    //

    /**
     * Default-arity constructor matching C++ default arguments ({@code polynomialOrder = 2},
     * {@code polynomialType = Monomial}, {@code nCalibrationSamples = NULL_SAMPLES → 2048}).
     */
    public MCAmericanBasketEngine(final StochasticProcessArray processes, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed) {
        this(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, McSimulation.NULL_SAMPLES, 2,
                LsmBasisSystem.PolynomialType.Monomial);
    }

    /**
     * Mirrors C++
     * {@code MCAmericanBasketEngine(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate,
     * requiredSamples, requiredTolerance, maxSamples, seed, nCalibrationSamples = Null<Size>(), polynomialOrder = 2,
     * polynomialType = LsmBasisSystem::Monomial)}.
     *
     * <p>Pass {@link McSimulation#NULL_SAMPLES} (Integer.MAX_VALUE) /
     * {@link McSimulation#NULL_TOLERANCE} for "not specified".
     *
     * <p>{@code nCalibrationSamples == NULL_SAMPLES} → C++ default 2048.
     */
    public MCAmericanBasketEngine(final StochasticProcessArray processes, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int nCalibrationSamples, final int polynomialOrder,
            final LsmBasisSystem.PolynomialType polynomialType) {
        this(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, nCalibrationSamples, polynomialOrder, polynomialType, false);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *            numbers; there is no error estimate then
     */
    public MCAmericanBasketEngine(final StochasticProcessArray processes, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int nCalibrationSamples, final int polynomialOrder,
            final LsmBasisSystem.PolynomialType polynomialType, final boolean lowDiscrepancy) {
        super();
        MCLongstaffSchwartzEngine.checkTimeSteps(timeSteps, timeStepsPerYear);

        this.processes_ = processes;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.brownianBridge_ = brownianBridge;
        this.antitheticVariate_ = antitheticVariate;
        this.requiredSamples_ = requiredSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.maxSamples_ = maxSamples;
        this.seed_ = seed;
        this.lowDiscrepancy_ = lowDiscrepancy;
        this.nCalibrationSamples_ = (nCalibrationSamples == McSimulation.NULL_SAMPLES) ? 2048 : nCalibrationSamples;
        this.polynomialOrder_ = polynomialOrder;
        this.polynomialType_ = polynomialType;
        this.processes_.addObserver(this);
    }

    public MCAmericanBasketEngine(final StochasticProcessArray processes, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int nCalibrationSamples) {
        this(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, nCalibrationSamples, 2, LsmBasisSystem.PolynomialType.Monomial);
    }

    public MCAmericanBasketEngine(final StochasticProcessArray processes, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int nCalibrationSamples, final int polynomialOrder) {
        this(processes, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, nCalibrationSamples, polynomialOrder,
                LsmBasisSystem.PolynomialType.Monomial);
    }

    //
    // McSimulation-shaped helpers
    //

    /**
     * Mirrors C++ {@code TimeGrid timeGrid()}.
     */
    protected TimeGrid timeGrid() {
        return MCLongstaffSchwartzEngine.timeGrid(processes_, arguments_.exercise, timeSteps_, timeStepsPerYear_);
    }

    /** Build a Gaussian-driven {@link MultiPathGenerator} for the underlying processes. */
    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator(final long seed) {
        return MCLongstaffSchwartzEngine.multiPathGenerator(processes_, timeGrid(), brownianBridge_,
                lowDiscrepancy_, seed);
    }

    /** Build the LSM multi-path pricer (calibration phase). Mirrors C++ {@code lsmPathPricer()}. */
    protected LongstaffSchwartzMultiPathPricer lsmPathPricer() {
        QL.require(processes_ != null && processes_.size() > 0, "Stochastic process array required");

        // Resolve the risk-free curve from the first underlying process.
        // Mirrors C++ {@code dynamic_pointer_cast<GeneralizedBlackScholesProcess>}
        // on processArray->process(0).
        final StochasticProcess1D first = processes_.process(0);
        if (!(first instanceof GeneralizedBlackScholesProcess process)) {
            throw new LibraryException("generalized Black-Scholes process required");
        }
        final MultiAssetOption.ArgumentsImpl a = arguments_;
        QL.require(a.exercise instanceof EarlyExercise, "wrong exercise given");
        QL.require(!((EarlyExercise) a.exercise).payoffAtExpiry(), "payoff at expiry not handled");
        final AmericanBasketPathPricer earlyPricer = new AmericanBasketPathPricer(processes_.size(), a.payoff,
                polynomialOrder_, polynomialType_);

        return new LongstaffSchwartzMultiPathPricer(this.timeGrid(), earlyPricer, process.riskFreeRate().currentLink());
    }

    @Override
    public void calculate() {
        pathPricer_ = lsmPathPricer();
        final var simulation = new MCLongstaffSchwartzEngine.Simulation<>(antitheticVariate_, false,
                pathPricer_, () -> pathGenerator(seed_), this::timeGrid);
        simulation_ = simulation;
        simulation.calibrateAndPrice(pathGenerator(MCLongstaffSchwartzEngine.SEED_CALIBRATION_NOT_GIVEN),
                antitheticVariate_, nCalibrationSamples_, requiredTolerance_, requiredSamples_, maxSamples_,
                lowDiscrepancy_, results_);
    }
}
