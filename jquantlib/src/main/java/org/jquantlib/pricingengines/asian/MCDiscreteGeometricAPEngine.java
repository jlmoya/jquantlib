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
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2007, 2008 StatPro Italia srl
*/

package org.jquantlib.pricingengines.asian;

import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Monte Carlo pricing engine for discrete geometric average-price Asian options.
 *
 * <p>Java port of {@code QuantLib v1.42.1
 * ql/pricingengines/asian/mc_discr_geom_av_price.{hpp,cpp}} {@code MCDiscreteGeometricAPEngine} (Phase
 * 5e.5b-CFC-d-114).
 *
 * @author JQuantLib
 */
public class MCDiscreteGeometricAPEngine extends MCDiscreteAveragingAsianEngineBase< Path > {

    /** Uses pseudo-random numbers. */
    public MCDiscreteGeometricAPEngine(final GeneralizedBlackScholesProcess process, final boolean brownianBridge,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed) {
        this(process, brownianBridge, antitheticVariate, requiredSamples, requiredTolerance, maxSamples, seed, false);
    }

    /**
     * @param lowDiscrepancy whether to use a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random
     *                       numbers
     */
    public MCDiscreteGeometricAPEngine(final GeneralizedBlackScholesProcess process, final boolean brownianBridge,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed, final boolean lowDiscrepancy) {
        super(process, brownianBridge, antitheticVariate,
                /* controlVariate */ false, requiredSamples, requiredTolerance, maxSamples, seed,
                /* timeSteps */ McSimulation.NULL_SAMPLES,
                /* timeStepsPerYear */ McSimulation.NULL_SAMPLES,
                /* includeExerciseDate */ false, lowDiscrepancy);
    }

    @Override
    protected PathPricer< Path > pathPricer() {
        final DiscreteAveragingAsianOption.ArgumentsImpl a = (DiscreteAveragingAsianOption.ArgumentsImpl) arguments_;
        final PlainVanillaPayoff payoff = plainVanillaPayoff();

        final GeneralizedBlackScholesProcess process = (GeneralizedBlackScholesProcess) process_;
        final double discount = process.riskFreeRate().currentLink().discount(a.exercise.lastDate());
        return new GeometricAPOPathPricer(payoff.optionType(), payoff.strike(), discount, a.runningAccumulator,
                a.pastFixings);
    }

    @Override
    protected MonteCarloModel.PathGeneratorAdapter< Path > pathGenerator() {
        final GeneralizedBlackScholesProcess process = (GeneralizedBlackScholesProcess) process_;
        final TimeGrid grid = timeGrid();
        return new MonteCarloModel.PathGeneratorAdapterImpl(
                new PathGenerator<>(process, grid, sequenceGenerator(grid), brownianBridge_));
    }
}
