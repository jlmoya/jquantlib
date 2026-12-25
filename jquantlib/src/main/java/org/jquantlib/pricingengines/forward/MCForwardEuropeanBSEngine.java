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
package org.jquantlib.pricingengines.forward;

import org.jquantlib.QL;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.TimeGrid;

/** Monte Carlo engine for forward-starting European options on a {@link GeneralizedBlackScholesProcess}. */
public class MCForwardEuropeanBSEngine extends MCForwardVanillaEngine< Path > {

    protected final GeneralizedBlackScholesProcess blackScholesProcess_;

    /**
     * Pass {@link McSimulation#NULL_SAMPLES} or {@link McSimulation#NULL_TOLERANCE} for the numbers that are not given.
     */
    public MCForwardEuropeanBSEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed) {
        this(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, false);
    }

    /** @param lowDiscrepancy whether to draw from a Sobol sequence instead of pseudo-random numbers */
    public MCForwardEuropeanBSEngine(final GeneralizedBlackScholesProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean brownianBridge, final boolean antitheticVariate,
            final int requiredSamples, final double requiredTolerance, final int maxSamples, final long seed,
            final boolean lowDiscrepancy) {
        super(process, timeSteps, timeStepsPerYear, brownianBridge, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed, false, lowDiscrepancy);
        this.blackScholesProcess_ = process;
    }

    @Override
    protected MonteCarloModel.PathGeneratorAdapter< Path > pathGenerator() {
        final TimeGrid grid = timeGrid();
        return new MonteCarloModel.PathGeneratorAdapterImpl(
                new PathGenerator<>(blackScholesProcess_, grid, sequenceGenerator(grid), brownianBridge_));
    }

    @Override
    protected PathPricer< Path > pathPricer() {
        final TimeGrid grid = timeGrid();
        return new ForwardEuropeanBSPathPricer(plainVanillaPayoff().optionType(), optionArguments().moneyness,
                grid.closestIndex(process_.time(optionArguments().resetDate)),
                blackScholesProcess_.riskFreeRate().currentLink().discount(grid.back()));
    }

    /**
     * Java port of C++ {@code ForwardEuropeanBSPathPricer}: evaluates the plain-vanilla payoff at the terminal asset
     * price with the forward-set strike {@code S(resetIndex) * moneyness}, discounted by the constant pre-computed
     * factor.
     */
    public static final class ForwardEuropeanBSPathPricer extends PathPricer< Path > {

        private final org.jquantlib.instruments.Option.Type type_;
        private final double moneyness_;
        private final int resetIndex_;
        private final double discount_;

        public ForwardEuropeanBSPathPricer(final org.jquantlib.instruments.Option.Type type, final double moneyness,
                final int resetIndex, final double discount) {
            QL.require(moneyness >= 0.0, "moneyness less than zero not allowed");
            this.type_ = type;
            this.moneyness_ = moneyness;
            this.resetIndex_ = resetIndex;
            this.discount_ = discount;
        }

        @Override
        public Double op(final Path path) {
            final int n = path.length() - 1;
            QL.require(n > 0, "the path cannot be empty");

            final double resetLevel = path.get(resetIndex_);
            final double strike = resetLevel * moneyness_;
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type_, strike);
            return payoff.get(path.back()) * discount_;
        }
    }
}
