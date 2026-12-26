/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.marketmodels;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.statistics.SequenceStatisticsInc;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.PathwiseAccountingEngine;
import org.jquantlib.model.marketmodels.PathwiseVegasAccountingEngine;
import org.jquantlib.model.marketmodels.PathwiseVegasOuterAccountingEngine;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.callability.SwapRateTrigger;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.correlations.TimeHomogeneousForwardCorrelation;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateEuler;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.products.pathwise.CallSpecifiedPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseCashRebate;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseCoterminalSwaptionsDeflated;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseCoterminalSwaptionsNumericalDeflated;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseInverseFloater;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseMultiCaplet;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseMultiDeflatedCap;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseMultiDeflatedCaplet;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseSwap;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The three pathwise accounting engines and every pathwise product against
 * {@code migration-harness/cpp/probes/models/marketmodels/pathwise_accounting_probe.cpp}. The comparisons with bumped
 * and analytic greeks of the C++ test suite are in {@link MarketModelTest}.
 */
public class PathwiseAccountingEngineTest {

    private static final int RATES = 4;
    private static final int FACTORS = 2;
    private static final int PATHS = 64;
    private static final double[] RATE_TIMES = { 0.5, 1.0, 1.5, 2.0, 2.5 };
    private static final double[] PAYMENT_TIMES = { 1.0, 1.5, 2.0, 2.5 };
    private static final double[] EXERCISE_TIMES = { 0.5, 1.0, 1.5, 2.0 };
    private static final double[] ACCRUALS = { 0.5, 0.5, 0.5, 0.5 };
    private static final double[] STRIKES = { 0.03, 0.035, 0.04, 0.045 };
    private static final EvolutionDescription EVOLUTION = new EvolutionDescription(RATE_TIMES, EXERCISE_TIMES);

    @Test
    public void testEnginesMatchCpp() {
        final MarketModel model = new FlatVol(new double[] { 0.30, 0.25, 0.22, 0.20 },
                new TimeHomogeneousForwardCorrelation(
                        ExponentialForwardCorrelation.exponentialCorrelations(RATE_TIMES, 0.5, 0.2, 1.0, 0.0),
                        Arrays.stream(RATE_TIMES).boxed().toList()),
                EVOLUTION, FACTORS, new double[] { 0.03, 0.036, 0.042, 0.048 }, new double[RATES]);
        final int[] numeraires = EvolutionDescription.moneyMarketMeasure(EVOLUTION);
        final List<List<Matrix>> vegaBumps = vegaBumps(model);

        final ReferenceReader reference = ReferenceReader.load("models/marketmodels/pathwise_accounting");
        for (final String name : reference.caseNames()) {
            final MarketModelPathwiseMultiProduct product = product(name);
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();

            final SequenceStatisticsInc stats = new SequenceStatisticsInc(product.numberOfProducts() * (RATES + 1));
            new PathwiseAccountingEngine(evolver(model, numeraires), product, model, 0.985)
                    .multiplePathValues(stats, PATHS);
            check(name, expected, "deltas", stats.mean());
            check(name, expected, "delta_errors", stats.errorEstimate());

            final int size = product.numberOfProducts() * (1 + RATES + vegaBumps.get(0).size());
            final double[] means = new double[size];
            final double[] errors = new double[size];
            new PathwiseVegasAccountingEngine(evolver(model, numeraires), product, model, vegaBumps, 0.985)
                    .multiplePathValues(means, errors, PATHS);
            check(name, expected, "vegas", new Array(means));
            check(name, expected, "vega_errors", new Array(errors));

            new PathwiseVegasOuterAccountingEngine(evolver(model, numeraires), product, model, vegaBumps, 0.985)
                    .multiplePathValues(means, errors, PATHS);
            check(name, expected, "outer_vegas", new Array(means));
            check(name, expected, "outer_vega_errors", new Array(errors));
        }
    }

    private static LogNormalFwdRateEuler evolver(final MarketModel model, final int[] numeraires) {
        return new LogNormalFwdRateEuler(model, new MTBrownianGeneratorFactory(42), numeraires);
    }

    private static List<List<Matrix>> vegaBumps(final MarketModel model) {
        final List<List<Matrix>> bumps = new ArrayList<>();
        for (int step = 0; step < RATES; step++) {
            final Matrix single = new Matrix(RATES, FACTORS);
            for (int f = 0; f < FACTORS; f++) {
                single.set(RATES - 1, f, 0.01 * (step + f + 1.0));
            }
            bumps.add(List.of(model.pseudoRoot(step).mul(0.01), single));
        }
        return bumps;
    }

    private static MarketModelPathwiseMultiProduct product(final String name) {
        final MarketModelPathwiseSwap swap = new MarketModelPathwiseSwap(RATE_TIMES, ACCRUALS, STRIKES, -1.0);
        final SwapRateTrigger trigger =
                new SwapRateTrigger(RATE_TIMES, new double[] { 0.042, 0.042, 0.042, 0.042 }, EXERCISE_TIMES);
        return switch (name) {
            case "caplets" -> new MarketModelPathwiseMultiCaplet(RATE_TIMES, ACCRUALS, PAYMENT_TIMES, STRIKES);
            case "deflated caplets" ->
                new MarketModelPathwiseMultiDeflatedCaplet(RATE_TIMES, ACCRUALS, PAYMENT_TIMES, STRIKES);
            case "deflated caps" -> new MarketModelPathwiseMultiDeflatedCap(RATE_TIMES, ACCRUALS, PAYMENT_TIMES, 0.04,
                    new MarketModelPathwiseMultiDeflatedCap.StartAndEnd[] {
                            new MarketModelPathwiseMultiDeflatedCap.StartAndEnd(0, 2),
                            new MarketModelPathwiseMultiDeflatedCap.StartAndEnd(1, 4) });
            case "swaps" -> swap;
            case "callable swaps" -> new CallSpecifiedPathwiseMultiProduct(swap, trigger);
            case "callable swaps with rebate" -> new CallSpecifiedPathwiseMultiProduct(swap, trigger,
                    new MarketModelPathwiseCashRebate(EVOLUTION, EXERCISE_TIMES,
                            new Matrix(new double[][] { { 0.001, 0.0012, 0.0014, 0.0016 } }), 1));
            case "swaptions" -> new MarketModelPathwiseCoterminalSwaptionsDeflated(RATE_TIMES, STRIKES);
            case "numerical swaptions" ->
                new MarketModelPathwiseCoterminalSwaptionsNumericalDeflated(RATE_TIMES, STRIKES, 1.0e-4);
            case "inverse floater" -> new MarketModelPathwiseInverseFloater(RATE_TIMES, ACCRUALS, ACCRUALS, STRIKES,
                    new double[] { 1.0, 1.0, 1.0, 1.0 }, new double[] { 0.001, 0.001, 0.001, 0.001 }, PAYMENT_TIMES,
                    true);
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static void check(final String name, final JSONObject reference, final String key,
            final Array actual) {
        final JSONArray expected = reference.getJSONArray(key);
        assertEquals(name + ", " + key, expected.length(), actual.size());
        for (int i = 0; i < actual.size(); i++) {
            final double value = expected.getDouble(i);
            assertEquals(name + ", " + key + " " + i, value, actual.get(i), Math.max(1e-14, 1e-12 * Math.abs(value)));
        }
    }
}
