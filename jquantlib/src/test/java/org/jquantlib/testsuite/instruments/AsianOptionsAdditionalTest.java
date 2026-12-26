/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.asian.AnalyticContinuousGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.exoticoptions.ContinuousArithmeticAsianVecerEngine;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAverageStrikeAsianEngine;
import org.jquantlib.pricingengines.asian.ChoiAsianEngine;
import org.jquantlib.pricingengines.asian.ContinuousArithmeticAsianLevyEngine;
import org.jquantlib.pricingengines.asian.FdBlackScholesAsianEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPHestonEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticASEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPHestonEngine;
import org.jquantlib.pricingengines.asian.PastFixingsOnly;
import org.jquantlib.pricingengines.asian.TurnbullWakemanAsianEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Rule;
import org.junit.Test;

/**
 * The cases of {@code test-suite/asianoptions.cpp} that are not in {@link AsianOptionTest}.
 */
public class AsianOptionsAdditionalTest {

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    /** The market of most cases: quotes for spot, dividend yield, interest rate and volatility. */
    private static final class Market {
        final SimpleQuote spot = new SimpleQuote(100.0);
        final SimpleQuote dividendYield = new SimpleQuote(0.03);
        final SimpleQuote riskFreeRate = new SimpleQuote(0.06);
        final SimpleQuote volatility = new SimpleQuote(0.20);
        final YieldTermStructure dividendCurve;
        final YieldTermStructure riskFreeCurve;
        final BlackVolTermStructure volatilityCurve;
        final BlackScholesMertonProcess process;

        Market(final Date today, final DayCounter dc) {
            this.dividendCurve = Utilities.flatRate(today, dividendYield, dc);
            this.riskFreeCurve = Utilities.flatRate(today, riskFreeRate, dc);
            this.volatilityCurve = Utilities.flatVol(today, volatility, dc);
            this.process = process(spot.value());
        }

        BlackScholesMertonProcess process(final double spotValue) {
            return new BlackScholesMertonProcess(new Handle<Quote>(spotValue == spot.value() ? spot
                    : new SimpleQuote(spotValue)), new Handle<>(dividendCurve), new Handle<>(riskFreeCurve),
                    new Handle<>(volatilityCurve));
        }

        void set(final AverageRow row) {
            spot.setValue(row.spot);
            dividendYield.setValue(row.dividendYield);
            riskFreeRate.setValue(row.riskFreeRate);
            volatility.setValue(row.volatility);
        }
    }

    /** One row of the discrete arithmetic tables, C++'s {@code DiscreteAverageData}. */
    private record AverageRow(Option.Type type, double spot, double strike, double dividendYield, double riskFreeRate,
            double first, double length, int fixings, double volatility, double result) {

        /** The fixing times, equally spaced from the first one. */
        double time(final int i) {
            return i == 0 ? first : i * (length / (fixings - 1)) + first;
        }

        String label(final String engine) {
            return engine + ", first " + first + ", " + fixings + " fixings";
        }
    }

    private static Date today() {
        return new Settings().evaluationDate().clone();
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period weeks(final int n) {
        return new Period(n, TimeUnit.Weeks);
    }

    /** C++'s {@code timeToDays} of the test utilities. */
    private static int timeToDays360(final double t) {
        return (int) Math.round(t * 360.0);
    }

    /**
     * Port of {@code test-suite/asianoptions.cpp::testAnalyticContinuousGeometricAveragePriceHeston}.
     *
     * <p>Reference data from Kim & Wee, "Pricing of Geometric Asian Options under
     * Heston's Stochastic Volatility Model", Quant. Finance 14:10, 1795-1809 (2011),
     * Table 1 (Feller condition obeyed) and Table 4 (Feller condition violated); plus
     * Kim, Kim, Kim & Wee, "A Recursive Method for Discretely Monitored Geometric
     * Asian Option Prices", Bull. Korean Math. Soc. 53, 733-749 (2016), Tables 1-3
     * (continuous limit). Engine: experimental
     * {@link AnalyticContinuousGeometricAveragePriceAsianHestonEngine} (Kim-Wee 2014).
     *
     * <p>Tolerance: 1e-2 absolute for the 2011 paper data (matches C++ — limited by
     * day-bracket precision around 547.5d ≈ 1.5y); per-case 1e-2 / 2e-2 for the 2016
     * recursive-paper data (30-day options need the looser bracket).
     */
    @Test
    public void testAnalyticContinuousGeometricAveragePriceHeston() {

        // 73, 548 and 1095 are 0.2, 1.5 and 3.0 years respectively in Actual365Fixed
        final int[] days = { 73, 73, 73, 73, 73,
                             548, 548, 548, 548, 548,
                             1095, 1095, 1095, 1095, 1095 };
        final double[] strikes = { 90.0, 95.0, 100.0, 105.0, 110.0,
                                   90.0, 95.0, 100.0, 105.0, 110.0,
                                   90.0, 95.0, 100.0, 105.0, 110.0 };

        // Prices from Table 1 (params obey Feller condition)
        final double[] prices = { 10.6571, 6.5871, 3.4478, 1.4552, 0.4724,
                                  16.5030, 13.7625, 11.3374, 9.2245, 7.4122,
                                  20.5102, 18.3060, 16.2895, 14.4531, 12.7882 };

        // Prices from Table 4 (params do not obey Feller condition)
        final double[] prices_2 = { 10.6425, 6.4362, 3.1578, 1.1936, 0.3609,
                                    14.9955, 11.6707, 8.7767, 6.3818, 4.5118,
                                    18.1219, 15.2009, 12.5707, 10.2539, 8.2611 };

        // 0.2 and 3.0 match to 1e-4. Unfortunately 1.5 corresponds to 547.5 days,
        // 547 and 548 bound the expected answer but are both out by ~5e-3.
        final double tolerance = 1.0e-2;

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Settings().evaluationDate().clone();
        final Option.Type type = Option.Type.Call;
        final AverageType averageType = AverageType.Geometric;

        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.05);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);

        // ---- Set 1: Feller condition obeyed ----
        final double v0     = 0.09;
        final double kappa  = 1.15;
        final double theta  = 0.348;
        final double sigma  = 0.39;
        final double rho    = -0.64;
        final HestonProcess hestonProcess = new HestonProcess(
                new Handle<YieldTermStructure>(rTS),
                new Handle<YieldTermStructure>(qTS),
                spot, v0, kappa, theta, sigma, rho);
        final AnalyticContinuousGeometricAveragePriceAsianHestonEngine engine =
                new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(hestonProcess);

        for (int i = 0; i < strikes.length; i++) {
            final double strike = strikes[i];
            final int day = days[i];
            final double expected = prices[i];
            final Date expiryDate = today.add(day);
            final Exercise europeanExercise = new EuropeanExercise(expiryDate);
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);
            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(averageType, payoff, europeanExercise);
            option.setPricingEngine(engine);
            final double calculated = option.NPV();
            final double error = Math.abs(calculated - expected);
            if (error > tolerance) {
                fail("Failed to reproduce Kim-Wee 2014 Table 1 NPV:"
                        + "\n    strike:     " + strike
                        + "\n    days:       " + day
                        + "\n    expected:   " + expected
                        + "\n    calculated: " + calculated
                        + "\n    error:      " + error
                        + "\n    tolerance:  " + tolerance);
            }
        }

        // ---- Set 2: Feller condition violated ----
        final double v0_2     = 0.09;
        final double kappa_2  = 2.0;
        final double theta_2  = 0.09;
        final double sigma_2  = 1.0;
        final double rho_2    = -0.3;
        final HestonProcess hestonProcess_2 = new HestonProcess(
                new Handle<YieldTermStructure>(rTS),
                new Handle<YieldTermStructure>(qTS),
                spot, v0_2, kappa_2, theta_2, sigma_2, rho_2);
        final AnalyticContinuousGeometricAveragePriceAsianHestonEngine engine_2 =
                new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(hestonProcess_2);

        for (int i = 0; i < strikes.length; i++) {
            final double strike = strikes[i];
            final int day = days[i];
            final double expected = prices_2[i];
            final Date expiryDate = today.add(day);
            final Exercise europeanExercise = new EuropeanExercise(expiryDate);
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);
            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(averageType, payoff, europeanExercise);
            option.setPricingEngine(engine_2);
            final double calculated = option.NPV();
            final double error = Math.abs(calculated - expected);
            if (error > tolerance) {
                fail("Failed to reproduce Kim-Wee 2014 Table 4 NPV (Feller violated):"
                        + "\n    strike:     " + strike
                        + "\n    days:       " + day
                        + "\n    expected:   " + expected
                        + "\n    calculated: " + calculated
                        + "\n    error:      " + error
                        + "\n    tolerance:  " + tolerance);
            }
        }

        // ---- Set 3: data from Kim-Kim-Kim-Wee 2016, continuous limit ----
        final int[] days_3 = { 30, 91, 182, 365, 730, 1095,
                               30, 91, 182, 365, 730, 1095,
                               30, 91, 182, 365, 730, 1095 };
        final double[] strikes_3 = { 90, 90, 90, 90, 90, 90,
                                     100, 100, 100, 100, 100, 100,
                                     110, 110, 110, 110, 110, 110 };
        // 30-day options need wider tolerance due to the day-bracket issue.
        final double[] tol_3 = { 2.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2,
                                 2.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2,
                                 2.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2, 1.0e-2 };
        // Prices from Tables 1, 2 and 3
        final double[] prices_3 = { 10.1513, 10.8175, 11.8664, 13.5931, 16.0988, 17.9475,
                                    2.0472, 3.5735, 5.0588, 7.1132, 9.9139, 11.9959,
                                    0.0350, 0.4869, 1.3376, 2.8569, 5.2804, 7.2682 };

        // Note that although these parameters look similar to the first set above,
        // theta is a factor of 10 smaller. (C++ comment: "I guess there is a
        // mis-transcription somewhere!")
        final double v0_3     = 0.09;
        final double kappa_3  = 1.15;
        final double theta_3  = 0.0348;
        final double sigma_3  = 0.39;
        final double rho_3    = -0.64;
        final HestonProcess hestonProcess_3 = new HestonProcess(
                new Handle<YieldTermStructure>(rTS),
                new Handle<YieldTermStructure>(qTS),
                spot, v0_3, kappa_3, theta_3, sigma_3, rho_3);
        final AnalyticContinuousGeometricAveragePriceAsianHestonEngine engine_3 =
                new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(hestonProcess_3);

        for (int i = 0; i < strikes_3.length; i++) {
            final double strike = strikes_3[i];
            final int day = days_3[i];
            final double expected = prices_3[i];
            final double caseTolerance = tol_3[i];
            final Date expiryDate = today.add(day);
            final Exercise europeanExercise = new EuropeanExercise(expiryDate);
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);
            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(averageType, payoff, europeanExercise);
            option.setPricingEngine(engine_3);
            final double calculated = option.NPV();
            final double error = Math.abs(calculated - expected);
            if (error > caseTolerance) {
                fail("Failed to reproduce Kim-Kim-Kim-Wee 2016 continuous-limit NPV:"
                        + "\n    strike:     " + strike
                        + "\n    days:       " + day
                        + "\n    expected:   " + expected
                        + "\n    calculated: " + calculated
                        + "\n    error:      " + error
                        + "\n    tolerance:  " + caseTolerance);
            }
        }
    }

    /** The process of the Kim, Kim, Kim and Wee (2016) tables. */
    private static HestonProcess kimProcess() {
        final DayCounter dc = new Actual365Fixed();
        return new HestonProcess(new Handle<>(Utilities.flatRate(today(), 0.05, dc)),
                new Handle<>(Utilities.flatRate(today(), 0.0, dc)), new Handle<Quote>(new SimpleQuote(100.0)),
                0.09, 1.15, 0.0348, 0.39, -0.64);
    }

    /** Checks the tables 1 to 3 of Kim, Kim, Kim and Wee, "A Recursive Method...", with one tolerance per row. */
    private static void checkDiscreteGeometricHeston(final PricingEngine engine, final double[] tolerances) {
        final int[] days = { 30, 91, 182, 365, 730, 1095 };
        final double[] strikes = { 90, 100, 110 };
        final double[] prices = {
            10.2732, 10.9554, 11.9916, 13.6950, 16.1773, 18.0146,
            2.4389, 3.7881, 5.2132, 7.2243, 9.9948, 12.0639,
            0.1012, 0.5949, 1.4444, 2.9479, 5.3531, 7.3315
        };
        for (int i = 0; i < prices.length; i++) {
            final int day = days[i % days.length];
            final double strike = strikes[i / days.length];
            final Date expiryDate = today().add(day);
            final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                    fixingsBefore(expiryDate, day / 7, 7), new PlainVanillaPayoff(Option.Type.Call, strike),
                    new EuropeanExercise(expiryDate));
            option.setPricingEngine(engine);
            assertEquals("strike " + strike + ", " + day + " days", prices[i], option.NPV(), tolerances[i]);
        }
    }

    /** Fixings at the last date and every {@code step} days before it, the last date first. */
    private static List<Date> fixingsBefore(final Date last, final int number, final int step) {
        final List<Date> dates = new ArrayList<>(number);
        for (int i = 0; i < number; i++) {
            dates.add(last.add(-i * step));
        }
        return dates;
    }

    @Test
    public void testAnalyticDiscreteGeometricAveragePriceHeston() {
        checkDiscreteGeometricHeston(new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(kimProcess()),
                new double[] {
                    3.0e-2, 2.0e-2, 2.0e-2, 2.0e-2, 3.0e-2, 4.0e-2,
                    8.0e-2, 1.0e-2, 2.0e-2, 3.0e-2, 3.0e-2, 4.0e-2,
                    2.0e-2, 1.0e-2, 1.0e-2, 2.0e-2, 3.0e-2, 4.0e-2
                });
    }

    @Test
    public void testMCDiscreteGeometricAveragePriceHeston() {
        checkDiscreteGeometricHeston(new MakeMCDiscreteGeometricAPHestonEngine(kimProcess()).withLowDiscrepancy()
                .withSamples(8191).withSeed(43).value(),
                new double[] {
                    4.0e-2, 2.0e-2, 2.0e-2, 4.0e-2, 8.0e-2, 2.0e-1,
                    1.0e-1, 4.0e-2, 3.0e-2, 2.0e-2, 9.0e-2, 2.0e-1,
                    2.0e-2, 1.0e-2, 2.0e-2, 2.0e-2, 7.0e-2, 2.0e-1
                });
    }

    @Test
    public void testDiscreteGeometricAveragePriceHestonPastFixings() {
        final int[] days = { 30, 90, 180, 360, 720 };
        final double[] strikes = { 90, 100, 110 };
        // for each strike and maturity: one past fixing, three past fixings
        final double[][][] tolerances = {
            { { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.05, 0.04 }, { 0.04, 0.04 } },
            { { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.06, 0.06 }, { 0.06, 0.05 } },
            { { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.04, 0.04 }, { 0.05, 0.04 }, { 0.06, 0.05 } }
        };
        final double[] runningProducts = { 100.0, 95.0 * 100.0 * 105.0 };
        final int[] pastFixings = { 1, 3 };

        final HestonProcess process = kimProcess();
        final PricingEngine analyticEngine = new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(process);
        final PricingEngine mcEngine = new MakeMCDiscreteGeometricAPHestonEngine(process).withLowDiscrepancy()
                .withSamples(8191).withSeed(43).value();

        for (int i = 0; i < strikes.length; i++) {
            for (int j = 0; j < days.length; j++) {
                for (int k = 0; k < 2; k++) {
                    final Date expiryDate = today().add(days[j]);
                    final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(
                            AverageType.Geometric, runningProducts[k], pastFixings[k],
                            fixingsBefore(expiryDate, days[j] / 30, 30),
                            new PlainVanillaPayoff(Option.Type.Call, strikes[i]), new EuropeanExercise(expiryDate));
                    option.setPricingEngine(analyticEngine);
                    final double analyticPrice = option.NPV();
                    option.setPricingEngine(mcEngine);
                    assertEquals("strike " + strikes[i] + ", " + days[j] + " days, " + pastFixings[k] + " past fixings",
                            analyticPrice, option.NPV(), tolerances[i][j][k]);
                }
            }
        }
    }

    @Test
    public void testAnalyticDiscreteGeometricAverageStrike() {

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate().clone();

        final SimpleQuote spotQ = new SimpleQuote(100.0);
        final SimpleQuote qRate = new SimpleQuote(0.03);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.06);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.20);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);

        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spotQ),
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final PricingEngine engine =
                new AnalyticDiscreteGeometricAverageStrikeAsianEngine(stochProcess);

        final AverageType averageType = AverageType.Geometric;
        final double runningAccumulator = 1.0;
        final int pastFixings = 0;
        final int futureFixings = 10;
        final Option.Type type = Option.Type.Call;
        final double strike = 100.0;
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);

        final Date exerciseDate = today.add(360);
        final Exercise exercise = new EuropeanExercise(exerciseDate);

        final List<Date> fixingDates = new ArrayList<>(futureFixings);
        final int dt = (int) Math.round(360.0 / futureFixings);
        Date last = today.add(dt);
        fixingDates.add(last);
        for (int j = 1; j < futureFixings; j++) {
            last = last.add(dt);
            fixingDates.add(last);
        }

        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(
                averageType, runningAccumulator, pastFixings,
                fixingDates, payoff, exercise);
        option.setPricingEngine(engine);

        final double calculated = option.NPV();
        final double expected = 4.97109;
        final double tolerance = 1.0e-5;
        if (Math.abs(calculated - expected) > tolerance) {
            fail("Analytic discrete geometric average-strike Asian:"
                    + "\n    expected:   " + expected
                    + "\n    calculated: " + calculated
                    + "\n    error:      " + Math.abs(calculated - expected)
                    + "\n    tolerance:  " + tolerance);
        }
    }

    @Test
    public void testMCDiscreteGeometricAveragePrice() {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final List<Date> fixingDates = new ArrayList<>();
        for (int j = 1; j <= 10; j++) {
            fixingDates.add(today.add(36 * j));
        }
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                fixingDates, new PlainVanillaPayoff(Option.Type.Call, 100.0), new EuropeanExercise(today.add(360)));
        option.setPricingEngine(
                new MakeMCDiscreteGeometricAPEngine(market.process).withLowDiscrepancy().withSamples(8191).value());
        final double calculated = option.NPV();
        option.setPricingEngine(new AnalyticDiscreteGeometricAveragePriceAsianEngine(market.process));
        assertEquals(option.NPV(), calculated, 4.0e-3);
    }

    /** Levy, "Asian Option", 1997, in "Exotic Options: The State of the Art", edited by Clewlow and Strickland. */
    @Test
    public void testMCDiscreteArithmeticAveragePrice() {
        final double[][] results = {
            {
                1.3942835683, 1.5852442983, 1.66970673, 1.6980019214, 1.7255070456,
                1.7401553533, 1.7478303712, 1.7490291943, 1.7515113291, 1.7537344885
            },
            {
                1.8496053697, 2.0111495205, 2.0852138818, 2.1105094397, 2.1346526695,
                2.147489651, 2.154728109, 2.1564276565, 2.1594238588, 2.1595367326
            },
            {
                2.63315092584, 2.76723962361, 2.83124836881, 2.84290301412, 2.88179560417,
                2.88447044543, 2.89985329603, 2.90047296063, 2.89813412160, 2.89703362437
            }
        };
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final PricingEngine fdEngine = new FdBlackScholesAsianEngine(market.process, 100, 100, 100);
        final PricingEngine twEngine = new TurnbullWakemanAsianEngine(market.process);
        final PricingEngine choiEngine = new ChoiAsianEngine(market.process, 10, 2 << 12);

        for (final AverageRow row : averageRows(Option.Type.Put, results)) {
            market.set(row);
            final DiscreteAveragingAsianOption option = averageOption(today, row);
            option.setPricingEngine(new MakeMCDiscreteArithmeticAPEngine(market.process).withLowDiscrepancy()
                    .withSamples(2047).withControlVariate(true).value());
            assertEquals(row.label("Monte Carlo"), row.result, option.NPV(), 2.0e-2);

            if (row.fixings < 100) {
                option.setPricingEngine(fdEngine);
                assertEquals(row.label("finite differences"), row.result, option.NPV(), 2.0e-2);
            }

            option.setPricingEngine(twEngine);
            assertEquals(row.label("Turnbull-Wakeman"), row.result, option.NPV(), 3.0e-2);

            if (row.fixings < 100) {
                option.setPricingEngine(choiEngine);
                assertEquals(row.label("Choi"), row.result, option.NPV(), 3.0e-2);
            }
        }
    }

    /** The 30 options of the arithmetic tables: three first fixing times, ten numbers of fixings. */
    private static List<AverageRow> averageRows(final Option.Type type, final double[][] results) {
        final double[] first = { 0.0, 1.0 / 12.0, 3.0 / 12.0 };
        final int[] fixings = { 2, 4, 8, 12, 26, 52, 100, 250, 500, 1000 };
        final List<AverageRow> rows = new ArrayList<>();
        for (int i = 0; i < first.length; i++) {
            for (int j = 0; j < fixings.length; j++) {
                rows.add(new AverageRow(type, 90.0, 87.0, 0.06, 0.025, first[i], 11.0 / 12.0, fixings[j], 0.13,
                        results[i][j]));
            }
        }
        return rows;
    }

    private static DiscreteAveragingAsianOption averageOption(final Date today, final AverageRow row) {
        final List<Date> fixingDates = new ArrayList<>(row.fixings);
        for (int i = 0; i < row.fixings; i++) {
            fixingDates.add(today.add(timeToDays360(row.time(i))));
        }
        return new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0, fixingDates,
                new PlainVanillaPayoff(row.type, row.strike), new EuropeanExercise(fixingDates.get(row.fixings - 1)));
    }

    @Test
    public void testMCDiscreteArithmeticAveragePriceHeston() {
        final Date today = today();

        // Ballestra, Pacelli and Zirilli, section 4; the volatility of the row is not used
        final DayCounter dc = new Actual360();
        final HestonProcess process = new HestonProcess(new Handle<>(Utilities.flatRate(today, 0.05, dc)),
                new Handle<>(Utilities.flatRate(today, 0.0, dc)), new Handle<Quote>(new SimpleQuote(120.0)), 0.3 * 0.3,
                11.35, 0.022, 0.618, -0.5);
        final AverageRow row = new AverageRow(Option.Type.Call, 120.0, 100.0, 0.0, 0.05, 1.0 / 12.0, 11.0 / 12.0, 12,
                0.1, 22.50);
        final List<Date> fixingDates = new ArrayList<>();
        for (int i = 0; i < row.fixings; i++) {
            fixingDates.add(today.add((int) (row.time(i) * 365.25)));
        }
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0,
                fixingDates, new PlainVanillaPayoff(row.type, row.strike), new EuropeanExercise(fixingDates.get(11)));
        option.setPricingEngine(new MakeMCDiscreteArithmeticAPHestonEngine(process).withLowDiscrepancy().withSeed(42)
                .withSamples(4095).value());
        assertEquals("without control variate", row.result, option.NPV(), 5.0e-2);
        option.setPricingEngine(new MakeMCDiscreteArithmeticAPHestonEngine(process).withLowDiscrepancy().withSeed(42)
                .withSteps(48).withSamples(4095).withControlVariate(true).value());
        assertEquals("with control variate", row.result, option.NPV(), 3.0e-2);

        // 120 monthly fixings
        final double[] strikes = { 60.0, 80.0, 100.0, 120.0, 140.0 };
        final double[] prices = { 42.5990, 29.3698, 18.2360, 10.0565, 4.9609 };
        final DayCounter dc2 = new Actual365Fixed();
        final HestonProcess process2 = new HestonProcess(new Handle<>(Utilities.flatRate(today, 0.03, dc2)),
                new Handle<>(Utilities.flatRate(today, 0.0, dc2)), new Handle<Quote>(new SimpleQuote(100.0)), 0.0175,
                1.5768, 0.0398, 0.5751, -0.5711);
        final PricingEngine engine = new MakeMCDiscreteArithmeticAPHestonEngine(process2).withLowDiscrepancy()
                .withSeed(42).withSteps(180).withSamples(8191).value();
        final PricingEngine controlledEngine = new MakeMCDiscreteArithmeticAPHestonEngine(process2)
                .withLowDiscrepancy().withSeed(42).withSteps(180).withSamples(8191).withControlVariate(true).value();
        final List<Date> monthlyFixings = new ArrayList<>();
        for (int i = 1; i <= 120; i++) {
            monthlyFixings.add(today.add(months(i)));
        }
        for (int i = 0; i < strikes.length; i++) {
            final DiscreteAveragingAsianOption option2 = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0,
                    0, monthlyFixings, new PlainVanillaPayoff(Option.Type.Call, strikes[i]),
                    new EuropeanExercise(monthlyFixings.get(119)));
            option2.setPricingEngine(engine);
            assertEquals("without control variate, strike " + strikes[i], prices[i], option2.NPV(), 9.0e-2);
            option2.setPricingEngine(controlledEngine);
            assertEquals("with control variate, strike " + strikes[i], prices[i], option2.NPV(), 3.0e-2);
        }
    }

    @Test
    public void testMCDiscreteArithmeticAverageStrike() {
        final double[][] results = {
            {
                1.51917595129, 1.67940165674, 1.75371215251, 1.77595318693, 1.81430536630,
                1.82269246898, 1.83822402464, 1.83875059026, 1.83750703638, 1.83887181884
            },
            {
                1.51154400089, 1.67103508506, 1.74529684070, 1.76667074564, 1.80528400613,
                1.81400883891, 1.82922901451, 1.82937111773, 1.82826193186, 1.82967846654
            },
            {
                1.49648170891, 1.65443100462, 1.72817806731, 1.74877367895, 1.78733801988,
                1.79624826757, 1.81114186876, 1.81101152587, 1.81002311939, 1.81145760308
            }
        };
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        for (final AverageRow row : averageRows(Option.Type.Call, results)) {
            market.set(row);
            final DiscreteAveragingAsianOption option = averageOption(today, row);
            option.setPricingEngine(new MakeMCDiscreteArithmeticASEngine(market.process).withLowDiscrepancy()
                    .withSeed(3456789).withSamples(1023).value());
            assertEquals(row.label("average strike"), row.result, option.NPV(), 2.0e-2);
        }
    }

    /** With an exercise after the last fixing the average-strike option is worth more. */
    @Test
    public void testMCDiscreteArithmeticAverageStrikeExerciseDate() {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        market.spot.setValue(90.0);
        market.dividendYield.setValue(0.0);
        market.riskFreeRate.setValue(0.0);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 90.0);
        final List<Date> fixingDates = monthlyFixings(today, 0, 6);
        final Date lastFixing = fixingDates.get(6);
        final PricingEngine engine = new MakeMCDiscreteArithmeticASEngine(market.process).withLowDiscrepancy()
                .withSeed(42).withSamples(8191).value();

        final DiscreteAveragingAsianOption option1 = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0,
                fixingDates, payoff, new EuropeanExercise(lastFixing));
        option1.setPricingEngine(engine);
        final double price1 = option1.NPV();
        final DiscreteAveragingAsianOption option2 = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0,
                fixingDates, payoff, new EuropeanExercise(lastFixing.add(months(3))));
        option2.setPricingEngine(engine);
        final double price2 = option2.NPV();
        assertTrue("exercise at the last fixing " + price1 + ", three months later " + price2, price2 > price1);
    }

    private static List<Date> monthlyFixings(final Date today, final int from, final int to) {
        final List<Date> dates = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            dates.add(today.add(months(i)));
        }
        return dates;
    }

    @Test
    public void testPastFixings() {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        final Exercise exercise = new EuropeanExercise(today.add(new Period(1, TimeUnit.Years)));
        final List<Date> fixingDates1 = monthlyFixings(today, 0, 12);
        final List<Date> fixingDates2 = monthlyFixings(today, -2, 12);

        final DiscreteAveragingAsianOption option1 = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0,
                fixingDates1, payoff, exercise);
        final DiscreteAveragingAsianOption option2 = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                2 * 100.0 * 0.8, 2, fixingDates2, payoff, exercise);
        final PricingEngine averagePrice = new MakeMCDiscreteArithmeticAPEngine(market.process).withLowDiscrepancy()
                .withSamples(2047).value();
        checkDifferent("average price", averagePrice, option1, option2);

        // the constructor that takes all the past fixings gives the same options
        final DiscreteAveragingAsianOption option1a = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                fixingDates1, payoff, exercise);
        final DiscreteAveragingAsianOption option2a = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                fixingDates2, payoff, exercise, 100.0 * 0.8, 100.0 * 0.8);
        option1a.setPricingEngine(averagePrice);
        option2a.setPricingEngine(averagePrice);
        assertTight("no past fixings", option1.NPV(), option1a.NPV(), 1e-8);
        assertTight("two past fixings", option2.NPV(), option2a.NPV(), 1e-8);

        checkDifferent("average strike", new MakeMCDiscreteArithmeticASEngine(market.process).withLowDiscrepancy()
                .withSamples(2047).value(), option1, option2);

        final DiscreteAveragingAsianOption option3 = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                fixingDates1, payoff, exercise);
        final DiscreteAveragingAsianOption option4 = new DiscreteAveragingAsianOption(AverageType.Geometric,
                100.0 * 100.0, 2, fixingDates2, payoff, exercise);
        checkDifferent("analytic geometric average price",
                new AnalyticDiscreteGeometricAveragePriceAsianEngine(market.process), option3, option4);
        checkDifferent("geometric average price", new MakeMCDiscreteGeometricAPEngine(market.process)
                .withLowDiscrepancy().withSamples(2047).value(), option3, option4);
    }

    private static void checkDifferent(final String message, final PricingEngine engine,
            final DiscreteAveragingAsianOption unseasoned, final DiscreteAveragingAsianOption seasoned) {
        unseasoned.setPricingEngine(engine);
        seasoned.setPricingEngine(engine);
        assertFalse(message + ": past fixings had no effect", Closeness.isClose(unseasoned.NPV(), seasoned.NPV()));
    }

    /** With so low a strike the call is certain to be exercised: its value does not depend on the model. */
    @Test
    public void testPastFixingsModelDependency() {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final StrikedTypePayoff callPayoff = new PlainVanillaPayoff(Option.Type.Call, 20.0);
        final StrikedTypePayoff putPayoff = new PlainVanillaPayoff(Option.Type.Put, 20.0);
        final List<Date> fixingDates = Arrays.asList(today.add(weeks(-6)), today.add(weeks(-2)), today.add(weeks(2)),
                today.add(weeks(6)));
        final Exercise exercise = new EuropeanExercise(today.add(weeks(6)));
        final DiscreteAveragingAsianOption call = new DiscreteAveragingAsianOption(AverageType.Arithmetic, fixingDates,
                callPayoff, exercise, 100.0, 100.0);
        final DiscreteAveragingAsianOption put = new DiscreteAveragingAsianOption(AverageType.Arithmetic, fixingDates,
                putPayoff, exercise, 100.0, 100.0);
        final PricingEngine engine = new TurnbullWakemanAsianEngine(market.process);
        call.setPricingEngine(engine);
        put.setPricingEngine(engine);

        final YieldTermStructure q = market.dividendCurve;
        final YieldTermStructure r = market.riskFreeCurve;
        final double expectedCall = r.discount(exercise.lastDate())
                * ((100.0 + 100.0 + 100.0 * q.discount(fixingDates.get(2)) / r.discount(fixingDates.get(2))
                        + 100.0 * q.discount(fixingDates.get(3)) / r.discount(fixingDates.get(3))) / fixingDates.size()
                        - callPayoff.strike());
        assertEquals("call", expectedCall, call.NPV(), 0.0);
        assertEquals("put", 0.0, put.NPV(), 0.0);

        final double dS = 0.001;
        final PricingEngine engineUp = new TurnbullWakemanAsianEngine(market.process(100.0 + dS));
        final PricingEngine engineDown = new TurnbullWakemanAsianEngine(market.process(100.0 - dS));
        for (final DiscreteAveragingAsianOption option : Arrays.asList(call, put)) {
            final double price = option.NPV();
            final double delta = option.delta();
            final double gamma = option.gamma();
            option.setPricingEngine(engineUp);
            final double up = option.NPV();
            option.setPricingEngine(engineDown);
            final double down = option.NPV();
            final String name = option == call ? "call" : "put";
            assertEquals(name + " delta", (up - down) / (2 * dS), delta, 1.0e-8);
            assertTight(name + " gamma", (up + down - 2 * price) / (dS * dS), gamma, 1.0e-8);
        }
    }

    @Test
    public void testAllFixingsInThePast() {
        final DayCounter dc = new Actual360();
        final Date today = today();
        // curves that move with the evaluation date
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)), new Handle<>(Utilities.flatRate(0.005, dc)),
                new Handle<>(Utilities.flatRate(0.01, dc)), new Handle<>(Utilities.flatVol(0.20, dc)));
        final Date exerciseDate = today.add(weeks(2));
        final List<Date> fixingDates = monthlyFixings(exerciseDate.sub(new Period(1, TimeUnit.Years)), 0, 11);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final double runningSum = 12 * 100.0;

        final DiscreteAveragingAsianOption option1 = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, 12, fixingDates, payoff, exercise);
        option1.setPricingEngine(
                new MakeMCDiscreteArithmeticAPEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption option2 = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, 12, fixingDates, payoff, exercise);
        option2.setPricingEngine(
                new MakeMCDiscreteArithmeticASEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption option3 = new DiscreteAveragingAsianOption(AverageType.Geometric,
                Math.pow(100.0, 12), 12, fixingDates, payoff, exercise);
        option3.setPricingEngine(
                new MakeMCDiscreteGeometricAPEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption option4 = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, 12, fixingDates, payoff, exercise);
        option4.setPricingEngine(new ChoiAsianEngine(process));

        // the engines have no time grid to build; the same must hold when the last fixing is today
        for (final Date evaluationDate : Arrays.asList(today, fixingDates.get(11))) {
            new Settings().setEvaluationDate(evaluationDate);
            assertThrows(PastFixingsOnly.class, option1::NPV);
            assertThrows(PastFixingsOnly.class, option2::NPV);
            assertThrows(PastFixingsOnly.class, option3::NPV);
            assertThrows(LibraryException.class, option4::NPV);
        }
    }

    /**
     * Port of {@code test-suite/asianoptions.cpp::testTurnbullWakemanAsianEngine}.
     *
     * <p>Data from Haug, "Option Pricing Formulas", Table 4-28, p.201.
     * Tests reproduction of analytical NPV against literature, and verifies
     * the analytical Delta / Gamma against bump-and-revalue numerical greeks
     * for 30 (Type, strike, slope) cases x flat/up/down term structures.
     */
    @Test
    public void testTurnbullWakemanAsianEngine() {

        // {type, underlying, strike, b, rfRate, t1, expiry, fixings, baseVol, slope, expected}
        final TWCase[] cases = new TWCase[] {
            new TWCase(Option.Type.Call, 100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat", 19.5152),
            new TWCase(Option.Type.Call, 100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",   19.5063),
            new TWCase(Option.Type.Call, 100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "down", 19.5885),
            new TWCase(Option.Type.Put,  100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  0.0090),
            new TWCase(Option.Type.Put,  100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    0.0001),
            new TWCase(Option.Type.Put,  100, 80,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  0.0823),

            new TWCase(Option.Type.Call, 100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat", 10.1437),
            new TWCase(Option.Type.Call, 100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    9.8313),
            new TWCase(Option.Type.Call, 100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "down", 10.7062),
            new TWCase(Option.Type.Put,  100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  0.3906),
            new TWCase(Option.Type.Put,  100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    0.0782),
            new TWCase(Option.Type.Put,  100, 90,  0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  0.9531),

            new TWCase(Option.Type.Call, 100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  3.2700),
            new TWCase(Option.Type.Call, 100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    2.2819),
            new TWCase(Option.Type.Call, 100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  4.3370),
            new TWCase(Option.Type.Put,  100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  3.2700),
            new TWCase(Option.Type.Put,  100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    2.2819),
            new TWCase(Option.Type.Put,  100, 100, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  4.3370),

            new TWCase(Option.Type.Call, 100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  0.5515),
            new TWCase(Option.Type.Call, 100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    0.1314),
            new TWCase(Option.Type.Call, 100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  1.2429),
            new TWCase(Option.Type.Put,  100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat", 10.3046),
            new TWCase(Option.Type.Put,  100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    9.8845),
            new TWCase(Option.Type.Put,  100, 110, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down", 10.9960),

            new TWCase(Option.Type.Call, 100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat",  0.0479),
            new TWCase(Option.Type.Call, 100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",    0.0016),
            new TWCase(Option.Type.Call, 100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down",  0.2547),
            new TWCase(Option.Type.Put,  100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "flat", 19.5541),
            new TWCase(Option.Type.Put,  100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "up",   19.5078),
            new TWCase(Option.Type.Put,  100, 120, 0, 0.05, 1.0/52, 0.5, 26, 0.2, "down", 19.7609),
        };

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate().clone();
        final double volSlope = 0.005;

        for (final TWCase l : cases) {
            final double dt = (l.expiry - l.first) / (l.fixings - 1);
            final Date[] fixingDates = new Date[l.fixings];
            fixingDates[0] = today.add(timeToDays360(l.first));
            for (int i = 1; i < l.fixings; i++) {
                fixingDates[i] = today.add(timeToDays360(i * dt + l.first));
            }

            // Market data
            final SimpleQuote spot = new SimpleQuote(l.underlying);
            final YieldTermStructure qTS = Utilities.flatRate(today, l.b + l.riskFreeRate, dc);
            final YieldTermStructure rTS = Utilities.flatRate(today, l.riskFreeRate, dc);

            final BlackVolTermStructure volTS;
            if ("flat".equals(l.slope)) {
                volTS = Utilities.flatVol(today, l.volatility, dc);
            } else if ("up".equals(l.slope)) {
                // Vols rise from 7.5% to 20% (l.volatility = 20%, volSlope = 0.005,
                // l.fixings - 1 = 25, so first vol = 0.2 - 25*0.005 = 0.075).
                final double[] volatilities = new double[l.fixings];
                for (int i = 0; i < l.fixings; ++i) {
                    volatilities[i] = l.volatility - (l.fixings - 1) * volSlope + i * volSlope;
                }
                final BlackVarianceCurve curve =
                        new BlackVarianceCurve(today, fixingDates, volatilities, dc, true);
                curve.setInterpolation();
                volTS = curve;
            } else if ("down".equals(l.slope)) {
                // Vols fall from 32.5% to 20% (forceMonotoneVariance = false).
                final double[] volatilities = new double[l.fixings];
                for (int i = 0; i < l.fixings; ++i) {
                    volatilities[i] = l.volatility + (l.fixings - 1) * volSlope - i * volSlope;
                }
                final BlackVarianceCurve curve =
                        new BlackVarianceCurve(today, fixingDates, volatilities, dc, false);
                curve.setInterpolation();
                volTS = curve;
            } else {
                throw new AssertionError("unexpected slope type: " + l.slope);
            }

            final AverageType averageType = AverageType.Arithmetic;
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(l.type, l.strike);

            final Date maturity = today.add(timeToDays360(l.expiry));
            final Exercise exercise = new EuropeanExercise(maturity);

            final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                    new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final PricingEngine engine = new TurnbullWakemanAsianEngine(stochProcess);

            final List<Date> fixingList = new ArrayList<>(l.fixings);
            for (final Date d : fixingDates) {
                fixingList.add(d);
            }

            final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(
                    averageType, 0.0, 0, fixingList, payoff, exercise);
            option.setPricingEngine(engine);

            final double calculated = option.NPV();
            final double expected = l.result;
            final double tolerance = 2.5e-3;
            final double error = Math.abs(expected - calculated);
            if (error > tolerance) {
                fail("Failed to reproduce expected NPV:"
                        + "\n    type:            " + l.type
                        + "\n    strike:          " + l.strike
                        + "\n    slope:           " + l.slope
                        + "\n    expected:        " + expected
                        + "\n    calculated:      " + calculated
                        + "\n    error:           " + error);
            }

            // Compare greeks to numerical bump-and-revalue greeks
            final double dS = 0.001;
            final double delta = option.delta();
            final double gamma = option.gamma();

            final SimpleQuote spotUp = new SimpleQuote(l.underlying + dS);
            final SimpleQuote spotDown = new SimpleQuote(l.underlying - dS);

            final BlackScholesMertonProcess stochProcessUp = new BlackScholesMertonProcess(
                    new Handle<Quote>(spotUp),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final BlackScholesMertonProcess stochProcessDown = new BlackScholesMertonProcess(
                    new Handle<Quote>(spotDown),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final PricingEngine engineUp = new TurnbullWakemanAsianEngine(stochProcessUp);
            final PricingEngine engineDown = new TurnbullWakemanAsianEngine(stochProcessDown);

            option.setPricingEngine(engineUp);
            final double calculatedUp = option.NPV();

            option.setPricingEngine(engineDown);
            final double calculatedDown = option.NPV();

            final double deltaBump = (calculatedUp - calculatedDown) / (2 * dS);
            final double gammaBump = (calculatedUp + calculatedDown - 2 * calculated) / (dS * dS);

            final double greekTolerance = 1.0e-6;
            final double deltaError = Math.abs(deltaBump - delta);
            if (deltaError > greekTolerance) {
                fail("Analytical delta failed to match bump delta:"
                        + "\n    type:    " + l.type
                        + "\n    strike:  " + l.strike
                        + "\n    slope:   " + l.slope
                        + "\n    analytic: " + delta
                        + "\n    bump:     " + deltaBump
                        + "\n    error:    " + deltaError);
            }

            final double gammaError = Math.abs(gammaBump - gamma);
            if (gammaError > greekTolerance) {
                fail("Analytical gamma failed to match bump gamma:"
                        + "\n    type:    " + l.type
                        + "\n    strike:  " + l.strike
                        + "\n    slope:   " + l.slope
                        + "\n    analytic: " + gamma
                        + "\n    bump:     " + gammaBump
                        + "\n    error:    " + gammaError);
            }
        }
    }

    /**
     * Port of {@code test-suite/asianoptions.cpp::testLevyEngine}.
     *
     * <p>Data from Haug, "Option Pricing Formulas", p. 99-100.  Verifies the
     * Levy two-moment matching engine for continuously-averaged arithmetic
     * Asian options against the published reference values, including
     * seasoned options (where averaging has already begun before today).
     *
     * <p>Tolerance: LOOSE {@code 1e-4} — matches the C++ reference tolerance
     * for this moment-matching approximation.
     */
    @Test
    public void testLevyEngine() {

        final LevyCase[] cases = new LevyCase[] {
            new LevyCase(Option.Type.Call,  6.80,   6.80,   6.90, 0.09, 0.07, 0.14, 180,   0, 0.0944),
            new LevyCase(Option.Type.Put,   6.80,   6.80,   6.90, 0.09, 0.07, 0.14, 180,   0, 0.2237),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.15, 270,   0, 7.0544),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.15, 270,  90, 5.6731),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.15, 270, 180, 5.0806),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.35, 270,   0, 10.1213),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.35, 270,  90, 6.9705),
            new LevyCase(Option.Type.Call, 100.0, 100.0,   95.0, 0.05, 0.10, 0.35, 270, 180, 5.1411),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.15, 270,   0, 3.7845),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.15, 270,  90, 1.9964),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.15, 270, 180, 0.6722),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.35, 270,   0, 7.5038),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.35, 270,  90, 4.0687),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  100.0, 0.05, 0.10, 0.35, 270, 180, 1.4222),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.15, 270,   0, 1.6729),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.15, 270,  90, 0.3565),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.15, 270, 180, 0.0004),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.35, 270,   0, 5.4071),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.35, 270,  90, 2.1359),
            new LevyCase(Option.Type.Call, 100.0, 100.0,  105.0, 0.05, 0.10, 0.35, 270, 180, 0.1552),
        };

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate().clone();

        for (final LevyCase l : cases) {
            final SimpleQuote spot = new SimpleQuote(l.spot);
            final YieldTermStructure qTS = Utilities.flatRate(today, l.dividendYield, dc);
            final YieldTermStructure rTS = Utilities.flatRate(today, l.riskFreeRate, dc);
            final BlackVolTermStructure volTS = Utilities.flatVol(today, l.volatility, dc);

            final AverageType averageType = AverageType.Arithmetic;
            final SimpleQuote average = new SimpleQuote(l.currentAverage);

            final StrikedTypePayoff payoff = new PlainVanillaPayoff(l.type, l.strike);

            final Date startDate = today.sub(l.elapsed);
            final Date maturity = startDate.add(l.length);

            final Exercise exercise = new EuropeanExercise(maturity);

            final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                    new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final PricingEngine engine =
                    new ContinuousArithmeticAsianLevyEngine(stochProcess,
                            new Handle<Quote>(average));

            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(averageType, startDate, payoff, exercise);
            option.setPricingEngine(engine);

            final double calculated = option.NPV();
            final double expected = l.result;
            final double tolerance = 1.0e-4;
            final double error = Math.abs(expected - calculated);
            if (error > tolerance) {
                fail("Asian option with Levy engine:"
                        + "\n    spot:            " + l.spot
                        + "\n    current average: " + l.currentAverage
                        + "\n    strike:          " + l.strike
                        + "\n    dividend yield:  " + l.dividendYield
                        + "\n    risk-free rate:  " + l.riskFreeRate
                        + "\n    volatility:      " + l.volatility
                        + "\n    reference date:  " + today
                        + "\n    length:          " + l.length
                        + "\n    elapsed:         " + l.elapsed
                        + "\n    expected value:  " + expected
                        + "\n    calculated:      " + calculated
                        + "\n    error:           " + error);
            }
        }
    }

    /** Local row-data holder for {@link #testLevyEngine}. */
    private static final class LevyCase {
        final Option.Type type;
        final double spot;
        final double currentAverage;
        final double strike;
        final double dividendYield;
        final double riskFreeRate;
        final double volatility;
        final int length;   // days from startDate to maturity
        final int elapsed;  // days from startDate to today
        final double result;

        LevyCase(final Option.Type type, final double spot, final double currentAverage,
                 final double strike, final double dividendYield, final double riskFreeRate,
                 final double volatility, final int length, final int elapsed,
                 final double result) {
            this.type = type;
            this.spot = spot;
            this.currentAverage = currentAverage;
            this.strike = strike;
            this.dividendYield = dividendYield;
            this.riskFreeRate = riskFreeRate;
            this.volatility = volatility;
            this.length = length;
            this.elapsed = elapsed;
            this.result = result;
        }
    }

    /**
     * Port of {@code test-suite/asianoptions.cpp::testVecerEngine}.
     *
     * <p>Tests the Vecer PDE engine for continuously-averaged arithmetic
     * Asian options against the reference values in Vecer (2001) — the
     * Java engine is wired under {@code experimental.exoticoptions.
     * ContinuousArithmeticAsianVecerEngine} pending promotion to
     * {@code pricingengines.asian}.  The C++ in-instruments-package wrapper
     * test just imports the engine directly; we do the same.
     *
     * <p>Tolerances are per-case (1e-5 to 2e-4), matching the C++ table.
     */
    @Test
    public void testVecerEngine() {

        // { spot, riskFreeRate, volatility, strike, length(years), result, tolerance }
        final double[][] cases = new double[][] {
            { 1.9, 0.05,   0.5,  2.0, 1, 0.193174, 1.0e-5 },
            { 2.0, 0.05,   0.5,  2.0, 1, 0.246416, 1.0e-5 },
            { 2.1, 0.05,   0.5,  2.0, 1, 0.306220, 1.0e-4 },
            { 2.0, 0.02,   0.1,  2.0, 1, 0.055986, 2.0e-4 },
            { 2.0, 0.18,   0.3,  2.0, 1, 0.218388, 1.0e-4 },
            { 2.0, 0.0125, 0.25, 2.0, 2, 0.172269, 1.0e-4 },
            { 2.0, 0.05,   0.5,  2.0, 2, 0.350095, 2.0e-4 },
        };

        final Date today = new Settings().evaluationDate().clone();
        final DayCounter dayCounter = new Actual360();

        final Option.Type type = Option.Type.Call;
        final YieldTermStructure qTS = Utilities.flatRate(today, 0.0, dayCounter);
        final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(qTS);

        final int timeSteps = 200;
        final int assetSteps = 200;

        for (final double[] cs : cases) {
            final double spot = cs[0];
            final double riskFreeRate = cs[1];
            final double volatility = cs[2];
            final double strike = cs[3];
            final int length = (int) cs[4];
            final double expected = cs[5];
            final double tolerance = cs[6];

            final Handle<Quote> u = new Handle<Quote>(new SimpleQuote(spot));
            final YieldTermStructure rTS = Utilities.flatRate(today, riskFreeRate, dayCounter);
            final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(rTS);
            final BlackVolTermStructure sigmaTS = Utilities.flatVol(today, volatility, dayCounter);
            final Handle<BlackVolTermStructure> sigma = new Handle<BlackVolTermStructure>(sigmaTS);

            final BlackScholesMertonProcess process =
                    new BlackScholesMertonProcess(u, q, r, sigma);

            final Date maturity = today.add(length * 360);
            final Exercise exercise = new EuropeanExercise(maturity);
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);
            final Handle<Quote> average = new Handle<Quote>(new SimpleQuote(0.0));

            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(AverageType.Arithmetic, payoff, exercise);
            option.setPricingEngine(new ContinuousArithmeticAsianVecerEngine(
                    process, average, today, timeSteps, assetSteps, -1.0, 1.0));

            final double calculated = option.NPV();
            final double error = Math.abs(calculated - expected);
            if (error > tolerance) {
                fail("Failed to reproduce expected NPV (Vecer):"
                        + "\n    spot:       " + spot
                        + "\n    strike:     " + strike
                        + "\n    expected:   " + expected
                        + "\n    calculated: " + calculated
                        + "\n    error:      " + error
                        + "\n    tolerance:  " + tolerance);
            }
        }
    }

    @Test
    public void testChoiAsianEngineVsMC() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(5, Month.January, 2025);
        final Date maturity = today.add(months(13));
        final List<Date> fixingDates = new ArrayList<>();
        fixingDates.add(today.add(months(1)));
        while (fixingDates.get(fixingDates.size() - 1).lt(maturity.sub(months(1)))) {
            fixingDates.add(fixingDates.get(fixingDates.size() - 1).add(months(1)));
        }
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 2 * 97.0,
                2, fixingDates, new PlainVanillaPayoff(Option.Type.Call, 110), new EuropeanExercise(maturity));
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));

        checkChoi("flat curves", option, new BlackScholesMertonProcess(spot,
                new Handle<>(Utilities.flatRate(today, 0.035, dc)), new Handle<>(Utilities.flatRate(today, 0.1, dc)),
                new Handle<>(Utilities.flatVol(today, 0.5, dc))));

        final Date[] curveDates = { today, today.add(months(3)), maturity };
        final YieldTermStructure dividendCurve = new ZeroCurve(curveDates, new double[] { 0.1, 0.0, 0.15 }, dc);
        final YieldTermStructure riskFreeCurve = new ZeroCurve(curveDates, new double[] { 0.1, 0.2, 0.05 }, dc);
        final BlackVolTermStructure volatilityCurve = new BlackVarianceCurve(today,
                new Date[] { today.add(1), today.add(100), maturity }, new double[] { 0.25, 0.5, 0.4 }, dc);
        checkChoi("steep curves", option, new BlackScholesMertonProcess(spot, new Handle<>(dividendCurve),
                new Handle<>(riskFreeCurve), new Handle<>(volatilityCurve)));
    }

    private static void checkChoi(final String message, final DiscreteAveragingAsianOption option,
            final BlackScholesMertonProcess process) {
        option.setPricingEngine(new MakeMCDiscreteArithmeticAPEngine(process).withLowDiscrepancy().withSamples(32000)
                .withSeed(43).value());
        final double expected = option.NPV();
        option.setPricingEngine(new ChoiAsianEngine(process, 20, 2 << 12));
        assertEquals(message, expected, option.NPV(), 0.01);
    }

    /** One future fixing, only today's fixing, and no fixing at all: each has a closed form. */
    @Test
    public void testChoiAsianEngineSpecialCases() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(5, Month.January, 2025);
        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final double runningSum = 2 * 97.0;
        final YieldTermStructure rTS = Utilities.flatRate(today, 0.2, dc);
        final YieldTermStructure qTS = Utilities.flatRate(today, 0.075, dc);
        final BlackVolTermStructure vTS = Utilities.flatVol(today, 0.5, dc);
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)), new Handle<>(qTS), new Handle<>(rTS), new Handle<>(vTS));
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 103.0);

        final Date fixing = today.add(weeks(3));
        checkChoiSpecialCase("one future fixing", process, payoff, maturity, Arrays.asList(today, fixing),
                BlackFormula.blackFormula(payoff.optionType(), payoff.strike() - (runningSum + process.x0()) / 4,
                        100.0 / 4 * qTS.discount(fixing) / rTS.discount(fixing),
                        Math.sqrt(vTS.blackVariance(fixing, payoff.strike())), rTS.discount(maturity)));
        checkChoiSpecialCase("only today", process, payoff, maturity, Arrays.asList(today),
                rTS.discount(maturity) * payoff.get((runningSum + process.x0()) / 3));
        checkChoiSpecialCase("no fixing", process, payoff, maturity, new ArrayList<>(),
                rTS.discount(maturity) * payoff.get(runningSum / 2));
    }

    private static void checkChoiSpecialCase(final String message, final BlackScholesMertonProcess process,
            final PlainVanillaPayoff payoff, final Date maturity, final List<Date> fixingDates, final double expected) {
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 2 * 97.0,
                2, fixingDates, payoff, new EuropeanExercise(maturity));
        option.setPricingEngine(new ChoiAsianEngine(process));
        assertEquals(message, expected, option.NPV(), 1000 * Constants.QL_EPSILON);
    }

    @Test
    public void testContinuousSeasonedAsianOptions() {
        final DayCounter dc = new Actual365Fixed();
        final Date settlementDate = new Date(17, Month.November, 2025);
        new Settings().setEvaluationDate(new Date(15, Month.November, 2025));
        final Date maturity = new Date(17, Month.November, 2026);
        final Date startDate = new Date(17, Month.August, 2025);
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, 0.03, dc)),
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, 0.06, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(settlementDate, new Target(), 0.20, dc)));
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        final Exercise exercise = new EuropeanExercise(maturity);

        final double fresh = levyPrice(settlementDate, 0.0, process, payoff, exercise);
        final double seasoned = levyPrice(startDate, 98.5, process, payoff, exercise);
        final double seasonedHigh = levyPrice(startDate, 102.0, process, payoff, exercise);
        assertTrue("seasoned " + seasoned + ", unseasoned " + fresh, seasoned < fresh);
        assertTrue("average 102: " + seasonedHigh + ", average 98.5: " + seasoned, seasonedHigh < seasoned);

        final ContinuousAveragingAsianOption geometric = new ContinuousAveragingAsianOption(AverageType.Geometric,
                startDate, payoff, exercise);
        geometric.setPricingEngine(new AnalyticContinuousGeometricAveragePriceAsianEngine(process));
        assertThrows("seasoned geometric option", LibraryException.class, geometric::NPV);
    }

    private static double levyPrice(final Date startDate, final double currentAverage,
            final BlackScholesMertonProcess process, final StrikedTypePayoff payoff, final Exercise exercise) {
        final ContinuousAveragingAsianOption option = new ContinuousAveragingAsianOption(AverageType.Arithmetic,
                startDate, payoff, exercise);
        option.setPricingEngine(new ContinuousArithmeticAsianLevyEngine(process,
                new Handle<Quote>(new SimpleQuote(currentAverage))));
        return option.NPV();
    }

    /** Local row-data holder for {@link #testTurnbullWakemanAsianEngine}. */
    private static final class TWCase {
        final Option.Type type;
        final double underlying;
        final double strike;
        final double b;
        final double riskFreeRate;
        final double first;
        final double expiry;
        final int fixings;
        final double volatility;
        final String slope;
        final double result;

        TWCase(final Option.Type type, final double underlying, final double strike,
               final double b, final double riskFreeRate, final double first,
               final double expiry, final int fixings, final double volatility,
               final String slope, final double result) {
            this.type = type;
            this.underlying = underlying;
            this.strike = strike;
            this.b = b;
            this.riskFreeRate = riskFreeRate;
            this.first = first;
            this.expiry = expiry;
            this.fixings = fixings;
            this.volatility = volatility;
            this.slope = slope;
            this.result = result;
        }
    }
}
