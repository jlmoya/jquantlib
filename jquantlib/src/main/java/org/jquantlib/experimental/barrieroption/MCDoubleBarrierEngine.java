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

package org.jquantlib.experimental.barrieroption;

import org.jquantlib.QL;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Continuously-monitored double-barrier option pricing engine using Monte Carlo simulation.
 *
 * <p>Java port of {@code QuantLib v1.42.1
 * ql/experimental/barrieroption/mcdoublebarrierengine.hpp}. The template argument {@code RNG} is an argument of the
 * constructor.
 *
 * <p>Cross-validated against
 * {@link org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierEngine} (Ikeda/Kunitomo) on the C++
 * {@code testMonteCarloDoubleBarrierWithAnalytical} suite.
 */
public final class MCDoubleBarrierEngine extends DoubleBarrierOption.EngineImpl {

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

    public MCDoubleBarrierEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed) {
        this(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, false);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *            numbers; there is no error estimate then
     */
    public MCDoubleBarrierEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final boolean lowDiscrepancy) {
        super();
        QL.require(timeSteps != McSimulation.NULL_SAMPLES || timeStepsPerYear != McSimulation.NULL_SAMPLES,
                "no time steps provided");
        QL.require(timeSteps == McSimulation.NULL_SAMPLES || timeStepsPerYear == McSimulation.NULL_SAMPLES,
                "both time steps and time steps per year were provided");
        QL.require(timeSteps != 0, "timeSteps must be positive, " + timeSteps + " not allowed");
        QL.require(timeStepsPerYear != 0, "timeStepsPerYear must be positive, " + timeStepsPerYear + " not allowed");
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
        final double spot = process_.x0();
        QL.require(spot > 0.0, "negative or null underlying given");
        QL.require(!triggered(spot), "barrier touched");

        final DoubleBarrierOption.ArgumentsImpl a = args();
        QL.require(a.payoff instanceof PlainVanillaPayoff, "non-plain payoff given");
        final PlainVanillaPayoff payoff = (PlainVanillaPayoff) a.payoff;

        final TimeGrid grid = timeGrid();
        final double[] discounts = new double[grid.size()];
        for ( int i = 0; i < grid.size(); i++ ) {
            discounts[i] = process_.riskFreeRate().currentLink().discount(grid.get(i));
        }

        final PathPricer< Path > pp = new DoubleBarrierPathPricer(a.barrierType, a.barrier_lo, a.barrier_hi, a.rebate,
                payoff.optionType(), payoff.strike(), discounts);
        final MonteCarloModel.PathGeneratorAdapter< Path > pg = pathGenerator(grid);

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

        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;
        r.value = simulation.sampleAccumulator().mean();
        if ( !lowDiscrepancy_ ) {
            r.errorEstimate = simulation.errorEstimate();
        }
    }

    private TimeGrid timeGrid() {
        final double residualTime = process_.time(args().exercise.lastDate());
        if ( timeSteps_ != McSimulation.NULL_SAMPLES ) {
            return new TimeGrid(residualTime, timeSteps_);
        } else if ( timeStepsPerYear_ != McSimulation.NULL_SAMPLES ) {
            final int steps = (int) (timeStepsPerYear_ * residualTime);
            return new TimeGrid(residualTime, Math.max(steps, 1));
        } else {
            throw new LibraryException("time steps not specified");
        }
    }

    private MonteCarloModel.PathGeneratorAdapter< Path > pathGenerator(final TimeGrid grid) {
        final int dimensions = process_.factors() * (grid.size() - 1);
        final RandomSequenceGeneratorIntf generator = lowDiscrepancy_
                ? LowDiscrepancy.makeSequenceGenerator(dimensions, seed_)
                : PseudoRandom.makeSequenceGenerator(dimensions, seed_);
        final PathGenerator< RandomSequenceGeneratorIntf > gen = new PathGenerator<>(process_, grid, generator,
                brownianBridge_);
        return new MonteCarloModel.PathGeneratorAdapterImpl(gen);
    }
}
