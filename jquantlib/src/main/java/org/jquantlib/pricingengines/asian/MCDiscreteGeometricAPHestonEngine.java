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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2020 Jack Gillett
*/

package org.jquantlib.pricingengines.asian;

import org.jquantlib.QL;
import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Heston Monte Carlo pricing engine for discrete geometric average-price Asian options.
 *
 * <p>QuantLib v1.44.1, {@code ql/pricingengines/asian/mc_discr_geom_av_price_heston.hpp:46-69,161-168}.
 * The process supplies both the paths and the risk-free discount curve.
 *
 * @author JQuantLib
 */
public class MCDiscreteGeometricAPHestonEngine extends MCDiscreteAveragingAsianEngineBase< MultiPath > {

    /** Uses pseudo-random numbers. */
    public MCDiscreteGeometricAPHestonEngine(final HestonProcess process, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int timeSteps, final int timeStepsPerYear) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, timeSteps,
                timeStepsPerYear, false);
    }

    public MCDiscreteGeometricAPHestonEngine(final HestonProcess process, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, Constants.NULL_NATURAL,
                Constants.NULL_NATURAL);
    }

    public MCDiscreteGeometricAPHestonEngine(final HestonProcess process, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int timeSteps) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, timeSteps,
                Constants.NULL_NATURAL);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *                       numbers
     */
    public MCDiscreteGeometricAPHestonEngine(final HestonProcess process, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int timeSteps, final int timeStepsPerYear, final boolean lowDiscrepancy) {
        this((StochasticProcess) process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed,
                timeSteps, timeStepsPerYear, lowDiscrepancy);
    }

    /** Uses pseudo-random numbers. */
    public MCDiscreteGeometricAPHestonEngine(final HestonStochasticLocalVolProcess process,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed,
            final int timeSteps, final int timeStepsPerYear) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, timeSteps,
                timeStepsPerYear, false);
    }

    public MCDiscreteGeometricAPHestonEngine(final HestonStochasticLocalVolProcess process,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, Constants.NULL_NATURAL,
                Constants.NULL_NATURAL);
    }

    public MCDiscreteGeometricAPHestonEngine(final HestonStochasticLocalVolProcess process,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed,
            final int timeSteps) {
        this(process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, timeSteps,
                Constants.NULL_NATURAL);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *                       numbers
     */
    public MCDiscreteGeometricAPHestonEngine(final HestonStochasticLocalVolProcess process,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed,
            final int timeSteps, final int timeStepsPerYear, final boolean lowDiscrepancy) {
        this((StochasticProcess) process, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed,
                timeSteps, timeStepsPerYear, lowDiscrepancy);
    }

    MCDiscreteGeometricAPHestonEngine(final StochasticProcess process, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final int timeSteps, final int timeStepsPerYear, final boolean lowDiscrepancy) {
        super(process,
                /* brownianBridge */ false, antitheticVariate,
                /* controlVariate */ false, requiredSamples, requiredTolerance, maxSamples, seed, timeSteps,
                timeStepsPerYear,
                /* includeExerciseDate */ false, lowDiscrepancy);
        QL.require(timeSteps == McSimulation.NULL_SAMPLES || timeStepsPerYear == McSimulation.NULL_SAMPLES,
                "both time steps and time steps per year were provided");
    }

    @Override
    protected PathPricer< MultiPath > pathPricer() {
        final DiscreteAveragingAsianOption.ArgumentsImpl a = (DiscreteAveragingAsianOption.ArgumentsImpl) arguments_;
        final PlainVanillaPayoff payoff = plainVanillaPayoff();

        final var riskFreeRate = process_ instanceof HestonProcess heston
                ? heston.riskFreeRate() : ((HestonStochasticLocalVolProcess) process_).riskFreeRate();

        final TimeGrid grid = timeGrid();
        final Array mandatory = grid.mandatoryTimes();
        final int[] fixingIndexes = new int[mandatory.size()];
        for ( int i = 0; i < mandatory.size(); i++ ) {
            fixingIndexes[i] = grid.closestIndex(mandatory.get(i));
        }

        final double discount = riskFreeRate.currentLink().discount(a.exercise.lastDate());
        return new GeometricAPOHestonPathPricer(payoff.optionType(), payoff.strike(), discount, fixingIndexes,
                a.runningAccumulator, a.pastFixings);
    }

    @Override
    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator() {
        final TimeGrid grid = timeGrid();
        return new MonteCarloModel.MultiPathGeneratorAdapterImpl(
                new MultiPathGenerator<>(process_, grid, sequenceGenerator(grid), brownianBridge_));
    }
}
