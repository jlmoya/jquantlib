/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertTrue;

import org.json.JSONObject;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.Complex;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticBSMHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonHullWhiteEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests {@link AnalyticHestonHullWhiteEngine} against C++ (probe
 * {@code pricingengines/vanilla/analytic_heston_hull_white_probe.cpp}) and against theory. The C++ test of this engine
 * is in {@code hybridhestonhullwhiteprocess.cpp}.
 */
public class AnalyticHestonHullWhiteEngineTest {

    private static final ReferenceReader REF = ReferenceReader
            .load("pricingengines/vanilla/analytic_heston_hull_white");

    private final Date today = new Date(15, Month.July, 2026);
    private final DayCounter dc = new Actual365Fixed();
    private final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
    private final Handle<YieldTermStructure> rTS = flatRate(0.0525);
    private final Handle<YieldTermStructure> qTS = flatRate(0.04);

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private Handle<YieldTermStructure> flatRate(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, dc));
    }

    private HestonModel hestonModel(final double v0, final double kappa, final double theta, final double sigma,
            final double rho) {
        return new HestonModel(new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma, rho));
    }

    private double price(final PricingEngine engine, final Option.Type type, final int years, final double moneyness) {
        final Date maturity = today.add(years * 365);
        final double fwd = spot.currentLink().value() * qTS.currentLink().discount(maturity)
                / rTS.currentLink().discount(maturity);
        final EuropeanOption option = new EuropeanOption(new PlainVanillaPayoff(type, moneyness * fwd),
                new EuropeanExercise(maturity));
        option.setPricingEngine(engine);
        return option.NPV();
    }

    @Test
    public void matchesCpp() {
        final HestonModel heston = hestonModel(0.04, 1.0, 0.04, 0.4, -0.7);
        for (final String name : REF.caseNames()) {
            final JSONObject in = REF.getCase(name).inputs();
            final JSONObject expected = (JSONObject) REF.getCase(name).expectedRaw();
            final HullWhite hullWhite = new HullWhite(rTS, in.getDouble("a"), in.getDouble("sigma"));
            final PricingEngine defaultEngine = new AnalyticHestonHullWhiteEngine(heston, hullWhite);
            final PricingEngine adaptiveEngine = new AnalyticHestonHullWhiteEngine(heston, hullWhite, 1e-10, 1000000);

            int n = 0;
            for (final Object years : in.getJSONArray("years")) {
                for (final Object moneyness : in.getJSONArray("moneyness")) {
                    for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
                        final String option = name + ", " + type + ", years " + years + ", moneyness " + moneyness;
                        final int y = ((Number) years).intValue();
                        final double m = ((Number) moneyness).doubleValue();
                        assertTight(option + ", default", expected.getJSONArray("default").getDouble(n),
                                price(defaultEngine, type, y, m));
                        assertTight(option + ", adaptive", expected.getJSONArray("adaptive").getDouble(n),
                                price(adaptiveEngine, type, y, m));
                        ++n;
                    }
                }
            }
        }
    }

    private static void assertTight(final String message, final double expected, final double calculated) {
        assertTrue(message + ": " + expected + ", " + calculated, Tolerance.tight(calculated, expected));
    }

    /** With an almost constant variance the price is that of the Black-Scholes-Merton Hull-White engine. */
    @Test
    public void constantVarianceGivesTheBlackScholesHullWhitePrice() {
        final double vol = 0.25;
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(today, new NullCalendar(), vol, dc));
        final HullWhite hullWhite = new HullWhite(rTS, 0.01, 0.01);
        final PricingEngine bsmEngine = new AnalyticBSMHullWhiteEngine(0.0,
                new BlackScholesMertonProcess(spot, qTS, rTS, volTS), hullWhite);
        final PricingEngine hestonEngine = new AnalyticHestonHullWhiteEngine(
                hestonModel(vol * vol, 100.0, vol * vol, 1e-5, 0.0), hullWhite);

        for (final int years : new int[] { 1, 5, 10 }) {
            for (final double moneyness : new double[] { 0.7, 1.0, 1.4 }) {
                for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
                    assertTight(type + ", years " + years + ", moneyness " + moneyness,
                            price(bsmEngine, type, years, moneyness), price(hestonEngine, type, years, moneyness));
                }
            }
        }
    }

    /**
     * The additional term contains half the variance of the integrated short rate, which is the integral of
     * {@code (sigma * (1 - exp(-a * s)) / a)^2}.
     */
    @Test
    public void additionalTerm() {
        final double sigma = 0.01;
        final int years = 5;
        for (final double a : new double[] { 0.05, 1e-6 }) {
            final ExposedEngine engine = new ExposedEngine(hestonModel(0.04, 1.0, 0.04, 0.4, -0.7),
                    new HullWhite(rTS, a, sigma));
            price(engine, Option.Type.Call, years, 1.0);

            final double m = 0.5 * new GaussLobattoIntegral(10000, 1e-15).op(s -> {
                final double b = -sigma * Math.expm1(-a * s) / a;
                return b * b;
            }, 0.0, years);

            final double u = 2.0;
            for (int j = 1; j <= 2; ++j) {
                final Complex term = engine.addOnTerm(u, years, j);
                final String message = "a " + a + ", j " + j;
                assertTight(message + ", real part", -m * u * u, term.real());
                assertTight(message + ", imaginary part", j == 1 ? m * u : -m * u, term.imag());
            }
        }
    }

    private static final class ExposedEngine extends AnalyticHestonHullWhiteEngine {

        ExposedEngine(final HestonModel hestonModel, final HullWhite hullWhiteModel) {
            super(hestonModel, hullWhiteModel);
        }

        @Override
        protected Complex addOnTerm(final double u, final double t, final int j) {
            return super.addOnTerm(u, t, j);
        }
    }
}
