/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities.equityfx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.math.optimization.Bfgs;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesBarrierEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.Sabr;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeLocalVolAdapter;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityAdapter;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationEntry;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationType;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.InterpolationType;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/andreasenhugevolatilityinterpl.cpp}.
 */
public class AndreasenHugeVolatilityInterplTest {

    private final DayCounter dc = new Actual365Fixed();

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private record CalibrationData(Handle<Quote> spot, Handle<YieldTermStructure> rTS, Handle<YieldTermStructure> qTS,
            List<CalibrationEntry> calibrationSet) {
    }

    private record CalibrationResults(CalibrationType calibrationType, InterpolationType interpolationType,
            double maxError, double avgError, double lvMaxError, double lvAvgError) {
    }

    private record SabrData(CalibrationData data, double alpha, double beta, double nu, double rho, double forward,
            double maturity) {
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private Handle<YieldTermStructure> flatRate(final Date today, final double rate) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, dc));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static CalibrationEntry entry(final Option.Type type, final double strike, final Date maturity,
            final Quote vol) {
        return new CalibrationEntry(
                new VanillaOption(new PlainVanillaPayoff(type, strike), new EuropeanExercise(maturity)), vol);
    }

    private static CalibrationEntry call(final double strike, final Date maturity, final double vol) {
        return entry(Option.Type.Call, strike, maturity, new SimpleQuote(vol));
    }

    /**
     * The example market data from the original paper: Andreasen J., Huge B., 2010. Volatility Interpolation
     * https://ssrn.com/abstract=1694972
     */
    private CalibrationData andreasenHugeExampleData() {
        final double spot = 2772.7;

        final double[] maturityTimes = { 0.025, 0.101, 0.197, 0.274, 0.523, 0.772, 1.769, 2.267, 2.784, 3.781, 4.778,
                5.774 };

        final double[][] raw = {
            { 0.5131, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.3366, 0.3291, 0.0000, 0.0000 },
            { 0.5864, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.3178, 0.3129, 0.3008, 0.0000 },
            { 0.6597, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.3019, 0.2976, 0.2975, 0.0000 },
            { 0.7330, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.2863, 0.2848, 0.2848, 0.0000 },
            { 0.7697, 0.0000, 0.0000, 0.0000, 0.3262, 0.3079, 0.3001, 0.2843, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.8063, 0.0000, 0.0000, 0.0000, 0.3058, 0.2936, 0.2876, 0.2753, 0.2713, 0.2711, 0.2711, 0.2722, 0.2809 },
            { 0.8430, 0.0000, 0.0000, 0.0000, 0.2887, 0.2798, 0.2750, 0.2666, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.8613, 0.3365, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.8796, 0.3216, 0.2906, 0.2764, 0.2717, 0.2663, 0.2637, 0.2575, 0.2555, 0.2580, 0.2585, 0.2611, 0.2693 },
            { 0.8979, 0.3043, 0.2797, 0.2672, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.9163, 0.2880, 0.2690, 0.2578, 0.2557, 0.2531, 0.2519, 0.2497, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.9346, 0.2724, 0.2590, 0.2489, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.9529, 0.2586, 0.2488, 0.2405, 0.2407, 0.2404, 0.2411, 0.2418, 0.2410, 0.2448, 0.2469, 0.2501, 0.2584 },
            { 0.9712, 0.2466, 0.2390, 0.2329, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 0.9896, 0.2358, 0.2300, 0.2253, 0.2269, 0.2284, 0.2299, 0.2347, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.0079, 0.2247, 0.2213, 0.2184, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.0262, 0.2159, 0.2140, 0.2123, 0.2142, 0.2173, 0.2198, 0.2283, 0.2275, 0.2322, 0.2384, 0.2392, 0.2486 },
            { 1.0445, 0.2091, 0.2076, 0.2069, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.0629, 0.2056, 0.2024, 0.2025, 0.2039, 0.2074, 0.2104, 0.2213, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.0812, 0.2045, 0.1982, 0.1984, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.0995, 0.2025, 0.1959, 0.1944, 0.1962, 0.1988, 0.2022, 0.2151, 0.2161, 0.2219, 0.2269, 0.2305, 0.2399 },
            { 1.1178, 0.1933, 0.1929, 0.1920, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.1362, 0.0000, 0.0000, 0.0000, 0.1902, 0.1914, 0.1950, 0.2091, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.1728, 0.0000, 0.0000, 0.0000, 0.1885, 0.1854, 0.1888, 0.2039, 0.2058, 0.2122, 0.2186, 0.2223, 0.2321 },
            { 1.2095, 0.0000, 0.0000, 0.0000, 0.1867, 0.1811, 0.1839, 0.1990, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000 },
            { 1.2461, 0.0000, 0.0000, 0.0000, 0.1871, 0.1785, 0.1793, 0.1945, 0.0000, 0.2054, 0.2103, 0.2164, 0.2251 },
            { 1.3194, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.1988, 0.2054, 0.2105, 0.2190 },
            { 1.3927, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.1930, 0.2002, 0.2054, 0.2135 },
            { 1.4660, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.1849, 0.1964, 0.2012, 0.0000 }
        };

        final Date today = new Date(1, Month.March, 2010);

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final double[] row : raw) {
            final double strike = spot * row[0];
            for (int j = 1; j < row.length; ++j) {
                if (row[j] > Constants.QL_EPSILON) {
                    final Date maturity = today.add(new Period((int) (365 * maturityTimes[j - 1]), TimeUnit.Days));
                    calibrationSet.add(entry(strike < spot ? Option.Type.Put : Option.Type.Call, strike, maturity,
                            new SimpleQuote(row[j])));
                }
            }
        }
        return new CalibrationData(quote(spot), flatRate(today, 0.0), flatRate(today, 0.0), calibrationSet);
    }

    private void testAndreasenHugeVolatilityInterpolation(final CalibrationData data,
            final CalibrationResults expected) {
        testAndreasenHugeVolatilityInterpolation(data, expected, expected.lvAvgError);
    }

    private void testAndreasenHugeVolatilityInterpolation(final CalibrationData data,
            final CalibrationResults expected, final double localVolAverageLimit) {
        final YieldTermStructure rTS = data.rTS.currentLink();
        final YieldTermStructure qTS = data.qTS.currentLink();
        final Date today = rTS.referenceDate();
        new Settings().setEvaluationDate(today);

        final AndreasenHugeVolatilityInterpl interpolation = new AndreasenHugeVolatilityInterpl(data.calibrationSet,
                data.spot, data.rTS, data.qTS, expected.interpolationType, expected.calibrationType);

        final double[] error = interpolation.calibrationError();
        final double maxError = error[1];
        final double avgError = error[2];
        assertEquals("maximum calibration error", 0.0, maxError, expected.maxError);
        assertEquals("average calibration error", 0.0, avgError, expected.avgError);

        final AndreasenHugeVolatilityAdapter volatilityAdapter = new AndreasenHugeVolatilityAdapter(interpolation,
                1e-12);
        final GeneralizedBlackScholesProcess localVolProcess = new GeneralizedBlackScholesProcess(data.spot, data.qTS,
                data.rTS, new Handle<BlackVolTermStructure>(volatilityAdapter),
                new Handle<LocalVolTermStructure>(new AndreasenHugeLocalVolAdapter(interpolation)));

        double lvSumError = 0.0;
        double lvMaxError = 0.0;
        for (final CalibrationEntry calibrationEntry : data.calibrationSet) {
            final VanillaOption option = calibrationEntry.option;
            final PlainVanillaPayoff payoff = (PlainVanillaPayoff) option.payoff();
            final double strike = payoff.strike();
            final double t = dc.yearFraction(today, option.exercise().lastDate());
            final double expectedVol = calibrationEntry.vol.value();

            assertEquals("option volatility, strike " + strike + ", t " + t, expectedVol,
                    volatilityAdapter.blackVol(t, strike, true), Math.max(1e-10, 1.01 * maxError));

            option.setPricingEngine(new FdBlackScholesVanillaEngine(localVolProcess, Math.max(30, (int) (100 * t)),
                    200, 0, FdmSchemeDesc.Douglas(), true, -Constants.NULL_REAL));

            final double discount = rTS.discount(t);
            final double fwd = data.spot.currentLink().value() * qTS.discount(t) / discount;
            final double lvImpliedVol = BlackFormula.blackFormulaImpliedStdDevLiRS(payoff.optionType(), strike, fwd,
                    option.NPV(), discount, 0.0, Constants.NULL_REAL, 1.0, 1e-12, 100) / Math.sqrt(t);

            final double lvError = Math.abs(lvImpliedVol - expectedVol);
            lvMaxError = Math.max(lvError, lvMaxError);
            lvSumError += lvError;
        }
        assertEquals("maximum local volatility error", 0.0, lvMaxError, expected.lvMaxError);
        // v1.44.1 andreasenhugevolatilityinterpl.cpp:253 checks the calibration average here.
        assertEquals("calibration average against local volatility limit", 0.0, avgError, expected.lvAvgError);
        assertEquals("average local volatility error", 0.0, lvSumError / data.calibrationSet.size(),
                localVolAverageLimit);
    }

    /**
     * See Svetlana Borovkova, Ferry J. Permana, Implied volatility in oil markets,
     * http://www.researchgate.net/publication/46493859_Implied_volatility_in_oil_markets
     */
    private CalibrationData borovkovaExampleData() {
        final Date today = new Date(4, Month.January, 2018);
        final Handle<YieldTermStructure> rTS = flatRate(today, 0.025);
        final Handle<YieldTermStructure> qTS = flatRate(today, 0.085);
        final double spot = 100;

        final double b1 = 0.35;
        final double b2 = 0.03;
        final double b3 = 0.005;
        final double b4 = -0.02;
        final double b5 = -0.005;

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final double strike : new double[] { 35, 50, 75, 100, 125, 150, 200, 300 }) {
            for (final int maturityMonths : new int[] { 1, 3, 6, 9, 12, 15, 18, 24 }) {
                final Date maturityDate = today.add(months(maturityMonths));
                final double t = dc.yearFraction(today, maturityDate);
                final double fwd = spot * qTS.currentLink().discount(t) / rTS.currentLink().discount(t);
                final double mn = Math.log(fwd / strike) / Math.sqrt(t);
                final double vol = b1 + b2 * mn + b3 * mn * mn + b4 * t + b5 * mn * t;
                if (Math.abs(mn) < 3.71 * vol) {
                    calibrationSet.add(call(strike, maturityDate, vol));
                }
            }
        }
        return new CalibrationData(quote(spot), rTS, qTS, calibrationSet);
    }

    private CalibrationData arbitrageData() {
        final Date today = new Date(4, Month.January, 2018);
        return new CalibrationData(quote(100), flatRate(today, 0.13), flatRate(today, 0.03),
                Arrays.asList(call(100, today.add(months(1)), 0.25), call(100, today.add(months(3)), 0.35),
                        call(100, today.add(months(6)), 0.05), call(150, today.add(months(6)), 0.35)));
    }

    private SabrData sabrData() {
        final Date today = new Date(4, Month.January, 2018);

        final double alpha = 0.15;
        final double beta = 0.8;
        final double nu = 0.5;
        final double rho = -0.48;
        final double forward = 0.03;

        final Date maturityDate = today.add(new Period(20, TimeUnit.Years));
        final double maturity = dc.yearFraction(today, maturityDate);

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final double strike : new double[] { 0.02, 0.025, 0.03, 0.035, 0.04, 0.05, 0.06 }) {
            calibrationSet.add(call(strike, maturityDate,
                    new Sabr().sabrVolatility(strike, forward, maturity, alpha, beta, nu, rho)));
        }
        return new SabrData(new CalibrationData(quote(forward), flatRate(today, forward), flatRate(today, forward),
                calibrationSet), alpha, beta, nu, rho, forward, maturity);
    }

    // ---- test cases -------------------------------------------------------------------------------------------------

    @Test
    public void testAndreasenHugePut() {
        testAndreasenHugeVolatilityInterpolation(andreasenHugeExampleData(), new CalibrationResults(
                CalibrationType.Put, InterpolationType.CubicSpline, 0.0015, 0.00035, 0.0020, 0.00035));
    }

    @Test
    public void testAndreasenHugeCall() {
        testAndreasenHugeVolatilityInterpolation(andreasenHugeExampleData(), new CalibrationResults(
                CalibrationType.Call, InterpolationType.CubicSpline, 0.0015, 0.00035, 0.0015, 0.00035));
    }

    @Test
    public void testAndreasenHugeCallPut() {
        testAndreasenHugeVolatilityInterpolation(andreasenHugeExampleData(), new CalibrationResults(
                CalibrationType.CallPut, InterpolationType.CubicSpline, 0.0015, 0.00035, 0.0015, 0.00035));
    }

    @Test
    public void testLinearInterpolation() {
        testAndreasenHugeVolatilityInterpolation(andreasenHugeExampleData(), new CalibrationResults(
                CalibrationType.CallPut, InterpolationType.Linear, 0.0020, 0.00015, 0.0040, 0.00035));
    }

    @Test
    public void testPiecewiseConstantInterpolation() {
        // v1.44.1 lines 463-467 give 0.00035 for the calibration check.
        // The independent local volatility average is 0.000489 in C++ and Java.
        testAndreasenHugeVolatilityInterpolation(andreasenHugeExampleData(), new CalibrationResults(
                CalibrationType.CallPut, InterpolationType.PiecewiseConstant, 0.0025, 0.00025, 0.0040, 0.00035), 0.0005);
    }

    @Test
    public void testTimeDependentInterestRates() {
        final CalibrationData data = andreasenHugeExampleData();
        final Date today = data.rTS.currentLink().referenceDate();
        new Settings().setEvaluationDate(today);

        final double[] r = { 0.0167, 0.023, 0.03234, 0.034, 0.038, 0.042, 0.047, 0.053 };
        final double[] q = { 0.01, 0.011, 0.013, 0.014, 0.02, 0.025, 0.067, 0.072 };
        final Date[] dates = Arrays.stream(new int[] { 0, 41, 75, 165, 256, 345, 524, 2190 })
                .mapToObj(days -> today.add(new Period(days, TimeUnit.Days))).toArray(Date[]::new);

        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(new ZeroCurve(dates, r, dc));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(new ZeroCurve(dates, q, dc));

        final PricingEngine hestonEngine = new AnalyticHestonEngine(
                new HestonModel(new HestonProcess(rTS, qTS, data.spot, 0.09, 2.0, 0.09, 0.4, -0.75)),
                AnalyticHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                AnalyticHestonEngine.Integration.discreteTrapezoid(128));

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final CalibrationEntry calibrationEntry : data.calibrationSet) {
            final VanillaOption option = calibrationEntry.option;
            final PlainVanillaPayoff payoff = (PlainVanillaPayoff) option.payoff();
            final double t = dc.yearFraction(today, option.exercise().lastDate());
            final double discount = rTS.currentLink().discount(t);
            final double fwd = data.spot.currentLink().value() * qTS.currentLink().discount(t) / discount;

            option.setPricingEngine(hestonEngine);
            final double impliedVol = BlackFormula.blackFormulaImpliedStdDevLiRS(payoff.optionType(), payoff.strike(),
                    fwd, option.NPV(), discount, 0.0, Constants.NULL_REAL, 1.0, 1e-12, 100) / Math.sqrt(t);
            calibrationSet.add(new CalibrationEntry(option, new SimpleQuote(impliedVol)));
        }

        testAndreasenHugeVolatilityInterpolation(new CalibrationData(data.spot, rTS, qTS, calibrationSet),
                new CalibrationResults(CalibrationType.CallPut, InterpolationType.CubicSpline, 0.0020, 0.0003, 0.0020,
                        0.0004));
    }

    @Test
    public void testSingleOptionCalibration() {
        final Date today = new Date(4, Month.January, 2018);
        final double strike = 10.0;
        final double vol = 0.3;
        final Date maturity = today.add(new Period(1, TimeUnit.Years));

        for (final InterpolationType interpolationType : InterpolationType.values()) {
            for (final CalibrationType calibrationType : CalibrationType.values()) {
                final AndreasenHugeVolatilityAdapter volatilityAdapter = new AndreasenHugeVolatilityAdapter(
                        new AndreasenHugeVolatilityInterpl(Arrays.asList(call(strike, maturity, vol)), quote(strike),
                                flatRate(today, 0.025), flatRate(today, 0.085), interpolationType, calibrationType,
                                50));
                assertEquals(interpolationType + ", " + calibrationType, vol,
                        volatilityAdapter.blackVol(maturity, strike), 1e-4);
            }
        }
    }

    @Test
    public void testArbitrageFree() {
        for (final CalibrationData data : new CalibrationData[] { borovkovaExampleData(), arbitrageData() }) {
            final double spot = data.spot.currentLink().value();
            final YieldTermStructure rTS = data.rTS.currentLink();
            final YieldTermStructure qTS = data.qTS.currentLink();
            final Date today = rTS.referenceDate();

            final AndreasenHugeVolatilityAdapter volatilityAdapter = new AndreasenHugeVolatilityAdapter(
                    new AndreasenHugeVolatilityInterpl(data.calibrationSet, data.spot, data.rTS, data.qTS,
                            InterpolationType.CubicSpline, CalibrationType.CallPut, 5000));

            for (double m = -0.7; m < 0.7; m += 0.05) {
                for (int weeks = 6; weeks < 52; ++weeks) {
                    final double t = dc.yearFraction(today, today.add(new Period(weeks, TimeUnit.Weeks)));
                    final double fwd = spot * qTS.discount(t) / rTS.discount(t);

                    // J. Gatheral, Arbitrage-free SVI volatility surfaces
                    // http://mfe.baruch.cuny.edu/wp-content/uploads/2013/01/OsakaSVI2012.pdf
                    final double eps = 0.025;
                    final double k = fwd * Math.exp(m);
                    final double km = fwd * Math.exp(m - eps);
                    final double kp = fwd * Math.exp(m + eps);

                    final double w = volatilityAdapter.blackVariance(t, k, true);
                    final double w_p = volatilityAdapter.blackVariance(t, kp, true);
                    final double w_m = volatilityAdapter.blackVariance(t, km, true);

                    final double w1 = (w_p - w_m) / (2 * eps);
                    final double w2 = (w_p + w_m - 2 * w) / (eps * eps);

                    final double a = 1 - m * w1 / (2 * w);
                    final double g_k = a * a - w1 * w1 / 4 * (1 / w + 0.25) + 0.5 * w2;
                    assertTrue("no-arbitrage condition g_k >= 0, strike " + k + ", t " + t + ": " + g_k, g_k >= 0);

                    final double deltaT = 1.0 / 365.;
                    final double fwdpt = spot * qTS.discount(t + deltaT) / rTS.discount(t + deltaT);
                    final double w_pt = volatilityAdapter.blackVariance(t + deltaT, fwdpt * Math.exp(m), true);
                    final double w_t = (w_pt - w) / deltaT;
                    assertTrue("no-arbitrage condition w_t >= 0, strike " + k + ", t " + t + ": " + w_t, w_t >= -1e-8);
                }
            }
        }
    }

    @Test
    public void testBarrierOptionPricing() {
        final Date today = new Date(4, Month.January, 2018);
        // C++ prices with today's date as evaluation date
        new Settings().setEvaluationDate(today);

        final Handle<YieldTermStructure> rTS = flatRate(today, 0.01);
        final Handle<YieldTermStructure> qTS = flatRate(today, 0.03);
        final Handle<Quote> spot = quote(100);

        final BlackVolTermStructure hestonVol = new HestonBlackVolSurface(
                new HestonModel(new HestonProcess(rTS, qTS, spot, 0.04, 2.0, 0.04, 0.4, -0.75)));
        final Handle<BlackVolTermStructure> hestonVolTS = new Handle<BlackVolTermStructure>(hestonVol);

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final double strike : new double[] { 25, 50, 75, 90, 100, 110, 125, 150, 200, 400 }) {
            for (final int maturityMonths : new int[] { 1, 3, 6, 9, 12 }) {
                final Date maturityDate = today.add(months(maturityMonths));
                final double t = dc.yearFraction(today, maturityDate);
                final double vol = hestonVol.blackVol(t, strike);
                final double mn = Math.log(spot.currentLink().value() / strike) / Math.sqrt(t);
                if (Math.abs(mn) < 3.07 * vol) {
                    calibrationSet.add(call(strike, maturityDate, vol));
                }
            }
        }

        final GeneralizedBlackScholesProcess dupireLocalVolProcess = new GeneralizedBlackScholesProcess(spot, qTS, rTS,
                hestonVolTS);
        final GeneralizedBlackScholesProcess andreasenHugeLocalVolProcess = new GeneralizedBlackScholesProcess(spot,
                qTS, rTS, hestonVolTS, new Handle<LocalVolTermStructure>(new AndreasenHugeLocalVolAdapter(
                        new AndreasenHugeVolatilityInterpl(calibrationSet, spot, rTS, qTS))));

        final BarrierOption barrierOption = new BarrierOption(BarrierType.DownOut, 80.0, 0.0,
                new PlainVanillaPayoff(Option.Type.Put, 120.0),
                new EuropeanExercise(today.add(new Period(1, TimeUnit.Years))));

        barrierOption.setPricingEngine(new FdBlackScholesBarrierEngine(dupireLocalVolProcess, 50, 100, 0,
                FdmSchemeDesc.Douglas(), true, 0.2));
        final double dupireNPV = barrierOption.NPV();

        barrierOption.setPricingEngine(new FdBlackScholesBarrierEngine(andreasenHugeLocalVolProcess, 200, 400, 0,
                FdmSchemeDesc.Douglas(), true, 0.25));
        final double andreasenHugeNPV = barrierOption.NPV();

        assertEquals(dupireNPV, andreasenHugeNPV, 0.15);
    }

    /** See http://chasethedevil.github.io/post/andreasen-huge-extrapolation/ */
    @Test
    public void testPeterAndFabiensExample() {
        final SabrData sabr = sabrData();
        final AndreasenHugeVolatilityAdapter volAdapter = new AndreasenHugeVolatilityAdapter(
                new AndreasenHugeVolatilityInterpl(sabr.data.calibrationSet, sabr.data.spot, sabr.data.rTS,
                        sabr.data.qTS));

        for (double strike = 0.02; strike < 0.06; strike += 0.001) {
            final double sabrVol = new Sabr().sabrVolatility(strike, sabr.forward, sabr.maturity, sabr.alpha, sabr.beta,
                    sabr.nu, sabr.rho);
            assertEquals("strike " + strike, sabrVol, volAdapter.blackVol(sabr.maturity, strike, true), 0.005);
        }
    }

    @Test
    public void testDifferentOptimizers() {
        final CalibrationData data = sabrData().data;
        for (final OptimizationMethod optimizationMethod : new OptimizationMethod[] { new LevenbergMarquardt(),
                new Bfgs(), new Simplex(0.2) }) {
            final double avgError = new AndreasenHugeVolatilityInterpl(data.calibrationSet, data.spot, data.rTS,
                    data.qTS, InterpolationType.CubicSpline, CalibrationType.Call, 400, Constants.NULL_REAL, Constants.NULL_REAL,
                    optimizationMethod).calibrationError()[2];
            assertEquals(optimizationMethod.getClass().getSimpleName(), 0.0, avgError, 0.0001);
        }
    }

    @Test
    public void testMovingReferenceDate() {
        final Date today = new Date(4, Month.January, 2018);
        new Settings().setEvaluationDate(today);

        final Date maturity = today.add(months(1));
        final Handle<YieldTermStructure> ts = new Handle<YieldTermStructure>(Utilities.flatRate(0.04, dc));

        final double s0 = 100.0;
        final double impliedVol = 0.2;
        final AndreasenHugeVolatilityInterpl interpolation = new AndreasenHugeVolatilityInterpl(
                Arrays.asList(call(s0, maturity, impliedVol)), quote(s0), ts, ts);

        final double tol = 1e-8;
        final AndreasenHugeVolatilityAdapter volatilityAdapter = new AndreasenHugeVolatilityAdapter(interpolation, tol);
        final AndreasenHugeLocalVolAdapter localVolAdapter = new AndreasenHugeLocalVolAdapter(interpolation);
        assertEquals(today, volatilityAdapter.referenceDate());
        assertEquals(today, localVolAdapter.referenceDate());

        final Date modToday = new Date(15, Month.January, 2018);
        new Settings().setEvaluationDate(modToday);
        assertEquals(modToday, volatilityAdapter.referenceDate());
        assertEquals(modToday, localVolAdapter.referenceDate());

        assertEquals(impliedVol, volatilityAdapter.blackVol(maturity, s0, true), 10 * tol);
    }

    @Test
    public void testFlatVolCalibration() {
        final Date ref = new Date(1, Month.November, 2019);
        new Settings().setEvaluationDate(ref);

        final Handle<Quote> spot = quote(100.0);
        final Handle<YieldTermStructure> rTS = flatRate(ref, 0.02);
        final Handle<YieldTermStructure> qTS = flatRate(ref, 0.0);
        final Quote vol = new SimpleQuote(0.18);

        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final int expiryMonths : new int[] { 1, 3, 6, 9, 12, 24, 36, 48, 60, 84, 120 }) {
            final Date expiry = ref.add(months(expiryMonths));
            final double t = rTS.currentLink().timeFromReference(expiry);
            final double fwd = spot.currentLink().value() / rTS.currentLink().discount(t)
                    * qTS.currentLink().discount(t);

            for (final double m : new double[] { 0.5, 0.6, 0.7, 0.8, 0.9, 1.0, 1.1, 1.2, 1.3, 1.4, 1.5 }) {
                final double strike = fwd * m;
                final double mn = Math.log(fwd / strike) / Math.sqrt(t);
                if (Math.abs(mn) < 3.72 * vol.value()) {
                    calibrationSet
                            .add(entry(strike > fwd ? Option.Type.Call : Option.Type.Put, strike, expiry, vol));
                }
            }
        }

        testAndreasenHugeVolatilityInterpolation(new CalibrationData(spot, rTS, qTS, calibrationSet),
                new CalibrationResults(CalibrationType.Put, InterpolationType.CubicSpline, 1e-10, 1e-10, 0.0006,
                        0.0002));
    }

    @Test
    public void testAndreasenHugeVolatilityAdapterAtmLevel() {
        final Date today = new Date(4, Month.March, 2026);
        new Settings().setEvaluationDate(today);

        final double s0 = 100.0;
        final Handle<YieldTermStructure> rTS = flatRate(today, 0.05);
        final Handle<YieldTermStructure> qTS = flatRate(today, 0.02);

        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final AndreasenHugeVolatilityAdapter surface = new AndreasenHugeVolatilityAdapter(
                new AndreasenHugeVolatilityInterpl(
                        Arrays.asList(call(80.0, maturity, 0.20), call(100.0, maturity, 0.20),
                                call(120.0, maturity, 0.20)),
                        quote(s0), rTS, qTS));

        for (final double t : new double[] { 0.25, 0.5, 1.0 }) {
            assertEquals("t " + t, s0 * qTS.currentLink().discount(t) / rTS.currentLink().discount(t),
                    surface.atmLevel(t), 1e-12);
        }
    }
}
