/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2020 Lew Wei Hao

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.pricingengines.lookback;

import org.jquantlib.QL;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Continuous partial-time floating-strike lookback option pricing engine using Monte Carlo simulation.
 *
 * <p>Java port of {@code QuantLib v1.42.1
 * ql/pricingengines/lookback/mclookbackengine.hpp} instantiated with
 * {@code I = ContinuousPartialFloatingLookbackOption}. The template
 * argument {@code RNG} is an argument of the constructor.
 *
 * <p>Cross-validated against
 * {@link AnalyticContinuousPartialFloatingLookbackEngine}.
 */
public final class MCContinuousPartialFloatingLookbackEngine
        extends ContinuousPartialFloatingLookbackOption.EngineImpl {

    private final GeneralizedBlackScholesProcess process_;
    private final int timeSteps_;
    private final int timeStepsPerYear_;
    private final boolean brownianBridge_;
    private final boolean antitheticVariate_;
    private final int requiredSamples_;
    private final int maxSamples_;
    private final double requiredTolerance_;
    private final long seed_;
    private final boolean lowDiscrepancy_;

    public MCContinuousPartialFloatingLookbackEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed) {
        this(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, false);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *            numbers; there is no error estimate then
     */
    public MCContinuousPartialFloatingLookbackEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final boolean lowDiscrepancy) {
        super();
        MCLookbackHelper.validateTimeStepArgs(timeSteps, timeStepsPerYear);
        this.process_ = process;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.brownianBridge_ = brownianBridge;
        this.antitheticVariate_ = antitheticVariate;
        this.requiredSamples_ = requiredSamples;
        this.maxSamples_ = maxSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.seed_ = seed;
        this.lowDiscrepancy_ = lowDiscrepancy;
        this.process_.addObserver(this);
    }

    @Override
    public void calculate() {
        QL.require(process_.x0() > 0.0, "negative or null underlying given");
        final ContinuousPartialFloatingLookbackOption.ArgumentsImpl a = arguments_;
        QL.require(a.payoff instanceof FloatingTypePayoff, "non-floating payoff given");
        final FloatingTypePayoff payoff = (FloatingTypePayoff) a.payoff;
        final TimeGrid grid = MCLookbackHelper.timeGrid(process_, a.exercise, timeSteps_, timeStepsPerYear_);
        final double discount = process_.riskFreeRate().currentLink().discount(grid.back());
        final double lookbackEnd = process_.time(a.lookbackPeriodEnd);

        final PathPricer< Path > pp = new LookbackPathPricers.PartialFloating(lookbackEnd, payoff.optionType(),
                discount);
        final MonteCarloModel.PathGeneratorAdapter< Path > pg = MCLookbackHelper.pathGenerator(process_, grid,
                brownianBridge_, seed_, lowDiscrepancy_);

        final McSimulation< Path > simulation = new McSimulation< Path >(antitheticVariate_, false) {
            @Override
            protected PathPricer< Path > pathPricer() {
                return pp;
            }

            @Override
            protected MonteCarloModel.PathGeneratorAdapter< Path > pathGenerator() {
                return pg;
            }

            @Override
            protected TimeGrid timeGrid() {
                return grid;
            }
        };
        simulation.calculate(requiredTolerance_, requiredSamples_, maxSamples_);
        results_.value = simulation.sampleAccumulator().mean();
        if ( !lowDiscrepancy_ ) {
            results_.errorEstimate = simulation.errorEstimate();
        }
    }
}
