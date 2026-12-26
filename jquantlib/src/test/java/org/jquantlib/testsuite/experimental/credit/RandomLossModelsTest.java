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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.DefaultLatentModel;
import org.jquantlib.experimental.credit.DefaultSimEvent;
import org.jquantlib.experimental.credit.FactorSampler;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RandomDefaultLM;
import org.jquantlib.experimental.credit.RandomLM;
import org.jquantlib.experimental.credit.RandomLossLM;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.credit.SpotRecoveryLatentModel;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * The basket statistics of the Monte Carlo loss models against C++: fixed and random recoveries, two copulas and two
 * generators, changes of the market and of the evaluation date, and two baskets on one model.
 */
public class RandomLossModelsTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date TODAY = new Date(15, Month.June, 2010);
    private static final List<Double> NOTIONALS = List.of(100.0, 150.0, 80.0, 120.0, 50.0);
    private static final List<Double> RECOVERIES = List.of(0.4, 0.3, 0.5, 0.4, 0.25);
    private static final List<Double> HAZARD_RATES = List.of(0.03, 0.08, 0.05, 0.02, 0.12);
    private static final long DEFAULT_SEED = 2863311530L;
    private static final IntegrationType QUADRATURE = IntegrationType.GaussianQuadrature;

    private final CppComparison comparison = new CppComparison();
    private final ReferenceReader reference = ReferenceReader.load("experimental/credit/random_loss_models");

    private final class Market {
        final List<SimpleQuote> hazards = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final Pool pool = new Pool();

        Market() {
            for (int i = 0; i < NOTIONALS.size(); i++) {
                hazards.add(new SimpleQuote(HAZARD_RATES.get(i)));
                final NorthAmericaCorpDefaultKey key =
                        new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec, new Period(), 1.0);
                final Handle<DefaultProbabilityTermStructure> curve = new Handle<>(
                        new FlatHazardRate(TODAY, new Handle<Quote>(hazards.get(i)), new Actual365Fixed()));
                names.add("issuer-" + i);
                pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, curve)),
                        new TreeSet<>(Issuer.EARLIER_THAN)), key);
            }
        }

        Basket basket(final double attachment, final double detachment) {
            return baskets.track(new Basket(TODAY, names, NOTIONALS, pool, attachment, detachment));
        }
    }

    @Test
    public void statistics() {
        new Settings().setEvaluationDate(TODAY);
        final Handle<Quote> correlation = new Handle<>(new SimpleQuote(0.3));
        final DefaultLatentModel<GaussianCopulaPolicy> twoFactors = twoFactors();
        statistics("gaussian_equity", new RandomDefaultLM<>(gaussian(correlation), 300));
        statistics("gaussian_whole_basket", new RandomDefaultLM<>(gaussian(correlation), 700, 1.0e-4, 42));
        final BiFunction<Integer, Long, UniformRandomSequenceGenerator> pseudoRandom = (dimension, seed) ->
                new RandomSequenceGenerator<MersenneTwisterUniformRng>(MersenneTwisterUniformRng.class, dimension,
                        seed);
        statistics("gaussian_pseudo_random",
                new RandomDefaultLM<>(gaussian(correlation), RECOVERIES, 300, 1.0e-6, 42, pseudoRandom));
        statistics("two_factors_no_recovery", new RandomDefaultLM<>(twoFactors, List.of(), 300));
        statistics("two_factors_recovery", new RandomDefaultLM<>(twoFactors, RECOVERIES, 300));

        final List<List<Double>> weights = Collections.nCopies(5, List.of(Math.sqrt(0.3)));
        statistics("student", new RandomDefaultLM<>(new ConstantLossLatentModel<>(correlation, RECOVERIES,
                5, student(weights), QUADRATURE, RandomLossModelsTest::student), 200));

        final List<List<Double>> spot = new ArrayList<>();
        for (final double w : new double[] {0.3, 0.5, 0.4, 0.6, 0.2, 0.5, 0.35, 0.45, 0.25, 0.4}) {
            spot.add(List.of(w));
        }
        final SpotRecoveryLatentModel<GaussianCopulaPolicy> gaussianSpot =
                new SpotRecoveryLatentModel<>(spot, RECOVERIES, 2.2, new GaussianCopulaPolicy(spot), QUADRATURE);
        statistics("random_recovery_gaussian", new RandomLossLM<>(gaussianSpot, 300));
        statistics("random_recovery_gaussian_tranche", new RandomLossLM<>(gaussianSpot, 300, 1.0e-4, 42));
        statistics("random_recovery_student", new RandomLossLM<>(
                new SpotRecoveryLatentModel<>(spot, RECOVERIES, 1.5, student(spot), QUADRATURE), 200,
                1.0e-6, DEFAULT_SEED));
        comparison.verify();
    }

    @Test
    public void noPaths() {
        new Settings().setEvaluationDate(TODAY);
        final Basket basket = new Market().basket(0.1, 0.5);
        basket.setLossModel(new RandomDefaultLM<>(twoFactors(), List.of(), 0));
        final JSONObject cpp = (JSONObject) reference.getCase("no_paths").expectedRaw();
        final Date d = new Date(15, Month.June, 2012);
        compare("tranche loss", () -> basket.expectedTrancheLoss(d), cpp.get("tranche_loss"));
        compare("two events", () -> basket.probAtLeastNEvents(2, d), cpp.get("two_events"));
        compare("nth event", () -> basket.probsBeingNthEvent(1, d), cpp.get("nth_event"));
        comparison.verify();
    }

    @Test
    public void changes() {
        new Settings().setEvaluationDate(TODAY);
        final Market market = new Market();
        final SimpleQuote correlation = new SimpleQuote(0.3);
        final RandomDefaultLM<GaussianCopulaPolicy> model =
                new RandomDefaultLM<>(gaussian(new Handle<>(correlation)), 300);
        final Basket first = market.basket(0.0, 0.3);
        final Basket second = market.basket(0.3, 1.0);
        first.setLossModel(model);
        change("0_first", first);
        correlation.setValue(0.6);
        change("1_correlation", first);
        second.setLossModel(model);
        change("2_second_basket", second);
        change("3_first_basket_again", first);
        market.hazards.get(1).setValue(0.3);
        change("4_hazard_rate", first);
        correlation.setValue(0.61);
        change("5_correlation_after_hazard_rate", first);
        new Settings().setEvaluationDate(new Date(15, Month.December, 2010));
        change("6_evaluation_date", first);
        change("7_second_basket", second);
        comparison.verify();
    }

    private final class ResetMarket {
        final List<SimpleQuote> hazards = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final Pool pool = new Pool();

        ResetMarket(final double scale) {
            final NorthAmericaCorpDefaultKey key =
                    new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec, new Period(), 1.0);
            for (int i = 0; i < 10; i++) {
                final SimpleQuote hazard = new SimpleQuote(scale * (i == 0 ? 0.001 : 0.01 * i));
                hazards.add(hazard);
                final FlatHazardRate curve =
                        new FlatHazardRate(0, new Target(), new Handle<Quote>(hazard), new Actual365Fixed());
                curve.enableExtrapolation();
                names.add("Acme" + i);
                pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, new Handle<>(curve)))), key);
            }
        }

        Basket basket(final double attachment, final double detachment) {
            return baskets.track(new Basket(new Settings().evaluationDate(), names, Collections.nCopies(names.size(), 100.0),
                    pool, attachment, detachment));
        }
    }

    private static RandomLM<?> resetModel(final boolean randomRecovery, final int simulations) {
        final List<Double> recoveries = Collections.nCopies(10, 0.4);
        final List<List<Double>> weights = Collections.nCopies(randomRecovery ? 20 : 10, List.of(Math.sqrt(0.05)));
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(weights);
        if (randomRecovery) {
            return new RandomLossLM<>(new SpotRecoveryLatentModel<>(weights, recoveries, 2.2, copula, QUADRATURE),
                    simulations, 1.0e-6, DEFAULT_SEED, FactorSampler.boxMuller(MersenneTwisterUniformRng::new));
        }
        return new RandomDefaultLM<>(new ConstantLossLatentModel<>(weights, recoveries, copula, QUADRATURE),
                simulations);
    }

    private void prices(final ReferenceReader.Case ref, final String state, final Basket basket) {
        final Date d = new Target().advance(new Settings().evaluationDate(), new Period(5, TimeUnit.Years));
        final JSONObject cpp = ((JSONObject) ref.expectedRaw()).getJSONObject(state);
        final String what = ref.name() + " " + state;
        comparison.tight(what + " loss", basket.expectedTrancheLoss(d), cpp.getDouble("loss"));
        comparison.exact(what + " two events", basket.probAtLeastNEvents(2, d), cpp.getDouble("two_events"));
    }

    private static void checkPaths(final RandomLM<?> model, final int paths, final int events, final int days) {
        int count = 0;
        long sum = 0;
        for (int i = 0; i < paths; ++i) {
            for (final DefaultSimEvent event : model.getSim(i)) {
                ++count;
                sum += event.dayFromRef;
            }
        }
        assertEquals(events, count);
        assertEquals(days, sum);
        assertThrows(IndexOutOfBoundsException.class, () -> model.getSim(paths));
    }

    @Test
    public void zeroHazardBasketStillInvertsDefaults() {
        checkZeroHazard(false);
    }

    @Test
    public void zeroHazardBasketStillInvertsSpotLosses() {
        checkZeroHazard(true);
    }

    private void checkZeroHazard(final boolean spot) {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(new Date(19, Month.March, 2014));
            final Date horizon = new Target().advance(settings.evaluationDate(), new Period(5, TimeUnit.Years));
            final Basket first = new ResetMarket(1.0).basket(0.03, 0.06);
            final Basket zero = new ResetMarket(0.0).basket(0.03, 0.06);
            final RandomLM<?> model = resetModel(spot, 500);
            first.setLossModel(model);
            assertEquals(spot ? 24.740625 : 26.52, first.expectedTrancheLoss(horizon), 1.0e-14);
            zero.setLossModel(model);
            assertEquals("t < 0", assertThrows(LibraryException.class,
                    () -> zero.expectedTrancheLoss(horizon)).getMessage());
            model.update();
            assertEquals("t < 0", assertThrows(LibraryException.class,
                    () -> zero.expectedTrancheLoss(horizon)).getMessage());
            zero.setLossModel(resetModel(spot, 500));
            assertEquals(0.0, zero.expectedTrancheLoss(horizon), 0.0);
        }
    }

    @Test
    public void retryAfterPartialDefaultHorizon() {
        checkPartialHorizon(false);
    }

    @Test
    public void retryAfterPartialSpotHorizon() {
        checkPartialHorizon(true);
    }

    private void checkPartialHorizon(final boolean spot) {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(new Date(19, Month.March, 2014));
            final Date horizon = new Target().advance(settings.evaluationDate(), new Period(5, TimeUnit.Years));
            final ResetMarket market = new ResetMarket(1.0);
            market.hazards.get(4).reset();
            final Basket basket = market.basket(0.03, 0.06);
            final RandomLM<?> model = resetModel(spot, 500);
            basket.setLossModel(model);
            assertEquals("invalid SimpleQuote", assertThrows(LibraryException.class,
                    () -> basket.expectedTrancheLoss(horizon)).getMessage());

            // The first four cutoffs survive. The retry appends from name zero.
            market.hazards.get(4).setValue(0.04);
            checkHorizonRetry(spot, basket, horizon, model);
            model.update();
            checkHorizonRetry(spot, basket, horizon, model);

            final RandomLM<?> fresh = resetModel(spot, 500);
            basket.setLossModel(fresh);
            assertEquals(spot ? 24.740625 : 26.52, basket.expectedTrancheLoss(horizon), 1.0e-14);
            assertEquals(spot ? 0.576 : 0.6, basket.probAtLeastNEvents(2, horizon), 0.0);
            checkPaths(fresh, 500, 1811, spot ? 3310832 : 3284315);
        }
    }

    private static void checkHorizonRetry(final boolean spot, final Basket basket, final Date horizon,
            final RandomLM<?> model) {
        assertEquals(spot ? 22.2 : 24.66, basket.expectedTrancheLoss(horizon), 1.0e-14);
        assertEquals(spot ? 0.442 : 0.484, basket.probAtLeastNEvents(2, horizon), 0.0);
        checkPaths(model, 500, spot ? 947 : 984, spot ? 1106525 : 1160672);
    }

    @Test
    public void retryAfterFailedDefaultInversion() {
        checkRetry(false);
    }

    @Test
    public void retryAfterFailedSpotInversion() {
        checkRetry(true);
    }

    private void checkRetry(final boolean spot) {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(new Date(19, Month.March, 2014));
            final Date horizon = new Target().advance(settings.evaluationDate(), new Period(5, TimeUnit.Years));
            final Basket first = new ResetMarket(1.0).basket(0.03, 0.06);
            final Basket zero = new ResetMarket(0.0).basket(0.03, 0.06);
            final Basket third = new ResetMarket(4.0).basket(0.03, 0.06);
            final RandomLM<?> model = resetModel(spot, 500);
            first.setLossModel(model);
            assertEquals(spot ? 24.740625 : 26.52, first.expectedTrancheLoss(horizon), 1.0e-14);
            assertEquals(spot ? 0.576 : 0.6, first.probAtLeastNEvents(2, horizon), 0.0);
            model.update();
            zero.setLossModel(model);
            assertEquals("t < 0", assertThrows(LibraryException.class,
                    () -> zero.expectedTrancheLoss(horizon)).getMessage());

            third.setLossModel(model);
            assertEquals(spot ? 29.26796875 : 29.82, third.expectedTrancheLoss(horizon), 1.0e-14);
            assertEquals(spot ? 0.920 : 0.934, third.probAtLeastNEvents(2, horizon), 0.0);
            assertEquals(0, model.getSim(0).size());
            checkPaths(model, 501, 1811, spot ? 827696 : 821088);

            model.update();
            assertEquals(spot ? 29.32796875 : 29.88, third.expectedTrancheLoss(horizon), 1.0e-14);
            assertEquals(spot ? 0.922 : 0.936, third.probAtLeastNEvents(2, horizon), 0.0);
            checkPaths(model, 500, 1811, spot ? 827696 : 821088);
        }
    }

    @Test
    public void basketResets() {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            new Settings().setEvaluationDate(new Date(19, Month.March, 2014));
            for (final boolean randomRecovery : new boolean[] {false, true}) {
                final var ref = reference.getCase(randomRecovery ? "reset_losses" : "reset_defaults");
                final int simulations = ref.inputs().getInt("simulations");
                final ResetMarket changed = new ResetMarket(ref.inputs().getDouble("hazard_scale"));
                final Basket first = new ResetMarket(1.0).basket(0.03, 0.06);
                final Basket second = changed.basket(0.03, 0.06);
                final RandomLM<?> model = resetModel(randomRecovery, simulations);
                first.setLossModel(model);
                prices(ref, "initial", first);
                checkPaths(model, 500, 1811, randomRecovery ? 3310832 : 3284315);
                first.setLossModel(model);
                prices(ref, "same", first);
                checkPaths(model, 500, 1811, randomRecovery ? 3310832 : 3284315);
                second.setLossModel(model);
                prices(ref, "reset", second);
                checkPaths(model, 1000, 3622, randomRecovery ? 4138528 : 4105403);
                model.update();
                prices(ref, "updated", second);
                checkPaths(model, 500, 1811, randomRecovery ? 827696 : 821088);
                prices(ref, "repeat", second);
                final Basket tranche = changed.basket(0.15, 0.4);
                tranche.setLossModel(model);
                prices(ref, "tranche", tranche);
                prices(ref, "back", second);
                second.setLossModel(resetModel(randomRecovery, simulations));
                prices(ref, "fresh", second);
            }
            comparison.verify();
        }
    }

    @Test
    public void fallingHazards() {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            // Leave room for Brent to bracket dates beyond 65535 days.
            new Settings().setEvaluationDate(new Date(19, Month.March, 1910));
            for (final boolean randomRecovery : new boolean[] {false, true}) {
                final var ref = reference.getCase(randomRecovery ? "falling_losses" : "falling_defaults");
                final ResetMarket market = new ResetMarket(1.0);
                final Basket basket = market.basket(0.03, 0.06);
                final RandomLM<?> model = resetModel(randomRecovery, ref.inputs().getInt("simulations"));
                basket.setLossModel(model);
                prices(ref, "initial", basket);
                for (final SimpleQuote hazard : market.hazards) {
                    hazard.setValue(hazard.value() / ref.inputs().getDouble("divisor"));
                }
                prices(ref, "changed", basket);
                model.update();
                prices(ref, "updated", basket);
                prices(ref, "repeat", basket);
            }
            comparison.verify();
        }
    }

    @Test
    public void incompatibleSizes() {
        new Settings().setEvaluationDate(TODAY);
        final Basket basket = new Market().basket(0.0, 1.0);
        final Date d = TODAY.add(100);
        final List<Double> three = Collections.nCopies(3, 0.4);
        final List<List<Double>> threeNames = Collections.nCopies(3, List.of(Math.sqrt(0.3)));
        basket.setLossModel(new RandomDefaultLM<>(new ConstantLossLatentModel<>(threeNames, three,
                new GaussianCopulaPolicy(threeNames), QUADRATURE), 10));
        compare("model", () -> basket.expectedTrancheLoss(d), reference.getCase("wrong_size").expectedRaw());
        final List<List<Double>> fiveNames = Collections.nCopies(5, List.of(0.5));
        basket.setLossModel(new RandomDefaultLM<>(new DefaultLatentModel<>(fiveNames,
                new GaussianCopulaPolicy(fiveNames), QUADRATURE), three, 10));
        compare("recoveries", () -> basket.expectedTrancheLoss(d),
                reference.getCase("wrong_recoveries").expectedRaw());
        comparison.verify();
    }

    private static ConstantLossLatentModel<GaussianCopulaPolicy> gaussian(final Handle<Quote> correlation) {
        final List<List<Double>> weights =
                Collections.nCopies(5, List.of(Math.sqrt(correlation.currentLink().value())));
        return new ConstantLossLatentModel<>(correlation, RECOVERIES, 5, new GaussianCopulaPolicy(weights),
                QUADRATURE, GaussianCopulaPolicy::new);
    }

    private static DefaultLatentModel<GaussianCopulaPolicy> twoFactors() {
        final List<List<Double>> weights = List.of(List.of(0.3, 0.2), List.of(0.5, 0.1), List.of(0.4, 0.4),
                List.of(0.6, 0.3), List.of(0.2, 0.7));
        return new DefaultLatentModel<>(weights, new GaussianCopulaPolicy(weights), QUADRATURE);
    }

    private static TCopulaPolicy student(final List<List<Double>> weights) {
        return new TCopulaPolicy(weights, new TCopulaPolicy.InitTraits(5, 7));
    }

    private <P extends CopulaPolicy> void statistics(final String name, final RandomLM<P> model) {
        final JSONObject inputs = reference.getCase(name).inputs();
        final Basket basket = new Market().basket(inputs.getDouble("attachment"), inputs.getDouble("detachment"));
        basket.setLossModel(model);
        final JSONArray cpp = (JSONArray) reference.getCase(name).expectedRaw();
        final Date[] dates = {TODAY, TODAY.add(1), new Date(15, Month.June, 2011), new Date(15, Month.June, 2015)};
        for (int i = 0; i < dates.length; i++) {
            final String what = name + ", " + dates[i].serialNumber();
            someStatistics(what, basket, dates[i], cpp.getJSONObject(i));
            otherStatistics(what, basket, model, dates[i], cpp.getJSONObject(i));
        }
    }

    private void change(final String name, final Basket basket) {
        someStatistics(name, basket, new Date(15, Month.June, 2014),
                (JSONObject) reference.getCase("changes_" + name).expectedRaw());
    }

    private void someStatistics(final String what, final Basket basket, final Date d, final JSONObject cpp) {
        compare(what + ": tranche loss", () -> basket.expectedTrancheLoss(d), cpp.get("tranche_loss"));
        for (int i = 0; i < 4; i++) {
            final int n = i;
            compare(what + ": events " + n, () -> basket.probAtLeastNEvents(n, d),
                    cpp.getJSONArray("events").get(n));
        }
        compare(what + ": percentile", () -> basket.percentile(d, 0.9), cpp.get("percentile"));
    }

    private void otherStatistics(final String what, final Basket basket, final RandomLM<?> model, final Date d,
            final JSONObject cpp) {
        for (int i = 0; i < 3; i++) {
            final int n = i;
            compare(what + ": nth event " + n, () -> basket.probsBeingNthEvent(n, d),
                    cpp.getJSONArray("nth_event").get(n));
        }
        compare(what + ": correlation", () -> basket.defaultCorrelation(d, 0, 1),
                cpp.getJSONArray("correlation").get(0));
        compare(what + ": own correlation", () -> basket.defaultCorrelation(d, 4, 4),
                cpp.getJSONArray("correlation").get(1));
        final double[] percents = {0.5, 0.8, 0.95, 0.99};
        for (int i = 0; i < percents.length; i++) {
            final double p = percents[i];
            compare(what + ": quantile " + p, () -> model.percentileAndInterval(d, p),
                    cpp.getJSONArray("percentiles").get(i));
            compare(what + ": shortfall " + p, () -> basket.expectedShortfall(d, p),
                    cpp.getJSONArray("shortfall").get(i));
        }
        compare(what + ": wrong percentile", () -> basket.percentile(d, 1.1), cpp.get("wrong_percentile"));
        final double[] losses = {0.0, 20.0, 60.0, 1000.0};
        for (int i = 0; i < losses.length; i++) {
            final double loss = losses[i];
            compare(what + ": split " + loss, () -> basket.splitVaRLevel(d, loss), cpp.getJSONArray("split").get(i));
            compare(what + ": split interval " + loss, () -> model.splitVaRAndError(d, loss, 0.9),
                    cpp.getJSONArray("split_interval").get(i));
        }
        compare(what + ": interval", () -> model.expectedTrancheLossInterval(d, 0.9), cpp.get("interval"));
        compare(what + ": distribution", () -> points(basket.lossDistribution(d)), cpp.get("distribution"));
        compare(what + ": histogram", () -> (double) model.computeHistogram(d).bins(), cpp.get("histogram_bins"));
        compare(what + ": recovery", () -> basket.recoveryRate(d, 1), cpp.get("recovery"));
        compare(what + ": over loss", () -> basket.probOverLoss(d, 0.1), cpp.get("over_loss"));
    }

    private static double[][] points(final Map<Double, Double> distribution) {
        return distribution.entrySet().stream().map(e -> new double[] {e.getKey(), e.getValue()})
                .toArray(double[][]::new);
    }

    /** A number, numbers or rows of them; an error of C++ is a JSON object with its message. */
    private void compare(final String what, final Supplier<Object> java, final Object cpp) {
        final Object value;
        try {
            value = java.get();
        } catch (final LibraryException e) {
            comparison.same(what, "error: " + e.getMessage(), cpp instanceof JSONObject
                    ? "error: " + ((JSONObject) cpp).getString("message") : cpp);
            return;
        }
        if (cpp instanceof JSONObject) {
            comparison.same(what, value, cpp);
        } else if (value instanceof double[][] rows) {
            final JSONArray cppRows = (JSONArray) cpp;
            comparison.same(what + ": rows", rows.length, cppRows.length());
            for (int i = 0; i < Math.min(rows.length, cppRows.length()); i++) {
                comparison.tight(what + ", row " + i, rows[i], CppComparison.numbers(cppRows.getJSONArray(i)));
            }
        } else if (value instanceof double[] numbers) {
            comparison.tight(what, numbers, CppComparison.numbers((JSONArray) cpp));
        } else if (value instanceof List<?> list) {
            comparison.tight(what, list.stream().mapToDouble(x -> (Double) x).toArray(),
                    CppComparison.numbers((JSONArray) cpp));
        } else {
            comparison.tight(what, (Double) value, CppComparison.number(cpp));
        }
    }
}
