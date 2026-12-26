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
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.BankruptcyEvent;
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
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.instruments.FaceValueClaim;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * A basket of which no name, one or two have defaulted. C++ takes the first names of the pool for the live ones when it
 * asks for notionals and probabilities, whichever names have defaulted. Expected values:
 * {@code migration-harness/cpp/probes/experimental/credit/basket_after_default_probe.cpp}.
 */
public class BasketAfterDefaultTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date START = new Date(15, Month.January, 2024);
    private static final double[] HAZARDS = {0.008, 0.015, 0.025, 0.035, 0.06};
    private static final List<Double> NOTIONALS = List.of(100.0, 150.0, 80.0, 200.0, 120.0);
    private static final List<Double> RECOVERIES = List.of(0.4, 0.45, 0.35, 0.5, 0.2);
    private static final List<List<Double>> WEIGHTS =
            List.of(List.of(0.5), List.of(0.6), List.of(0.4), List.of(0.55), List.of(0.3));

    private final CppComparison comparison = new CppComparison();

    private Basket basket(final int defaults) {
        final Currency usd = new America.USDCurrency();
        final DefaultProbKey key =
                new NorthAmericaCorpDefaultKey(usd, Seniority.SecDom, new Period(0, TimeUnit.Weeks), 1.0);
        final Pool pool = new Pool();
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < HAZARDS.length; i++) {
            final TreeSet<DefaultEvent> events = new TreeSet<>(Issuer.EARLIER_THAN);
            if (i == 1 && defaults > 0) { // settled
                events.add(new BankruptcyEvent(new Date(1, Month.March, 2024), usd, Seniority.SecDom,
                        new Date(2, Month.April, 2024), 0.35));
            }
            if (i == 3 && defaults > 1) { // not settled
                events.add(new BankruptcyEvent(new Date(3, Month.June, 2024), usd, Seniority.SecDom, new Date(), 0.5));
            }
            names.add("N" + i);
            pool.add("N" + i, new Issuer(List.of(new Issuer.KeyCurvePair(key,
                    new Handle<>(new FlatHazardRate(START, HAZARDS[i], new Actual365Fixed())))), events), key);
        }
        return baskets.track(new Basket(START, names, NOTIONALS, pool, 0.05, 0.3, new FaceValueClaim()));
    }

    private static ConstantLossLatentModel<GaussianCopulaPolicy> latentModel() {
        return new ConstantLossLatentModel<>(WEIGHTS, RECOVERIES, new GaussianCopulaPolicy(WEIGHTS),
                IntegrationType.GaussianQuadrature);
    }

    private static double[] array(final Iterable<Double> values) {
        final List<Double> list = new ArrayList<>();
        values.forEach(list::add);
        return list.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private void compare(final String what, final Iterable<?> java, final JSONArray cpp) {
        final List<Object> list = new ArrayList<>();
        java.forEach(list::add);
        comparison.same(what, list, cpp.toList());
    }

    private void compareStatistics(final String what, final Basket basket, final Date horizon, final JSONObject cpp) {
        final Map<Double, Double> distribution = basket.lossDistribution(horizon);
        comparison.tight(what + ": losses", array(distribution.keySet()),
                CppComparison.numbers(cpp.getJSONArray("losses")));
        comparison.tight(what + ": probabilities", array(distribution.values()),
                CppComparison.numbers(cpp.getJSONArray("probabilities")));
        comparison.tight(what + ": expected tranche loss", basket.expectedTrancheLoss(horizon),
                cpp.getDouble("expected_tranche_loss"));
        comparison.tight(what + ": percentile", basket.percentile(horizon, 0.95), cpp.getDouble("percentile_95"));
    }

    @Test
    public void basketAndLossModels() {
        new Settings().setEvaluationDate(new Date(1, Month.July, 2024));
        final Date horizon = START.add(new Period(5, TimeUnit.Years));
        for (final CppCase c : CppCase.of("experimental/credit/basket_after_default", comparison)) {
            final JSONObject cpp = c.cpp();
            final Basket basket = basket(Integer.parseInt(c.name().substring("defaults_".length())));
            basket.setLossModel(new BinomialLossModel<>(latentModel()));
            compareStatistics(c.name() + ": binomial", basket, horizon, cpp.getJSONObject("binomial"));
            compare(c.name() + ": live list", basket.liveList(), cpp.getJSONArray("live_list"));
            compare(c.name() + ": names", basket.remainingNames(), cpp.getJSONArray("names"));
            comparison.tight(c.name() + ": notionals", array(basket.remainingNotionals()),
                    CppComparison.numbers(cpp.getJSONArray("notionals")));
            comparison.tight(c.name() + ": notionals at the horizon", array(basket.remainingNotionals(horizon)),
                    CppComparison.numbers(cpp.getJSONArray("notionals_at_horizon")));
            comparison.tight(c.name() + ": probabilities", array(basket.remainingProbabilities(horizon)),
                    CppComparison.numbers(cpp.getJSONArray("probabilities")));
            c.tight("notional", basket::remainingNotional);
            c.tight("settled_loss", basket::settledLoss);
            c.tight("tranche_notional", basket::remainingTrancheNotional);
            c.tight("attachment", basket::remainingAttachmentAmount);
            c.tight("detachment", basket::remainingDetachmentAmount);
            basket.setLossModel(new RecursiveLossModel<>(latentModel()));
            compareStatistics(c.name() + ": recursive", basket, horizon, cpp.getJSONObject("recursive"));
        }
        comparison.verify();
    }
}
