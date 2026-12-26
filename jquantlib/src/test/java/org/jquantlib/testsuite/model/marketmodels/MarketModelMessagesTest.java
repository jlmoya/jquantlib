/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.marketmodels;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;
import java.util.stream.Stream;

import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.marketmodels.CurveState;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.ForwardForwardMappings;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelDifferences;
import org.jquantlib.model.marketmodels.MarketModelMultiProduct;
import org.jquantlib.model.marketmodels.MarketModelPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.PiecewiseConstantCorrelation;
import org.jquantlib.model.marketmodels.SwapForwardMappings;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.callability.NothingExerciseValue;
import org.jquantlib.model.marketmodels.callability.SwapRateTrigger;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.correlations.TimeHomogeneousForwardCorrelation;
import org.jquantlib.model.marketmodels.curvestates.LMMCurveState;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateIpc;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateiBalland;
import org.jquantlib.model.marketmodels.models.CTSMMCapletCalibration;
import org.jquantlib.model.marketmodels.models.CotSwapToFwdAdapter;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.models.FwdPeriodAdapter;
import org.jquantlib.model.marketmodels.models.FwdToCotSwapAdapter;
import org.jquantlib.model.marketmodels.models.PiecewiseConstantAbcdVariance;
import org.jquantlib.model.marketmodels.models.PiecewiseConstantVariance;
import org.jquantlib.model.marketmodels.models.PseudoRootFacade;
import org.jquantlib.model.marketmodels.models.VolatilityInterpolationSpecifierAbcd;
import org.jquantlib.model.marketmodels.pathwisegreeks.RatePseudoRootJacobianAllElements;
import org.jquantlib.model.marketmodels.pathwisegreeks.VegaBumpCluster;
import org.jquantlib.model.marketmodels.products.multistep.CallSpecifiedMultiProduct;
import org.jquantlib.model.marketmodels.products.multistep.ExerciseAdapter;
import org.jquantlib.model.marketmodels.products.multistep.MarketModelCashRebate;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepCoinitialSwaps;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepCoterminalSwaps;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepCoterminalSwaptions;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepForwards;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepInverseFloater;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepNothing;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepOptionlets;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepPeriodCapletSwaptions;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepRatchet;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepSwap;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepSwaption;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepTarn;
import org.jquantlib.model.marketmodels.products.pathwise.CallSpecifiedPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseInverseFloater;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseMultiDeflatedCap;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseMultiDeflatedCap.StartAndEnd;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseSwap;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * What the market models say when they refuse their arguments, the differences of two models and the copies of
 * products, against C++. Reference:
 * {@code migration-harness/cpp/probes/models/marketmodels/market_model_messages_probe.cpp}.
 */
public class MarketModelMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("models/marketmodels/market_model_messages");
    private static final double[] RATE_TIMES = {0.5, 1.0, 1.5, 2.0, 2.5};
    private static final double[] PAYMENTS = {1.0, 1.5, 2.0, 2.5};
    private static final StrikedTypePayoff CALL = new PlainVanillaPayoff(Option.Type.Call, 0.04);

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] times(final double... times) {
        return times;
    }

    private static List<Double> list(final double... values) {
        return DoubleStream.of(values).boxed().collect(Collectors.toList());
    }

    private static double[] all(final int n, final double value) {
        final double[] values = new double[n];
        Arrays.fill(values, value);
        return values;
    }

    private static PiecewiseConstantCorrelation correlation(final double... rateTimes) {
        return new ExponentialForwardCorrelation(list(rateTimes), 0.5, 0.2);
    }

    private static MarketModel flat(final double vol) {
        return flat(vol, all(4, 0.01), times());
    }

    private static MarketModel flat(final double vol, final double[] displacements, final double[] evolutionTimes,
            final double... rates) {
        return new FlatVol(all(4, vol), correlation(RATE_TIMES), new EvolutionDescription(RATE_TIMES, evolutionTimes), 4,
                rates.length == 0 ? times(0.03, 0.035, 0.04, 0.045) : rates, displacements);
    }

    private static List<PiecewiseConstantVariance> variances(final double... rateTimes) {
        final List<PiecewiseConstantVariance> variances = new ArrayList<>();
        for ( int i = 0; i + 1 < rateTimes.length; ++i ) {
            variances.add(new PiecewiseConstantAbcdVariance(0.02, 0.1, 0.5, 0.1, i, rateTimes));
        }
        return variances;
    }

    private static LMMCurveState curve(final double... rateTimes) {
        final LMMCurveState curve = new LMMCurveState(rateTimes);
        curve.setOnForwardRates(all(rateTimes.length - 1, 0.04));
        return curve;
    }

    private static double[] numbers(final Matrix m) {
        final double[] numbers = new double[m.rows() * m.columns()];
        for ( int i = 0; i < numbers.length; ++i ) {
            numbers[i] = m.get(i / m.columns(), i % m.columns());
        }
        return numbers;
    }

    @Test
    public void evolutionsAndCurves() {
        refused("evolution, last time", () -> new EvolutionDescription(RATE_TIMES, times(0.5, 2.25)));
        refused("evolution, no rate times", () -> new EvolutionDescription(times(), times(0.5)));
        refused("evolution, one rate time", () -> new EvolutionDescription(times(0.5)));
        refused("evolution, expired numeraire", () -> EvolutionDescription
                .checkCompatibility(new EvolutionDescription(RATE_TIMES), new int[] {0, 0, 2, 3}));
        final List<Double> rateTimes = list(RATE_TIMES);
        refused("correlation, times",
                () -> new ExponentialForwardCorrelation(rateTimes, 0.5, 0.2, 1.0, list(0.5, 1.0)));
        refused("correlation, last time",
                () -> new ExponentialForwardCorrelation(rateTimes, 0.5, 0.2, 0.5, list(0.5, 3.0)));
        refused("correlation, starts at zero", () -> correlation(0.0, 1.0, 2.0));
        refused("correlation, not increasing", () -> correlation(0.5, 1.0, 1.0));
        refused("homogeneous correlation, starts at zero",
                () -> new TimeHomogeneousForwardCorrelation(new Matrix(2, 2).fill(1.0), list(0.0, 1.0, 2.0)));
        refused("trigger, sizes", () -> new SwapRateTrigger(RATE_TIMES, times(0.01), times(0.5, 1.0)));
        final LMMCurveState curve = curve(RATE_TIMES);
        refused("forward mappings, jacobian", () -> ForwardForwardMappings.forwardForwardJacobian(curve, 2, 2));
        refused("forward mappings, y matrix",
                () -> ForwardForwardMappings.yMatrix(curve, all(4, 0.0), all(2, 0.0), 2, 2));
        refused("forward mappings, curve", () -> ForwardForwardMappings.restrictCurveState(curve, 2, 2));
        refused("swaption volatility", () -> SwapForwardMappings.swaptionImpliedVolatility(flat(0.2), 2, 2));
        check.assertNoDifference();
    }

    @Test
    public void models() {
        refused("market model, covariance", () -> flat(0.2).covariance(4));
        refused("market model, total covariance", () -> flat(0.2).totalCovariance(5));
        final double[] other = {0.01, 0.01, 0.02, 0.01};
        final double[] jump = {0.5, 1.5, 2.0};
        final double[] same = all(4, 0.01);
        refused("from swaps, displacement", () -> new CotSwapToFwdAdapter(flat(0.2, other, times())));
        refused("from swaps, skipped time", () -> new CotSwapToFwdAdapter(flat(0.2, same, jump)));
        refused("to swaps, displacement", () -> new FwdToCotSwapAdapter(flat(0.2, other, times())));
        refused("to swaps, skipped time", () -> new FwdToCotSwapAdapter(flat(0.2, same, jump)));
        refused("flat volatility, bounds", () -> FlatVol.flatVolCovariance(2.0, 1.0, 3.0, 3.0, 0.2, 0.2));
        refused("period adapter, period", () -> new FwdPeriodAdapter(flat(0.2), 0, 0, times()));
        refused("period adapter, offset", () -> new FwdPeriodAdapter(flat(0.2), 2, 2, times()));
        refused("period adapter, displacements", () -> new FwdPeriodAdapter(flat(0.2), 2, 0, all(3, 0.01)));

        final List<Matrix> roots = Collections.nCopies(3, new Matrix(4, 4).fill(0.1));
        refused("facade, one rate time", () -> new PseudoRootFacade(roots, times(0.5), all(4, 0.04), all(4, 0.0)));
        refused("facade, steps", () -> new PseudoRootFacade(roots, RATE_TIMES, all(4, 0.04), all(4, 0.0)));

        final double[] bigTimes = {0.5, 1.5, 2.5};
        final List<PiecewiseConstantAbcdVariance> big = Arrays.asList(
                new PiecewiseConstantAbcdVariance(0.02, 0.1, 0.5, 0.1, 0, bigTimes),
                new PiecewiseConstantAbcdVariance(0.02, 0.1, 0.5, 0.1, 1, bigTimes));
        refused("interpolated volatility, sizes",
                () -> new VolatilityInterpolationSpecifierAbcd(1, 0, big, RATE_TIMES, 0.2));
        refused("interpolated volatility, times", () -> new VolatilityInterpolationSpecifierAbcd(2, 1, big,
                times(0.25, 0.5, 1.0, 1.75, 2.0, 2.5), 0.2));
        refused("interpolated volatility, scales",
                () -> new VolatilityInterpolationSpecifierAbcd(2, 0, big, RATE_TIMES, 0.2)
                        .setScalingFactors(all(3, 1.0)));

        refused("jacobian, columns", () -> new RatePseudoRootJacobianAllElements(new Matrix(4, 2).fill(0.1), 1, 1,
                all(4, 0.5), all(4, 0.0)).getBumps(all(4, 0.04), all(5, 1.0), all(4, 0.04), all(2, 0.0),
                        Collections.nCopies(4, new Matrix(4, 3))));
        refused("vega cluster, factors", () -> new VegaBumpCluster(1, 1, 0, 1, 0, 1));
        refused("vega cluster, rates", () -> new VegaBumpCluster(0, 1, 1, 1, 0, 1));
        refused("vega cluster, steps", () -> new VegaBumpCluster(0, 1, 0, 1, 1, 1));

        final int[] spot = {0, 1, 2, 3};
        final MTBrownianGeneratorFactory factory = new MTBrownianGeneratorFactory(42);
        refused("balland evolver", () -> new LogNormalFwdRateiBalland(flat(0.2), factory, spot));
        refused("predictor-corrector evolver", () -> new LogNormalFwdRateIpc(flat(0.2), factory, spot));
        check.assertNoDifference();
    }

    private static double[] volatilities() {
        final List<PiecewiseConstantVariance> variances = variances(RATE_TIMES);
        final double[] volatilities = new double[variances.size()];
        for ( int i = 0; i < volatilities.length; ++i ) {
            volatilities[i] = variances.get(i).totalVolatility(i);
        }
        return volatilities;
    }

    private static final class Calibration extends CTSMMCapletCalibration {

        Calibration() {
            super(new EvolutionDescription(RATE_TIMES), correlation(RATE_TIMES), variances(RATE_TIMES), volatilities(),
                    curve(RATE_TIMES), 0.0);
        }

        @Override
        protected int calibrationImpl(final int numberOfFactors, final int innerMaxIterations,
                final double innerTolerance) {
            final MarketModel model = flat(0.2);
            swapCovariancePseudoRoots_.clear();
            for ( int i = 0; i < model.numberOfSteps(); ++i ) {
                swapCovariancePseudoRoots_.add(model.pseudoRoot(i));
            }
            return 0;
        }
    }

    /** A total volatility of 20% for the last rate, without rounding. */
    private static final class LastVariance extends PiecewiseConstantVariance {

        @Override
        public double[] variances() {
            return times(0.0, 0.0, 0.0, 2.0 * (0.2 * 0.2));
        }

        @Override
        public double[] volatilities() {
            return variances();
        }

        @Override
        public double[] rateTimes() {
            return RATE_TIMES;
        }
    }

    @Test
    public void capletCalibrations() {
        final double[] fewer = {0.5, 1.0, 1.5, 2.0};
        final double[] jump = {0.5, 1.5, 2.0};
        final double[] vols = all(4, 0.2);
        final EvolutionDescription evolution = new EvolutionDescription(RATE_TIMES);
        final PiecewiseConstantCorrelation corr = correlation(RATE_TIMES);
        final LMMCurveState curve = curve(RATE_TIMES);
        final List<PiecewiseConstantVariance> variances = variances(RATE_TIMES);
        refused("caplets, correlation times", () -> CTSMMCapletCalibration.performChecks(evolution, correlation(fewer),
                variances, vols, curve));
        refused("caplets, curve times", () -> CTSMMCapletCalibration.performChecks(evolution, corr, variances, vols,
                curve(0.5, 1.0, 1.5, 2.0, 3.0)));
        refused("caplets, swap variances", () -> CTSMMCapletCalibration.performChecks(evolution, corr,
                variances(fewer), vols, curve));
        refused("caplets, correlation rates", () -> CTSMMCapletCalibration.performChecks(evolution,
                new ExponentialForwardCorrelation(list(fewer), 0.5, 0.2, 0.5, list(fewer)), variances, vols, curve));
        refused("caplets, volatilities", () -> CTSMMCapletCalibration.performChecks(evolution, corr, variances,
                all(3, 0.2), curve));
        refused("caplets, evolution times", () -> CTSMMCapletCalibration.performChecks(
                new EvolutionDescription(RATE_TIMES, jump),
                new ExponentialForwardCorrelation(list(RATE_TIMES), 0.5, 0.2, 0.5, list(jump)), variances, vols,
                curve));
        final List<PiecewiseConstantVariance> simple = new ArrayList<>(variances);
        simple.set(3, new LastVariance());
        refused("caplets, last volatility", () -> CTSMMCapletCalibration.performChecks(evolution, corr, simple,
                times(0.2, 0.2, 0.2, 0.17), curve));
        refused("caplets, last volatility 1e-13", () -> CTSMMCapletCalibration.performChecks(evolution, corr, simple,
                times(0.2, 0.2, 0.2, 0.2 + 1.0e-13), curve));
        assertEquals("no error", expected("caplets, last volatility 1e-15"));
        CTSMMCapletCalibration.performChecks(evolution, corr, simple, times(0.2, 0.2, 0.2, 0.2 + 1.0e-15), curve);

        final Calibration calibration = new Calibration();
        // Java starts uncalibrated. The C++ fixture sets the same state before querying the root.
        assertEquals("not successfully calibrated yet", expected("caplets, not calibrated"));
        refused("caplets, not calibrated", () -> calibration.swapPseudoRoot(0));
        calibration.calibrate(4, 1, 1.0);
        refused("caplets, pseudo root", () -> calibration.swapPseudoRoot(4));
        check.values("caplets, errors", expected("caplets, errors"), 1.0e-12,
                () -> times(calibration.capletRmsError(), calibration.capletMaxError(),
                        calibration.swaptionRmsError(), calibration.swaptionMaxError()));
        check.assertNoDifference();
    }

    @Test
    public void products() {
        for ( int k = 0; k < 6; ++k ) {
            final double[][] a = new double[6][];
            for ( int i = 0; i < 6; ++i ) {
                a[i] = i == 5 ? PAYMENTS.clone() : all(4, 0.5);
            }
            a[k] = Arrays.copyOf(a[k], 3);
            refused("inverse floater " + k,
                    () -> new MultiStepInverseFloater(RATE_TIMES, a[0], a[1], a[2], a[3], a[4], a[5], true));
            refused("pathwise inverse floater " + k,
                    () -> new MarketModelPathwiseInverseFloater(RATE_TIMES, a[0], a[1], a[2], a[3], a[4], a[5], true));
        }
        refused("period swaptions, offset", () -> periodSwaptions(2, 2, 2, 2, 2, 2));
        refused("period swaptions, no rates", () -> periodSwaptions(2, 2, 2, 2, 5, 0));
        refused("period swaptions, option times", () -> periodSwaptions(3, 2, 2, 2, 2, 0));
        refused("period swaptions, option payoffs", () -> periodSwaptions(2, 2, 3, 2, 2, 0));
        refused("period swaptions, swaption times", () -> periodSwaptions(2, 3, 2, 2, 2, 0));
        refused("period swaptions, swaption payoffs", () -> periodSwaptions(2, 2, 2, 3, 2, 0));
        refused("swaption, start", () -> new MultiStepSwaption(RATE_TIMES, 2, 2, CALL));
        refused("swaption, end", () -> new MultiStepSwaption(RATE_TIMES, 2, 5, CALL));
        refused("pathwise cap, start", () -> cap(new StartAndEnd(0, 2), new StartAndEnd(3, 2)));
        refused("pathwise cap, end", () -> cap(new StartAndEnd(0, 2), new StartAndEnd(1, 5)));
        refused("cash rebate, numeraires", () -> new MarketModelCashRebate(new EvolutionDescription(RATE_TIMES),
                PAYMENTS, new Matrix(1, 4), 1).suggestedNumeraires());
        check.assertNoDifference();
    }

    private static StrikedTypePayoff[] calls(final int n) {
        return Collections.nCopies(n, CALL).toArray(new StrikedTypePayoff[0]);
    }

    private static MultiStepPeriodCapletSwaptions periodSwaptions(final int optionTimes, final int swaptionTimes,
            final int options, final int swaptions, final int period, final int offset) {
        final double[] t = {1.5, 2.5, 3.5};
        return new MultiStepPeriodCapletSwaptions(RATE_TIMES, Arrays.copyOf(t, optionTimes),
                Arrays.copyOf(t, swaptionTimes), calls(options), calls(swaptions), period, offset);
    }

    private static MarketModelPathwiseMultiDeflatedCap cap(final StartAndEnd... ranges) {
        return new MarketModelPathwiseMultiDeflatedCap(RATE_TIMES, all(4, 0.5), PAYMENTS, 0.03, ranges);
    }

    @Test
    public void differencesOfModels() {
        final MarketModel one = flat(0.3);
        final MarketModel two = flat(0.2);
        check.values("total", expected("differences, total"), 1.0e-12,
                () -> MarketModelDifferences.rateVolDifferences(one, two));
        check.values("instantaneous", expected("differences, instantaneous"), 1.0e-12,
                () -> MarketModelDifferences.rateInstVolDifferences(one, two, 2));
        final MarketModel rates = flat(0.2, all(4, 0.01), times(), all(4, 0.05));
        final MarketModel times = flat(0.2, all(4, 0.01), times(0.5, 1.0));
        refused("differences, total, rates", () -> MarketModelDifferences.rateVolDifferences(one, rates));
        refused("differences, total, times", () -> MarketModelDifferences.rateVolDifferences(one, times));
        refused("differences, instantaneous, rates",
                () -> MarketModelDifferences.rateInstVolDifferences(one, rates, 2));
        refused("differences, instantaneous, times",
                () -> MarketModelDifferences.rateInstVolDifferences(one, times, 2));
        refused("differences, instantaneous, index",
                () -> MarketModelDifferences.rateInstVolDifferences(one, two, 4));
        check.assertNoDifference();
    }

    /** C++ does not set the sum of the displacements back to zero between two rates. */
    @Test
    public void periodAdapter() {
        final Map<?, ?> cpp = ((JSONObject) expected("period adapter")).toMap();
        final FwdPeriodAdapter adapter = new FwdPeriodAdapter(flat(0.2, times(0.01, 0.02, 0.03, 0.05), times()), 2, 0,
                times());
        check.values("displacements", new JSONArray((List<?>) cpp.get("displacements")), 1.0e-12,
                adapter::displacements);
        check.values("rates", new JSONArray((List<?>) cpp.get("rates")), 1.0e-12, adapter::initialRates);
        check.values("root", new JSONArray((List<?>) cpp.get("root")), 1.0e-12,
                () -> numbers(adapter.pseudoRoot(0)));
        check.assertNoDifference();
    }

    private static double[] numbers(final JSONArray array) {
        return array.toList().stream().flatMap(MarketModelMessagesTest::numbers).mapToDouble(Number::doubleValue)
                .toArray();
    }

    private static Stream<Number> numbers(final Object value) {
        return value instanceof List<?> list ? Stream.concat(Stream.of(list.size()), list.stream().flatMap(
                MarketModelMessagesTest::numbers)) : Stream.of((Number) value);
    }

    private static List<List<List<Number>>> steps(final MarketModelMultiProduct product, final int maximum) {
        final MarketModelMultiProduct.CashFlow[][] flows = new MarketModelMultiProduct.CashFlow[product
                .numberOfProducts()][product.maxNumberOfCashFlowsPerProductPerStep()];
        for ( final MarketModelMultiProduct.CashFlow[] row : flows ) {
            Arrays.setAll(row, i -> new MarketModelMultiProduct.CashFlow());
        }
        final int[] numbers = new int[flows.length];
        final List<List<List<Number>>> steps = new ArrayList<>();
        for ( boolean done = false; !done && steps.size() < maximum; ) {
            done = product.nextTimeStep(curve(RATE_TIMES), numbers, flows);
            final List<List<Number>> paid = new ArrayList<>();
            for ( int i = 0; i < numbers.length; ++i ) {
                for ( int j = 0; j < numbers[i]; ++j ) {
                    paid.add(Arrays.asList(i, flows[i][j].timeIndex, flows[i][j].amount));
                }
            }
            steps.add(paid);
        }
        return steps;
    }

    private static List<List<List<Object>>> steps(final MarketModelPathwiseMultiProduct product, final int maximum) {
        final MarketModelPathwiseMultiProduct.CashFlow[][] flows = new MarketModelPathwiseMultiProduct.CashFlow[product
                .numberOfProducts()][product.maxNumberOfCashFlowsPerProductPerStep()];
        for ( final MarketModelPathwiseMultiProduct.CashFlow[] row : flows ) {
            Arrays.setAll(row, i -> {
                final MarketModelPathwiseMultiProduct.CashFlow flow = new MarketModelPathwiseMultiProduct.CashFlow();
                flow.amount = new double[RATE_TIMES.length];
                return flow;
            });
        }
        final int[] numbers = new int[flows.length];
        final List<List<List<Object>>> steps = new ArrayList<>();
        for ( boolean done = false; !done && steps.size() < maximum; ) {
            done = product.nextTimeStep(curve(RATE_TIMES), numbers, flows);
            final List<List<Object>> paid = new ArrayList<>();
            for ( int i = 0; i < numbers.length; ++i ) {
                for ( int j = 0; j < numbers[i]; ++j ) {
                    paid.add(Arrays.asList(i, flows[i][j].timeIndex, Arrays.toString(flows[i][j].amount)));
                }
            }
            steps.add(paid);
        }
        return steps;
    }

    /** C++ copies a product with its state. */
    @Test
    public void copiesOfCallableProducts() {
        final double[] accruals = all(4, 0.5);
        final MarketModelMultiProduct forwards = new MultiStepForwards(RATE_TIMES, accruals, PAYMENTS, all(4, 0.03));
        final MarketModelPathwiseMultiProduct pathwise = new MarketModelPathwiseSwap(RATE_TIMES, accruals,
                all(4, 0.03));
        for ( final boolean called : new boolean[] {false, true} ) {
            for ( final boolean callable : new boolean[] {false, true} ) {
                final String name = "copy, " + (called ? "called" : "not called") + (callable ? "" : ", not callable");
                final SwapRateTrigger trigger = new SwapRateTrigger(RATE_TIMES, all(3, called ? 0.0 : 1.0),
                        times(0.5, 1.0, 1.5));
                final CallSpecifiedMultiProduct product = new CallSpecifiedMultiProduct(forwards, trigger);
                final CallSpecifiedPathwiseMultiProduct other = new CallSpecifiedPathwiseMultiProduct(pathwise,
                        trigger);
                if ( !callable ) {
                    product.disableCallability();
                    other.disableCallability();
                }
                product.reset();
                other.reset();
                steps(product, 1);
                steps(other, 1);
                final List<List<List<Number>>> calculated = steps(product.clone(), 9);
                check.values(name, new JSONArray(numbers((JSONArray) expected(name))),
                        () -> numbers(new JSONArray(calculated)));
                assertEquals(name + ", original", calculated, steps(product, 9));
                final MarketModelPathwiseMultiProduct copy = other.clone();
                assertEquals(name + ", pathwise", steps(other, 9), steps(copy, 9));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void copiesOfOtherProducts() {
        final double[] a = all(4, 0.5);
        final double[] k = all(4, 0.03);
        final EvolutionDescription evolution = new EvolutionDescription(RATE_TIMES);
        final StrikedTypePayoff[] payoffs = calls(4);
        final List<MarketModelMultiProduct> products = Arrays.asList(
                new ExerciseAdapter(new NothingExerciseValue(RATE_TIMES, new boolean[] {false, false, true, true})),
                new MarketModelCashRebate(evolution, PAYMENTS, new Matrix(1, 4).fill(1.0), 1),
                new MultiStepCoinitialSwaps(RATE_TIMES, a, a, PAYMENTS, 0.03),
                new MultiStepCoterminalSwaps(RATE_TIMES, a, a, PAYMENTS, 0.03),
                new MultiStepCoterminalSwaptions(RATE_TIMES, PAYMENTS, payoffs),
                new MultiStepForwards(RATE_TIMES, a, PAYMENTS, k),
                new MultiStepInverseFloater(RATE_TIMES, a, a, k, a, k, PAYMENTS, true),
                new MultiStepNothing(evolution, 1, 3),
                new MultiStepOptionlets(RATE_TIMES, a, PAYMENTS, payoffs),
                periodSwaptions(2, 2, 2, 2, 2, 0),
                new MultiStepRatchet(RATE_TIMES, a, PAYMENTS, 1.0, 1.0, 0.01, 0.0, 0.01, true),
                new MultiStepSwap(RATE_TIMES, a, a, PAYMENTS, 0.03, true),
                new MultiStepSwaption(RATE_TIMES, 2, 4, CALL),
                new MultiStepTarn(RATE_TIMES, a, a, PAYMENTS, PAYMENTS, 0.05, all(4, 0.1), a, k));
        for ( final MarketModelMultiProduct product : products ) {
            product.reset();
            steps(product, 1);
            final MarketModelMultiProduct copy = product.clone();
            assertEquals(product.getClass().getSimpleName(), steps(product, 9), steps(copy, 9));
        }
        final MarketModelPathwiseMultiProduct cap = cap(new StartAndEnd(0, 2), new StartAndEnd(1, 4));
        cap.reset();
        steps(cap, 1);
        final MarketModelPathwiseMultiProduct copy = cap.clone();
        assertEquals("cap", steps(cap, 9), steps(copy, 9));
    }
}
