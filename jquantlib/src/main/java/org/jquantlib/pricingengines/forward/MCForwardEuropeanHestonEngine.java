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
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.time.TimeGrid;

/** Monte Carlo engine for forward-starting European options on a {@link HestonProcess}. */
public class MCForwardEuropeanHestonEngine extends MCForwardVanillaEngine< MultiPath > {

    protected final HestonProcess hestonProcess_;

    /** Without control variate, the default of C++. */
    public MCForwardEuropeanHestonEngine(final HestonProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed) {
        this(process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples, requiredTolerance, maxSamples,
                seed, false);
    }

    /**
     * Pass {@link McSimulation#NULL_SAMPLES} or {@link McSimulation#NULL_TOLERANCE} for the numbers that are not given.
     */
    public MCForwardEuropeanHestonEngine(final HestonProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed, final boolean controlVariate) {
        this(process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples, requiredTolerance, maxSamples,
                seed, controlVariate, false);
    }

    /** @param lowDiscrepancy whether to draw from a Sobol sequence instead of pseudo-random numbers */
    public MCForwardEuropeanHestonEngine(final HestonProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed, final boolean controlVariate, final boolean lowDiscrepancy) {
        super(process, timeSteps, timeStepsPerYear, false, antitheticVariate, requiredSamples, requiredTolerance,
                maxSamples, seed, controlVariate, lowDiscrepancy);
        this.hestonProcess_ = process;
    }

    @Override
    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator() {
        final TimeGrid grid = timeGrid();
        return new MonteCarloModel.MultiPathGeneratorAdapterImpl(
                new MultiPathGenerator<>(process_, grid, sequenceGenerator(grid), brownianBridge_));
    }

    @Override
    protected PathPricer< MultiPath > pathPricer() {
        return pathPricer(timeGrid().closestIndex(process_.time(optionArguments().resetDate)));
    }

    /**
     * The control variate is the vanilla option from today to the expiry: the same pricer, struck at the first point
     * of the grid. It works well if the reset is soon.
     */
    @Override
    protected PathPricer< MultiPath > controlPathPricer() {
        return pathPricer(0);
    }

    private PathPricer< MultiPath > pathPricer(final int resetIndex) {
        return new ForwardEuropeanHestonPathPricer(plainVanillaPayoff().optionType(), optionArguments().moneyness,
                resetIndex, hestonProcess_.riskFreeRate().currentLink().discount(timeGrid().back()));
    }

    @Override
    protected PricingEngine controlPricingEngine() {
        return new AnalyticHestonEngine(new HestonModel(hestonProcess_));
    }

    /**
     * Java port of C++ {@code ForwardEuropeanHestonPathPricer}: evaluates the plain-vanilla payoff at the terminal
     * asset price (sub-path 0 of the multi-path) with the forward-set strike {@code S(resetIndex) * moneyness},
     * discounted by the constant pre-computed factor.
     */
    public static final class ForwardEuropeanHestonPathPricer extends PathPricer< MultiPath > {

        private final org.jquantlib.instruments.Option.Type type_;
        private final double moneyness_;
        private final int resetIndex_;
        private final double discount_;

        public ForwardEuropeanHestonPathPricer(final org.jquantlib.instruments.Option.Type type, final double moneyness,
                final int resetIndex, final double discount) {
            QL.require(moneyness >= 0.0, "moneyness less than zero not allowed");
            this.type_ = type;
            this.moneyness_ = moneyness;
            this.resetIndex_ = resetIndex;
            this.discount_ = discount;
        }

        @Override
        public Double op(final MultiPath multiPath) {
            final Path path = multiPath.get(0);
            final int n = multiPath.pathSize();
            QL.require(n > 0, "the path cannot be empty");

            final double resetLevel = path.get(resetIndex_);
            final double strike = resetLevel * moneyness_;
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type_, strike);
            return payoff.get(path.back()) * discount_;
        }
    }
}
