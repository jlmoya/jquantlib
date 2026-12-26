package org.jquantlib.testsuite.model.marketmodels;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.statistics.SequenceStatisticsInc;
import org.jquantlib.model.marketmodels.ConstrainedEvolver;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelMultiProduct.CashFlow;
import org.jquantlib.model.marketmodels.MarketModelPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.PathwiseVegasOuterAccountingEngine;
import org.jquantlib.model.marketmodels.ProxyGreekEngine;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.curvestates.LMMCurveState;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateEuler;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateEulerConstrained;
import org.jquantlib.model.marketmodels.models.CTSMMCapletCalibration;
import org.jquantlib.model.marketmodels.models.PiecewiseConstantAbcdVariance;
import org.jquantlib.model.marketmodels.models.PseudoRootFacade;
import org.jquantlib.model.marketmodels.pathwisegreeks.VegaBumpCollection;
import org.jquantlib.model.marketmodels.pathwisegreeks.VolatilityBumpInstrumentJacobian;
import org.jquantlib.model.marketmodels.pathwisegreeks.VolatilityBumpInstrumentJacobian.Cap;
import org.jquantlib.model.marketmodels.pathwisegreeks.VolatilityBumpInstrumentJacobian.Swaption;
import org.jquantlib.model.marketmodels.products.multistep.MarketModelCashRebate;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseCoterminalSwaptionsNumericalDeflated;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseSwap;
import org.junit.Test;

/** C++ market-model constructors take vectors and matrices by value or store copies. */
public class MarketModelInputCopiesTest {

    private static final double[] TIMES = { 1.0, 2.0, 3.0 };
    private static final double[] RATES = { 0.03, 0.04 };

    private static List<Matrix> roots() {
        return List.of(new Matrix(new double[][] { { 0.2 }, { 0.15 } }),
                new Matrix(new double[][] { { 0.0 }, { 0.18 } }));
    }

    private static MarketModel model(final List<Matrix> roots) {
        return new PseudoRootFacade(roots, TIMES, RATES, new double[2]);
    }

    private static LMMCurveState state() {
        final LMMCurveState state = new LMMCurveState(TIMES);
        state.setOnForwardRates(RATES.clone());
        return state;
    }

    @Test
    public void numericalSwaptionLeavesCurveStateUnchanged() {
        final LMMCurveState curve = state();
        final var swaption = new MarketModelPathwiseCoterminalSwaptionsNumericalDeflated(TIMES,
                new double[] { 0.01, 0.02 }, 1e-4);
        final var flows = new MarketModelPathwiseMultiProduct.CashFlow[2][1];
        final int[] counts = new int[2];
        for (int i = 0; i < 2; ++i) {
            flows[i][0] = new MarketModelPathwiseMultiProduct.CashFlow(i, new double[3]);
            swaption.nextTimeStep(curve, counts, flows);
            assertEquals(1, counts[i]);
            assertTrue(flows[i][0].amount[i + 1] > 0.0);
            assertArrayEquals(RATES, curve.forwardRates(), 0.0);
        }
    }

    @Test
    public void facadeCopiesEveryMatrix() {
        final List<Matrix> roots = roots();
        final MarketModel model = model(roots);
        roots.get(0).set(0, 0, 0.6);
        roots.get(1).set(1, 0, 0.7);
        assertEquals(0.2, model.pseudoRoot(0).get(0, 0), 0.0);
        assertEquals(0.18, model.pseudoRoot(1).get(1, 0), 0.0);
    }

    @Test
    public void facadeCopiesCalibrationResults() {
        final LMMCurveState curve = state();
        final List<Matrix> roots = roots();
        final var first = new PiecewiseConstantAbcdVariance(0.0, 0.0, 0.5, 0.2, 0, TIMES);
        final var last = new PiecewiseConstantAbcdVariance(0.0, 0.0, 0.5, 0.2, 1, TIMES);
        final var calibration = new CTSMMCapletCalibration(new EvolutionDescription(TIMES),
                new ExponentialForwardCorrelation(List.of(1.0, 2.0, 3.0)), List.of(first, last),
                new double[] { first.totalVolatility(0), last.totalVolatility(1) }, curve, 0.0) {
            @Override
            protected int calibrationImpl(final int factors, final int iterations, final double tolerance) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Matrix> swapPseudoRoots() {
                return roots;
            }
        };
        final double[] rates = curve.coterminalSwapRates().clone();
        final MarketModel model = new PseudoRootFacade(calibration);
        curve.setOnForwardRates(new double[] { 0.05, 0.06 });
        curve.coterminalSwapRates();
        roots.get(0).set(0, 0, 0.6);
        assertArrayEquals(rates, model.initialRates(), 0.0);
        assertEquals(0.2, model.pseudoRoot(0).get(0, 0), 0.0);
    }

    @Test
    public void rebateUsesOriginalAmounts() {
        final Matrix amounts = new Matrix(new double[][] { { 2.0, 3.0 } });
        final var rebate = new MarketModelCashRebate(new EvolutionDescription(TIMES),
                new double[] { 1.0, 2.0 }, amounts, 1);
        amounts.set(0, 0, 9.0);
        final CashFlow[][] flows = { { new CashFlow() } };
        rebate.nextTimeStep(state(), new int[1], flows);
        assertEquals(2.0, flows[0][0].amount, 0.0);
    }

    @Test
    public void jacobianKeepsInstrumentsForLazyEvaluation() {
        final var bumps = new VegaBumpCollection(model(roots()));
        final var swaptions = new ArrayList<>(List.of(new Swaption(0, 2)));
        final var caps = new ArrayList<>(List.of(new Cap(0, 2, 0.035)));
        final var jacobian = new VolatilityBumpInstrumentJacobian(bumps, swaptions, caps);
        swaptions.clear();
        caps.clear();
        for (int i = 0; i < 2; ++i) {
            assertTrue(jacobian.derivativesVolatility(i)[0] > 0.0);
        }
    }

    private static LogNormalFwdRateEuler evolver(final MarketModel model) {
        return new LogNormalFwdRateEuler(model, new MTBrownianGeneratorFactory(42),
                EvolutionDescription.moneyMarketMeasure(model.evolution()));
    }

    @Test
    public void outerVegasKeepOriginalZeroBumps() {
        final MarketModel model = model(roots());
        final var swap = new MarketModelPathwiseSwap(TIMES, new double[] { 1.0, 1.0 }, RATES);
        final Matrix bump = new Matrix(2, 1);
        final var engine = new PathwiseVegasOuterAccountingEngine(evolver(model), swap, model,
                List.of(List.of(bump), List.of(new Matrix(2, 1))), 1.0);
        bump.set(0, 0, 0.1);
        final double[] means = new double[4];
        engine.multiplePathValues(means, new double[4], 2);
        assertEquals(0.0, means[3], 0.0);
    }

    @Test
    public void proxyKeepsWeightsAndConstraintIndices() {
        final MarketModel model = model(roots());
        final var rebate = new MarketModelCashRebate(model.evolution(), new double[] { 1.0, 2.0 },
                new Matrix(new double[][] { { 2.0, 3.0 } }), 1);
        final var constrained = new LogNormalFwdRateEulerConstrained(model, new MTBrownianGeneratorFactory(42),
                EvolutionDescription.moneyMarketMeasure(model.evolution()));
        final int[] starts = { 0, 1 };
        final int[] ends = { 1, 2 };
        constrained.setConstraintType(starts, ends);
        final ConstrainedEvolver[][] evolvers = { { constrained } };
        final double[][][] weights = { { { 1.0, 0.0 } } };
        final var engine = new ProxyGreekEngine(evolver(model), evolvers, weights, starts, ends, rebate, 1.0);
        weights[0][0][0] = 0.0;
        starts[0] = 2;
        ends[0] = 3;
        evolvers[0][0] = null;
        final var stats = new SequenceStatisticsInc(1);
        final var modified = new SequenceStatisticsInc(1);
        engine.multiplePathValues(stats, new SequenceStatisticsInc[][] { { modified } }, 1);
        assertEquals(2.0, modified.mean().get(0), 0.0);
    }
}
