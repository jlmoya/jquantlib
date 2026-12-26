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
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Complex;
import org.jquantlib.math.integrals.FourierIntegration;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.equity.RoughHestonModel;
import org.jquantlib.pricingengines.vanilla.AnalyticRoughHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticRoughHestonEngine.Approximation;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Digits, numbers of evaluations and messages of {@link AnalyticRoughHestonEngine}. The cases of the C++ test suite are in
 * {@code RoughHestonModelTest}. Reference: {@code cpp/probes/pricingengines/vanilla/rough_heston_probe.cpp}.
 */
public class AnalyticRoughHestonEngineTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/rough_heston");
    private static final Approximation[] ROUTES = Approximation.values();

    private final Date today = new Date(2, Month.July, 2026);
    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Object cpp(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today.clone(), rate, new Actual365Fixed()));
    }

    private RoughHestonModel model(final double r, final double q, final Quote spot, final double v0, final double kappa,
            final double theta, final double sigma, final double rho, final double hurst) {
        return new RoughHestonModel(
                new HestonProcess(flat(r), flat(q), new Handle<Quote>(spot), v0, kappa, theta, sigma, rho), hurst);
    }

    private RoughHestonModel usual(final double q, final double rho, final double hurst) {
        return model(0.03, q, new SimpleQuote(100.0), 0.04, 0.3, 0.04, 0.4, rho, hurst);
    }

    private static PlainVanillaPayoff call(final double strike) {
        return new PlainVanillaPayoff(Option.Type.Call, strike);
    }

    private VanillaOption option(final PlainVanillaPayoff payoff, final int months) {
        return new VanillaOption(payoff, new EuropeanExercise(today.add(new Period(months, TimeUnit.Months))));
    }

    private static double price(final VanillaOption option, final AnalyticRoughHestonEngine engine) {
        option.setPricingEngine(engine);
        return option.NPV();
    }

    private void complex(final String what, final Object cpp, final Supplier<Complex> calculated) {
        check.values(what, cpp, () -> {
            final Complex z = calculated.get();
            return new double[] { z.real(), z.imag() };
        });
    }

    private void price(final String what, final Object cpp, final DoubleSupplier calculated) {
        check.value(what, cpp, calculated);
    }

    @Test
    public void characteristicFunctionsAndPrices() {
        final Complex[] frequencies = { new Complex(0.0, 0.0), new Complex(0.0, -1.0), new Complex(0.5, -0.5),
                new Complex(3.0, -0.5), new Complex(3.0, -0.2), new Complex(-3.0, -0.7), new Complex(0.0, -0.5),
                new Complex(20.0, -0.5), new Complex(7.0, 0.0) };
        for (final Object o : (JSONArray) cpp("routes")) {
            final JSONObject row = (JSONObject) o;
            final Approximation route = ROUTES[row.getInt("route")];
            final double hurst = row.getDouble("hurst");
            final double rho = row.getDouble("rho");
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.01, rho, hurst), 128, 128, route,
                    20);
            final String set = route + ", hurst " + hurst + ", rho " + rho + ", ";
            int k = 0;
            for (final Complex z : frequencies) {
                for (final double t : new double[] { 0.01, 0.25, 2.0 }) {
                    final JSONArray values = row.getJSONArray("chf").getJSONArray(k++);
                    final String what = set + "z " + z + ", t " + t;
                    complex(what + ", solution", values.get(0), () -> engine.riccatiSolution(z, t));
                    complex(what + ", logarithm", values.get(1), () -> engine.lnChF(z, t));
                    complex(what + ", function", values.get(2), () -> engine.chF(z, t));
                }
            }
            k = 0;
            for (final double strike : new double[] { 75.0, 100.0, 130.0 }) {
                for (final double t : new double[] { 0.02, 0.25, 1.0, 2.0 }) {
                    price(set + "call " + strike + " at " + t, row.getJSONArray("prices").get(k++),
                            () -> engine.priceVanillaPayoff(call(strike), t));
                }
            }
            price(set + "put", row.get("put"),
                    () -> engine.priceVanillaPayoff(new PlainVanillaPayoff(Option.Type.Put, 90.0), 1.0));
            check.same(set + "evaluations", row.get("evaluations"), engine::numberOfEvaluations);
        }
        check.assertNoDifference();
    }

    /** The Adams scheme grows without bound there, and the integrand takes these values for zero. */
    @Test
    public void frequenciesBeyondTheTimeGrid() {
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.01, -0.7, 0.1), 128, 32);
        final JSONObject expected = (JSONObject) cpp("coarse grid");
        final double[] frequencies = { 10.0, 30.0, 60.0, 100.0, 200.0, 1000.0 };
        for (int i = 0; i < frequencies.length; ++i) {
            final Complex z = new Complex(frequencies[i], -0.5);
            final JSONArray value = expected.getJSONArray("chf").getJSONArray(i);
            if (value.isNull(0)) {
                final Complex calculated = engine.chF(z, 2.0);
                assertFalse("z " + z + ": " + calculated,
                        Double.isFinite(calculated.real()) && Double.isFinite(calculated.imag()));
            } else {
                complex("z " + z, value, () -> engine.chF(z, 2.0));
            }
        }
        final double[] strikes = { 75.0, 100.0, 130.0 };
        for (int i = 0; i < strikes.length; ++i) {
            final PlainVanillaPayoff payoff = call(strikes[i]);
            price("call " + strikes[i], expected.getJSONArray("prices").get(i), () -> engine.priceVanillaPayoff(payoff, 2.0));
        }
        check.assertNoDifference();
    }

    @Test
    public void integrations() {
        final Map<String, Supplier<FourierIntegration>> integrations = Map.ofEntries(
                Map.entry("gauss_laguerre", () -> FourierIntegration.gaussLaguerre(64)),
                Map.entry("gauss_legendre", () -> FourierIntegration.gaussLegendre(64)),
                Map.entry("gauss_chebyshev", () -> FourierIntegration.gaussChebyshev(64)),
                Map.entry("gauss_chebyshev_2nd", () -> FourierIntegration.gaussChebyshev2nd(64)),
                Map.entry("discrete_simpson", () -> FourierIntegration.discreteSimpson(200)),
                Map.entry("discrete_trapezoid", () -> FourierIntegration.discreteTrapezoid(200)),
                Map.entry("gauss_lobatto", () -> FourierIntegration.gaussLobatto(1e-6, 1e-6, 10000)),
                Map.entry("gauss_kronrod", () -> FourierIntegration.gaussKronrod(1e-6)),
                Map.entry("simpson", () -> FourierIntegration.simpson(1e-5)),
                Map.entry("trapezoid", () -> FourierIntegration.trapezoid(1e-4)),
                Map.entry("exp_sinh", () -> FourierIntegration.expSinh(1e-6)),
                Map.entry("tanh_sinh", () -> FourierIntegration.tanhSinh(1e-6)));
        final RoughHestonModel model = usual(0.0, -0.7, 0.1);
        for (final Object o : (JSONArray) cpp("integrations")) {
            final JSONArray row = (JSONArray) o;
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model,
                    integrations.get(row.getString(1)).get(), 64, row.getDouble(2), row.getDouble(3), ROUTES[row.getInt(0)],
                    10);
            price("price " + row, row.get(4), () -> engine.priceVanillaPayoff(call(110.0), 0.5));
            check.same("evaluations " + row, row.get(5), engine::numberOfEvaluations);
        }

        final AnalyticRoughHestonEngine laguerre = new AnalyticRoughHestonEngine(model);
        final AnalyticRoughHestonEngine lobatto = new AnalyticRoughHestonEngine(model,
                FourierIntegration.gaussLobatto(1e-10, 1e-10, 100000));
        int k = 0;
        for (final double strike : new double[] { 75.0, 100.0, 130.0 }) {
            for (final int months : new int[] { 3, 12 }) {
                final JSONArray row = ((JSONArray) cpp("integration consistency")).getJSONArray(k++);
                final VanillaOption option = option(call(strike), months);
                final String what = strike + ", " + months + "M, ";
                price(what + "Laguerre", row.get(0), () -> price(option, laguerre));
                price(what + "Lobatto", row.get(1), () -> price(option, lobatto));
                check.same(what + "evaluations", row.get(2), lobatto::numberOfEvaluations);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void manyTimeSteps() {
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.0, -0.7, 0.1), 128, 512);
        int k = 0;
        for (final double strike : new double[] { 75.0, 100.0, 130.0 }) {
            for (final double t : new double[] { 0.25, 1.0, 2.0 }) {
                price(strike + " at " + t, ((JSONArray) cpp("known values")).get(k++),
                        () -> engine.priceVanillaPayoff(call(strike), t));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void hestonLimit() {
        int i = 0;
        for (final double[] p : new double[][] { { 0.05, 1.5, 0.04, 0.5, -0.75 }, { 0.05, 1.5, 0.04, 0.5, 0.02 },
                { 0.05, 1.5, 0.04, 0.1, -0.75 } }) {
            for (final Approximation route : ROUTES) {
                final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(
                        model(0.05, 0.02, new SimpleQuote(100.0), p[0], p[1], p[2], p[3], p[4], 0.5), 128,
                        route == Approximation.AdamsPredictorCorrector ? 512 : 256, route);
                final JSONArray expected = ((JSONArray) cpp("heston limit")).getJSONArray(i++);
                int k = 0;
                for (final double strike : new double[] { 80.0, 90.0, 100.0, 110.0, 125.0 }) {
                    for (final int months : new int[] { 6, 12, 24 }) {
                        price(route + ", sigma " + p[3] + ", rho " + p[4] + ", put " + strike + ", " + months + "M",
                                expected.get(k++),
                                () -> price(option(new PlainVanillaPayoff(Option.Type.Put, strike), months), engine));
                    }
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void changesOfTheModel() {
        for (final Approximation route : ROUTES) {
            final SimpleQuote spot = new SimpleQuote(100.0);
            final RoughHestonModel model = model(0.03, 0.01, spot, 0.04, 1.5, 0.04, 0.3, -0.7, 0.1);
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model, 128, 64, route);
            final JSONArray expected = ((JSONArray) cpp("changes of the model")).getJSONArray(route.ordinal());
            price(route + ", start", expected.get(0), () -> engine.priceVanillaPayoff(call(100.0), 1.0));
            final Array params = model.params();
            params.set(5, 0.3);
            model.setParams(params);
            price(route + ", Hurst exponent", expected.get(1), () -> engine.priceVanillaPayoff(call(100.0), 1.0));
            spot.setValue(107.0);
            price(route + ", spot", expected.get(2), () -> engine.priceVanillaPayoff(call(100.0), 1.0));
        }
        check.assertNoDifference();
    }

    @Test
    public void optionsArePricedAgainAfterAChange() {
        final SimpleQuote spot = new SimpleQuote(100.0);
        final VanillaOption option = option(call(100.0), 12);
        final double first = price(option, new AnalyticRoughHestonEngine(
                model(0.03, 0.01, spot, 0.04, 0.3, 0.04, 0.4, -0.7, 0.1), 32, 16, Approximation.Pade));
        spot.setValue(107.0);
        assertTrue(option.NPV() > first + 1.0);
    }

    @Test
    public void messages() {
        final RoughHestonModel model = usual(0.0, -0.7, 0.15);
        final FourierIntegration integration = FourierIntegration.gaussLaguerre(16);
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model, 16, 8);
        final AnalyticRoughHestonEngine pade = new AnalyticRoughHestonEngine(model, 16, 8, Approximation.Pade);
        final Date inAYear = today.add(365);
        final Map<String, Runnable> refused = Map.ofEntries(
                Map.entry("integration order", () -> new AnalyticRoughHestonEngine(model, 193, 0)),
                Map.entry("time steps", () -> new AnalyticRoughHestonEngine(model, 128, 0, Approximation.Pade, 0)),
                Map.entry("factors", () -> new AnalyticRoughHestonEngine(model, 128, 8, Approximation.Pade, 0)),
                Map.entry("time steps with integration",
                        () -> new AnalyticRoughHestonEngine(model, integration, 0, 1e-25, 0.0, Approximation.Pade, 0)),
                Map.entry("alpha zero",
                        () -> new AnalyticRoughHestonEngine(model, integration, 256, 1e-25, 0.0, Approximation.Pade, 0)),
                Map.entry("alpha minus one", () -> new AnalyticRoughHestonEngine(model, integration, 256, 1e-25, -1.0)),
                Map.entry("alpha", () -> new AnalyticRoughHestonEngine(model, integration, 256, 1e-25, 0.5123456789)),
                Map.entry("factors with integration",
                        () -> new AnalyticRoughHestonEngine(model, integration, 256, 1e-25, -0.5, Approximation.Lifted, 0)),
                Map.entry("maturity zero", () -> engine.priceVanillaPayoff(call(100.0), 0.0)),
                Map.entry("maturity negative", () -> engine.priceVanillaPayoff(call(100.0), -1.0)),
                Map.entry("maturity today", () -> engine.priceVanillaPayoff(call(100.0), today)),
                Map.entry("riccati maturity", () -> engine.riccatiSolution(Complex.ONE, 0.0)),
                Map.entry("adams maturity", () -> engine.chF(Complex.ONE, -0.5)),
                Map.entry("lifted maturity",
                        () -> new AnalyticRoughHestonEngine(model, 16, 8, Approximation.Lifted).chF(Complex.ONE, -0.5)),
                Map.entry("spot", () -> new AnalyticRoughHestonEngine(
                        model(0.03, 0.01, new SimpleQuote(0.0), 0.04, 0.3, 0.04, 0.4, -0.7, 0.15), 16, 8)
                        .priceVanillaPayoff(call(100.0), 1.0)),
                Map.entry("american",
                        () -> price(new VanillaOption(call(100.0), new AmericanExercise(today.clone(), inAYear)), engine)),
                Map.entry("payoff", () -> price(new VanillaOption(new CashOrNothingPayoff(Option.Type.Call, 100.0, 1.0),
                        new EuropeanExercise(inAYear)), engine)),
                // z (z + i) + (kappa / sigma)^2 is zero there
                Map.entry("pade singular", () -> new AnalyticRoughHestonEngine(
                        model(0.03, 0.0, new SimpleQuote(100.0), 0.04, 0.46875, 0.04, 0.5, 0.0, 0.15), 16, 8,
                        Approximation.Pade).riccatiSolution(new Complex(0.0, 0.5625), 1.0)),
                Map.entry("pade denominator", () -> pade.chF(new Complex(1.23456789e-7, 2e-9), 1.0)));
        refused.forEach((name, f) -> check.error(name, cpp(name), f));
        check.assertNoDifference();
    }

    /** The moment for the control variate where the Adams scheme grows without bound: not positive, infinite or NaN. */
    @Test
    public void momentsWithoutBound() {
        final JSONArray rows = (JSONArray) cpp("moment");
        assertEquals(5, rows.length());
        for (final Object o : rows) {
            final JSONArray row = (JSONArray) o;
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(
                    model(0.03, 0.0, new SimpleQuote(100.0), 0.04, 50.0, 0.04, 5.0, -0.7, row.getDouble(0)), 16,
                    row.getInt(1));
            check.error("hurst " + row.get(0) + ", time steps " + row.get(1), row.get(2),
                    () -> engine.priceVanillaPayoff(call(100.0), 100.0));
        }
        check.assertNoDifference();
    }
}
