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

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.DefaultLossModel;
import org.jquantlib.experimental.credit.GaussianLHPLossModel;
import org.jquantlib.experimental.credit.HomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.InhomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.IntegralCdoEngine;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.MidPointCdoEngine;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RandomDefaultLM;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.credit.SyntheticCdo;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.instruments.Protection;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/** {@link SyntheticCdo} with its two engines against C++; {@code testHW} is the case of {@code test-suite/cdo.cpp}. */
public class CdoEnginesTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date INCEPTION = new Date(15, Month.June, 2010);
    private static final double[] NOTIONALS = {100.0, 150.0, 80.0, 120.0, 50.0};
    private static final double[] HAZARD_RATES = {0.01, 0.02, 0.015, 0.005, 0.03};
    private static final List<Double> RECOVERIES = List.of(0.4, 0.3, 0.5, 0.4, 0.25);

    private static final double[][] TRANCHES = {{0.0, 0.03}, {0.03, 0.06}, {0.06, 0.10}, {0.10, 1.0}};

    /** Relative tolerances of the values of a contract and of the expected losses of its tranche. */
    private record Tolerances(double values, double losses) {
        static final Tolerances TIGHT = new Tolerances(1.0e-12, 1.0e-12);
        /**
         * The tail of the Student copula is a difference of large numbers: if the correlation changes in its last
         * digits, C++ moves the first losses of a tranche by 8e-10 and the protection leg of the last one by 1.6e-12.
         */
        static final Tolerances STUDENT = new Tolerances(1.0e-11, 1.0e-8);
    }

    private final CppComparison comparison = new CppComparison();
    private final ReferenceReader reference = ReferenceReader.load("experimental/credit/cdo_engines");

    /** Correlation and orders of the copula, -1 for a Gaussian; table 7 of Hull and White in basis points. */
    private record HullWhite(double correlation, int nm, int nz, double... spreads) {
        static final List<HullWhite> DATA = List.of(
                new HullWhite(0.1, -1, -1, 2279, 450, 89, 1),
                new HullWhite(0.3, -1, -1, 1487, 472, 203, 7),
                new HullWhite(0.3, -1, 5, 1766, 420, 161, 6),
                new HullWhite(0.3, 5, -1, 1444, 408, 171, 10),
                new HullWhite(0.3, 5, 5, 1713, 359, 136, 9));

        boolean gaussian() {
            return nm == -1 && nz == -1;
        }

        /** An order of 45 is close to a Gaussian. */
        TCopulaPolicy student(final List<List<Double>> weights) {
            return new TCopulaPolicy(weights, new TCopulaPolicy.InitTraits(nm == -1 ? 45 : nm, nz == -1 ? 45 : nz));
        }
    }

    @Test
    public void testHW() {
        for (int i = 0; i < HullWhite.DATA.size(); i++) {
            hullWhite("hull_white_" + i, HullWhite.DATA.get(i));
        }
        comparison.verify();
    }

    private void hullWhite(final String name, final HullWhite data) {
        final Date asof = new Date(31, Month.August, 2006);
        new Settings().setEvaluationDate(asof);
        final int poolSize = 100;
        final List<Double> recoveries = Collections.nCopies(poolSize, 0.4);
        final Schedule schedule = new MakeSchedule().from(new Date(1, Month.September, 2006))
                .to(new Date(1, Month.September, 2011)).withTenor(new Period(3, TimeUnit.Months))
                .withCalendar(new Target()).schedule();
        final Handle<YieldTermStructure> curve = new Handle<>(
                new FlatForward(asof, 0.05, new Actual360(), Compounding.Continuous));
        final Names names = new Names();
        final FlatHazardRate defaults = new FlatHazardRate(asof, new Handle<Quote>(new SimpleQuote(0.01)),
                new ActualActual(ActualActual.Convention.ISDA));
        for (int i = 0; i < poolSize; i++) {
            names.add(100.0, defaults);
        }
        final Handle<Quote> correlation = new Handle<>(new SimpleQuote(data.correlation));
        final Map<String, DefaultLossModel> models = new LinkedHashMap<>();
        final List<List<Double>> weights = Collections.nCopies(poolSize, List.of(Math.sqrt(data.correlation)));
        if (data.gaussian()) {
            addModels(models, new ConstantLossLatentModel<>(correlation, recoveries, poolSize,
                    new GaussianCopulaPolicy(weights), IntegrationType.GaussianQuadrature, GaussianCopulaPolicy::new));
            models.put("lhp", new GaussianLHPLossModel(correlation, recoveries));
        } else {
            addModels(models, new ConstantLossLatentModel<>(correlation, recoveries, poolSize,
                    data.student(weights), IntegrationType.GaussianQuadrature, data::student));
        }
        final Map<String, PricingEngine> engines = new LinkedHashMap<>();
        engines.put("mid_point", new MidPointCdoEngine(curve));
        engines.put("integral", new IntegralCdoEngine(curve));
        for (int j = 0; j < TRANCHES.length; j++) {
            final Basket basket = names.basket(asof, TRANCHES[j][0], TRANCHES[j][1]);
            final SyntheticCdo cdo = new SyntheticCdo(basket, Protection.Side.Seller, schedule, 0.0, 0.02,
                    new Actual360(), BusinessDayConvention.Following);
            final JSONObject cpp = ((JSONArray) reference.getCase(name).expectedRaw()).getJSONObject(j);
            comparison.same(name + ": models", models.keySet(), cpp.keySet());
            for (final Map.Entry<String, DefaultLossModel> model : models.entrySet()) {
                basket.setLossModel(model.getValue());
                for (final Map.Entry<String, PricingEngine> engine : engines.entrySet()) {
                    final String what = name + ", tranche " + j + ", " + model.getKey() + ", " + engine.getKey();
                    cdo.setPricingEngine(engine.getValue());
                    prices(what, cdo, cpp.getJSONObject(model.getKey()).getJSONObject(engine.getKey()),
                            data.gaussian() ? Tolerances.TIGHT : Tolerances.STUDENT);
                    closeToHullWhite(what, model.getKey(), cdo.fairPremium() * 1.0e4, data.spreads[j]);
                }
            }
        }
    }

    private static <P extends CopulaPolicy> void addModels(final Map<String, DefaultLossModel> models,
            final ConstantLossLatentModel<P> latentModel) {
        models.put("inhomogeneous", new InhomogeneousPoolLossModel<>(latentModel, 200, 5.0, -5.0, 15));
        models.put("homogeneous", new HomogeneousPoolLossModel<>(latentModel, 200, 5.0, -5.0, 15));
        models.put("random_default", new RandomDefaultLM<>(latentModel, 5000));
    }

    /** With the tolerances of the C++ test: basis points or relative, one of the two is enough. */
    private static void closeToHullWhite(final String what, final String model, final double found,
            final double expected) {
        final double basisPoints = model.equals("lhp") ? 10.0 : 1.0;
        final double relative = model.equals("lhp") ? 0.5 : model.equals("random_default") ? 0.07 : 0.04;
        final double difference = Math.abs(found - expected);
        assertTrue(what + ": " + found + ", Hull and White " + expected,
                difference < basisPoints || difference / expected < relative);
    }

    /** Sides, upfront premium, notional and evaluation dates, with steps from ten days to a year. */
    @Test
    public void terms() {
        int cases = 0;
        for (final String name : reference.caseNames()) {
            if (!name.startsWith("terms_")) {
                continue;
            }
            cases++;
            final JSONObject in = reference.getCase(name).inputs();
            new Settings().setEvaluationDate(new Date(in.getInt("date")));
            final SyntheticCdo cdo = contract(in.getBoolean("buyer") ? Protection.Side.Buyer : Protection.Side.Seller,
                    in.getDouble("attachment"), in.getDouble("detachment"), in.getDouble("upfront"),
                    in.getDouble("running"), in.isNull("notional") ? null : in.getDouble("notional"));
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            engines().forEach((engine, pricer) -> {
                cdo.setPricingEngine(pricer);
                prices(name + ", " + engine, cdo, cpp.getJSONObject(engine));
            });
        }
        comparison.same("cases", cases, 24);
        comparison.verify();
    }

    @Test
    public void twoContractsOnOneEngine() {
        new Settings().setEvaluationDate(INCEPTION);
        final JSONObject cpp = (JSONObject) reference.getCase("shared_engine").expectedRaw();
        engines().forEach((engine, pricer) -> {
            final SyntheticCdo first = plain();
            final SyntheticCdo second = contract(Protection.Side.Buyer, 0.12, 0.22, 0.01, 0.02, null);
            first.setPricingEngine(pricer);
            second.setPricingEngine(pricer);
            first.NPV();
            second.NPV();
            prices(engine + ", first", first, cpp.getJSONObject(engine).getJSONObject("first"));
            prices(engine + ", second", second, cpp.getJSONObject(engine).getJSONObject("second"));
        });
        comparison.verify();
    }

    /** One contract on the days around its last payment, and then on an earlier day again. */
    @Test
    public void lastPayment() {
        for (final boolean include : new boolean[] {false, true}) {
            new Settings().setIncludeReferenceDateEvents(include);
            final String name = include ? "last_payment_included" : "last_payment";
            final Date last = new Date(reference.getCase(name).inputs().getInt("last"));
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            engines().forEach((engine, pricer) -> {
                final SyntheticCdo cdo = plain();
                cdo.setPricingEngine(pricer);
                final int[] days = {-1, 0, 1, -40};
                for (int i = 0; i < days.length; i++) {
                    new Settings().setEvaluationDate(last.add(days[i]));
                    prices(name + ", " + engine + ", day " + days[i], cdo, cpp.getJSONArray(engine).getJSONObject(i));
                }
            });
        }
        comparison.verify();
    }

    private void prices(final String what, final SyntheticCdo cdo, final JSONObject cpp) {
        prices(what, cdo, cpp, Tolerances.TIGHT);
    }

    private void prices(final String what, final SyntheticCdo cdo, final JSONObject cpp, final Tolerances tolerances) {
        final CppCase c = new CppCase(what, cpp, comparison);
        c.same("expired", cdo.isExpired());
        close(what + ": premium", cdo.premiumValue(), cpp.getDouble("premium"), tolerances.values);
        close(what + ": protection", cdo.protectionValue(), cpp.getDouble("protection"), tolerances.values);
        close(what + ": premium leg", cdo.premiumLegNPV(), cpp.getDouble("premium_leg"), tolerances.values);
        close(what + ": protection leg", cdo.protectionLegNPV(), cpp.getDouble("protection_leg"), tolerances.values);
        if (cpp.get("fair_premium") instanceof String) {
            c.tight("fair_premium", cdo::fairPremium);
        } else {
            close(what + ": fair premium", cdo.fairPremium(), cpp.getDouble("fair_premium"), tolerances.values);
        }
        c.tight("remaining_notional", cdo::remainingNotional);
        c.tight("error", cdo::error);
        // both are differences of the legs, which can cancel
        final double legs = tolerances.values
                * (Math.abs(cpp.getDouble("premium")) + Math.abs(cpp.getDouble("protection")));
        comparison.same(what + ": npv " + cdo.NPV() + ", C++ " + cpp.getDouble("npv"),
                Math.abs(cdo.NPV() - cpp.getDouble("npv")) <= legs, true);
        comparison.tight(what + ": npv", cdo.NPV(), cpp.getDouble("npv"));
        comparison.same(what + ": fair upfront " + cdo.fairUpfrontPremium() + ", C++ " + cpp.getDouble("fair_upfront"),
                Math.abs(cdo.fairUpfrontPremium() - cpp.getDouble("fair_upfront"))
                        <= legs / cdo.remainingNotional(), true);
        comparison.tight(what + ": fair upfront", cdo.fairUpfrontPremium(), cpp.getDouble("fair_upfront"));
        final double[] losses = CppComparison.numbers(cpp.getJSONArray("losses"));
        comparison.same(what + ": number of losses", cdo.expectedTrancheLoss().size(), losses.length);
        for (int i = 0; i < Math.min(losses.length, cdo.expectedTrancheLoss().size()); i++) {
            close(what + ": loss " + i, cdo.expectedTrancheLoss().get(i), losses[i], tolerances.losses);
        }
    }

    private void close(final String what, final double java, final double cpp, final double tolerance) {
        if (Math.abs(cpp) < 1.0e-14) {
            comparison.tight(what, java, cpp);
        } else {
            comparison.relative(what, java, cpp, tolerance);
        }
    }

    private static Map<String, PricingEngine> engines() {
        final Handle<YieldTermStructure> curve =
                new Handle<>(new FlatForward(INCEPTION, 0.03, new Actual365Fixed()));
        final Map<String, PricingEngine> engines = new LinkedHashMap<>();
        engines.put("mid_point", new MidPointCdoEngine(curve));
        engines.put("integral", new IntegralCdoEngine(curve));
        engines.put("integral_1m", new IntegralCdoEngine(curve, new Period(1, TimeUnit.Months)));
        engines.put("integral_10d", new IntegralCdoEngine(curve, new Period(10, TimeUnit.Days)));
        engines.put("integral_1y", new IntegralCdoEngine(curve, new Period(1, TimeUnit.Years)));
        return engines;
    }

    private SyntheticCdo plain() {
        return contract(Protection.Side.Seller, 0.03, 0.12, 0.0, 0.05, null);
    }

    private SyntheticCdo contract(final Protection.Side side, final double attachment, final double detachment,
            final double upfront, final double running, final Double notional) {
        final Names names = new Names();
        for (int i = 0; i < NOTIONALS.length; i++) {
            names.add(NOTIONALS[i], new FlatHazardRate(INCEPTION, HAZARD_RATES[i], new Actual365Fixed()));
        }
        final Basket basket = names.basket(INCEPTION, attachment, detachment);
        basket.setLossModel(new GaussianLHPLossModel(new Handle<Quote>(new SimpleQuote(0.3)), RECOVERIES));
        final Schedule schedule = new MakeSchedule().from(INCEPTION).to(new Date(15, Month.June, 2015))
                .withTenor(new Period(3, TimeUnit.Months)).withCalendar(new Target()).schedule();
        return new SyntheticCdo(basket, side, schedule, upfront, running, new Actual360(),
                BusinessDayConvention.Following, notional);
    }

    /** The names of a basket, whose curves are for less grace and a larger amount than its own keys. */
    private final class Names {
        private final Pool pool = new Pool();
        private final List<String> names = new ArrayList<>();
        private final List<Double> notionals = new ArrayList<>();

        void add(final double notional, final DefaultProbabilityTermStructure defaults) {
            final Issuer issuer = new Issuer(List.of(new Issuer.KeyCurvePair(
                    key(new Period(0, TimeUnit.Weeks), 10.0), new Handle<>(defaults))),
                    new TreeSet<>(Issuer.EARLIER_THAN));
            names.add("issuer-" + names.size());
            notionals.add(notional);
            pool.add(names.get(names.size() - 1), issuer, key(new Period(), 1.0));
        }

        Basket basket(final Date date, final double attachment, final double detachment) {
            return baskets.track(new Basket(date, names, notionals, pool, attachment, detachment));
        }

        private static NorthAmericaCorpDefaultKey key(final Period grace, final double amount) {
            return new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec, grace, amount);
        }
    }
}
