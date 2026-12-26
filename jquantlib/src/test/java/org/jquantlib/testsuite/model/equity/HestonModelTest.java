/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.equity;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.methods.finitedifferences.operators.NumericalDifferentiation;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.BlackCalibrationHelper.CalibrationErrorType;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.PiecewiseConstantParameter;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.equity.HestonModelHelper;
import org.jquantlib.model.equity.PiecewiseTimeDependentHestonModel;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.ComplexLogFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.Integration;
import org.jquantlib.pricingengines.vanilla.AnalyticPDFHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticPTDHestonEngine;
import org.jquantlib.pricingengines.vanilla.COSHestonEngine;
import org.jquantlib.pricingengines.vanilla.ExponentialFittingHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FordeHestonExpansion;
import org.jquantlib.pricingengines.vanilla.HestonExpansion;
import org.jquantlib.pricingengines.vanilla.HestonExpansionEngine;
import org.jquantlib.pricingengines.vanilla.LPP2HestonExpansion;
import org.jquantlib.pricingengines.vanilla.LPP3HestonExpansion;
import org.jquantlib.pricingengines.vanilla.MakeFdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanHestonEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HestonProcess.Discretization;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Port of C++ {@code test-suite/hestonmodel.cpp}. */
public class HestonModelTest {

    private static final double QL_EPSILON = Constants.QL_EPSILON;
    private static final double NULL_REAL = Constants.NULL_REAL;

    private Date savedDate;

    /** A fixed evaluation date for the cases in which C++ uses the current day. */
    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        setEvaluationDate(new Date(15, Month.January, 2026));
    }

    @After
    public void tearDown() {
        setEvaluationDate(savedDate);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private static Date setEvaluationDate(final Date date) {
        new Settings().setEvaluationDate(date);
        return date;
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> flatRate(final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(rate, dc));
    }

    private static Handle<YieldTermStructure> flatRate(final Date today, final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, dc));
    }

    private static Handle<YieldTermStructure> zeroCurve(final Date[] dates, final double[] rates, final DayCounter dc) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, dc));
    }

    private static HestonModel hestonModel(final Handle<YieldTermStructure> riskFreeTS,
            final Handle<YieldTermStructure> dividendTS, final Handle<Quote> s0, final double v0, final double kappa,
            final double theta, final double sigma, final double rho) {
        return new HestonModel(new HestonProcess(riskFreeTS, dividendTS, s0, v0, kappa, theta, sigma, rho));
    }

    private static HestonModel hestonModel(final Handle<YieldTermStructure> riskFreeTS,
            final Handle<YieldTermStructure> dividendTS, final Handle<Quote> s0, final HestonParameter p) {
        return hestonModel(riskFreeTS, dividendTS, s0, p.v0, p.kappa, p.theta, p.sigma, p.rho);
    }

    private static PricingEngine fdHestonEngine(final HestonModel model, final int tGrid, final int xGrid,
            final int vGrid) {
        return new FdHestonVanillaEngine(model, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer());
    }

    private static AnalyticHestonEngine analyticEngine(final HestonModel model, final ComplexLogFormula formula,
            final Integration integration, final double epsilon) {
        return new AnalyticHestonEngine(model, formula, integration, epsilon, -0.5);
    }

    private static double npv(final VanillaOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        return option.NPV();
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    /** Checks {@code |calculated - expected| <= tolerance}, relative to {@code expected}. */
    private static void assertRelative(final String message, final double expected, final double calculated,
            final double tolerance) {
        assertEquals(message, expected, calculated, tolerance * Math.abs(expected));
    }

    private record HestonParameter(double v0, double kappa, double theta, double sigma, double rho) {
    }

    private record CalibrationMarketData(Handle<Quote> s0, Handle<YieldTermStructure> riskFreeTS,
            Handle<YieldTermStructure> dividendYield, List<CalibrationHelper> options) {

        void setPricingEngine(final PricingEngine engine) {
            for (final CalibrationHelper option : options) {
                ((BlackCalibrationHelper) option).setPricingEngine(engine);
            }
        }

        /** Sum of the squared errors of the implied volatilities, in percent. */
        double sse() {
            double sse = 0.0;
            for (final CalibrationHelper option : options) {
                final double diff = option.calibrationError() * 100.0;
                sse += diff * diff;
            }
            return sse;
        }
    }

    /**
     * This example is taken from A. Sepp, Pricing European-Style Options under Jump Diffusion Processes with Stochastic
     * Volatility: Applications of Fourier Transform, http://math.ut.ee/~spartak/papers/stochjumpvols.pdf
     */
    private static CalibrationMarketData getDAXCalibrationMarketData() {
        final Date settlementDate = new Settings().evaluationDate().clone();
        final DayCounter dayCounter = new Actual365Fixed();
        final Calendar calendar = new Target();

        final int[] t = { 13, 41, 75, 165, 256, 345, 524, 703 };
        final double[] r = { 0.0357, 0.0349, 0.0341, 0.0355, 0.0359, 0.0368, 0.0386, 0.0401 };

        final Date[] dates = new Date[t.length + 1];
        final double[] rates = new double[t.length + 1];
        dates[0] = settlementDate;
        rates[0] = 0.0357;
        for (int i = 0; i < t.length; ++i) {
            dates[i + 1] = settlementDate.add(t[i]);
            rates[i + 1] = r[i];
        }
        final Handle<YieldTermStructure> riskFreeTS = zeroCurve(dates, rates, dayCounter);
        final Handle<YieldTermStructure> dividendYield = flatRate(settlementDate, 0.0, dayCounter);

        final double[] v = {
                0.6625, 0.4875, 0.4204, 0.3667, 0.3431, 0.3267, 0.3121, 0.3121,
                0.6007, 0.4543, 0.3967, 0.3511, 0.3279, 0.3154, 0.2984, 0.2921,
                0.5084, 0.4221, 0.3718, 0.3327, 0.3155, 0.3027, 0.2919, 0.2889,
                0.4541, 0.3869, 0.3492, 0.3149, 0.2963, 0.2926, 0.2819, 0.2800,
                0.4060, 0.3607, 0.3330, 0.2999, 0.2887, 0.2811, 0.2751, 0.2775,
                0.3726, 0.3396, 0.3108, 0.2781, 0.2788, 0.2722, 0.2661, 0.2686,
                0.3550, 0.3277, 0.3012, 0.2781, 0.2781, 0.2661, 0.2661, 0.2681,
                0.3428, 0.3209, 0.2958, 0.2740, 0.2688, 0.2627, 0.2580, 0.2620,
                0.3302, 0.3062, 0.2799, 0.2631, 0.2573, 0.2533, 0.2504, 0.2544,
                0.3343, 0.2959, 0.2705, 0.2540, 0.2504, 0.2464, 0.2448, 0.2462,
                0.3460, 0.2845, 0.2624, 0.2463, 0.2425, 0.2385, 0.2373, 0.2422,
                0.3857, 0.2860, 0.2578, 0.2399, 0.2357, 0.2327, 0.2312, 0.2351,
                0.3976, 0.2860, 0.2607, 0.2356, 0.2297, 0.2268, 0.2241, 0.2320 };

        final Handle<Quote> s0 = quote(4468.17);
        final double[] strike = { 3400, 3600, 3800, 4000, 4200, 4400, 4500, 4600, 4800, 5000, 5200, 5400, 5600 };

        final List<CalibrationHelper> options = new ArrayList<>();
        for (int s = 0; s < 13; ++s) {
            for (int m = 0; m < 8; ++m) {
                final Period maturity = new Period((int) ((t[m] + 3) / 7.), TimeUnit.Weeks); // round to weeks
                options.add(new HestonModelHelper(maturity, calendar, s0, strike[s], quote(v[s * 8 + m]), riskFreeTS,
                        dividendYield, CalibrationErrorType.ImpliedVolError));
            }
        }
        return new CalibrationMarketData(s0, riskFreeTS, dividendYield, options);
    }

    private static void calibrate(final CalibratedModel model, final List<CalibrationHelper> options) {
        model.calibrate(options, new LevenbergMarquardt(1e-8, 1e-8, 1e-8),
                new EndCriteria(400, 40, 1.0e-8, 1.0e-8, 1.0e-8), new NoConstraint(), null);
    }

    // ---- test cases -------------------------------------------------------------------------------------------------

    /**
     * Calibrates a Heston model to a constant volatility surface without smile. The expected result is a vanishing
     * volatility of the volatility. In addition theta and v0 should be equal to the constant variance.
     */
    @Test
    public void testBlackCalibration() {
        final DayCounter dayCounter = new Actual360();
        final Calendar calendar = new NullCalendar();

        final Handle<YieldTermStructure> riskFreeTS = flatRate(0.04, dayCounter);
        final Handle<YieldTermStructure> dividendTS = flatRate(0.50, dayCounter);

        final Period[] optionMaturities = { months(1), months(2), months(3), months(6), months(9), years(1), years(2) };

        final List<CalibrationHelper> options = new ArrayList<>();
        final Handle<Quote> s0 = quote(1.0);
        final double volatility = 0.1;
        final Handle<Quote> vol = quote(volatility);

        for (final Period optionMaturity : optionMaturities) {
            for (double moneyness = -1.0; moneyness < 2.0; moneyness += 1.0) {
                final Date referenceDate = riskFreeTS.currentLink().referenceDate();
                final double tau = dayCounter.yearFraction(referenceDate,
                        calendar.advance(referenceDate, optionMaturity));
                final double fwdPrice = s0.currentLink().value() * dividendTS.currentLink().discount(tau)
                        / riskFreeTS.currentLink().discount(tau);
                final double strikePrice = fwdPrice * Math.exp(-moneyness * volatility * Math.sqrt(tau));

                options.add(new HestonModelHelper(optionMaturity, calendar, s0, strikePrice, vol, riskFreeTS,
                        dividendTS, CalibrationErrorType.RelativePriceError));
            }
        }

        for (double sigma = 0.1; sigma < 0.7; sigma += 0.2) {
            final HestonModel model = hestonModel(riskFreeTS, dividendTS, s0, 0.01, 0.2, 0.02, sigma, -0.75);
            final PricingEngine engine = new AnalyticHestonEngine(model, 96);
            for (final CalibrationHelper option : options) {
                ((BlackCalibrationHelper) option).setPricingEngine(engine);
            }
            calibrate(model, options);

            final double tolerance = 3.0e-3;
            final double variance = volatility * volatility;
            assertTrue("sigma " + model.sigma(), model.sigma() <= tolerance);
            assertEquals("theta " + model.theta(), 0.0, model.kappa() * (model.theta() - variance), tolerance);
            assertEquals("v0", variance, model.v0(), tolerance);
        }
    }

    @Test
    public void testDAXCalibration() {
        setEvaluationDate(new Date(5, Month.July, 2002));
        final CalibrationMarketData marketData = getDAXCalibrationMarketData();

        final HestonModel model = hestonModel(marketData.riskFreeTS, marketData.dividendYield, marketData.s0, 0.1, 1.0,
                0.1, 0.5, -0.5);

        final PricingEngine[] engines = { new AnalyticHestonEngine(model, 64), new COSHestonEngine(model, 12, 75),
                new ExponentialFittingHestonEngine(model) };

        final Array params = model.params();
        for (final PricingEngine engine : engines) {
            model.setParams(params);
            marketData.setPricingEngine(engine);
            calibrate(model, marketData.options);
            // see article by A. Sepp.
            assertEquals(engine.getClass().getSimpleName(), 177.2, marketData.sse(), 1.0);
        }
    }

    @Test
    public void testAnalyticVsBlack() {
        final Date settlementDate = new Settings().evaluationDate().clone();
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final Date exerciseDate = settlementDate.add(months(6));

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 30);
        final VanillaOption option = new VanillaOption(payoff, new EuropeanExercise(exerciseDate));

        final HestonModel model = hestonModel(flatRate(0.1, dayCounter), flatRate(0.04, dayCounter), quote(32.0), 0.05,
                5.0, 0.05, 1.0e-4, 0.0);

        final double yearFraction = dayCounter.yearFraction(settlementDate, exerciseDate);
        final double forwardPrice = 32 * Math.exp((0.1 - 0.04) * yearFraction);
        final double expected = BlackFormula.blackFormula(payoff.optionType(), payoff.strike(), forwardPrice,
                Math.sqrt(0.05 * yearFraction)) * Math.exp(-0.1 * yearFraction);

        assertEquals("analytic engine", expected, npv(option, new AnalyticHestonEngine(model, 144)), 2.0e-7);
        assertEquals("finite differences", expected, npv(option, fdHestonEngine(model, 200, 200, 100)), 1.0e-3);
    }

    @Test
    public void testAnalyticVsCached() {
        final Date settlementDate = setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final double tolerance = 1.0e-8;

        final HestonModel model = hestonModel(flatRate(0.0225, dayCounter), flatRate(0.02, dayCounter), quote(1.0), 0.1,
                3.16, 0.09, 0.4, -0.2);
        final VanillaOption cached = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 1.05),
                new EuropeanExercise(new Date(28, Month.March, 2005)));
        assertEquals(0.0404774515, npv(cached, new AnalyticHestonEngine(model, 64)), tolerance);

        // reference values from www.wilmott.com, technical forum
        // search for "Heston or VG price check"
        final double[] k = { 0.9, 1.0, 1.1 };
        final double[] expected = { 0.1330371, 0.0641016, 0.0270645 };
        final double[] calculated = new double[6];

        for (int i = 0; i < 6; ++i) {
            final Handle<YieldTermStructure> riskFreeTS = flatRate(0.05, dayCounter);
            final Handle<YieldTermStructure> dividendTS = flatRate(0.02, dayCounter);
            final double s = riskFreeTS.currentLink().discount(0.7) / dividendTS.currentLink().discount(0.7);

            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, k[i % 3]),
                    new EuropeanExercise(new Date(8 + i / 3, Month.September, 2005)));
            calculated[i] = npv(option, new AnalyticHestonEngine(
                    hestonModel(riskFreeTS, dividendTS, quote(s), 0.09, 1.2, 0.08, 1.8, -0.45)));
        }

        // we are after the value for T=0.7
        final double t1 = dayCounter.yearFraction(settlementDate, new Date(8, Month.September, 2005));
        final double t2 = dayCounter.yearFraction(settlementDate, new Date(9, Month.September, 2005));

        for (int i = 0; i < 3; ++i) {
            final double interpolated = calculated[i] + (calculated[i + 3] - calculated[i]) / (t2 - t1) * (0.7 - t1);
            assertEquals("strike " + k[i], expected[i], interpolated, 100 * tolerance);
        }
    }

    @Test
    public void testMcVsCached() {
        setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final HestonProcess process = new HestonProcess(flatRate(0.7, dayCounter), flatRate(0.4, dayCounter),
                quote(1.05), 0.3, 1.16, 0.2, 0.8, 0.8, Discretization.QuadraticExponentialMartingale);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 1.05),
                new EuropeanExercise(new Date(28, Month.March, 2005)));
        final double calculated = npv(option, new MakeMCEuropeanHestonEngine(process)
                .withStepsPerYear(11)
                .withAntitheticVariate()
                .withSamples(50000)
                .withSeed(1234)
                .value());

        final double errorEstimate = option.errorEstimate();
        assertEquals(0.0632851308977151, calculated, 2.34 * errorEstimate);
        assertTrue("error estimate " + errorEstimate, errorEstimate <= 7.5e-4);
    }

    @Test
    public void testFdBarrierVsCached() {
        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate().clone();

        final Exercise exercise = new EuropeanExercise(today.add(180));
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 90.0);

        final HestonModel model = hestonModel(flatRate(today, 0.08, dc), flatRate(today, 0.04, dc), quote(100.0),
                0.25 * 0.25, 1.0, 0.25 * 0.25, 0.001, 0.0);
        final PricingEngine engine = new FdHestonBarrierEngine(model, 200, 400, 100, 0, FdmSchemeDesc.Hundsdorfer());

        final BarrierOption downOut = new BarrierOption(BarrierType.DownOut, 95.0, 3.0, payoff, exercise);
        downOut.setPricingEngine(engine);
        assertEquals("down and out", 9.0246, downOut.NPV(), 1.0e-3);

        final BarrierOption downIn = new BarrierOption(BarrierType.DownIn, 95.0, 3.0, payoff, exercise);
        downIn.setPricingEngine(engine);
        assertEquals("down and in", 7.7627, downIn.NPV(), 1.0e-3);
    }

    @Test
    public void testFdVanillaVsCached() {
        setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final HestonModel model = hestonModel(flatRate(0.7, dayCounter), flatRate(0.4, dayCounter), quote(1.05), 0.3,
                1.16, 0.2, 0.8, 0.8);
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 1.05),
                new EuropeanExercise(new Date(28, Month.March, 2005)));

        final double calculated = npv(option,
                new MakeFdHestonVanillaEngine(model).withTGrid(100).withXGrid(200).withVGrid(100).value());
        assertEquals(0.06325, calculated, 1.0e-4);
    }

    @Test
    public void testFdVanillaWithDividendsVsCached() {
        final Date settlementDate = setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final Date exerciseDate = new Date(28, Month.March, 2006);
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 95.0),
                new EuropeanExercise(exerciseDate));

        final List<Date> dividendDates = new ArrayList<>();
        final List<Double> dividends = new ArrayList<>();
        for (Date d = settlementDate.add(months(3)); d.lt(exerciseDate); d = d.add(months(6))) {
            dividendDates.add(d);
            dividends.add(1.0);
        }

        final HestonModel model = hestonModel(flatRate(0.05, dayCounter), flatRate(0.0, dayCounter), quote(100.0), 0.04,
                1.0, 0.04, 0.001, 0.0);
        final double calculated = npv(option, new MakeFdHestonVanillaEngine(model)
                .withCashDividends(dividendDates, dividends)
                .withTGrid(200)
                .withXGrid(400)
                .withVGrid(100)
                .value());

        // Value calculated with an independent FD framework, validated with
        // an independent MC framework
        assertEquals(12.946, calculated, 5.0e-3);
    }

    @Test
    public void testFdAmerican() {
        final Date settlementDate = setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> riskFreeTS = flatRate(0.05, dayCounter);
        final Handle<YieldTermStructure> dividendTS = flatRate(0.03, dayCounter);
        final HestonModel model = hestonModel(riskFreeTS, dividendTS, s0, 0.04, 1.0, 0.04, 0.001, 0.0);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 95.0),
                new AmericanExercise(settlementDate, new Date(28, Month.March, 2006)));
        final double calculated = npv(option,
                new MakeFdHestonVanillaEngine(model).withTGrid(200).withXGrid(400).withVGrid(100).value());

        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(
                Utilities.flatVol(settlementDate, 0.2, dayCounter));
        final double expected = npv(option,
                new FdBlackScholesVanillaEngine(new BlackScholesMertonProcess(s0, dividendTS, riskFreeTS, volTS), 200,
                        400, 0, FdmSchemeDesc.Douglas()));
        assertEquals(expected, calculated, 1.0e-3);
    }

    /**
     * Example taken from Wilmott mag (Sept. 2005), "Not-so-complex logarithms in the Heston model". It was also discussed
     * within the Wilmott thread "QuantLib code is very high quality".
     */
    @Test
    public void testKahlJaeckelCase() {
        setEvaluationDate(new Date(30, Month.March, 2007));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 200),
                new EuropeanExercise(new Date(30, Month.March, 2017)));

        final Handle<YieldTermStructure> riskFreeTS = flatRate(0.0, dayCounter);
        final Handle<YieldTermStructure> dividendTS = flatRate(0.0, dayCounter);
        final Handle<Quote> s0 = quote(100);

        final double v0 = 0.16;
        final double theta = v0;
        final double kappa = 1.0;
        final double sigma = 2.0;
        final double rho = -0.8;

        final Discretization[] discretizations = { Discretization.NonCentralChiSquareVariance,
                Discretization.QuadraticExponentialMartingale };
        final int[] nSteps = { 10, 100 };

        final double tolerance = 0.2;
        final double expected = 4.95212;
        final ReferenceCheck check = new ReferenceCheck();
        final JSONObject cpp = (JSONObject) INTEGRATION_METHODS.getCase("Kahl-Jaeckel").expectedRaw();

        for (int i = 0; i < discretizations.length; ++i) {
            final HestonProcess process = new HestonProcess(riskFreeTS, dividendTS, s0, v0, kappa, theta, sigma, rho,
                    discretizations[i]);
            final double calculated = npv(option, new MakeMCEuropeanHestonEngine(process)
                    .withSteps(nSteps[i])
                    .withAntitheticVariate()
                    .withAbsoluteTolerance(tolerance)
                    .withSeed(1234)
                    .value());
            final double errorEstimate = option.errorEstimate();
            assertEquals(discretizations[i].toString(), expected, calculated, 2.34 * errorEstimate);
            assertTrue(discretizations[i] + " error estimate " + errorEstimate, errorEstimate <= tolerance);
            check.values(discretizations[i].toString(), cpp.get(discretizations[i].toString()),
                    () -> new double[] { calculated, errorEstimate });
        }

        for (final Discretization discretization : List.of(Discretization.BroadieKayaExactSchemeLaguerre,
                Discretization.BroadieKayaExactSchemeTrapezoidal, Discretization.BroadieKayaExactSchemeLobatto)) {
            final HestonProcess exact = new HestonProcess(riskFreeTS, dividendTS, s0, v0, kappa, theta, sigma, rho,
                    discretization);
            final double calculated = npv(option, new MakeMCEuropeanHestonEngine(exact).withLowDiscrepancy().withSteps(1)
                    .withSamples(1023).value());
            assertEquals(discretization.toString(), expected, calculated, 0.5 * tolerance);
            // the upper limit of the Lobatto scheme comes from fourth differences: C++ itself moves by 1.6e-11 when kappa
            // changes in its last bit
            final double relative = discretization == Discretization.BroadieKayaExactSchemeLobatto
                    ? cpp.getDouble("Lobatto, moved") / expected : 1.0e-12;
            check.value(discretization.toString(), cpp.get(discretization.toString()), relative, () -> calculated);
        }

        final HestonModel model = hestonModel(riskFreeTS, dividendTS, s0, v0, kappa, theta, sigma, rho);
        final double finiteDifferences = npv(option, fdHestonEngine(model, 200, 401, 101));
        final double analytic = npv(option, new AnalyticHestonEngine(model, 1e-6, 1000));
        final double cosine = npv(option, new COSHestonEngine(model, 16, 400));
        final double exponentialFitting = npv(option, new ExponentialFittingHestonEngine(model));
        assertEquals("finite differences", expected, finiteDifferences, 5.0e-2);
        assertEquals("Gauss-Lobatto", expected, analytic, 0.00002);
        assertEquals("cosine", expected, cosine, 0.00002);
        assertEquals("exponential fitting", expected, exponentialFitting, 0.00002);

        check.value("finite differences", cpp.get("finite differences"), () -> finiteDifferences);
        check.value("Gauss-Lobatto", cpp.get("analytic"), () -> analytic);
        check.value("cosine", cpp.get("cosine"), () -> cosine);
        check.value("exponential fitting", cpp.get("exponential fitting"), () -> exponentialFitting);
        check.assertNoDifference();
    }

    @Test
    public void testDifferentIntegrals() {
        final Date settlementDate = setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final Handle<YieldTermStructure> riskFreeTS = flatRate(0.05, dayCounter);
        final Handle<YieldTermStructure> dividendTS = flatRate(0.03, dayCounter);

        final double[] strikes = { 0.5, 0.7, 1.0, 1.25, 1.5, 2.0 };
        final int[] maturities = { 1, 2, 3, 12, 60, 120, 360 };
        final Option.Type[] types = { Option.Type.Put, Option.Type.Call };

        final HestonParameter equityfx = new HestonParameter(0.07, 2.0, 0.04, 0.55, -0.8);
        final HestonParameter highCorr = new HestonParameter(0.07, 1.0, 0.04, 0.55, 0.995);
        final HestonParameter lowVolOfVol = new HestonParameter(0.07, 1.0, 0.04, 0.025, -0.75);
        final HestonParameter highVolOfVol = new HestonParameter(0.07, 1.0, 0.04, 5.0, -0.75);
        final HestonParameter kappaEqSigRho = new HestonParameter(0.07, 0.4, 0.04, 0.5, 0.8);

        final HestonParameter[] params = { equityfx, highCorr, lowVolOfVol, highVolOfVol, kappaEqSigRho };
        final double[] tol = { 1e-3, 1e-3, 0.2, 0.01, 1e-3 };

        for (int n = 0; n < params.length; ++n) {
            final HestonModel model = hestonModel(riskFreeTS, dividendTS, quote(1.0), params[n]);

            final PricingEngine lobattoEngine = new AnalyticHestonEngine(model, 1e-10, 1000000);
            final PricingEngine[] engines = { new AnalyticHestonEngine(model, 128),
                    new AnalyticHestonEngine(model, ComplexLogFormula.Gatheral, Integration.gaussLegendre(512)),
                    new AnalyticHestonEngine(model, ComplexLogFormula.Gatheral, Integration.gaussChebyshev(512)),
                    new AnalyticHestonEngine(model, ComplexLogFormula.Gatheral, Integration.gaussChebyshev2nd(512)) };

            for (final int maturity : maturities) {
                final Exercise exercise = new EuropeanExercise(settlementDate.add(months(maturity)));
                for (final double strike : strikes) {
                    for (final Option.Type type : types) {
                        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike), exercise);
                        final double lobattoNPV = npv(option, lobattoEngine);
                        for (int e = 0; e < engines.length; ++e) {
                            assertEquals(params[n] + ", engine " + e + ", " + type + " " + strike + ", " + maturity
                                    + " months", lobattoNPV, npv(option, engines[e]), tol[n]);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testMultipleStrikesEngine() {
        setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final Exercise exercise = new EuropeanExercise(new Date(28, Month.March, 2006));

        final HestonModel model = hestonModel(flatRate(0.06, dayCounter), flatRate(0.02, dayCounter), quote(1.05), 0.16,
                2.5, 0.09, 0.8, -0.8);

        final double[] strikes = { 1.0, 0.5, 0.75, 1.5, 2.0 };

        final PricingEngine singleStrikeEngine = fdHestonEngine(model, 20, 400, 50);
        final FdHestonVanillaEngine multiStrikeEngine = new FdHestonVanillaEngine(model, 20, 400, 50, 0,
                FdmSchemeDesc.Hundsdorfer());
        multiStrikeEngine.enableMultipleStrikesCaching(strikes);

        final double relTol = 5e-3;
        for (final double strike : strikes) {
            final VanillaOption aOption = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, strike), exercise);

            aOption.setPricingEngine(multiStrikeEngine);
            final double npvCalculated = aOption.NPV();
            final double deltaCalculated = aOption.delta();
            final double gammaCalculated = aOption.gamma();
            final double thetaCalculated = aOption.theta();

            aOption.setPricingEngine(singleStrikeEngine);
            assertRelative("npv " + strike, aOption.NPV(), npvCalculated, relTol);
            assertRelative("delta " + strike, aOption.delta(), deltaCalculated, relTol);
            assertRelative("gamma " + strike, aOption.gamma(), gammaCalculated, relTol);
            assertRelative("theta " + strike, aOption.theta(), thetaCalculated, relTol);
        }
    }

    @Test
    public void testAnalyticPiecewiseTimeDependent() {
        final Date settlementDate = setEvaluationDate(new Date(27, Month.December, 2004));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final Date[] dates = { settlementDate, new Date(1, Month.January, 2007) };
        final Handle<YieldTermStructure> riskFreeTS = zeroCurve(dates, new double[] { 0.0, 0.2 }, dayCounter);
        final Handle<YieldTermStructure> dividendTS = zeroCurve(dates, new double[] { 0.0, 0.3 }, dayCounter);

        final double v0 = 0.1;
        final Handle<Quote> s0 = quote(1.0);

        final ConstantParameter theta = new ConstantParameter(0.09, new PositiveConstraint());
        final ConstantParameter kappa = new ConstantParameter(3.16, new PositiveConstraint());
        final ConstantParameter sigma = new ConstantParameter(4.40, new PositiveConstraint());
        final ConstantParameter rho = new ConstantParameter(-0.8, new BoundaryConstraint(-1.0, 1.0));

        final PiecewiseTimeDependentHestonModel model = new PiecewiseTimeDependentHestonModel(riskFreeTS, dividendTS,
                s0, v0, theta, kappa, sigma, rho, new TimeGrid(20.0, 2));

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 1.0),
                new EuropeanExercise(new Date(28, Month.March, 2005)));

        final double expected = npv(option, new AnalyticHestonEngine(hestonModel(riskFreeTS, dividendTS, s0, v0,
                kappa.get(0.0), theta.get(0.0), sigma.get(0.0), rho.get(0.0))));

        assertEquals("Gatheral", expected, npv(option, new AnalyticPTDHestonEngine(model, 192)), 1e-7);
        assertEquals("Andersen-Piterbarg", expected,
                npv(option, new AnalyticPTDHestonEngine(model, AnalyticPTDHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        Integration.gaussLobatto(1e-12, NULL_REAL, 100000, false))),
                1e-9);
    }

    @Test
    public void testDAXCalibrationOfTimeDependentModel() {
        setEvaluationDate(new Date(5, Month.July, 2002));
        final CalibrationMarketData marketData = getDAXCalibrationMarketData();

        final TimeGrid modelGrid = new TimeGrid(new Array(new double[] { 0.25, 10.0 }));

        final double v0 = 0.1;
        final ConstantParameter sigma = new ConstantParameter(0.5, new PositiveConstraint());
        final ConstantParameter theta = new ConstantParameter(0.1, new PositiveConstraint());
        final ConstantParameter rho = new ConstantParameter(-0.5, new BoundaryConstraint(-1.0, 1.0));

        final double[] pTimes = { 0.25 };
        final PiecewiseConstantParameter kappa = new PiecewiseConstantParameter(pTimes, new PositiveConstraint());
        for (int i = 0; i < pTimes.length + 1; ++i) {
            kappa.setParam(i, 10.0);
        }

        final PiecewiseTimeDependentHestonModel model = new PiecewiseTimeDependentHestonModel(marketData.riskFreeTS,
                marketData.dividendYield, marketData.s0, v0, theta, kappa, sigma, rho, modelGrid);

        final PricingEngine[] engines = { new AnalyticPTDHestonEngine(model),
                new AnalyticPTDHestonEngine(model, AnalyticPTDHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        Integration.gaussLaguerre(64)),
                new AnalyticPTDHestonEngine(model, AnalyticPTDHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        Integration.discreteTrapezoid(72)) };

        for (int i = 0; i < engines.length; ++i) {
            marketData.setPricingEngine(engines[i]);
            calibrate(model, marketData.options);
            assertEquals("engine " + i, 74.4, marketData.sse(), 1.0);
        }
    }

    private static final double[] ALAN_LEWIS_STRIKES = { 80, 90, 100, 110, 120 };

    /** Put and call prices for {@link #ALAN_LEWIS_STRIKES}. */
    private static final double[][] ALAN_LEWIS_PRICES = {
            { 7.958878113256768285213263077598987193482161301733, 26.774758743998854221382195325726949201687074848341 },
            { 12.017966707346304987709573290236471654992071308187, 20.933349000596710388139445766564068085476194042256 },
            { 17.055270961270109413522653999411000974895436309183, 16.070154917028834278213466703938231827658768230714 },
            { 23.017825898442800538908781834822560777763225722188, 12.132211516709844867860534767549426052805766831181 },
            { 29.811026202682471843340682293165857439167301370697, 9.024913483457835636553375454092357136489051667150 } };

    private static HestonModel alanLewisModel() {
        final DayCounter dayCounter = new Actual365Fixed();
        return hestonModel(flatRate(0.01, dayCounter), flatRate(0.02, dayCounter), quote(100.0), 0.04, 4.0, 0.25, 1.0,
                -0.5);
    }

    private static void checkAlanLewisPrices(final PricingEngine[] engines, final double[] relTol) {
        final Exercise exercise = new EuropeanExercise(new Date(5, Month.July, 2003));
        final Option.Type[] types = { Option.Type.Put, Option.Type.Call };

        for (int i = 0; i < ALAN_LEWIS_STRIKES.length; ++i) {
            for (int j = 0; j < types.length; ++j) {
                final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(types[j], ALAN_LEWIS_STRIKES[i]),
                        exercise);
                for (int k = 0; k < engines.length; ++k) {
                    assertRelative("engine " + k + ", " + types[j] + " " + ALAN_LEWIS_STRIKES[i],
                            ALAN_LEWIS_PRICES[i][j], npv(option, engines[k]), relTol[k]);
                }
            }
        }
    }

    /**
     * Reference prices posted by Alan Lewis in http://wilmott.com/messageview.cfm?catid=34&threadid=90957
     */
    @Test
    public void testAlanLewisReferencePrices() {
        setEvaluationDate(new Date(5, Month.July, 2002));
        final HestonModel model = alanLewisModel();

        final PricingEngine[] engines = { new AnalyticHestonEngine(model, 128),
                new AnalyticHestonEngine(model, QL_EPSILON, 100000), new COSHestonEngine(model, 20, 400),
                new AnalyticHestonEngine(model, ComplexLogFormula.AndersenPiterbarg,
                        Integration.gaussLobatto(NULL_REAL, 1e-14, 1000000, false), QL_EPSILON),
                new ExponentialFittingHestonEngine(model),
                new AnalyticHestonEngine(model, ComplexLogFormula.AngledContour,
                        Integration.gaussLobatto(NULL_REAL, 1e-14, 1000000, false), QL_EPSILON),
                new AnalyticHestonEngine(model, ComplexLogFormula.OptimalCV,
                        Integration.gaussLobatto(NULL_REAL, 1e-14, 1000000, false), QL_EPSILON) };

        final double[] relTol = new double[engines.length];
        Arrays.fill(relTol, 1e-12);
        checkAlanLewisPrices(engines, relTol);
    }

    @Test
    public void testExpansionOnAlanLewisReference() {
        setEvaluationDate(new Date(5, Month.July, 2002));
        final HestonModel model = alanLewisModel();

        // don't test Forde as it does not behave well on this example
        checkAlanLewisPrices(
                new PricingEngine[] { new HestonExpansionEngine(model, HestonExpansionEngine.Formula.LPP2),
                        new HestonExpansionEngine(model, HestonExpansionEngine.Formula.LPP3) },
                new double[] { 1.003e-2, 3.645e-3 });
    }

    @Test
    public void testExpansionOnFordeReference() {
        final double forward = 100.0;
        final double v0 = 0.04;
        final double rho = -0.4;
        final double sigma = 0.2;
        final double kappa = 1.15;
        final double theta = 0.04;

        final double[] terms = { 0.1, 1.0, 5.0, 10.0 };
        final double[] strikes = { 60, 80, 90, 100, 110, 120, 140 };

        final double[][] referenceVols = {
                { 0.27284673574924445, 0.22360758200372477, 0.21023988547031242, 0.1990674789471587,
                        0.19118230678920461, 0.18721342919371017, 0.1899869903378507 },
                { 0.25200775151345, 0.2127275920953156, 0.20286528150874591, 0.19479398358151515, 0.18872591728967686,
                        0.18470857955411824, 0.18204457060905446 },
                { 0.21637821506229973, 0.20077227130455172, 0.19721753043236154, 0.1942233023784151, 0.191693211401571,
                        0.18955229722896752, 0.18491727548069495 },
                { 0.20672925973965342, 0.198583062164427, 0.19668274423922746, 0.1950420231354201, 0.193610364344706,
                        0.1923502827886502, 0.18934360917857015 } };

        final double[][] tol = { { 0.06, 0.03, 0.03, 0.02 }, { 0.15, 0.08, 0.04, 0.02 },
                { 0.06, 0.08, 1.0, 1.0 } // forde breaks down for long maturities
        };
        final double[][] tolAtm = { { 4e-6, 7e-4, 2e-3, 9e-4 }, { 7e-6, 4e-4, 9e-4, 4e-4 }, { 4e-4, 3e-2, 0.28, 1.0 } };

        for (int j = 0; j < terms.length; ++j) {
            final double term = terms[j];
            final HestonExpansion[] expansions = { new LPP2HestonExpansion(kappa, theta, sigma, v0, rho, term),
                    new LPP3HestonExpansion(kappa, theta, sigma, v0, rho, term),
                    new FordeHestonExpansion(kappa, theta, sigma, v0, rho, term) };
            for (int i = 0; i < strikes.length; ++i) {
                for (int k = 0; k < expansions.length; ++k) {
                    assertRelative("expansion " + k + ", strike " + strikes[i] + ", term " + term, referenceVols[j][i],
                            expansions[k].impliedVolatility(strikes[i], forward),
                            strikes[i] == forward ? tolAtm[k][j] : tol[k][j]);
                }
            }
        }
    }

    private static final int NO_COUNT = -1;

    /** cpp/probes/pricingengines/vanilla/heston_integration_methods_probe.cpp */
    private static final ReferenceReader INTEGRATION_METHODS = ReferenceReader
            .load("pricingengines/vanilla/heston_integration_methods");

    /** Formula, value and number of evaluations of each integration, in the order of the calls. */
    private final List<double[]> integrated = new ArrayList<>();

    private void reportOnIntegrationMethodTest(final VanillaOption option, final HestonModel model,
            final Integration integration, final ComplexLogFormula formula, final boolean isAdaptive,
            final double expected, final double tol, final int valuations, final String method) {
        assertEquals(method + " is adaptive", isAdaptive, integration.isAdaptiveIntegration());

        final AnalyticHestonEngine engine = new AnalyticHestonEngine(model, formula, integration, 1e-9);
        final double calculated = npv(option, engine);
        assertEquals(method, expected, calculated, tol);
        if (valuations != NO_COUNT) {
            assertEquals(method + ", number of function evaluations", valuations, engine.numberOfEvaluations());
        }
        integrated.add(new double[] { formula.ordinal(), calculated, engine.numberOfEvaluations() });
    }

    @Test
    public void testAllIntegrationMethods() {
        final Date settlementDate = setEvaluationDate(new Date(7, Month.February, 2017));
        final DayCounter dayCounter = new Actual365Fixed();

        final HestonModel model = hestonModel(flatRate(0.05, dayCounter), flatRate(0.075, dayCounter), quote(100.0),
                0.1, 4.0, 0.05, 0.4, -0.75);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 100.0),
                new EuropeanExercise(settlementDate.add(years(1))));

        final double tol = 1e-8;
        final double expected = 10.147041515497;

        final ComplexLogFormula gatheral = ComplexLogFormula.Gatheral;
        final ComplexLogFormula branchCorrection = ComplexLogFormula.BranchCorrection;
        final ComplexLogFormula andersenPiterbarg = ComplexLogFormula.AndersenPiterbarg;

        reportOnIntegrationMethodTest(option, model, Integration.gaussLaguerre(), gatheral, false, expected, tol, 256,
                "Gauss-Laguerre with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLaguerre(), branchCorrection, false, expected,
                tol, 256, "Gauss-Laguerre with branch correction");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLaguerre(), andersenPiterbarg, false, expected,
                tol, 128, "Gauss-Laguerre with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussLegendre(), gatheral, false, expected, tol, 256,
                "Gauss-Legendre with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLegendre(), branchCorrection, false, expected,
                tol, 256, "Gauss-Legendre with branch correction");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLegendre(256), andersenPiterbarg, false, expected,
                1e-4, 256, "Gauss-Legendre with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev(512), gatheral, false, expected, 1e-4,
                1024, "Gauss-Chebyshev with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev(512), branchCorrection, false, expected,
                1e-4, 1024, "Gauss-Chebyshev with branch correction");
        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev(512), andersenPiterbarg, false,
                expected, 1e-4, 512, "Gauss-Chebyshev with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev2nd(512), gatheral, false, expected,
                2e-4, 1024, "Gauss-Chebyshev2nd with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev2nd(512), branchCorrection, false,
                expected, 2e-4, 1024, "Gauss-Chebyshev2nd with branch correction");
        reportOnIntegrationMethodTest(option, model, Integration.gaussChebyshev2nd(512), andersenPiterbarg, false,
                expected, 2e-4, 512, "Gauss-Chebyshev2nd with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.discreteSimpson(512), gatheral, false, expected, tol,
                1024, "Discrete Simpson rule with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.discreteSimpson(64), andersenPiterbarg, false,
                expected, tol, 64, "Discrete Simpson rule with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.discreteTrapezoid(512), gatheral, false, expected,
                2e-4, 1024, "Discrete Trapezoid rule with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.discreteTrapezoid(64), andersenPiterbarg, false,
                expected, tol, 64, "Discrete Trapezoid rule with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussLobatto(tol, NULL_REAL), gatheral, true, expected,
                tol, NO_COUNT, "Gauss-Lobatto with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLobatto(tol, NULL_REAL), andersenPiterbarg, true,
                expected, tol, NO_COUNT, "Gauss-Lobatto with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussKronrod(tol), gatheral, true, expected, tol,
                NO_COUNT, "Gauss-Kronrod with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.gaussKronrod(tol), andersenPiterbarg, true, expected,
                tol, NO_COUNT, "Gauss-Kronrod with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.simpson(tol), gatheral, true, expected, 1e-6, NO_COUNT,
                "Simpson with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.simpson(tol), andersenPiterbarg, true, expected, 1e-6,
                NO_COUNT, "Simpson with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.trapezoid(tol), gatheral, true, expected, 1e-6,
                NO_COUNT, "Trapezoid with Gatheral logarithm");
        reportOnIntegrationMethodTest(option, model, Integration.trapezoid(tol), andersenPiterbarg, true, expected,
                1e-6, NO_COUNT, "Trapezoid with Andersen Piterbarg control variate");

        reportOnIntegrationMethodTest(option, model, Integration.gaussLaguerre(), ComplexLogFormula.AngledContour,
                false, expected, tol, 128, "Angled contour shift integral");
        reportOnIntegrationMethodTest(option, model, Integration.gaussLaguerre(192),
                ComplexLogFormula.AngledContourNoCV, false, expected, tol, 192,
                "Angled contour shift integral without control variate");
        reportOnIntegrationMethodTest(option, model, Integration.expSinh(), ComplexLogFormula.AngledContour, true,
                expected, 1e-8, NO_COUNT, "exp-sinh integration with angled contour shift integral");
        reportOnIntegrationMethodTest(option, model, Integration.tanhSinh(), ComplexLogFormula.AngledContour, true,
                expected, 1e-8, NO_COUNT, "tanh-sinh integration with angled contour shift integral");

        // the digits of C++ for the same calls
        final ReferenceCheck check = new ReferenceCheck();
        final JSONArray cpp = (JSONArray) INTEGRATION_METHODS.getCase("all integration methods").expectedRaw();
        check.same("integrations", cpp.length(), integrated::size);
        for (int i = 0; i < integrated.size(); ++i) {
            final double[] row = integrated.get(i);
            final String what = i + ": " + cpp.getJSONArray(i).getString(0);
            check.same(what + ", formula", cpp.getJSONArray(i).get(1), () -> row[0]);
            check.value(what, cpp.getJSONArray(i).get(2), () -> row[1]);
            check.same(what + ", evaluations", cpp.getJSONArray(i).get(3), () -> row[2]);
        }
        check.assertNoDifference();
    }

    /** The n-th cumulant from the numerical derivative of the logarithm of the characteristic function. */
    private static double numericalCumulant(final COSHestonEngine engine, final double t, final int n,
            final double stepSize, final int steps) {
        Complex alpha = Complex.I;
        for (int i = 1; i < n; ++i) {
            alpha = alpha.mul(Complex.I);
        }
        final Complex a = alpha;
        return new NumericalDifferentiation(u -> engine.chF(u, t).log().div(a).real(), n, stepSize, steps,
                NumericalDifferentiation.Scheme.Central).evaluate(0.0);
    }

    @Test
    public void testCosHestonCumulants() {
        setEvaluationDate(new Date(7, Month.February, 2017));
        final DayCounter dayCounter = new Actual365Fixed();
        final COSHestonEngine cosEngine = new COSHestonEngine(hestonModel(flatRate(0.15, dayCounter),
                flatRate(0.075, dayCounter), quote(100.0), 0.1, 4.0, 0.25, 0.4, -0.75));

        final double tol = 1e-7;
        for (double t = 0.01; t < 41.0; t += t) {
            assertTight("first cumulant, t=" + t, numericalCumulant(cosEngine, t, 1, 1e-5, 5), cosEngine.c1(t), tol);
            assertEquals("second cumulant, t=" + t, numericalCumulant(cosEngine, t, 2, 1e-2, 5), cosEngine.c2(t), tol);
            assertEquals("third cumulant, t=" + t, numericalCumulant(cosEngine, t, 3, 5e-3, 7), cosEngine.c3(t), tol);
            assertEquals("fourth cumulant, t=" + t, numericalCumulant(cosEngine, t, 4, 5e-2, 9), cosEngine.c4(t),
                    10 * tol);
        }
    }

    @Test
    public void testCosHestonEngine() {
        final Date settlementDate = setEvaluationDate(new Date(7, Month.February, 2017));
        final DayCounter dayCounter = new Actual365Fixed();
        final double s0 = 100.0;

        final HestonModel model = hestonModel(flatRate(0.15, dayCounter), flatRate(0.07, dayCounter), quote(s0), 0.1,
                4.0, 0.22, 1.8, -0.75);
        final Exercise exercise = new EuropeanExercise(settlementDate.add(years(1)));
        final PricingEngine cosEngine = new COSHestonEngine(model, 25, 600);

        final StrikedTypePayoff[] payoffs = { new PlainVanillaPayoff(Option.Type.Call, s0 + 20),
                new PlainVanillaPayoff(Option.Type.Call, s0 + 150), new PlainVanillaPayoff(Option.Type.Put, s0 - 20),
                new PlainVanillaPayoff(Option.Type.Put, s0 - 90) };
        final double[] expected = { 9.364410588426075, 0.01036797658132471, 5.319092971836708, 0.01032681906278383 };

        for (int i = 0; i < payoffs.length; ++i) {
            assertEquals("payoff " + i, expected[i], npv(new VanillaOption(payoffs[i], exercise), cosEngine), 1e-10);
        }
    }

    /** Heston pricing via COS method outside truncation bounds. */
    @Test
    public void testCosHestonEngineTruncation() {
        final Date todaysDate = setEvaluationDate(new Date(22, Month.August, 2022));
        final DayCounter dayCounter = new Actual365Fixed();

        final HestonModel model = hestonModel(flatRate(todaysDate, 0, dayCounter), flatRate(todaysDate, 0, dayCounter),
                quote(100), .007, .8, .007, .1, -.2);
        final VanillaOption europeanOption = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 200),
                new EuropeanExercise(new Date(23, Month.August, 2022)));

        assertTight(0.0, npv(europeanOption, new COSHestonEngine(model)), 1e-7);
    }

    @Test
    public void testCharacteristicFct() {
        setEvaluationDate(new Date(30, Month.March, 2017));
        final DayCounter dayCounter = new Actual365Fixed();
        final HestonModel model = hestonModel(flatRate(0.35, dayCounter), flatRate(0.17, dayCounter), quote(100.0), 0.1,
                2.0, 0.15, 0.8, -0.85);

        final double[] u = { 1.0, 0.45, 3, 4 };
        final double[] t = { 0.01, 23.2, 3.2 };

        final COSHestonEngine cosEngine = new COSHestonEngine(model);
        final AnalyticHestonEngine analyticEngine = new AnalyticHestonEngine(model);

        for (final double i : u) {
            for (final double j : t) {
                final Complex c = cosEngine.chF(i, j);
                final Complex a = analyticEngine.chF(Complex.real(i), j);
                assertTight("u=" + i + ", t=" + j + ": " + c + ", " + a, 0.0, a.sub(c).abs(), 100 * QL_EPSILON);
            }
        }
    }

    @Test
    public void testAndersenPiterbargPricing() {
        final Date settlementDate = setEvaluationDate(new Date(30, Month.March, 2017));
        final DayCounter dayCounter = new Actual365Fixed();
        final HestonModel model = hestonModel(flatRate(0.10, dayCounter), flatRate(0.06, dayCounter), quote(100.0), 0.1,
                1.0, 0.1, 0.75, 0.80);

        final ComplexLogFormula andersenPiterbarg = ComplexLogFormula.AndersenPiterbarg;
        final PricingEngine[] engines = {
                new AnalyticHestonEngine(model, andersenPiterbarg, Integration.gaussLaguerre()),
                new AnalyticHestonEngine(model, andersenPiterbarg,
                        Integration.gaussLobatto(NULL_REAL, 1e-9, 10000, false), 1e-9),
                new AnalyticHestonEngine(model, andersenPiterbarg, Integration.discreteSimpson(256), 1e-8),
                new AnalyticHestonEngine(model, andersenPiterbarg, Integration.discreteTrapezoid(164), 1e-8),
                new AnalyticHestonEngine(model, andersenPiterbarg, Integration.trapezoid(1e-8, 256), 1e-8),
                new ExponentialFittingHestonEngine(model) };
        final String[] algos = { "Gauss-Laguerre", "Gauss-Lobatto", "Discrete Simpson", "Discrete Trapezoid",
                "Trapezoid", "Exponential Fitting" };

        final PricingEngine analyticEngine = new AnalyticHestonEngine(model, 192);

        final Date[] maturityDates = { settlementDate.add(new Period(1, TimeUnit.Days)),
                settlementDate.add(new Period(1, TimeUnit.Weeks)), settlementDate.add(years(1)),
                settlementDate.add(years(10)) };
        final Option.Type[] optionTypes = { Option.Type.Call, Option.Type.Put };
        final double[] strikes = { 50, 75, 90, 100, 110, 130, 150, 200 };

        for (final Date maturityDate : maturityDates) {
            final Exercise exercise = new EuropeanExercise(maturityDate);
            for (final Option.Type optionType : optionTypes) {
                for (final double strike : strikes) {
                    final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(optionType, strike),
                            exercise);
                    final double expected = npv(option, analyticEngine);
                    for (int k = 0; k < engines.length; ++k) {
                        assertEquals(algos[k] + ", " + optionType + " " + strike + ", " + maturityDate, expected,
                                npv(option, engines[k]), 1e-8);
                    }
                }
            }
        }
    }

    @Test
    public void testAndersenPiterbargControlVariateIntegrand() {
        final Date settlementDate = setEvaluationDate(new Date(17, Month.April, 2017));
        final Date maturityDate = settlementDate.add(years(2));

        final DayCounter dayCounter = new Actual365Fixed();
        final double r = 0.075;
        final double q = 0.05;
        final Handle<YieldTermStructure> rTS = flatRate(r, dayCounter);
        final Handle<YieldTermStructure> qTS = flatRate(q, dayCounter);

        final double maturity = dayCounter.yearFraction(settlementDate, maturityDate);
        final double df = rTS.currentLink().discount(maturity);

        final double s0 = 100.0;
        final double fwd = s0 * qTS.currentLink().discount(maturity) / df;

        final double strike = 150;
        final double sx = Math.log(strike);
        final double dd = Math.log(s0 * qTS.currentLink().discount(maturity) / df);

        final double v0 = 0.08;
        final double rho = -0.8;
        final double sigma = 0.5;
        final double kappa = 4.0;
        final double theta = 0.05;

        final HestonModel model = hestonModel(rTS, qTS, quote(s0), v0, kappa, theta, sigma, rho);
        final COSHestonEngine cosEngine = new COSHestonEngine(model);
        final AnalyticHestonEngine engine = new AnalyticHestonEngine(model, ComplexLogFormula.AndersenPiterbarg,
                Integration.gaussLaguerre());

        final Option.Type call = Option.Type.Call;
        final double refNPV = npv(
                new VanillaOption(new PlainVanillaPayoff(call, strike), new EuropeanExercise(maturityDate)), engine);
        final double implStdDev = BlackFormula.blackFormulaImpliedStdDev(call, strike, fwd, refNPV, df);

        final double var = cosEngine.var(maturity);
        final double stdDev = Math.sqrt(var);
        final double d = (Math.log(s0 / strike) + (r - q) * maturity + 0.5 * var) / stdDev;
        final double skew = cosEngine.skew(maturity);
        final double kurt = cosEngine.kurtosis(maturity);

        final NormalDistribution n = new NormalDistribution();
        final double q3 = 1 / 6. * s0 * stdDev * (2 * stdDev - d) * n.op(d);
        final double q4 = 1 / 24. * s0 * stdDev * (d * d - 3 * d * stdDev - 1) * n.op(d);
        final double q5 = 1 / 72. * s0 * stdDev
                * (d * d * d * d - 5 * d * d * d * stdDev - 6 * d * d + 15 * d * stdDev + 3) * n.op(d);

        final double bsNPV = BlackFormula.blackFormula(call, strike, fwd, stdDev, df);

        // different variance values for the control variate
        final double[] variances = {
                v0 * maturity,
                ((1 - Math.exp(-kappa * maturity)) * (v0 - theta) / (kappa * maturity) + theta) * maturity,
                // second moment as control variate
                var,
                // third and fourth moment pricing based on
                // Corrado C. and T. Su, (1996-b),
                // "Skewness and Kurtosis in S&P 500 IndexReturns Implied by Option Prices",
                // Journal of Financial Research 19 (2), 175-192.
                squared(BlackFormula.blackFormulaImpliedStdDev(call, strike, fwd, bsNPV + skew * q3, df)),
                squared(BlackFormula.blackFormulaImpliedStdDev(call, strike, fwd, bsNPV + skew * q3 + kurt * q4, df)),
                // Moment matching based on
                // Rubinstein M., (1998), "Edgeworth Binomial Trees",
                // Journal of Derivatives 5 (3), 20-27.
                squared(BlackFormula.blackFormulaImpliedStdDev(call, strike, fwd,
                        bsNPV + skew * q3 + kurt * q4 + skew * skew * q5, df)),
                // implied vol as control variate
                squared(implStdDev),
                // remaining function becomes zero for u -> 0
                -8.0 * Math.log(engine.chF(new Complex(0, -0.5), maturity).real()) };

        for (int i = 0; i < variances.length; ++i) {
            final double sigmaBS = Math.sqrt(variances[i] / maturity);
            for (double u = 0.001; u < 15; u *= 1.05) {
                final Complex z = new Complex(u, -0.5);
                final Complex phiBS = z.mul(z).add(new Complex(-z.imag(), z.real()))
                        .mul(-0.5 * sigmaBS * sigmaBS * maturity).exp();
                final Complex ex = new Complex(0.0, u * (dd - sx)).exp();
                final Complex chf = engine.chF(z, maturity);
                final double cv = ex.mul(phiBS.sub(chf)).div(u * u + 0.25).real();
                assertTrue("control variate " + i + ", u=" + u + ": " + cv, Math.abs(cv) <= 0.03);
            }
        }
    }

    private static double squared(final double x) {
        return x * x;
    }

    @Test
    public void testAndersenPiterbargConvergence() {
        setEvaluationDate(new Date(5, Month.July, 2002));
        final HestonModel model = alanLewisModel();
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 100.0),
                new EuropeanExercise(new Date(5, Month.July, 2003)));

        // Alan Lewis reference prices posted in
        // http://wilmott.com/messageview.cfm?catid=34&threadid=90957
        final double reference = 16.070154917028834278213466703938231827658768230714;

        final double[] diffs = { 0.0892433814611486298, 0.00013096156482816923, 1.34107015270501506e-07,
                1.22913235145460931e-10, 1.24344978758017533e-13 };

        for (int n = 10; n <= 50; n += 10) {
            final double calculated = npv(option, new AnalyticHestonEngine(model, ComplexLogFormula.AndersenPiterbarg,
                    Integration.discreteTrapezoid(n), 1e-13));
            assertEquals("grid " + n, reference, calculated, 1.25 * diffs[n / 10 - 1]);
        }
    }

    @Test
    public void testPiecewiseTimeDependentChFvsHestonChF() {
        final Date settlementDate = setEvaluationDate(new Date(5, Month.July, 2017));
        final Date maturityDate = new Date(5, Month.July, 2018);

        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(0.01, dayCounter);
        final Handle<YieldTermStructure> qTS = flatRate(0.02, dayCounter);
        final Handle<Quote> s0 = quote(100.0);

        final double v0 = 0.04;
        final double rho = -0.5;
        final double sigma = 1.0;
        final double kappa = 4.0;
        final double theta = 0.25;

        final AnalyticHestonEngine analyticEngine = new AnalyticHestonEngine(
                hestonModel(rTS, qTS, s0, v0, kappa, theta, sigma, rho));

        final AnalyticPTDHestonEngine ptdHestonEngine = new AnalyticPTDHestonEngine(
                new PiecewiseTimeDependentHestonModel(rTS, qTS, s0, v0,
                        new ConstantParameter(theta, new PositiveConstraint()),
                        new ConstantParameter(kappa, new PositiveConstraint()),
                        new ConstantParameter(sigma, new PositiveConstraint()),
                        new ConstantParameter(rho, new BoundaryConstraint(-1.0, 1.0)),
                        new TimeGrid(dayCounter.yearFraction(settlementDate, maturityDate), 10)));

        for (double r = 0.1; r < 4; r += 0.25) {
            for (double phi = 0; phi < 360; phi += 60) {
                for (double t = 0.1; t <= 1.0; t += 0.3) {
                    final Complex z = new Complex(0, phi).exp().mul(r);
                    final Complex a = analyticEngine.chF(z, t);
                    final Complex b = ptdHestonEngine.chF(z, t);
                    assertTight("z=" + z + ", t=" + t + ": " + a + ", " + b, 0.0, a.sub(b).abs(), 100 * QL_EPSILON);
                }
            }
        }
    }

    @Test
    public void testPiecewiseTimeDependentComparison() {
        final Date settlementDate = setEvaluationDate(new Date(5, Month.July, 2017));
        final DayCounter dc = new Actual365Fixed();
        final Date maturityDate = new Date(5, Month.July, 2018);
        final double maturity = dc.yearFraction(settlementDate, maturityDate);

        final Handle<YieldTermStructure> rTS = flatRate(0.05, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.08, dc);
        final Handle<Quote> s0 = quote(100.0);

        final double v0 = 0.1;
        final double[] pTimes = { 0.25, 0.75 };
        final PiecewiseConstantParameter sigma = new PiecewiseConstantParameter(pTimes, new PositiveConstraint());
        sigma.setParam(0, 0.30);
        sigma.setParam(1, 0.15);
        sigma.setParam(2, 1.25);

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final VanillaOption option = new VanillaOption(payoff, new EuropeanExercise(maturityDate));

        final PiecewiseTimeDependentHestonModel ptdModel = new PiecewiseTimeDependentHestonModel(rTS, qTS, s0, v0,
                new ConstantParameter(0.1, new PositiveConstraint()),
                new ConstantParameter(1.0, new PositiveConstraint()), sigma,
                new ConstantParameter(-0.75, new BoundaryConstraint(-1.0, 1.0)),
                new TimeGrid(new Array(new double[] { 0.25, 0.75, 10.0 })));

        final double calculatedGatheral = npv(option, new AnalyticPTDHestonEngine(ptdModel));
        final double calculatedAndersenPiterbarg = npv(option,
                new AnalyticPTDHestonEngine(ptdModel, AnalyticPTDHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        Integration.discreteTrapezoid(128), 1e-12));
        assertTight("Andersen-Piterbarg", calculatedGatheral, calculatedAndersenPiterbarg, 1e-10);

        final var firstPathGen = pathGenerator(rTS, qTS, 100.0, v0, 0.30, new TimeGrid(pTimes[0], 6), 1234);
        final MersenneTwisterUniformRng urng = new MersenneTwisterUniformRng(5678);

        final Statistics stat = new Statistics();
        final double df = rTS.currentLink().discount(maturityDate);

        final int nSims = 10000;
        for (int i = 0; i < nSims; ++i) {
            double priceS = 0.0;
            for (int j = 0; j < 2; ++j) {
                final MultiPath path1 = ((j & 1) != 0 ? firstPathGen.antithetic() : firstPathGen.next()).value();
                final MultiPath path2 = pathGenerator(rTS, qTS, path1.get(0).back(), path1.get(1).back(), 0.15,
                        new TimeGrid(pTimes[1] - pTimes[0], 12), urng.nextInt32()).next().value();
                final MultiPath path3 = pathGenerator(rTS, qTS, path2.get(0).back(), path2.get(1).back(), 1.25,
                        new TimeGrid(maturity - pTimes[1], 6), urng.nextInt32()).next().value();
                priceS += 0.5 * payoff.get(path3.get(0).back());
            }
            stat.add(priceS * df);
        }

        assertEquals("Monte Carlo", calculatedGatheral, stat.mean(), 3.0 * stat.errorEstimate());
    }

    private static MultiPathGenerator<InverseCumulativeRsg<RandomSequenceGenerator<MersenneTwisterUniformRng>, InverseCumulativeNormal>> pathGenerator(
            final Handle<YieldTermStructure> rTS, final Handle<YieldTermStructure> qTS, final double spot,
            final double v0, final double sigma, final TimeGrid grid, final long seed) {
        final int dimension = 2 * (grid.size() - 1);
        return new MultiPathGenerator<>(
                new HestonProcess(rTS, qTS, quote(spot), v0, 1.0, 0.1, sigma, -0.75,
                        Discretization.QuadraticExponentialMartingale),
                grid, new InverseCumulativeRsg<>(new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class,
                        dimension, seed), new InverseCumulativeNormal()));
    }

    @Test
    public void testPiecewiseTimeDependentChFAsymtotic() {
        final Date settlementDate = setEvaluationDate(new Date(5, Month.July, 2017));
        final Date maturityDate = settlementDate.add(months(13));

        final DayCounter dc = new Actual365Fixed();
        final double maturity = dc.yearFraction(settlementDate, maturityDate);
        final Handle<YieldTermStructure> rTS = flatRate(0.0, dc);

        final TimeGrid modelGrid = new TimeGrid(new Array(new double[] { 0.01, 0.5, 2.0 }));
        final double[] pTimes = { 0.01, 0.5 };

        final double v0 = 0.1;
        final double[] sigmas = { 0.01, 0.2, 0.6 };
        final double[] thetas = { 0.16, 0.06, 0.36 };
        final double[] kappas = { 1.0, 0.3, 4.0 };
        final double[] rhos = { 0.5, -0.75, -0.25 };

        final PiecewiseConstantParameter sigmaP = new PiecewiseConstantParameter(pTimes, new PositiveConstraint());
        final PiecewiseConstantParameter thetaP = new PiecewiseConstantParameter(pTimes, new PositiveConstraint());
        final PiecewiseConstantParameter kappaP = new PiecewiseConstantParameter(pTimes, new PositiveConstraint());
        final PiecewiseConstantParameter rhoP = new PiecewiseConstantParameter(pTimes,
                new BoundaryConstraint(-1.0, 1.0));
        for (int i = 0; i < 3; ++i) {
            sigmaP.setParam(i, sigmas[i]);
            thetaP.setParam(i, thetas[i]);
            kappaP.setParam(i, kappas[i]);
            rhoP.setParam(i, rhos[i]);
        }

        final double s0 = 100.0;
        final PiecewiseTimeDependentHestonModel ptdModel = new PiecewiseTimeDependentHestonModel(rTS, rTS, quote(s0),
                v0, thetaP, kappaP, sigmaP, rhoP, modelGrid);

        final double eps = 1e-8;
        final AnalyticPTDHestonEngine ptdHestonEngine = new AnalyticPTDHestonEngine(ptdModel,
                AnalyticPTDHestonEngine.ComplexLogFormula.AndersenPiterbarg, Integration.discreteTrapezoid(128), eps);

        final Complex dUInf = new Complex(Math.sqrt(1 - rhos[0] * rhos[0]), rhos[0]).neg().div(sigmas[0]);
        final Complex dd = new Complex(kappas[0],
                (2 * kappas[0] * rhos[0] - sigmas[0]) / (2 * Math.sqrt(1 - rhos[0] * rhos[0])))
                        .div(sigmas[0] * sigmas[0]);

        Complex cUInf = Complex.ZERO;
        Complex cc = Complex.ZERO;
        Complex clog = Complex.ZERO;

        for (int i = 0; i < 3; ++i) {
            final double kappa = kappas[i];
            final double theta = thetas[i];
            final double sigma = sigmas[i];
            final double rho = rhos[i];
            final double tau = Math.min(maturity, modelGrid.get(i + 1)) - modelGrid.get(i);
            final double root = Math.sqrt(1 - rho * rho);

            cUInf = cUInf.add(new Complex(root, rho).mul(-kappa * theta * tau / sigma));

            cc = cc.add(new Complex(2 * kappa, (2 * kappa * rho - sigma) / root)
                    .mul(kappa * tau * theta / (2 * sigma * sigma)));

            final Complex di = (i < 2)
                    ? new Complex(Math.sqrt(1 - rhos[i + 1] * rhos[i + 1]), rhos[i + 1]).mul(sigma / sigmas[i + 1])
                    : Complex.ZERO;

            clog = clog.add(Complex.ONE
                    .sub(di.sub(new Complex(root, rho)).div(di.add(new Complex(root, -rho))))
                    .log().mul(2 * kappa * theta / (sigma * sigma)));
        }

        final double epsilon = eps * Math.PI / s0;
        final double uM = Integration.andersenPiterbargIntegrationLimit(-cUInf.add(dUInf.mul(v0)).real(), epsilon, v0,
                maturity);
        assertEquals("Andersen-Piterbarg integration bound", 18.6918883427, uM, 1e-5);

        final double u = 1e8;
        final Complex expectedlnChF = ptdHestonEngine.lnChF(Complex.real(u), maturity);
        final Complex calculatedAsymptotic = dUInf.mul(u).add(dd).mul(v0).add(cUInf.mul(u)).add(cc).add(clog);
        assertEquals("asymptotic of the characteristic function: " + expectedlnChF + ", " + calculatedAsymptotic, 0.0,
                expectedlnChF.sub(calculatedAsymptotic).abs(), 0.01);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, s0),
                new EuropeanExercise(maturityDate));
        assertTight("npv", 17.43851162589377, npv(option, ptdHestonEngine), 1e-9);
    }

    @Test
    public void testSmallSigmaExpansion() {
        final Date settlementDate = setEvaluationDate(new Date(20, Month.March, 2020));
        final Date maturityDate = settlementDate.add(years(2));

        final DayCounter dc = new Actual365Fixed();
        final double t = dc.yearFraction(settlementDate, maturityDate);
        final Handle<YieldTermStructure> rTS = flatRate(0.0, dc);

        final double theta = 0.1 * 0.1;
        final double v0 = theta + 0.02;
        final double kappa = 1.25;
        final double sigma = 1e-9;
        final double rho = -0.9;

        final HestonModel model = hestonModel(rTS, rTS, quote(100), v0, kappa, theta, sigma, rho);

        final Complex expectedChF = new Complex(0.990463578538352651, 2.60693475987521132e-12);
        final Complex calculatedChF = new AnalyticHestonEngine(model).chF(new Complex(0.55, -0.5), t);
        assertTight("characteristic function " + calculatedChF, 0.0, expectedChF.sub(calculatedChF).abs(), 1e-12);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 120.0),
                new EuropeanExercise(maturityDate));
        final double calculatedNPV = npv(option, new AnalyticHestonEngine(model, ComplexLogFormula.AndersenPiterbarg,
                Integration.gaussLaguerre(192)));

        final double stdDev = Math.sqrt(((1 - Math.exp(-kappa * t)) * (v0 - theta) / (kappa * t) + theta) * t);
        final double expectedNPV = BlackFormula.blackFormula(Option.Type.Call, 120.0, 100.0, stdDev);
        assertEquals("npv", expectedNPV, calculatedNPV, 50 * sigma);
    }

    @Test
    public void testSmallSigmaExpansion4ExpFitting() {
        final Date todaysDate = setEvaluationDate(new Date(13, Month.March, 2020));
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(0.05, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.075, dc);

        final double s0 = 100.0;
        final Handle<Quote> spot = quote(s0);

        // special case: reduce sigma
        {
            final Date maturityDate = new Date(14, Month.March, 2021);
            final double maturity = dc.yearFraction(todaysDate, maturityDate);
            final double df = rTS.currentLink().discount(maturity);
            final double fwd = s0 * qTS.currentLink().discount(maturity) / df;

            final double v0 = 0.04;
            final double rho = -0.5;
            final double kappa = 4.0;
            final double theta = 0.04;

            final double moneyness = 0.1;
            final double strike = Math.exp(-moneyness * Math.sqrt(theta * maturity)) * fwd;
            final double expected = BlackFormula.blackFormula(Option.Type.Call, strike, fwd, Math.sqrt(v0 * maturity),
                    df);

            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike),
                    new EuropeanExercise(maturityDate));

            for (double sigma = 1e-4; sigma > 1e-12; sigma *= 0.1) {
                final double calculated = npv(option, new ExponentialFittingHestonEngine(
                        hestonModel(rTS, qTS, spot, v0, kappa, theta, sigma, rho)));
                assertEquals("sigma " + sigma, expected, calculated, 0.01 * sigma);
            }
        }

        // generic cases
        final double[] kappas = { 0.5, 1.0, 4.0 };
        final double[] thetas = { 0.04, 0.09 };
        final double[] v0s = { 0.025, 0.20 };
        final int[] maturities = { 1, 31, 182, 1850 };

        for (final int maturity : maturities) {
            final Date maturityDate = todaysDate.add(new Period(maturity, TimeUnit.Days));
            final double df = rTS.currentLink().discount(maturityDate);
            final double fwd = s0 * qTS.currentLink().discount(maturityDate) / df;
            final Exercise exercise = new EuropeanExercise(maturityDate);
            final double t = dc.yearFraction(todaysDate, maturityDate);

            Option.Type optionType = Option.Type.Call;

            for (final double kappa : kappas) {
                for (final double theta : thetas) {
                    for (final double v0 : v0s) {
                        final PricingEngine engine = new ExponentialFittingHestonEngine(
                                hestonModel(rTS, qTS, spot, v0, kappa, theta, 1e-13, -0.8));
                        final double stdDev = Math
                                .sqrt(((1 - Math.exp(-kappa * t)) * (v0 - theta) / (kappa * t) + theta) * t);

                        for (double strike = s0 * Math.exp(-10 * stdDev); strike < s0 * Math.exp(10 * stdDev); strike
                                *= 1.2) {
                            final double calculated = npv(
                                    new VanillaOption(new PlainVanillaPayoff(optionType, strike), exercise), engine);
                            final double expected = BlackFormula.blackFormula(optionType, strike, fwd, stdDev, df);
                            assertEquals(optionType + " " + strike + ", " + maturity + " days, kappa=" + kappa
                                    + ", theta=" + theta + ", v0=" + v0, expected, calculated, 1e-10);

                            optionType = (optionType == Option.Type.Call) ? Option.Type.Put : Option.Type.Call;
                        }
                    }
                }
            }
        }
    }

    /** Exponential fitting Heston engine with high precision results for large moneyness. */
    @Test
    public void testExponentialFitting4StrikesAndMaturities() {
        final Date todaysDate = setEvaluationDate(new Date(13, Month.May, 2020));
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(0.0507, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.0469, dc);
        final double s0 = 1.0;

        final double[] moneyness = { -20, -10, -5, 2.5, 1, 0, 1, 2.5, 5, 10, 20 };
        final Period[] maturities = { new Period(1, TimeUnit.Days), months(1), years(1), years(10) };

        final double v0 = 0.04;
        final double rho = -0.6;
        final double sigma = 0.75;
        final double kappa = 2.5;
        final double theta = 0.06;

        // Reference prices are calculated using a boost multi-precision
        // implementation of the AnalyticHestonEngine,
        // https://github.com/klausspanderen/HestonExponentialFitting
        final double[] referenceValues = {
                1.1631865252540813e-58, 1.06426822273258466e-49, 6.92896489110422086e-16, 8.19515526286263236e-06,
                0.000625608178476390504, 0.00417261379371945684, 0.000625608178476390504, 8.19515526286263236e-06,
                1.92308901296741414e-10, 1.57327901822368115e-23, 5.7830515043285098e-58,

                3.56081886910098813e-48, 2.9489071194212509e-23, 1.54181757781090727e-11, 0.000367960011879847279,
                0.00493886106106039818, 0.0227152343265593776, 0.00493886106106039818, 0.000367960011879847279,
                3.06653474407784574e-06, 8.86665241279348934e-11, 1.51206812371708868e-20,

                4.18506719865401643e-29, 2.46637786897559908e-15, 1.75338784910563671e-08, 0.00284789176080218294,
                0.0199133097064688458, 0.0776848755698912041, 0.0199133097064688458, 0.00284789176080218294,
                0.00012462190796343504, 2.59755319566692257e-07, 1.13853114743124721e-12,

                4.27612073892114211e-39, 1.08387452075906664e-25, 4.15179522944463802e-11, 0.00134157732880653131,
                0.029018582813884912, 0.176405213088554197, 0.029018582813884912, 0.00134157732880653131,
                5.43674074281991917e-06, 6.51443921040230507e-11, 9.25756999394709285e-21 };

        final PricingEngine engine = new ExponentialFittingHestonEngine(
                hestonModel(rTS, qTS, quote(s0), v0, kappa, theta, sigma, rho));

        int idx = 0;
        for (final Period maturity : maturities) {
            final Date maturityDate = todaysDate.add(maturity);
            final double t = dc.yearFraction(todaysDate, maturityDate);
            final Exercise exercise = new EuropeanExercise(maturityDate);
            final double df = rTS.currentLink().discount(t);
            final double fwd = s0 * qTS.currentLink().discount(t) / df;

            for (int j = 0; j < moneyness.length; ++j, ++idx) {
                final double strike = Math.exp(-moneyness[j] * Math.sqrt(theta * t)) * fwd;

                final double call = npv(
                        new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike), exercise), engine);
                final double put = npv(
                        new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, strike), exercise), engine);

                final double reference = referenceValues[idx];
                final double intrinsic = (fwd - strike) * df;
                assertTight("call, moneyness " + moneyness[j] + ", " + maturity, fwd < strike ? reference : intrinsic + reference, call, 1e-8);
                assertTight("put, moneyness " + moneyness[j] + ", " + maturity, fwd > strike ? reference : reference - intrinsic, put, 1e-8);
            }
        }
    }

    @Test
    public void testHestonEngineIntegration() {
        final Ops.DoubleOp square = x -> x * x;
        final Integration integration = Integration.gaussLobatto(1e-12, 1e-12);

        assertTight(1 / 3., integration.calculate(1.0, square, 1.0), 1e-10);

        final int[] callCounter = { 0 };
        final DoubleSupplier maxBound = () -> {
            ++callCounter[0];
            return 1.0;
        };
        assertTight(1 / 3., integration.calculate(1.0, square, maxBound), 1e-10);
        assertTrue("the upper limit is not used", callCounter[0] > 0);
    }

    @Test
    public void testOptimalControlVariateChoice() {
        final double v0 = 0.0225;
        final double rho = 0.5;
        final double sigma = 2.0;
        final double kappa = 0.1;
        final double theta = 0.01;
        final double t = 2.0;

        assertEquals(ComplexLogFormula.AsymptoticChF,
                AnalyticHestonEngine.optimalControlVariate(t, v0, kappa, theta, sigma, rho));
        assertEquals(ComplexLogFormula.AngledContour,
                AnalyticHestonEngine.optimalControlVariate(t, v0, kappa, theta, 0.05, rho));
        assertEquals(ComplexLogFormula.AngledContour,
                AnalyticHestonEngine.optimalControlVariate(t, 0.5, kappa, theta, sigma, rho));
    }

    @Test
    public void testAsymptoticControlVariate() {
        final Date todaysDate = setEvaluationDate(new Date(4, Month.August, 2020));
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(0.0, dc);

        final double theta = 0.01;
        final HestonModel model = hestonModel(rTS, rTS, quote(1.0), 0.0225, 0.1, theta, 2.0, 0.5);

        final Date maturityDate = todaysDate.add(years(2));
        final double t = dc.yearFraction(todaysDate, maturityDate);
        final Exercise exercise = new EuropeanExercise(maturityDate);

        final double[] moneynesses = { -15, -10, -5, 0, 5, 10, 15 };
        final double[] expected = { 0.0074676425640918, 0.008680823863233695, 0.010479611906112223,
                0.023590088942038945, 0.0019575784806211706, 0.0005490310253748906, 0.0001657118753134695 };

        final PricingEngine[] engines = {
                new AnalyticHestonEngine(model, ComplexLogFormula.OptimalCV,
                        Integration.gaussLobatto(1e-10, 1e-10, 100000, false)),
                new AnalyticHestonEngine(model, ComplexLogFormula.OptimalCV, Integration.gaussLaguerre(96)),
                new ExponentialFittingHestonEngine(model) };

        for (int j = 0; j < engines.length; ++j) {
            for (int i = 0; i < moneynesses.length; ++i) {
                final double strike = Math.exp(-moneynesses[i] * Math.sqrt(theta * t));
                final VanillaOption option = new VanillaOption(
                        new PlainVanillaPayoff(strike > 1.0 ? Option.Type.Call : Option.Type.Put, strike), exercise);
                final String message = "engine " + j + ", moneyness " + moneynesses[i];

                final double calculated = npv(option, engines[j]);
                if (engines[j] instanceof final AnalyticHestonEngine analytic) {
                    assertTrue(message + ": " + analytic.numberOfEvaluations() + " evaluations",
                            analytic.numberOfEvaluations() <= 5000);
                }
                assertEquals(message, expected[i], calculated, 5e-8);
            }
        }
    }

    /** Prices with the local volatility of the Heston model. */
    @Test
    public void testLocalVolFromHestonModel() {
        final Date todaysDate = setEvaluationDate(new Date(28, Month.June, 2021));
        final DayCounter dc = new Actual365Fixed();

        final Date in90Days = todaysDate.add(new Period(90, TimeUnit.Days));
        final Date in180Days = todaysDate.add(new Period(180, TimeUnit.Days));
        final Date in1Year = todaysDate.add(years(1));

        final Handle<YieldTermStructure> rTS = zeroCurve(new Date[] { todaysDate, in90Days, in180Days, in1Year },
                new double[] { 0.075, 0.05, 0.075, 0.1 }, dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(new Date[] { todaysDate, in90Days, in1Year },
                new double[] { 0.06, 0.04, 0.12 }, dc);
        final Handle<Quote> s0 = quote(100.0);

        final HestonModel model = hestonModel(rTS, qTS, s0, 0.1, 1.0, 0.16, 0.8, -0.75);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 120.0),
                new EuropeanExercise(in1Year));
        final double expected = npv(option,
                new AnalyticHestonEngine(model, ComplexLogFormula.OptimalCV, Integration.gaussLaguerre(192)));

        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(
                new HestonBlackVolSurface(model, ComplexLogFormula.OptimalCV, Integration.gaussLaguerre(24)));
        final double calculated = npv(option,
                new FdBlackScholesVanillaEngine(new BlackScholesMertonProcess(s0, qTS, rTS, volTS), 25, 125, 1,
                        FdmSchemeDesc.Douglas(), true, 0.4));

        assertEquals(expected, calculated, 0.002);
    }

    /**
     * Example taken from figure 3 in Andersen and M. Lake, 2018, Robust High-Precision Option Pricing by Fourier
     * Transforms.
     */
    @Test
    public void testOptimalAlphaKmin() {
        final Date todaysDate = setEvaluationDate(new Date(1, Month.January, 2023));
        final DayCounter dc = new Actual365Fixed();
        final HestonModel model = hestonModel(flatRate(0.0, dc), flatRate(0.0, dc), quote(150), 0.01, 0.1, 0.01, 2.0,
                0.8);

        final AnalyticHestonEngine engine = new AnalyticHestonEngine(model, ComplexLogFormula.Gatheral,
                Integration.gaussLobatto(NULL_REAL, 1e-12, 100000, false));

        final double strike = 100;
        final double alphaStar = new AnalyticHestonEngine.OptimalAlpha(1.0, engine).alphaSmallerMinusOne(strike)[0];
        assertEquals("alpha", -3.71, alphaStar, 0.0051);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike),
                new EuropeanExercise(todaysDate.add(months(15))));
        final double expected = npv(option, engine);

        assertRelative("angled contour", expected, npv(option, new AnalyticHestonEngine(model,
                ComplexLogFormula.AngledContour, Integration.gaussLobatto(NULL_REAL, 1e-12, 5000, false))), 1e-10);
        assertRelative("angled contour and exponential fitting", expected,
                npv(option, new ExponentialFittingHestonEngine(model, ComplexLogFormula.OptimalCV)), 1e-8);
    }

    @Test
    public void testOptimalAlphaKmax() {
        setEvaluationDate(new Date(1, Month.January, 2022));
        final HestonParameter[] params = { new HestonParameter(0.1, 1.2, 0.2, 0.2, -0.8), // kappa - sigma*rho > 0
                new HestonParameter(0.1, 1.2, 0.2, 1.5, 0.9), // kappa - sigma*rho < 0, T < t_cut
                new HestonParameter(0.1, 1.2, 0.2, 2.25, 0.9), // kappa - sigma*rho < 0, T >= t_cut
                new HestonParameter(0.1, 1.0, 0.2, 2.0, 0.5) // kappa - sigma*rho == 0
        };
        final double[] expected = { 3.22615, 0.31137, 0.11940, 0.28006 };

        final Handle<YieldTermStructure> yTS = flatRate(0.0, new Actual365Fixed());
        for (int i = 0; i < params.length; ++i) {
            final AnalyticHestonEngine engine = new AnalyticHestonEngine(hestonModel(yTS, yTS, quote(75), params[i]));
            assertEquals(params[i].toString(), expected[i],
                    new AnalyticHestonEngine.OptimalAlpha(2, engine).alphaGreaterZero(100)[0], 1e-4);
        }
    }

    @Test
    public void testHestonBlackVolSurfaceAtmLevel() {
        final Date today = setEvaluationDate(new Date(4, Month.March, 2026));
        final DayCounter dc = new Actual365Fixed();

        final double s0 = 100.0;
        final Handle<YieldTermStructure> rTS = flatRate(today, 0.05, dc);
        final Handle<YieldTermStructure> qTS = flatRate(today, 0.02, dc);

        final HestonBlackVolSurface surface = new HestonBlackVolSurface(
                hestonModel(rTS, qTS, quote(s0), 0.04, 1.0, 0.04, 0.3, -0.5));

        for (final double t : new double[] { 0.25, 1.0, 5.0 }) {
            assertEquals("t=" + t, s0 * qTS.currentLink().discount(t) / rTS.currentLink().discount(t),
                    surface.atmLevel(t), 1e-12);
        }
    }

    @Test
    public void testAnalyticPDFHestonEngine() {
        final Date settlementDate = setEvaluationDate(new Date(5, Month.January, 2014));
        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> riskFreeTS = flatRate(0.07, dayCounter);
        final Handle<YieldTermStructure> dividendTS = flatRate(0.185, dayCounter);

        final HestonModel model = hestonModel(riskFreeTS, dividendTS, quote(100.0), 0.1, 4.0, 0.05, 1.0, -0.5);

        final double tol = 1e-6;
        final AnalyticPDFHestonEngine pdfEngine = new AnalyticPDFHestonEngine(model, tol);
        final PricingEngine analyticEngine = new AnalyticHestonEngine(model, 178);

        final Date maturityDate = new Date(5, Month.July, 2014);
        final double maturity = dayCounter.yearFraction(settlementDate, maturityDate);
        final Exercise exercise = new EuropeanExercise(maturityDate);

        // 1. check a plain vanilla call option
        for (double strike = 40; strike < 190; strike += 20) {
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike), exercise);
            final double calculated = npv(option, pdfEngine);
            assertEquals("plain vanilla " + strike, npv(option, analyticEngine), calculated, 3 * tol);
        }

        // 2. digital call option (approx. with a call spread)
        for (double strike = 40; strike < 190; strike += 10) {
            final double calculated = npv(
                    new VanillaOption(new CashOrNothingPayoff(Option.Type.Call, strike, 1.0), exercise), pdfEngine);

            final double eps = 0.01;
            final double longCall = npv(
                    new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike - eps), exercise),
                    analyticEngine);
            final double shortCall = npv(
                    new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike + eps), exercise),
                    analyticEngine);
            final double expected = (longCall - shortCall) / (2 * eps);
            assertEquals("digital " + strike, expected, calculated, tol);

            final double d = riskFreeTS.currentLink().discount(maturityDate);
            assertEquals("cumulative distribution function " + strike, 1.0 - expected / d,
                    pdfEngine.cdf(strike, maturity), tol);
        }
    }
}
