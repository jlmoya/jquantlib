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

/*
 Copyright (C) 2008 Yee Man Chan

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/
package org.jquantlib.testsuite.model.volatility;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.BlackCalibrationHelper.CalibrationErrorType;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.equity.GjrGarchModel;
import org.jquantlib.model.equity.HestonModelHelper;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticGJRGARCHEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanGJRGARCHEngine;
import org.jquantlib.processes.GjrGarchProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/** C++ {@code test-suite/gjrgarchmodel.cpp}. */
public class GjrGarchModelTest {

    public GjrGarchModelTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testEngines() {
        QL.info("Testing Monte Carlo GJR-GARCH engine against analytic GJR-GARCH engine...");

        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final Date today = new Settings().evaluationDate().clone();
        final Handle<YieldTermStructure> riskFreeTS =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.05, dayCounter));
        final Handle<YieldTermStructure> dividendTS =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.0, dayCounter));

        final double omega = 2.0e-6;
        final double alpha = 0.024;
        final double beta = 0.93;
        final double gamma = 0.059;
        final int[] maturity = {90, 180};
        final double[] strike = {35, 40, 45, 50, 55, 60};
        final double[] lambdas = {0.0, 0.1, 0.2};
        final double[][][] analytic = {
                {{15.4315, 10.5552, 5.9625, 2.3282, 0.5408, 0.0835},
                        {15.8969, 11.2173, 6.9112, 3.4788, 1.3769, 0.4357}},
                {{15.4556, 10.6929, 6.2381, 2.6831, 0.7822, 0.1738},
                        {16.0587, 11.5338, 7.3170, 3.9074, 1.7279, 0.6568}},
                {{15.8000, 11.2734, 7.0376, 3.6767, 1.5871, 0.5934},
                        {16.9286, 12.3170, 8.0405, 4.6348, 2.3429, 1.0590}}};
        final double[][][] mcValues = {
                {{15.4332, 10.5453, 5.9351, 2.3521, 0.5597, 0.0776},
                        {15.8910, 11.1772, 6.8827, 3.5096, 1.4196, 0.4502}},
                {{15.4580, 10.6433, 6.2019, 2.7513, 0.8374, 0.1706},
                        {15.9884, 11.4139, 7.3103, 4.0497, 1.8862, 0.7322}},
                {{15.6619, 11.1263, 7.0968, 3.9152, 1.8133, 0.7010},
                        {16.5195, 12.3181, 8.6085, 5.5700, 3.3103, 1.8053}}};
        final double tolerance = 7.5e-2;

        for (int k = 0; k < 3; ++k) {
            final double lambda = lambdas[k];
            final double m1 = beta + (alpha + gamma * new CumulativeNormalDistribution().op(lambda))
                    * (1.0 + lambda * lambda)
                    + gamma * lambda * Math.exp(-lambda * lambda / 2.0) / Math.sqrt(2.0 * Math.PI);
            final double v0 = omega / (1.0 - m1);
            final GjrGarchProcess process = new GjrGarchProcess(riskFreeTS, dividendTS,
                    new Handle<Quote>(new SimpleQuote(50.0)), v0, omega, alpha, beta, gamma, lambda, 365.0);
            final PricingEngine mcEngine = new MakeMCEuropeanGJRGARCHEngine(process).withStepsPerYear(20)
                    .withAbsoluteTolerance(0.02).withSeed(1234).value();
            final PricingEngine analyticEngine = new AnalyticGJRGARCHEngine(new GjrGarchModel(process));

            for (int i = 0; i < 2; ++i) {
                for (int j = 0; j < 6; ++j) {
                    final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike[j]),
                            new EuropeanExercise(today.add(maturity[i])));
                    final String point = "lambda " + lambda + ", maturity " + maturity[i] + ", strike " + strike[j];
                    option.setPricingEngine(mcEngine);
                    assertEquals("Monte Carlo, " + point, mcValues[k][i][j], option.NPV(), 2.0 * tolerance);
                    option.setPricingEngine(analyticEngine);
                    assertEquals("analytic, " + point, analytic[k][i][j], option.NPV(), 2.0 * tolerance);
                }
            }
        }
    }

    /**
     * Faithful port of C++ {@code testDAXCalibration}
     * (gjrgarchmodel.cpp:200-306, v1.42.1).
     *
     * <p>Calibrates a {@link GjrGarchModel} (via the inherited
     * {@link org.jquantlib.model.CalibratedModel#calibrate(java.util.List,
     * org.jquantlib.math.optimization.OptimizationMethod,
     * org.jquantlib.math.optimization.EndCriteria,
     * org.jquantlib.math.optimization.Constraint, double[])} entry
     * point) to a 7-strike x 3-maturity sub-grid of DAX option quotes
     * via {@link Simplex} with the C++ EndCriteria
     * ({@code 400, 40, 1e-8, 1e-8, 1e-8}). Calibration helpers are
     * {@link HestonModelHelper} instances driven by the
     * {@link AnalyticGJRGARCHEngine}; the SSE of
     * {@code 100 * calibrationError()} across all helpers must stay
     * below the C++ pass threshold of {@code 15}.
     *
     * <p>The C++ test annotates this case as
     * {@code if_speed(Fast)}; on JVM with the Java port's Edgeworth
     * Analytic engine + Simplex optimiser the inner-loop pricing
     * dominates the runtime (single-digit seconds), so we do not
     * gate this with {@code @Tag("slow")} here.
     *
     * <p>Phase 5e.5b-CFC-d-209 — un-ignored once
     * {@link InterpolatedZeroCurve}, {@link HestonModelHelper},
     * {@link Simplex}, {@link EndCriteria}, and
     * {@link GjrGarchModel} (via {@code CalibratedModel.calibrate})
     * all became available in the Java port.
     */
    @Test
    public void testDAXCalibration() {
        QL.info("Testing GJR-GARCH model calibration using DAX volatility data...");

        final Date settlementDate = new Date(5, Month.July, 2002);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new Actual365Fixed();
        final Calendar calendar = new Target();

        final int[] t = { 13, 41, 75, 165, 256, 345, 524, 703 };
        final double[] r = { 0.0357, 0.0349, 0.0341, 0.0355,
                             0.0359, 0.0368, 0.0386, 0.0401 };

        final Date[] dates = new Date[1 + t.length];
        final double[] rates = new double[1 + t.length];
        dates[0] = settlementDate;
        rates[0] = 0.0357;
        for (int i = 0; i < t.length; ++i) {
            dates[i + 1] = settlementDate.add(t[i]);
            rates[i + 1] = r[i];
        }

        final Handle<YieldTermStructure> riskFreeTS =
                new Handle<YieldTermStructure>(
                        new InterpolatedZeroCurve<Linear>(
                                Linear.class, dates, rates, dayCounter));

        final Handle<YieldTermStructure> dividendTS =
                new Handle<YieldTermStructure>(
                        new FlatForward(settlementDate, 0.0, dayCounter));

        final double[] v = {
            0.6625,0.4875,0.4204,0.3667,0.3431,0.3267,0.3121,0.3121,
            0.6007,0.4543,0.3967,0.3511,0.3279,0.3154,0.2984,0.2921,
            0.5084,0.4221,0.3718,0.3327,0.3155,0.3027,0.2919,0.2889,
            0.4541,0.3869,0.3492,0.3149,0.2963,0.2926,0.2819,0.2800,
            0.4060,0.3607,0.3330,0.2999,0.2887,0.2811,0.2751,0.2775,
            0.3726,0.3396,0.3108,0.2781,0.2788,0.2722,0.2661,0.2686,
            0.3550,0.3277,0.3012,0.2781,0.2781,0.2661,0.2661,0.2681,
            0.3428,0.3209,0.2958,0.2740,0.2688,0.2627,0.2580,0.2620,
            0.3302,0.3062,0.2799,0.2631,0.2573,0.2533,0.2504,0.2544,
            0.3343,0.2959,0.2705,0.2540,0.2504,0.2464,0.2448,0.2462,
            0.3460,0.2845,0.2624,0.2463,0.2425,0.2385,0.2373,0.2422,
            0.3857,0.2860,0.2578,0.2399,0.2357,0.2327,0.2312,0.2351,
            0.3976,0.2860,0.2607,0.2356,0.2297,0.2268,0.2241,0.2320
        };

        final SimpleQuote s0SQ = new SimpleQuote(4468.17);
        final Handle<Quote> s0 = new Handle<Quote>(s0SQ);
        final double[] strike = { 3400, 3600, 3800, 4000, 4200, 4400,
                                  4500, 4600, 4800, 5000, 5200, 5400, 5600 };

        final double omega = 2.0e-6;
        final double alpha = 0.024;
        final double beta = 0.93;
        final double gamma = 0.059;
        final double lambda = 0.1;
        final double daysPerYear = 365.0;
        final double N = new CumulativeNormalDistribution().op(lambda);
        final double m1 = beta + (alpha + gamma * N) * (1.0 + lambda * lambda)
                + gamma * lambda * Math.exp(-lambda * lambda / 2.0)
                / Math.sqrt(2.0 * Math.PI);
        final double v0 = omega / (1.0 - m1);

        final GjrGarchProcess process = new GjrGarchProcess(
                riskFreeTS, dividendTS, s0,
                v0, omega, alpha, beta, gamma, lambda, daysPerYear);
        final GjrGarchModel model = new GjrGarchModel(process);

        final PricingEngine engine = new AnalyticGJRGARCHEngine(model);

        // C++ loops s in [3,10) and m in [0,3) → 7 strikes x 3 maturities.
        final List<CalibrationHelper> options = new ArrayList<>();
        for (int s = 3; s < 10; ++s) {
            for (int m = 0; m < 3; ++m) {
                final Handle<Quote> vol = new Handle<Quote>(
                        new SimpleQuote(v[s * 8 + m]));
                // C++ "round to weeks" — Period((t[m]+3)/7, Weeks).
                final Period maturity = new Period(
                        (t[m] + 3) / 7, TimeUnit.Weeks);
                final BlackCalibrationHelper option = new HestonModelHelper(
                        maturity, calendar,
                        s0SQ.value(), strike[s], vol,
                        riskFreeTS, dividendTS,
                        CalibrationErrorType.ImpliedVolError);
                option.setPricingEngine(engine);
                options.add(option);
            }
        }

        final Simplex om = new Simplex(0.05);
        model.calibrate(options, om,
                new EndCriteria(400, 40, 1.0e-8, 1.0e-8, 1.0e-8),
                new NoConstraint(), null);

        double sse = 0;
        for (final CalibrationHelper option : options) {
            final double diff = option.calibrationError() * 100.0;
            sse += diff * diff;
        }
        final double maxExpected = 15.0;
        if (sse > maxExpected) {
            fail("Failed to reproduce calibration error"
                    + "\n    calculated: " + sse
                    + "\n    expected:  < " + maxExpected);
        }
    }
}
