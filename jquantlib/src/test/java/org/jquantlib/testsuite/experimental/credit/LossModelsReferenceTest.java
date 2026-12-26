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
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.BinomialLossModel;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.DefaultProbKey;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RecursiveLossModel;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.instruments.FaceValueClaim;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Test;

/**
 * The binomial and the recursive loss model and what a basket computes with them. Expected values:
 * {@code migration-harness/cpp/probes/python/experimental_lossmodels.cpp}.
 */
public class LossModelsReferenceTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date TODAY = new Date(15, Month.January, 2024);
    private static final int[] YEARS = {0, 1, 5, 10};
    private static final double[] PERCENTILES = {0.0, 0.2, 0.5, 0.75, 0.9, 0.95, 0.99, 0.9999, 1.0};
    private static final double[] MARKET_FACTORS = {-6.0, -2.5, -1.0, -0.25, 0.0, 0.4, 1.75, 3.0};

    private static final Names HOMOGENEOUS = new Names(repeat(10, 0.02), repeat(10, 100.0), repeat(10, 0.4), 0.03, 0.06);
    private static final Names WHOLE = new Names(repeat(10, 0.02), repeat(10, 100.0), repeat(10, 0.4), 0.0, 1.0);
    private static final Names MIXED = new Names(List.of(0.008, 0.015, 0.025, 0.035, 0.06),
            List.of(100.0, 150.0, 80.0, 200.0, 120.0), List.of(0.4, 0.45, 0.35, 0.5, 0.2), 0.05, 0.3);
    /** One name is sure to default, one loses nothing when it does. */
    private static final Names EXTREME =
            new Names(List.of(5.0, 0.03, 0.03), List.of(100.0, 100.0, 50.0), List.of(0.4, 1.0, 0.0), 0.0, 0.5);
    private static final Names DOOMED = new Names(repeat(3, 5.0), repeat(3, 100.0), repeat(3, 0.4), 0.1, 0.9);
    private static final Names LOSSLESS = new Names(repeat(3, 0.03), repeat(3, 100.0), repeat(3, 1.0), 0.0, 0.5);
    private static final Names SINGLE = new Names(List.of(0.04), List.of(250.0), List.of(0.3), 0.1, 0.4);

    private static final List<List<Double>> W10 = weights(10, Math.sqrt(0.3));
    private static final List<List<Double>> W5 =
            List.of(List.of(0.5), List.of(0.6), List.of(0.4), List.of(0.55), List.of(0.3));
    private static final List<List<Double>> W5_TWO = List.of(List.of(0.5, 0.2), List.of(0.6, -0.1), List.of(0.4, 0.3),
            List.of(0.55, 0.0), List.of(0.3, 0.45));
    private static final List<List<Double>> W3 = weights(3, 0.5);
    private static final List<List<Double>> W1 = weights(1, 0.45);

    private final ReferenceReader reference = ReferenceReader.load("python/experimental_lossmodels");
    private final TreeSet<String> untouched = new TreeSet<>(reference.caseNames());
    private final CppComparison comparison = new CppComparison();

    private record Names(List<Double> hazards, List<Double> notionals, List<Double> recoveries, double attach,
            double detach) {
    }

    /** Shows the steps of the model. */
    private static class Steps extends BinomialLossModel<GaussianCopulaPolicy> {

        Steps(final ConstantLossLatentModel<GaussianCopulaPolicy> copula) {
            super(copula);
        }

        double[] points(final Date d) {
            return lossPoints(d);
        }

        double[] distribution(final Date d) {
            return expectedDistribution(d);
        }

        double[] density(final Date d, final List<Double> notionals, final double[] inverted, final double[] factors) {
            return lossProbability(d, notionals, inverted, factors);
        }

        double tranche(final Date d, final double[] points, final List<Double> notionals, final double[] inverted,
                final double[] factors) {
            return condTrancheLoss(d, points, notionals, inverted, factors);
        }

        double average(final Date d, final List<Double> notionals, final double[] factors) {
            return averageLoss(d, notionals, factors);
        }

        double[] lgd(final Date d, final double[] factors) {
            return expConditionalLgd(d, factors);
        }
    }

    @Test
    public void everyValue() {
        new Settings().setEvaluationDate(TODAY);
        gaussianCopula();
        studentCopula();
        trapezoidIntegration();
        reusedModel();
        edges();
        comparison.same("cases without a comparison", untouched, Set.of());
        comparison.verify();
    }

    private static List<Double> repeat(final int n, final double value) {
        return Collections.nCopies(n, value);
    }

    private static List<List<Double>> weights(final int n, final double value) {
        return Collections.nCopies(n, List.of(value));
    }

    private static Date years(final int n) {
        return TODAY.add(new Period(n, TimeUnit.Years));
    }

    private Basket basket(final Names p) {
        final DefaultProbKey key = new NorthAmericaCorpDefaultKey(new America.USDCurrency(), Seniority.SecDom,
                new Period(0, TimeUnit.Weeks), 1.0);
        final Pool pool = new Pool();
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < p.hazards().size(); i++) {
            names.add("N" + i);
            pool.add("N" + i,
                    new Issuer(List.of(new Issuer.KeyCurvePair(key,
                            new Handle<>(new FlatHazardRate(TODAY, p.hazards().get(i), new Actual365Fixed())))),
                            new TreeSet<DefaultEvent>(Issuer.EARLIER_THAN)),
                    key);
        }
        return baskets.track(new Basket(TODAY, names, p.notionals(), pool, p.attach(), p.detach(), new FaceValueClaim()));
    }

    private static ConstantLossLatentModel<GaussianCopulaPolicy> gaussian(final List<List<Double>> w,
            final List<Double> recoveries) {
        return new ConstantLossLatentModel<>(w, recoveries, new GaussianCopulaPolicy(w),
                IntegrationType.GaussianQuadrature);
    }

    private static ConstantLossLatentModel<TCopulaPolicy> student(final IntegrationType type) {
        return new ConstantLossLatentModel<>(W5, MIXED.recoveries(),
                new TCopulaPolicy(W5, new TCopulaPolicy.InitTraits(5, 5)), type);
    }

    private Object cpp(final String name) {
        untouched.remove(name);
        return reference.getCase(name).expectedRaw();
    }

    private void tight(final String name, final double... java) {
        final Object cpp = cpp(name);
        if (cpp instanceof JSONArray) {
            comparison.tight(name, java, CppComparison.numbers((JSONArray) cpp));
        } else {
            comparison.tight(name, java[0], CppComparison.number(cpp));
        }
    }

    private static double[] array(final Iterable<Double> values) {
        final List<Double> list = new ArrayList<>();
        values.forEach(list::add);
        return list.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** Every statistic a basket offers for a model that has a loss distribution. */
    private void compareBasket(final String tag, final Basket basket) {
        for (final int y : YEARS) {
            final Date d = years(y);
            final String t = tag + "_" + y + "y";
            if (reference.caseNames().contains(t + "_error")) {
                refuses(t + "_error", () -> basket.expectedTrancheLoss(d));
                continue;
            }
            tight(t + "_etl", basket.expectedTrancheLoss(d));
            final Map<Double, Double> distribution = basket.lossDistribution(d);
            tight(t + "_losses", array(distribution.keySet()));
            tight(t + "_cdf", array(distribution.values()));
            final JSONArray percentiles = (JSONArray) cpp(t + "_percentiles");
            final JSONArray shortfalls = (JSONArray) cpp(t + "_shortfalls");
            for (int i = 0; i < PERCENTILES.length; i++) {
                final double p = PERCENTILES[i];
                compare(t + ": percentile " + p, percentiles.get(i), () -> basket.percentile(d, p));
                compare(t + ": shortfall " + p, shortfalls.get(i), () -> basket.expectedShortfall(d, p));
            }
        }
    }

    /** What C++ reads outside of the distribution is marked as undefined in the reference. */
    private void compare(final String what, final Object cpp, final DoubleSupplier java) {
        if (cpp.equals("undefined")) {
            return;
        }
        if (cpp instanceof String && !cpp.equals("nan")) {
            comparison.same(what, message(java::getAsDouble), cpp);
        } else {
            comparison.tight(what, java.getAsDouble(), CppComparison.number(cpp));
        }
    }

    private static String message(final Runnable call) {
        try {
            call.run();
            return "no error";
        } catch (final LibraryException | ArithmeticException e) {
            return e.getMessage();
        }
    }

    private void refuses(final String name, final Runnable call) {
        comparison.same(name, message(call), cpp(name));
    }

    private <P extends CopulaPolicy> void compareRecursive(final String tag, final Names p,
            final ConstantLossLatentModel<P> latentModel, final int buckets) {
        final Basket basket = basket(p);
        final RecursiveLossModel<P> model = new RecursiveLossModel<>(latentModel, buckets);
        basket.setLossModel(model);
        compareBasket(tag, basket);
        for (final int y : new int[] {1, 5, 10}) {
            tight(tag + "_" + y + "y_loss_probability", model.lossProbability(years(y)));
        }
    }

    private void compareSteps(final String t, final Basket basket,
            final ConstantLossLatentModel<GaussianCopulaPolicy> latentModel, final Steps model, final Date d,
            final int factors) {
        final List<Double> notionals = basket.remainingNotionals(d);
        final double[] inverted = array(basket.remainingProbabilities(d));
        for (int i = 0; i < inverted.length; i++) {
            inverted[i] = latentModel.inverseCumulativeY(inverted[i], i);
        }
        final double[] points = model.points(d);
        tight(t + "_loss_points", points);
        tight(t + "_expected_distribution", model.distribution(d));
        final List<Double> density = new ArrayList<>();
        final List<Double> tranche = new ArrayList<>();
        final List<Double> average = new ArrayList<>();
        for (final double m : MARKET_FACTORS) {
            final double[] market = new double[factors];
            Arrays.fill(market, m);
            for (final double x : model.density(d, notionals, inverted, market)) {
                density.add(x);
            }
            tranche.add(model.tranche(d, points, notionals, inverted, market));
            average.add(model.average(d, notionals, market));
        }
        tight(t + "_cond_density", array(density));
        tight(t + "_cond_tranche_loss", array(tranche));
        tight(t + "_average_loss", array(average));
        final double[] market = new double[factors];
        Arrays.fill(market, 0.4);
        tight(t + "_cond_lgd", model.lgd(d, market));
    }

    private void compareAll(final String name, final Names p, final List<List<Double>> w) {
        final Basket basket = basket(p);
        final ConstantLossLatentModel<GaussianCopulaPolicy> latentModel = gaussian(w, p.recoveries());
        final Steps model = new Steps(latentModel);
        basket.setLossModel(model);
        compareBasket("binomial_" + name, basket);
        for (final int y : YEARS) {
            compareSteps("binomial_" + name + "_" + y + "y", basket, latentModel, model, years(y), w.get(0).size());
        }
        if (p != LOSSLESS) { // the recursion has no loss unit when nobody can lose anything
            compareRecursive("recursive_" + name, p, gaussian(w, p.recoveries()), 1);
        }
    }

    private void gaussianCopula() {
        compareAll("homogeneous", HOMOGENEOUS, W10);
        compareAll("whole", WHOLE, W10);
        compareAll("mixed", MIXED, W5);
        compareAll("twofactor", MIXED, W5_TWO);
        compareAll("extreme", EXTREME, W3);
        compareAll("doomed", DOOMED, W3);
        compareAll("lossless", LOSSLESS, W3);
        compareAll("single", SINGLE, W1);
        compareRecursive("recursive_mixed_3buckets", MIXED, gaussian(W5, MIXED.recoveries()), 3);
        compareRecursive("recursive_mixed_10buckets", MIXED, gaussian(W5, MIXED.recoveries()), 10);
    }

    private void studentCopula() {
        final Basket basket = basket(MIXED);
        basket.setLossModel(new BinomialLossModel<>(student(IntegrationType.GaussianQuadrature)));
        compareBasket("binomial_student", basket);
        compareRecursive("recursive_student", MIXED, student(IntegrationType.GaussianQuadrature), 1);
    }

    /** It has no vector version, so only the numbers work. */
    private void trapezoidIntegration() {
        final Date d = years(5);
        final Basket binomial = basket(MIXED);
        binomial.setLossModel(new BinomialLossModel<>(student(IntegrationType.Trapezoid)));
        tight("trapezoid_binomial_etl", binomial.expectedTrancheLoss(d));
        refuses("trapezoid_binomial_error", () -> binomial.lossDistribution(d));
        final Basket recursive = basket(MIXED);
        recursive.setLossModel(new RecursiveLossModel<>(student(IntegrationType.Trapezoid)));
        tight("trapezoid_recursive_etl", recursive.expectedTrancheLoss(d));
        refuses("trapezoid_recursive_error", () -> recursive.lossDistribution(d));
    }

    /** A recursive model keeps the loss multiples of the first basket it saw. */
    private void reusedModel() {
        final Names other = new Names(MIXED.hazards(), List.of(300.0, 50.0, 120.0, 60.0, 90.0), MIXED.recoveries(),
                MIXED.attach(), MIXED.detach());
        final ConstantLossLatentModel<GaussianCopulaPolicy> latentModel = gaussian(W5, MIXED.recoveries());
        final RecursiveLossModel<GaussianCopulaPolicy> model = new RecursiveLossModel<>(latentModel);
        final Basket first = basket(MIXED);
        first.setLossModel(model);
        first.expectedTrancheLoss(TODAY);
        final Basket second = basket(other);
        second.setLossModel(model);
        compareBasket("recursive_reused", second);
        final Basket fresh = basket(other);
        fresh.setLossModel(new RecursiveLossModel<>(latentModel));
        compareBasket("recursive_fresh", fresh);
    }

    private void edges() {
        final Basket noBucket = basket(MIXED);
        noBucket.setLossModel(new RecursiveLossModel<>(gaussian(W5, MIXED.recoveries()), 0));
        tight("recursive_0buckets_etl", noBucket.expectedTrancheLoss(years(5)));

        // nobody can have defaulted on the evaluation date
        final ConstantLossLatentModel<GaussianCopulaPolicy> latentModel = gaussian(W5, MIXED.recoveries());
        latentModel.resetBasket(basket(MIXED));
        tight("latent_today_default_correlation", latentModel.defaultCorrelation(TODAY, 0, 0),
                latentModel.defaultCorrelation(TODAY, 0, 1));
        tight("latent_today_prob_of_default", latentModel.probOfDefault(0, TODAY));
        tight("latent_today_prob_at_least_n", latentModel.probAtLeastNEvents(0, TODAY),
                latentModel.probAtLeastNEvents(1, TODAY));

        final Basket wrongSize = basket(MIXED);
        wrongSize.setLossModel(new BinomialLossModel<>(gaussian(W3, repeat(3, 0.4))));
        refuses("wrong_size_error", () -> wrongSize.expectedTrancheLoss(TODAY));
    }
}
