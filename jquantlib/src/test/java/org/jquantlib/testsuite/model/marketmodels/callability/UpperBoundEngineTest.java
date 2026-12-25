/*
 Copyright (C) 2026 Jose Moya. JQuantLib migration Phase 3k B.14.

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
 */

package org.jquantlib.testsuite.model.marketmodels.callability;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelEvolver;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.callability.BermudanSwaptionExerciseValue;
import org.jquantlib.model.marketmodels.callability.MarketModelExerciseValue;
import org.jquantlib.model.marketmodels.callability.NothingExerciseValue;
import org.jquantlib.model.marketmodels.callability.SwapRateTrigger;
import org.jquantlib.model.marketmodels.callability.UpperBoundEngine;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.correlations.TimeHomogeneousForwardCorrelation;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRatePc;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepSwap;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link UpperBoundEngine} against
 * {@code migration-harness/cpp/probes/models/marketmodels/upper_bound_rebate_probe.cpp}. The upper bounds of the
 * callable swaps in the C++ test suite are compared in {@code MarketModelTest}; there the rebate is always zero.
 */
public class UpperBoundEngineTest {

    @Test
    public void testUpperBoundWithRebate() {
        final ReferenceReader reference = ReferenceReader.load("models/marketmodels/upper_bound_rebate");
        final int n = 5;
        final double[] rateTimes = { 0.5, 1.0, 1.5, 2.0, 2.5, 3.0 };
        final double[] exerciseTimes = Arrays.copyOf(rateTimes, n);
        final double[] paymentTimes = Arrays.copyOfRange(rateTimes, 1, n + 1);
        final double[] accruals = filled(n, 0.5);
        final double[] forwards = { 0.03, 0.035, 0.04, 0.045, 0.05 };

        final MultiStepSwap swap = new MultiStepSwap(rateTimes, accruals, accruals, paymentTimes, 0.04, false);
        final SwapRateTrigger strategy = new SwapRateTrigger(rateTimes, filled(n, 0.04), exerciseTimes);
        final Payoff[] payoffs = new Payoff[n];
        Arrays.fill(payoffs, new PlainVanillaPayoff(Option.Type.Call, 0.04));
        final MarketModelExerciseValue nothing = new NothingExerciseValue(rateTimes);
        final MarketModelExerciseValue payerValue = new BermudanSwaptionExerciseValue(rateTimes, payoffs);

        final EvolutionDescription evolution = new EvolutionDescription(rateTimes, exerciseTimes);
        final int[] numeraires = EvolutionDescription.moneyMarketMeasure(evolution);
        final MarketModel model = new FlatVol(filled(n, 0.2),
                new TimeHomogeneousForwardCorrelation(
                        ExponentialForwardCorrelation.exponentialCorrelations(rateTimes, 0.5, 0.2, 1.0, 0.0),
                        Arrays.stream(rateTimes).boxed().toList()),
                evolution, n, forwards, filled(n, 0.0));

        for (final String name : reference.caseNames()) {
            final MarketModelExerciseValue hedgeRebate = "no rebate".equals(name) ? nothing : payerValue;
            final MarketModelExerciseValue rebate = "rebate".equals(name) ? payerValue : nothing;
            final MarketModelEvolver evolver = new LogNormalFwdRatePc(model,
                    new SobolBrownianGeneratorFactory(SobolBrownianGenerator.Ordering.Diagonal, 42), numeraires, 0);
            final List<MarketModelEvolver> innerEvolvers = new ArrayList<>();
            for (int s = 0; s < n; ++s) {
                innerEvolvers.add(
                        new LogNormalFwdRatePc(model, new MTBrownianGeneratorFactory(42 + s), numeraires, s));
            }
            final UpperBoundEngine engine = new UpperBoundEngine(evolver, innerEvolvers, swap, rebate, swap,
                    hedgeRebate, strategy, 0.95);
            final Statistics stats = new Statistics();
            engine.multiplePathValues(stats, 63, 64);

            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final double mean = expected.getDouble("mean");
            assertEquals(name, mean, stats.mean(), 1e-12 * Math.abs(mean));
            final double error = expected.getDouble("error_estimate");
            assertEquals(name + ", error estimate", error, stats.errorEstimate(), 1e-12 * error);
        }
    }

    private static double[] filled(final int n, final double value) {
        final double[] result = new double[n];
        Arrays.fill(result, value);
        return result;
    }
}
