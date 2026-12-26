/*
 This source code is released under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.marketmodels.callability;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.methods.montecarlo.NodeData;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.callability.CollectNodeData;
import org.jquantlib.model.marketmodels.callability.LongstaffSchwartzExerciseStrategy;
import org.jquantlib.model.marketmodels.callability.NothingExerciseValue;
import org.jquantlib.model.marketmodels.callability.SwapForwardBasisSystem;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRatePc;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepSwap;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

public class SwapForwardBasisTest {

    /** The second-to-last exercise has six values even when the reported number of functions is ten. */
    @Test
    public void exerciseAtEveryFixing() {
        final JSONObject expected = (JSONObject) ReferenceReader.load("models/marketmodels/swap_forward_basis")
                .getCase("all fixings").expectedRaw();
        final double[] rates = { 0.5, 1.0, 1.5, 2.0 };
        final double[] exercises = { 0.5, 1.0, 1.5 };
        final double[] accruals = { 0.5, 0.5, 0.5 };
        final MultiStepSwap swap = new MultiStepSwap(rates, accruals, accruals,
                new double[] { 1.0, 1.5, 2.0 }, 0.04, false);
        final SwapForwardBasisSystem basis = new SwapForwardBasisSystem(rates, exercises);
        final NothingExerciseValue rebate = new NothingExerciseValue(rates);
        final NothingExerciseValue control = new NothingExerciseValue(rates);
        final EvolutionDescription evolution = new EvolutionDescription(rates, exercises);
        final int[] numeraires = EvolutionDescription.moneyMarketMeasure(evolution);
        final ExponentialForwardCorrelation correlation = new ExponentialForwardCorrelation(
                Arrays.stream(rates).boxed().toList(), 0.5, 0.2, 1.0);
        final FlatVol model = new FlatVol(new double[] { 0.2, 0.2, 0.2 }, correlation, evolution,
                3, new double[] { 0.03, 0.04, 0.05 }, new double[3]);
        final LogNormalFwdRatePc evolver = new LogNormalFwdRatePc(model, new MTBrownianGeneratorFactory(42),
                numeraires);
        final List<List<NodeData>> data = CollectNodeData.collect(evolver, swap, basis, rebate, control, 1);
        final ReferenceCheck check = new ReferenceCheck();
        final List<double[]> coefficients = new ArrayList<>();
        assertEquals(exercises.length + 1, data.size());
        for ( int i = 0; i < exercises.length; ++i ) {
            assertEquals(expected.getJSONArray("functions").getInt(i), basis.numberOfFunctions()[i]);
            assertEquals(expected.getJSONArray("data").getInt(i), basis.numberOfData()[i]);
            final double[] values = data.get(i + 1).get(0).values;
            check.values("exercise " + i, expected.getJSONArray("values").getJSONArray(i), () -> values);
            coefficients.add(values.clone());
        }
        check.assertNoDifference();

        // Use the collected rows as coefficients and reverse the constant term at the penultimate fixing.
        coefficients.get(1)[0] = -1.0;
        final LongstaffSchwartzExerciseStrategy strategy = new LongstaffSchwartzExerciseStrategy(basis, coefficients,
                evolution, numeraires, rebate, control);
        strategy.reset();
        evolver.startNewPath();
        for ( int i = 0; i < exercises.length; ++i ) {
            evolver.advanceStep();
            strategy.nextStep(evolver.currentState());
            assertEquals(expected.getJSONArray("decisions").getBoolean(i), strategy.exercise(evolver.currentState()));
        }
    }
}
