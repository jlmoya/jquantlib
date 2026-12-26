/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.Issuer.KeyCurvePair;
import org.jquantlib.experimental.credit.LatentModel;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.SaddlePointLossModel;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Every method of {@link SaddlePointLossModel} on a basket of different names, against the values of C++. */
public class SaddlepointBasketReferenceTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final double[] PORTFOLIO_LOSSES = {0.0, 20.0, 60.0, 150.0, 290.0, 310.0, 500.0};

    private final ReferenceReader reference = ReferenceReader.load("experimental/credit/saddlepoint_basket");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(15, Month.June, 2010);

    private List<Double> notionals;
    private List<Double> hazards;
    private List<Double> recoveries;
    private List<List<Double>> weights;
    private Date horizon;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today.clone());
        final JSONObject inputs = (JSONObject) reference.getCase("inputs").expectedRaw();
        notionals = numbers(inputs.getJSONArray("notionals"));
        hazards = numbers(inputs.getJSONArray("hazards"));
        recoveries = numbers(inputs.getJSONArray("recoveries"));
        weights = new ArrayList<>();
        for (final double w : numbers(inputs.getJSONArray("loadings"))) {
            weights.add(new ArrayList<>(Collections.singletonList(w)));
        }
        horizon = new Date(inputs.getLong("horizon"));
    }

    @Test
    public void theWholePortfolioIsThatOfCpp() {
        compare("whole");
    }

    @Test
    public void theEquityTrancheIsThatOfCpp() {
        compare("equity");
    }

    @Test
    public void theMezzanineTrancheIsThatOfCpp() {
        compare("mezzanine");
    }

    private void compare(final String name) {
        final JSONObject inputs = reference.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final ConstantLossLatentModel<GaussianCopulaPolicy> copula = new ConstantLossLatentModel<>(weights, recoveries,
                new GaussianCopulaPolicy(weights), LatentModel.IntegrationType.GaussianQuadrature);
        final SaddlePointLossModel<GaussianCopulaPolicy> model = new SaddlePointLossModel<>(copula);
        final Basket basket = basket(inputs.getDouble("attach"), inputs.getDouble("detach"));
        basket.setLossModel(model);

        // the first call gives the model the values of the basket
        check.value("expectedTrancheLoss", cpp.get("expectedTrancheLoss"), () -> basket.expectedTrancheLoss(horizon));

        final double[] fractions = {0.0, 0.1, 0.4, 0.8, 1.0};
        check.values("probOverLoss", cpp.get("probOverLoss"), () -> map(fractions, x -> model.probOverLoss(horizon, x)));
        check.values("probOverPortfLoss", cpp.get("probOverPortfLoss"),
                () -> map(PORTFOLIO_LOSSES, x -> model.probOverPortfLoss(horizon, x)));
        check.values("probDensity", cpp.get("probDensity"),
                () -> map(new double[] {0.0, 20.0, 60.0, 150.0, 290.0}, x -> model.probDensity(horizon, x)));

        final double[] splits = {0.0, 30.0, 120.0};
        for (int i = 0; i < splits.length; ++i) {
            final double loss = splits[i];
            check.values("splitVaRLevel " + loss, cpp.getJSONArray("splitVaRLevel").get(i),
                    () -> model.splitVaRLevel(horizon, loss).stream().mapToDouble(Double::doubleValue).toArray());
        }

        final double[] percentiles = {0.5, 0.9, 0.95, 0.99};
        check.values("percentile", cpp.get("percentile"),
                () -> map(percentiles, p -> model.percentile(horizon, p)));
        check.values("expectedShortfall", cpp.get("expectedShortfall"),
                () -> map(percentiles, p -> model.expectedShortfall(horizon, p)));
        check.value("percentile today", cpp.get("percentileToday"), () -> model.percentile(today, 0.9));

        final double[] arguments = {-3.0, 0.0, 0.5, 4.0};
        for (int i = 0; i < arguments.length; ++i) {
            final double s = arguments[i];
            check.values("cumulants at " + s, cpp.getJSONArray("cumulants").get(i),
                    () -> new double[] {model.cumulantGenerating(horizon, s), model.cumGen1stDerivative(horizon, s),
                            model.cumGen2ndDerivative(horizon, s), model.cumGen3rdDerivative(horizon, s),
                            model.cumGen4thDerivative(horizon, s)});
        }

        final List<Double> probabilities = basket.remainingProbabilities(horizon);
        final double[] inv = new double[probabilities.size()];
        for (int i = 0; i < inv.length; ++i) {
            inv[i] = copula.inverseCumulativeY(probabilities.get(i), i);
        }
        for (final Object o : cpp.getJSONArray("conditional")) {
            compareConditional(model, inv, (JSONObject) o);
        }

        final Map<Double, Double> distribution = model.lossDistribution(horizon);
        check.same("lossDistribution, size", cpp.get("lossDistributionSize"), distribution::size);
        final List<Map.Entry<Double, Double>> points = new ArrayList<>(distribution.entrySet());
        final JSONArray expected = cpp.getJSONArray("lossDistribution");
        for (int i = 0; i < expected.length(); ++i) {
            final Map.Entry<Double, Double> point = points.get(25 * i);
            check.values("lossDistribution, point " + 25 * i, expected.get(i),
                    () -> new double[] {point.getKey(), point.getValue()});
        }
        check.assertNoDifference();
    }

    private void compareConditional(final SaddlePointLossModel<GaussianCopulaPolicy> model, final double[] inv,
            final JSONObject cpp) {
        final double[] factor = {cpp.getDouble("factor")};
        final String at = " at factor " + factor[0];
        check.value("conditionalExpectedLoss" + at, cpp.get("conditionalExpectedLoss"),
                () -> model.conditionalExpectedLossBasket(inv, factor));
        check.value("conditionalExpectedTrancheLoss" + at, cpp.get("conditionalExpectedTrancheLoss"),
                () -> model.conditionalExpectedTrancheLossBasket(inv, factor));
        for (final Object o : cpp.getJSONArray("losses")) {
            final JSONObject c = (JSONObject) o;
            final double loss = c.getDouble("loss");
            final String where = at + ", loss " + loss;
            check.value("findSaddle" + where, c.get("findSaddle"), () -> model.findSaddle(inv, loss / 500.0, factor));
            check.value("probOverLossPortfCond" + where, c.get("probOverLossPortfCond"),
                    () -> model.probOverLossPortfCond(inv, loss, factor));
            check.value("probOverLossPortfCond1stOrder" + where, c.get("probOverLossPortfCond1stOrder"),
                    () -> model.probOverLossPortfCond1stOrder(inv, loss, factor));
            check.value("probOverLossCond" + where, c.get("probOverLossCond"),
                    () -> model.probOverLossCond(inv, loss / 500.0, factor));
            check.value("probDensityCond" + where, c.get("probDensityCond"),
                    () -> model.probDensityCond(inv, loss, factor));
            check.values("splitLossCond" + where, c.get("splitLossCond"),
                    () -> model.splitLossCondBasket(inv, loss, factor));
            check.value("expectedShortfallFullPortfolioCond" + where, c.get("expectedShortfallFullPortfolioCond"),
                    () -> model.expectedShortfallFullPortfolioCond(inv, loss, factor));
            check.value("expectedShortfallTrancheCond" + where, c.get("expectedShortfallTrancheCond"),
                    () -> model.expectedShortfallTrancheCond(inv, loss, 0.9, factor));
            check.values("expectedShortfallSplitCond" + where, c.get("expectedShortfallSplitCond"),
                    () -> model.expectedShortfallSplitCond(inv, loss, factor));
        }
    }

    private Basket basket(final double attach, final double detach) {
        final Pool pool = new Pool();
        final NorthAmericaCorpDefaultKey key =
                new NorthAmericaCorpDefaultKey(new America.USDCurrency(), Seniority.SnrFor);
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < notionals.size(); ++i) {
            names.add("issuer-" + i);
            final List<KeyCurvePair> curves = new ArrayList<>();
            curves.add(new KeyCurvePair(key, new Handle<DefaultProbabilityTermStructure>(
                    new FlatHazardRate(today, hazards.get(i), new Actual360()))));
            pool.add(names.get(i), new Issuer(curves, new TreeSet<>(Issuer.EARLIER_THAN)), key);
        }
        return baskets.track(new Basket(today, names, notionals, pool, attach, detach));
    }

    private static double[] map(final double[] x, final DoubleUnaryOperator f) {
        return Arrays.stream(x).map(f).toArray();
    }

    private static List<Double> numbers(final JSONArray a) {
        final List<Double> x = new ArrayList<>();
        for (int i = 0; i < a.length(); ++i) {
            x.add(a.getDouble(i));
        }
        return x;
    }
}
