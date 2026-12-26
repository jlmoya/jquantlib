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
package org.jquantlib.testsuite.model.equity;

import static org.jquantlib.math.ode.RiemannLiouvilleWeights.riemannLiouvilleIntegral;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.integrals.FourierIntegration;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.ode.FractionalAdams;
import org.jquantlib.math.ode.FractionalKernelApproximation;
import org.jquantlib.math.ode.RiemannLiouvilleWeights;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.BlackCalibrationHelper.CalibrationErrorType;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.equity.HestonModelHelper;
import org.jquantlib.model.equity.RoughHestonModel;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticRoughHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticRoughHestonEngine.Approximation;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/roughhestonmodel.cpp} (v1.44.1), with its parameters and tolerances, and the parameters of
 * {@link RoughHestonModel} against {@code cpp/probes/pricingengines/vanilla/rough_heston_probe.cpp}. More digits of the engine are
 * in {@code AnalyticRoughHestonEngineTest}.
 */
public class RoughHestonModelTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/rough_heston");

    private final Date today = new Date(2, Month.July, 2026);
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

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today.clone(), rate, new Actual365Fixed()));
    }

    /** A spot price of 100. */
    private HestonProcess process(final double r, final double q, final double v0, final double kappa, final double theta,
            final double sigma, final double rho) {
        return new HestonProcess(flat(r), flat(q), new Handle<Quote>(new SimpleQuote(100.0)), v0, kappa, theta, sigma, rho);
    }

    /** The parameters that most of the cases use. */
    private RoughHestonModel usual(final double r, final double q, final double rho, final double hurst) {
        return new RoughHestonModel(process(r, q, 0.04, 0.3, 0.04, 0.4, rho), hurst);
    }

    private static PlainVanillaPayoff call(final double strike) {
        return new PlainVanillaPayoff(Option.Type.Call, strike);
    }

    private static double price(final VanillaOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        return option.NPV();
    }

    private Date inMonths(final int months) {
        return today.add(new Period(months, TimeUnit.Months));
    }

    private static double[] each(final double... values) {
        return values;
    }

    private static void close(final String what, final double expected, final double calculated, final double tolerance) {
        assertEquals(what, expected, calculated, tolerance);
    }

    private static void close(final String what, final Complex expected, final Complex calculated, final double tolerance) {
        final double error = calculated.sub(expected).abs();
        assertTrue(what + ": " + calculated + ", expected " + expected, error <= tolerance);
    }

    // ---- fractional equations ---------------------------------------------------------------------------------------

    @Test
    public void testFractionalAdamsScheme() {
        // D^a y = Gamma(5) / Gamma(5 - a) t^(4 - a) + t^4 - y with y(0) = 0 has the solution t^4
        final double alpha = 0.6;
        final GammaFunction gamma = new GammaFunction();
        final double g = gamma.value(5.0) / gamma.value(5.0 - alpha);
        final FractionalAdams adams = new FractionalAdams(alpha);
        final ToDoubleFunction<Integer> maxError = steps -> {
            final double[] y = adams.solve((t, x) -> g * Math.pow(t, 4 - alpha) + t * t * t * t - x, 0.0, 1.0, steps);
            double error = 0.0;
            for (int i = 0; i <= steps; ++i) {
                final double t = (double) i / steps;
                error = Math.max(error, Math.abs(y[i] - t * t * t * t));
            }
            return error;
        };
        final double coarse = maxError.applyAsDouble(100);
        final double fine = maxError.applyAsDouble(200);
        assertTrue("error " + fine, fine <= 3e-4);
        // the order of convergence is 1 + alpha, so half of the step gives about a third of the error
        assertTrue("ratio " + coarse / fine, coarse / fine >= 2.2);

        // D^a y = -y with y(0) = 1 has the Mittag-Leffler function E_a(-t^a) as its solution
        double mittagLeffler = 0.0;
        double sign = 1.0;
        for (int k = 0; k < 100; ++k, sign = -sign) {
            mittagLeffler += sign / gamma.value(alpha * k + 1.0);
        }
        close("Mittag-Leffler", mittagLeffler, adams.solve((t, x) -> -x, 1.0, 1.0, 400)[400], 1e-4);

        // D^a z = i omega z with z(0) = 1 has the solution E_a(i omega t^a)
        final Complex lambda = new Complex(0.0, 1.5);
        Complex reference = Complex.ZERO;
        Complex term = Complex.ONE;
        for (int k = 0; k < 100; ++k, term = term.mul(lambda)) {
            reference = reference.add(term.div(gamma.value(alpha * k + 1.0)));
        }
        close("complex Mittag-Leffler", reference,
                adams.solveComplex((t, x) -> lambda.mul(x), Complex.ONE, 1.0, 400)[400], 1e-4);
    }

    @Test
    public void testRiemannLiouvilleIntegral() {
        // I^a t^p = Gamma(p + 1) / Gamma(p + 1 + a) t^(p + a)
        final int steps = 500;
        final double tMax = 2.0;
        final double dt = tMax / steps;
        final Complex factor = new Complex(1.0, 1.0);
        final GammaFunction gamma = new GammaFunction();
        for (final double p : each(1.0, 2.0, 3.0)) {
            final double[] y = new double[steps + 1];
            final Complex[] z = new Complex[steps + 1];
            for (int i = 0; i <= steps; ++i) {
                y[i] = Math.pow(i * dt, p);
                z[i] = factor.mul(y[i]);
            }
            final double tolerance = p == 1.0 ? 1e-12 : 5e-5;
            for (final double a : each(0.0, 0.25, 0.6, 1.0)) {
                final String what = "p " + p + ", alpha " + a;
                final double expected = gamma.value(p + 1.0) / gamma.value(p + 1.0 + a) * Math.pow(tMax, p + a);
                close(what, expected, riemannLiouvilleIntegral(y, a, dt), tolerance);
                close(what, factor.mul(expected), riemannLiouvilleIntegral(z, a, dt), tolerance);
            }
        }
    }

    @Test
    public void testRiemannLiouvilleWeightReuse() {
        // an object that is used again gives exactly what one gives that was built for the call
        for (final int steps : new int[] { 1, 2, 256 }) {
            final double[] y = new double[steps + 1];
            final Complex[] z = new Complex[steps + 1];
            for (int i = 0; i <= steps; ++i) {
                final double x = (double) i / steps;
                y[i] = Math.exp(-0.7 * x) * (1.0 + x * x);
                z[i] = new Complex(y[i], Math.sin(37.0 * x));
            }
            for (final double alpha : each(0.0, 0.25, 1.0)) {
                final RiemannLiouvilleWeights reused = new RiemannLiouvilleWeights(alpha, steps);
                for (final double dt : each(1e-3, 0.5)) {
                    final String what = "alpha " + alpha + ", steps " + steps + ", dt " + dt;
                    close(what, riemannLiouvilleIntegral(y, alpha, dt), reused.integrate(y, dt), 0.0);
                    assertEquals(what, riemannLiouvilleIntegral(z, alpha, dt), reused.integrate(z, dt));
                }
            }
        }

        final int steps = 64;
        final double dt = 0.01;
        final double[] y = new double[steps + 1];
        for (int i = 0; i <= steps; ++i) {
            y[i] = 1.0 + Math.sin(i);
        }
        // the weights for alpha = 1 are those of the trapezoidal rule
        double trapezoid = 0.5 * (y[0] + y[steps]);
        for (int i = 1; i < steps; ++i) {
            trapezoid += y[i];
        }
        trapezoid *= dt;
        close("trapezoidal rule", trapezoid, new RiemannLiouvilleWeights(1.0, steps).integrate(y, dt), 1e-12 * trapezoid);

        assertThrows(LibraryException.class, () -> new RiemannLiouvilleWeights(0.6, 0));
        assertThrows(LibraryException.class, () -> new RiemannLiouvilleWeights(-1e-8, steps));
        assertThrows(LibraryException.class, () -> new RiemannLiouvilleWeights(0.6, steps - 1).integrate(y, dt));
        assertThrows(LibraryException.class, () -> new RiemannLiouvilleWeights(0.6, steps).integrate(y, 0.0));
    }

    @Test
    public void testFractionalKernelApproximation() {
        final double tMax = 1.0;
        for (final double hurst : each(0.05, 0.1, 0.3)) {
            final double alpha = hurst + 0.5;
            double previousError = Constants.QL_MAX_REAL;
            for (final int n : new int[] { 10, 20, 40, 80 }) {
                final String what = "hurst " + hurst + ", factors " + n;
                final FractionalKernelApproximation kernel = new FractionalKernelApproximation(alpha, n, tMax);
                assertEquals(what, n, kernel.size());
                final Array weights = kernel.weights();
                final Array rates = kernel.rates();
                for (int i = 0; i < n; ++i) {
                    assertTrue(what + ", node " + i, weights.get(i) >= 0.0 && rates.get(i) >= 0.0);
                    assertTrue(what + ", node " + i, i == 0 || rates.get(i) > rates.get(i - 1));
                }
                final double error = kernelError(kernel, alpha, tMax);
                assertTrue(what + ", error " + error + " after " + previousError, error <= previousError / 1.7);
                previousError = error;
            }
        }

        // for alpha = 1 the first interval has the whole mass, and the approximation is the kernel
        final FractionalKernelApproximation classical = new FractionalKernelApproximation(1.0, 20, tMax);
        final double tolerance = 10 * Constants.QL_EPSILON;
        close("weight", 1.0, classical.weights().get(0), tolerance);
        close("rate", 0.0, classical.rates().get(0), 0.0);
        for (int i = 1; i < classical.size(); ++i) {
            close("weight " + i, 0.0, classical.weights().get(i), tolerance);
        }
        for (final double t : each(0.1, 0.5, 1.0)) {
            close("kernel at " + t, 1.0, classical.op(t), tolerance);
        }
    }

    /** The relative error on (0, tMax], with points that are dense next to the singularity. */
    private static double kernelError(final FractionalKernelApproximation kernel, final double alpha, final double tMax) {
        final int m = 6;
        final int q = 4000;
        final GammaFunction gamma = new GammaFunction();
        double error = 0.0;
        for (int j = 0; j < q; ++j) {
            final double u = (j + 0.5) / q;
            final double t = tMax * Math.pow(u, m);
            final double weight = tMax * m * Math.pow(u, m - 1) / q;
            final double exact = Math.pow(t, alpha - 1.0) / gamma.value(alpha);
            error += weight * Math.abs(kernel.op(t) - exact);
        }
        return error / (Math.pow(tMax, alpha) / gamma.value(1.0 + alpha));
    }

    // ---- the engine with the Adams scheme --------------------------------------------------------------------------

    @Test
    public void testWeightCacheInvalidation() {
        for (final Approximation approximation : new Approximation[] { Approximation.AdamsPredictorCorrector,
                Approximation.Pade }) {
            final RoughHestonModel model = new RoughHestonModel(process(0.03, 0.01, 0.04, 1.5, 0.04, 0.3, -0.7), 0.1);
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model, 128, 64, approximation);
            final double first = engine.priceVanillaPayoff(call(100.0), 1.0);

            final Array params = model.params();
            params.set(5, 0.3);
            model.setParams(params);
            final double moved = engine.priceVanillaPayoff(call(100.0), 1.0);

            final double reference = new AnalyticRoughHestonEngine(
                    new RoughHestonModel(process(0.03, 0.01, 0.04, 1.5, 0.04, 0.3, -0.7), 0.3), 128, 64, approximation)
                    .priceVanillaPayoff(call(100.0), 1.0);
            close(approximation + ", moved Hurst exponent", reference, moved, 1e-12);
            assertTrue(approximation + ": " + first + ", " + moved, Math.abs(moved - first) >= 1e-6);
        }
    }

    @Test
    public void testEquivalenceWithHestonModel() {
        for (final double[] p : new double[][] { { 0.05, 1.5, 0.04, 0.5, -0.75 }, { 0.05, 1.5, 0.04, 0.5, 0.02 },
                { 0.05, 1.5, 0.04, 0.1, -0.75 } }) {
            final AnalyticRoughHestonEngine rough = new AnalyticRoughHestonEngine(
                    new RoughHestonModel(process(0.05, 0.02, p[0], p[1], p[2], p[3], p[4]), 0.5), 128, 512);
            final AnalyticHestonEngine heston = new AnalyticHestonEngine(
                    new HestonModel(process(0.05, 0.02, p[0], p[1], p[2], p[3], p[4])), 192);
            final String set = "sigma " + p[3] + ", rho " + p[4];
            for (final double u : each(0.5, 1.0, 5.0, 10.0, 25.0, 50.0)) {
                for (final double t : each(0.5, 2.0)) {
                    final Complex z = new Complex(u, -0.5);
                    close(set + ", u " + u + ", t " + t, heston.chF(z, t), rough.chF(z, t), 1e-5);
                }
            }
            for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
                for (final double strike : each(80.0, 90.0, 100.0, 110.0, 125.0)) {
                    for (final int months : new int[] { 6, 12, 24 }) {
                        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike),
                                new EuropeanExercise(inMonths(months)));
                        final double calculated = price(option, rough);
                        close(set + ", " + type + " " + strike + ", " + months + "M", price(option, heston), calculated, 5e-4);
                    }
                }
            }
        }
    }

    @Test
    public void testIntegrationAlgorithmConsistency() {
        final RoughHestonModel model = usual(0.03, 0.0, -0.7, 0.1);
        final AnalyticRoughHestonEngine laguerre = new AnalyticRoughHestonEngine(model, 128, 256);
        final AnalyticRoughHestonEngine lobatto = new AnalyticRoughHestonEngine(model,
                FourierIntegration.gaussLobatto(1e-10, 1e-10, 100000), 256);
        for (final double strike : each(75.0, 100.0, 130.0)) {
            for (final int months : new int[] { 3, 12 }) {
                final VanillaOption option = new VanillaOption(call(strike), new EuropeanExercise(inMonths(months)));
                final double expected = price(option, laguerre);
                close(strike + ", " + months + "M", expected, price(option, lobatto), 1e-6);
            }
        }
    }

    @Test
    public void testKnownReferenceValues() {
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.03, 0.0, -0.7, 0.1), 128, 512);
        // from an implementation that is independent of QuantLib: maturity, strike, price
        for (final double[] reference : new double[][] {
                { 0.25, 75.0, 25.762400 }, { 0.25, 100.0, 3.793313 }, { 0.25, 130.0, 0.001586 },
                { 1.00, 75.0, 28.394103 }, { 1.00, 100.0, 8.336634 }, { 1.00, 130.0, 0.202295 },
                { 2.00, 75.0, 31.520600 }, { 2.00, 100.0, 12.722717 }, { 2.00, 130.0, 1.285820 } }) {
            close(reference[1] + " at " + reference[0], reference[2],
                    engine.priceVanillaPayoff(call(reference[1]), reference[0]), 5e-4);
        }
    }

    @Test
    public void testPutCallParity() {
        for (final double hurst : each(0.1, 0.3, 0.5)) {
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.03, 0.01, -0.7, hurst), 128, 256);
            for (final double strike : each(70.0, 100.0, 130.0)) {
                for (final double t : each(0.1, 1.0, 2.0)) {
                    final double difference = engine.priceVanillaPayoff(call(strike), t)
                            - engine.priceVanillaPayoff(new PlainVanillaPayoff(Option.Type.Put, strike), t);
                    final double df = flat(0.03).currentLink().discount(t);
                    final double fwd = 100.0 * flat(0.01).currentLink().discount(t) / df;
                    close("hurst " + hurst + ", " + strike + " at " + t, (fwd - strike) * df, difference, 1e-6);
                }
            }
        }
    }

    @Test
    public void testMonotonicityAndBounds() {
        checkMonotonicityAndBounds(new AnalyticRoughHestonEngine(usual(0.03, 0.01, -0.7, 0.15), 128, 256),
                each(60.0, 70.0, 80.0, 90.0, 100.0, 110.0, 120.0, 130.0, 140.0));
    }

    /** Prices of calls after one year fall with the strike, are convex and are between the bounds without arbitrage. */
    private void checkMonotonicityAndBounds(final AnalyticRoughHestonEngine engine, final double[] strikes) {
        final double df = flat(0.03).currentLink().discount(1.0);
        final double fwd = 100.0 * flat(0.01).currentLink().discount(1.0) / df;
        final double[] prices = new double[strikes.length];
        for (int i = 0; i < strikes.length; ++i) {
            prices[i] = engine.priceVanillaPayoff(call(strikes[i]), 1.0);
        }
        for (int i = 0; i < strikes.length; ++i) {
            final String what = "strike " + strikes[i] + ", price " + prices[i];
            assertTrue(what, prices[i] >= Math.max(fwd - strikes[i], 0.0) * df - 1e-8);
            assertTrue(what, prices[i] <= fwd * df + 1e-8);
            assertTrue(what, i == 0 || prices[i] <= prices[i - 1] + 1e-8);
            assertTrue(what, i == 0 || i + 1 == strikes.length
                    || prices[i + 1] - 2 * prices[i] + prices[i - 1] >= -1e-6);
        }
    }

    @Test
    public void testInputValidation() {
        final RoughHestonModel model = usual(0.03, 0.0, -0.7, 0.15);
        final FourierIntegration integration = FourierIntegration.gaussLaguerre(128);
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model, 128, 256);
        refused("at least one time step required", () -> new AnalyticRoughHestonEngine(model, 128, 0));
        refused("at least one time step required", () -> new AnalyticRoughHestonEngine(model, integration, 0));
        for (final double alpha : each(0.0, -1.0, 0.5)) {
            refused("must be in (-1, 0)", () -> new AnalyticRoughHestonEngine(model, integration, 256, 1e-25, alpha));
        }
        refused("maturity must be positive", () -> engine.priceVanillaPayoff(call(100.0), 0.0));
        refused("maturity must be positive", () -> engine.priceVanillaPayoff(call(100.0), -1.0));

        final VanillaOption american = new VanillaOption(call(100.0),
                new AmericanExercise(today.clone(), today.add(new Period(1, TimeUnit.Years))));
        refused("not an European option", () -> price(american, engine));
    }

    private static void refused(final String message, final Runnable f) {
        final String actual = assertThrows(LibraryException.class, f::run).getMessage();
        assertTrue(actual, actual.contains(message));
    }

    @Test
    public void testShortMaturitySkewExplosion() {
        final double flatRatio = skewRatio(0.5);
        // the skew at the money of rough volatility models grows as T^(H - 1/2) for T to zero
        for (final double hurst : each(0.05, 0.1, 0.3)) {
            final double ratio = skewRatio(hurst);
            final double expected = Math.pow(0.1 / 0.4, hurst - 0.5);
            close("hurst " + hurst, expected, ratio, 0.15 * expected);
            assertTrue("hurst " + hurst + ": " + ratio + ", Heston " + flatRatio, flatRatio <= 0.5 * (ratio + 1.0));
        }
    }

    /** The skew of the implied volatility at the money after 0.1 years over that after 0.4 years. */
    private double skewRatio(final double hurst) {
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.0, 0.0, -0.7, hurst), 128, 512);
        final double dk = 0.02;
        final ToDoubleFunction<Double> skew = t -> {
            final double[] volatilities = new double[2];
            for (int i = 0; i < 2; ++i) {
                final PlainVanillaPayoff payoff = call(100.0 * Math.exp(i == 0 ? -dk : dk));
                volatilities[i] = BlackFormula.blackFormulaImpliedStdDev(payoff, 100.0, engine.priceVanillaPayoff(payoff, t))
                        / Math.sqrt(t);
            }
            return (volatilities[1] - volatilities[0]) / (2 * dk);
        };
        return skew.applyAsDouble(0.1) / skew.applyAsDouble(0.4);
    }

    @Test
    public void testCalibration() {
        checkCalibration(Approximation.AdamsPredictorCorrector);
    }

    /** The parameters of a surface that comes from the same engine have to be found again. */
    private void checkCalibration(final Approximation approximation) {
        final double hurst = 0.12;
        final HestonProcess process = process(0.02, 0.0, 0.0225, 0.6, 0.04, 0.35, -0.65);
        final AnalyticRoughHestonEngine trueEngine = new AnalyticRoughHestonEngine(new RoughHestonModel(process, hurst), 64,
                256, approximation, 20);
        final YieldTermStructure rTS = process.riskFreeRate().currentLink();
        final YieldTermStructure qTS = process.dividendYield().currentLink();

        final RoughHestonModel model = new RoughHestonModel(new HestonProcess(process.riskFreeRate(),
                process.dividendYield(), process.s0(), 0.04, 1.0, 0.02, 0.25, -0.4), 0.2);
        final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(model, 64, 256, approximation, 20);

        final JSONObject cpp = (JSONObject) REFERENCE.getCase("calibration " + approximation.ordinal()).expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        final List<BlackCalibrationHelper> helpers = new ArrayList<>();
        for (final int months : new int[] { 3, 6, 12, 24 }) {
            final Date maturity = inMonths(months);
            final double t = new Actual365Fixed().yearFraction(today, maturity);
            final double df = rTS.discount(maturity);
            final double fwd = 100.0 * qTS.discount(maturity) / df;
            for (final double strike : each(80.0, 90.0, 100.0, 110.0, 120.0)) {
                final double price = trueEngine.priceVanillaPayoff(call(strike), maturity);
                final double volatility = BlackFormula.blackFormulaImpliedStdDev(call(strike), fwd, price, df) / Math.sqrt(t);
                check.value("volatility " + helpers.size(), cpp.getJSONArray("vols").get(helpers.size()), () -> volatility);
                final BlackCalibrationHelper helper = new HestonModelHelper(new Period(months, TimeUnit.Months),
                        new NullCalendar(), process.s0(), strike, new Handle<Quote>(new SimpleQuote(volatility)),
                        process.riskFreeRate(), process.dividendYield(), CalibrationErrorType.ImpliedVolError);
                helper.setPricingEngine(engine);
                helpers.add(helper);
            }
        }

        model.calibrate(helpers, new LevenbergMarquardt(1e-8, 1e-8, 1e-8), new EndCriteria(400, 40, 1e-8, 1e-8, 1e-8));
        double sse = 0.0;
        for (final BlackCalibrationHelper helper : helpers) {
            final double error = helper.calibrationError();
            sse += error * error;
        }
        assertTrue("sse " + sse + ", parameters " + model.params(), sse <= 1e-8);
        close("Hurst exponent", hurst, model.hurst(), 0.02);

        check.same("evaluations", cpp.get("evaluations"), model::functionEvaluation);
        check.same("end criteria", cpp.get("end"), () -> model.endCriteria().ordinal());
        // One-ulp input changes move the C++ fits by up to 1.71e-9 (Adams), 3.87e-10 (Pade)
        // and 2.57e-10 (Lifted) relative. Order is theta, kappa, sigma, rho, v0, H.
        final double[] parameterLimits = switch (approximation) {
            case AdamsPredictorCorrector -> new double[] { 4e-12, 1.4e-11, 4.5e-12, 1e-12, 1e-12, 1.5e-11 };
            case Pade -> new double[] { 9e-11, 3e-10, 1e-10, 7e-12, 1e-12, 3.3e-10 };
            case Lifted -> new double[] { 9e-11, 1.1e-10, 3e-11, 2.08e-11, 8.8e-12, 2.1e-10 };
        };
        final JSONArray expected = cpp.getJSONArray("params");
        final double[] actual = values(model.params());
        check.same("parameters, size", expected.length(), () -> actual.length);
        for (int i = 0; i < expected.length(); ++i) {
            final int index = i;
            check.value("parameters[" + i + "]", expected.get(i), parameterLimits[i], () -> actual[index]);
        }
        check.assertNoDifference();
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = a.get(i);
        }
        return values;
    }

    // ---- the rational approximation --------------------------------------------------------------------------------

    @Test
    public void testPadeRiccatiAsymptotics() {
        final double kappa = 0.3;
        final double sigma = 0.4;
        final double rho = -0.7;
        for (final double hurst : each(0.1, 0.3)) {
            final double a = hurst + 0.5;
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.0, 0.0, rho, hurst), 128, 256,
                    Approximation.Pade);
            for (final double u : each(0.5, 2.0, 5.0)) {
                final String what = "hurst " + hurst + ", u " + u;
                final Complex z = new Complex(u, -0.5);

                // for short times h / t^a tends to -z (z + i) / (2 Gamma(1 + a))
                final double tShort = 1e-7;
                final Complex b1 = z.mul(-0.5).mul(z.add(Complex.I)).div(new GammaFunction().value(1.0 + a));
                close(what + ", short time", b1, engine.riccatiSolution(z, tShort).div(Math.pow(tShort, a)), 1e-3 * b1.abs());

                // for long times h tends to the attracting root of the quadratic function
                final Complex w = Complex.real(kappa / sigma).sub(Complex.I.mul(z.mul(rho)));
                final Complex root = w.sub(z.mul(z.add(Complex.I)).add(w.mul(w)).sqrt()).div(sigma);
                close(what + ", long time", root, engine.riccatiSolution(z, 1e8), 1e-3 * root.abs());
            }
        }
    }

    @Test
    public void testPadeTrivialContour() {
        // for z = 0 and z = -i the solution is zero
        for (final double hurst : each(0.05, 0.2, 0.4)) {
            final AnalyticRoughHestonEngine engine = new AnalyticRoughHestonEngine(usual(0.0, 0.0, -0.7, hurst), 128, 256,
                    Approximation.Pade);
            for (final Complex z : new Complex[] { new Complex(0.0, 0.0), new Complex(0.0, -1.0) }) {
                for (final double t : each(0.01, 1.0, 5.0)) {
                    close("hurst " + hurst + ", z " + z + ", t " + t, Complex.ZERO, engine.riccatiSolution(z, t), 1e-10);
                }
            }
        }
    }

    /** The largest relative difference of two solutions of the Riccati equation on the contour that prices need. */
    private static double riccatiError(final AnalyticRoughHestonEngine engine, final AnalyticRoughHestonEngine reference) {
        double error = 0.0;
        for (final double u : each(0.5, 1.0, 2.0, 5.0, 10.0, 20.0)) {
            for (final double t : each(0.25, 1.0, 2.0)) {
                final Complex z = new Complex(u, -0.5);
                final Complex expected = reference.riccatiSolution(z, t);
                error = Math.max(error, engine.riccatiSolution(z, t).sub(expected).abs() / expected.abs());
            }
        }
        return error;
    }

    @Test
    public void testPadeAgainstAdamsRiccati() {
        for (final double hurst : each(0.05, 0.1, 0.2)) {
            for (final double rho : each(-0.7, 0.3)) {
                final RoughHestonModel model = usual(0.0, 0.0, rho, hurst);
                close("hurst " + hurst + ", rho " + rho, 0.0,
                        riccatiError(new AnalyticRoughHestonEngine(model, 128, 256, Approximation.Pade),
                                new AnalyticRoughHestonEngine(model, 128, 1024, Approximation.AdamsPredictorCorrector)),
                        2e-2);
            }
        }
    }

    @Test
    public void testPadeAgainstAdamsPricing() {
        for (final double hurst : each(0.05, 0.1, 0.2)) {
            for (final double rho : each(-0.7, 0.3)) {
                final RoughHestonModel model = usual(0.03, 0.01, rho, hurst);
                final AnalyticRoughHestonEngine adams = new AnalyticRoughHestonEngine(model, 128, 512,
                        Approximation.AdamsPredictorCorrector);
                final AnalyticRoughHestonEngine pade = new AnalyticRoughHestonEngine(model, 128, 256, Approximation.Pade);
                for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
                    for (final double strike : each(80.0, 90.0, 100.0, 110.0, 120.0)) {
                        for (final double t : each(0.25, 1.0, 2.0)) {
                            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, strike);
                            close("hurst " + hurst + ", rho " + rho + ", " + type + " " + strike + " at " + t,
                                    adams.priceVanillaPayoff(payoff, t), pade.priceVanillaPayoff(payoff, t), 5e-2);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testPadeHestonLimit() {
        final AnalyticRoughHestonEngine pade = new AnalyticRoughHestonEngine(
                new RoughHestonModel(process(0.05, 0.02, 0.05, 1.5, 0.04, 0.5, -0.75), 0.5), 128, 256, Approximation.Pade);
        final AnalyticHestonEngine heston = new AnalyticHestonEngine(
                new HestonModel(process(0.05, 0.02, 0.05, 1.5, 0.04, 0.5, -0.75)), 192);
        for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
            for (final double strike : each(80.0, 90.0, 100.0, 110.0, 125.0)) {
                for (final int months : new int[] { 6, 12, 24 }) {
                    final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike),
                            new EuropeanExercise(inMonths(months)));
                    final double calculated = price(option, pade);
                    final double expected = price(option, heston);
                    close(type + " " + strike + ", " + months + "M", expected, calculated, Math.max(0.05, 0.04 * expected));
                }
            }
        }
    }

    @Test
    public void testPadeMonotonicityAndBounds() {
        checkMonotonicityAndBounds(
                new AnalyticRoughHestonEngine(usual(0.03, 0.01, -0.7, 0.1), 128, 256, Approximation.Pade),
                each(70.0, 80.0, 90.0, 100.0, 110.0, 120.0, 130.0));
    }

    @Test
    public void testPadeCalibration() {
        checkCalibration(Approximation.Pade);
    }

    // ---- the lifted model -------------------------------------------------------------------------------------------

    @Test
    public void testLiftedAgainstAdamsRiccati() {
        for (final double hurst : each(0.05, 0.1, 0.2)) {
            for (final double rho : each(-0.7, 0.3)) {
                final RoughHestonModel model = usual(0.0, 0.0, rho, hurst);
                final AnalyticRoughHestonEngine adams = new AnalyticRoughHestonEngine(model, 128, 1024,
                        Approximation.AdamsPredictorCorrector);
                double previousError = Constants.QL_MAX_REAL;
                for (final int n : new int[] { 10, 40, 160 }) {
                    final double error = riccatiError(
                            new AnalyticRoughHestonEngine(model, 128, 512, Approximation.Lifted, n), adams);
                    assertTrue("hurst " + hurst + ", rho " + rho + ", factors " + n + ": " + error + " after "
                            + previousError, error <= previousError / 6.0);
                    previousError = error;
                }
                close("hurst " + hurst + ", rho " + rho, 0.0, previousError, 5e-3);
            }
        }
    }

    @Test
    public void testLiftedHestonLimit() {
        final AnalyticRoughHestonEngine lifted = new AnalyticRoughHestonEngine(
                new RoughHestonModel(process(0.05, 0.02, 0.05, 1.5, 0.04, 0.5, -0.75), 0.5), 128, 256, Approximation.Lifted);
        final AnalyticHestonEngine heston = new AnalyticHestonEngine(
                new HestonModel(process(0.05, 0.02, 0.05, 1.5, 0.04, 0.5, -0.75)), 192);
        for (final double strike : each(80.0, 90.0, 100.0, 110.0, 125.0)) {
            for (final int months : new int[] { 6, 12, 24 }) {
                final double expected = price(new VanillaOption(call(strike), new EuropeanExercise(inMonths(months))), heston);
                close(strike + ", " + months + "M", expected, lifted.priceVanillaPayoff(call(strike), inMonths(months)), 5e-4);
            }
        }
    }

    @Test
    public void testLiftedAgainstAdamsPricing() {
        for (final double hurst : each(0.05, 0.1, 0.2)) {
            for (final double rho : each(-0.7, 0.3)) {
                final RoughHestonModel model = usual(0.03, 0.01, rho, hurst);
                final AnalyticRoughHestonEngine adams = new AnalyticRoughHestonEngine(model, 128, 1024,
                        Approximation.AdamsPredictorCorrector);
                double previousError = Constants.QL_MAX_REAL;
                for (final int n : new int[] { 10, 40, 160 }) {
                    final AnalyticRoughHestonEngine lifted = new AnalyticRoughHestonEngine(model, 128, 512,
                            Approximation.Lifted, n);
                    double error = 0.0;
                    for (final double strike : each(80.0, 90.0, 100.0, 110.0, 120.0)) {
                        for (final double t : each(0.25, 1.0, 2.0)) {
                            error = Math.max(error, Math.abs(
                                    lifted.priceVanillaPayoff(call(strike), t) - adams.priceVanillaPayoff(call(strike), t)));
                        }
                    }
                    assertTrue("hurst " + hurst + ", rho " + rho + ", factors " + n + ": " + error + " after "
                            + previousError, error <= previousError / 4.0);
                    previousError = error;
                }
                close("hurst " + hurst + ", rho " + rho, 0.0, previousError, 3e-3);
            }
        }
    }

    @Test
    public void testLiftedCalibration() {
        checkCalibration(Approximation.Lifted);
    }

    // ---- the model ---------------------------------------------------------------------------------------------------

    @Test
    public void parametersAndConstraint() {
        final RoughHestonModel model = usual(0.03, 0.01, -0.7, 0.15);
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("model").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        check.values("parameters", cpp.get("params"), 0.0, () -> values(model.params()));
        check.values("getters", cpp.get("getters"), 0.0,
                () -> each(model.theta(), model.kappa(), model.sigma(), model.rho(), model.v0(), model.hurst()));
        for (final Object o : cpp.getJSONArray("constraint")) {
            final JSONArray row = (JSONArray) o;
            final Array params = model.params();
            params.set(row.getInt(0), row.getDouble(1));
            check.same("constraint " + row, row.get(2), () -> model.constraint().test(params));
        }
        check.assertNoDifference();
    }

    @Test
    public void onlyTheConstructorChecksTheHurstExponent() {
        final ReferenceCheck check = new ReferenceCheck();
        check.error("constructor", REFERENCE.getCase("model hurst").expectedRaw(), () -> usual(0.03, 0.01, -0.7, 0.51));
        check.assertNoDifference();

        assertEquals("no error", REFERENCE.getCase("model params").expectedString());
        final RoughHestonModel model = usual(0.03, 0.01, -0.7, 0.15);
        final Array params = model.params();
        params.set(5, 0.51);
        model.setParams(params);
        close("Hurst exponent", 0.51, model.hurst(), 0.0);
    }

    @Test
    public void newParametersMakeANewProcess() {
        final HestonProcess process = process(0.03, 0.01, 0.04, 0.3, 0.04, 0.4, -0.7);
        final RoughHestonModel model = new RoughHestonModel(process, 0.15);
        assertSame(process, model.process());

        model.setParams(new Array(new double[] { 0.05, 1.5, 0.2, -0.5, 0.03, 0.3 }));
        final HestonProcess changed = model.process();
        assertNotSame(process, changed);
        assertEquals(0.05, changed.theta(), 0.0);
        assertEquals(1.5, changed.kappa(), 0.0);
        assertEquals(0.2, changed.sigma(), 0.0);
        assertEquals(-0.5, changed.rho(), 0.0);
        assertEquals(0.03, changed.v0(), 0.0);
        assertSame(process.s0(), changed.s0());
        assertSame(process.riskFreeRate(), changed.riskFreeRate());
        assertSame(process.dividendYield(), changed.dividendYield());
    }

    @Test
    public void marketDataNotifiesTheObserversOfTheModel() {
        final SimpleQuote spot = new SimpleQuote(100.0);
        final RoughHestonModel model = new RoughHestonModel(
                new HestonProcess(flat(0.03), flat(0.01), new Handle<Quote>(spot), 0.04, 0.3, 0.04, 0.4, -0.7), 0.15);
        final Flag flag = new Flag();
        model.addObserver(flag);
        spot.setValue(101.0);
        assertTrue(flag.isUp());
    }
}
