/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.processes;

import static org.jquantlib.testsuite.util.Utilities.flatRate;
import static org.jquantlib.testsuite.util.Utilities.flatVol;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.ImpliedVolatilityHelper;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.SobolBrownianBridgeRsg;
import org.jquantlib.math.statistics.GeneralStatistics;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.equity.HestonModelHelper;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticBSMHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticH1HWEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonHullWhiteVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCHestonHullWhiteEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;

/**
 * Port of {@code test-suite/hybridhestonhullwhiteprocess.cpp}. Where C++ takes today's date as evaluation date this
 * class uses {@link #TODAY}.
 */
public class HybridHestonHullWhiteProcessTest {

    private static final Date TODAY = new Date(15, Month.July, 2026);

    /** Reports every failing case of a test, as {@code BOOST_ERROR} does. */
    @Rule
    public final ErrorCollector errors = new ErrorCollector();

    private void error(final String message) {
        errors.addError(new AssertionError(message));
    }

    private static Date today() {
        final Date today = new Date(TODAY.serialNumber());
        new Settings().setEvaluationDate(today);
        return today;
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> handle(final YieldTermStructure curve) {
        return new Handle<YieldTermStructure>(curve);
    }

    /** A zero curve with nodes 0, 1, ..., {@code last} units after {@code today}. */
    private static Handle<YieldTermStructure> zeroCurve(final Date today, final int last, final TimeUnit unit,
            final IntToDoubleFunction rate, final DayCounter dc) {
        final Date[] dates = new Date[last + 1];
        final double[] rates = new double[last + 1];
        for (int i = 0; i <= last; ++i) {
            dates[i] = today.add(new Period(i, unit));
            rates[i] = rate.applyAsDouble(i);
        }
        return handle(new ZeroCurve(dates, rates, dc));
    }

    /** Testing European option pricing for a BSM process with one-factor Hull-White model. */
    @Test
    public void testBsmHullWhiteEngine() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = today();
        final Date maturity = today.add(new Period(20, TimeUnit.Years));

        final Handle<Quote> spot = quote(100.0);
        final Handle<YieldTermStructure> qTS = handle(flatRate(today, 0.04, dc));
        final Handle<YieldTermStructure> rTS = handle(flatRate(today, 0.0525, dc));
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(flatVol(today, 0.25, dc));

        final HullWhite hullWhiteModel = new HullWhite(rTS, 0.00883, 0.00526);
        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(spot, qTS, rTS, volTS);
        final Exercise exercise = new EuropeanExercise(maturity);

        final double fwd = spot.currentLink().value() * qTS.currentLink().discount(maturity)
                / rTS.currentLink().discount(maturity);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, fwd);
        final EuropeanOption option = new EuropeanOption(payoff, exercise);

        final double tol = 1e-8;
        final double[] corr = { -0.75, -0.25, 0.0, 0.25, 0.75 };
        final double[] expectedVol = { 0.217064577, 0.243995801, 0.256402830, 0.268236596, 0.290461343 };

        for (int i = 0; i < corr.length; ++i) {
            option.setPricingEngine(new AnalyticBSMHullWhiteEngine(corr[i], stochProcess, hullWhiteModel));
            final double npv = option.NPV();

            final Handle<BlackVolTermStructure> compVolTS =
                    new Handle<BlackVolTermStructure>(flatVol(today, expectedVol[i], dc));
            final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(spot, qTS, rTS, compVolTS);

            final EuropeanOption comp = new EuropeanOption(payoff, exercise);
            comp.setPricingEngine(new AnalyticEuropeanEngine(bsProcess));

            final double impliedVol = comp.impliedVolatility(npv, bsProcess, 1e-10, 100);

            check("implied volatility", corr[i], impliedVol, expectedVol[i], impliedVol - expectedVol[i], tol);
            check("NPV", corr[i], npv, comp.NPV(), (comp.NPV() - npv) / npv, tol);
            check("delta", corr[i], option.delta(), comp.delta(), comp.delta() - option.delta(), tol);
            check("gamma", corr[i], option.gamma(), comp.gamma(), (comp.gamma() - option.gamma()) / npv, tol);
            check("theta", corr[i], option.theta(), comp.theta(), (comp.theta() - option.theta()) / npv, tol);
            check("vega", corr[i], option.vega(), comp.vega(), (comp.vega() - option.vega()) / npv, tol);
        }
    }

    private static void check(final String what, final double corr, final double calculated, final double expected,
            final double difference, final double tol) {
        if (!(Math.abs(difference) <= tol)) {
            fail("Failed to reproduce " + what
                    + "\n    correlation: " + corr
                    + "\n    calculated : " + calculated
                    + "\n    expected   : " + expected);
        }
    }

    /** Comparing European option pricing for a BSM process with one-factor Hull-White model. */
    @Test
    public void testCompareBsmHWandHestonHW() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = today();

        final Handle<Quote> spot = quote(100.0);
        final Handle<YieldTermStructure> rTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.01 + 0.0002 * Math.exp(Math.sin(i / 4.0)), dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.02 + 0.0001 * Math.exp(Math.sin(i / 5.0)), dc);

        final double vol = 0.25;
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(flatVol(today, vol, dc));

        final BlackScholesMertonProcess bsmProcess = new BlackScholesMertonProcess(spot, qTS, rTS, volTS);
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, vol * vol, 1.0, vol * vol, 1e-4, 0.0);
        final HestonModel hestonModel = new HestonModel(hestonProcess);
        final HullWhite hullWhiteModel = new HullWhite(rTS, 0.01, 0.01);

        final PricingEngine bsmhwEngine = new AnalyticBSMHullWhiteEngine(0.0, bsmProcess, hullWhiteModel);
        final PricingEngine hestonHwEngine = new AnalyticHestonHullWhiteEngine(hestonModel, hullWhiteModel, 128);

        final double tol = 1e-5;
        final double[] strike = { 0.25, 0.5, 0.75, 0.8, 0.9, 1.0, 1.1, 1.2, 1.5, 2.0, 4.0 };
        final int[] maturity = { 1, 2, 3, 5, 10, 15, 20, 25, 30 };

        for (final Option.Type type : new Option.Type[] { Option.Type.Put, Option.Type.Call }) {
            for (final double j : strike) {
                for (final int l : maturity) {
                    final Date maturityDate = today.add(new Period(l, TimeUnit.Years));
                    final Exercise exercise = new EuropeanExercise(maturityDate);
                    final double fwd = j * spot.currentLink().value() * qTS.currentLink().discount(maturityDate)
                            / rTS.currentLink().discount(maturityDate);

                    final EuropeanOption option = new EuropeanOption(new PlainVanillaPayoff(type, fwd), exercise);

                    option.setPricingEngine(bsmhwEngine);
                    final double calculated = option.NPV();

                    option.setPricingEngine(hestonHwEngine);
                    final double expected = option.NPV();

                    if (!(Math.abs(calculated - expected) <= calculated * tol)
                            && !(Math.abs(calculated - expected) <= tol)) {
                        error("Failed to reproduce npvs"
                                + "\n    calculated: " + calculated
                                + "\n    expected  : " + expected
                                + "\n    strike    : " + j
                                + "\n    maturity  : " + l
                                + "\n    type      : " + type);
                    }
                }
            }
        }
    }

    /** Testing Monte-Carlo zero bond pricing. */
    @Test
    public void testZeroBondPricing() {
        final DayCounter dc = new Actual360();
        final Date today = today();

        // construct a strange yield curve to check drifts and discounting
        // of the joint stochastic process
        final List<Date> dates = new ArrayList<>();
        final List<Double> times = new ArrayList<>();
        final List<Double> rates = new ArrayList<>();

        dates.add(today);
        rates.add(0.02);
        times.add(0.0);
        for (int i = 120; i < 240; ++i) {
            dates.add(today.add(new Period(i, TimeUnit.Months)));
            rates.add(0.02 + 0.0002 * Math.exp(Math.sin(i / 8.0)));
            times.add(dc.yearFraction(today, dates.get(dates.size() - 1)));
        }

        final Date maturity = dates.get(dates.size() - 1).add(new Period(10, TimeUnit.Years));
        dates.add(maturity);
        rates.add(0.04);
        times.add(dc.yearFraction(today, maturity));

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> ts = handle(new ZeroCurve(dates.toArray(new Date[0]),
                rates.stream().mapToDouble(Double::doubleValue).toArray(), dc));
        final Handle<YieldTermStructure> ds = handle(flatRate(today, 0.0, dc));

        final HestonProcess hestonProcess = new HestonProcess(ts, ds, s0, 0.02, 1.0, 0.2, 0.5, -0.8);
        final HullWhiteForwardProcess hwProcess = new HullWhiteForwardProcess(ts, 0.05, 0.05);
        hwProcess.setForwardMeasureTime(dc.yearFraction(today, maturity));
        final HullWhite hwModel = new HullWhite(ts, 0.05, 0.05);

        final HybridHestonHullWhiteProcess jointProcess =
                new HybridHestonHullWhiteProcess(hestonProcess, hwProcess, -0.4);

        final TimeGrid grid = new TimeGrid(times.subList(0, times.size() - 1));

        final int factors = jointProcess.factors();
        final int steps = grid.size() - 1;
        final SobolBrownianBridgeRsg rsg = new SobolBrownianBridgeRsg(factors, steps);
        final MultiPathGenerator<SobolBrownianBridgeRsg> generator =
                new MultiPathGenerator<>(jointProcess, grid, rsg, false);

        final int m = 90;
        final GeneralStatistics[] zeroStat = new GeneralStatistics[m];
        final GeneralStatistics[] optionStat = new GeneralStatistics[m];
        for (int j = 0; j < m; ++j) {
            zeroStat[j] = new GeneralStatistics();
            optionStat[j] = new GeneralStatistics();
        }

        final int nrTrails = 8191;
        final int optionTenor = 24;
        final double strike = 0.5;

        for (int i = 0; i < nrTrails; ++i) {
            final MultiPath path = generator.next().value();

            for (int j = 1; j < m; ++j) {
                final double t = grid.get(j);               // zero end and option maturity
                final double T = grid.get(j + optionTenor); // maturity of zero bond of option

                final Array states = states(path, j);
                final double zeroBond = 1.0 / jointProcess.numeraire(t, states);
                final double zeroOption =
                        zeroBond * Math.max(0.0, hwModel.discountBond(t, T, states.get(2)) - strike);

                zeroStat[j].add(zeroBond);
                optionStat[j].add(zeroOption);
            }
        }

        for (int j = 1; j < m; ++j) {
            final double t = grid.get(j);
            double calculated = zeroStat[j].mean();
            double expected = ts.currentLink().discount(t);

            if (!(Math.abs(calculated - expected) <= 0.03)) {
                error("Failed to reproduce expected zero bond prices"
                        + "\n   t:          " + t
                        + "\n   calculated: " + calculated
                        + "\n   expected:   " + expected);
            }

            final double T = grid.get(j + optionTenor);
            calculated = optionStat[j].mean();
            expected = hwModel.discountBondOption(Option.Type.Call, strike, t, T);

            if (!(Math.abs(calculated - expected) <= 0.0035)) {
                error("Failed to reproduce expected zero bond option prices"
                        + "\n   t:          " + t
                        + "\n   T:          " + T
                        + "\n   calculated: " + calculated
                        + "\n   expected:   " + expected);
            }
        }
    }

    private static Array states(final MultiPath path, final int i) {
        final Array states = new Array(3);
        for (int k = 0; k < 3; ++k) {
            states.set(k, path.get(k).get(i));
        }
        return states;
    }

    /** Testing Monte-Carlo vanilla option pricing. */
    @Test
    public void testMcVanillaPricing() {
        final DayCounter dc = new Actual360();
        final Date today = today();
        final Date maturity = today.add(new Period(20, TimeUnit.Years));

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> rTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.03 + 0.0003 * Math.exp(Math.sin(i / 4.0)), dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.02 + 0.0001 * Math.exp(Math.sin(i / 5.0)), dc);
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(flatVol(today, 0.25, dc));

        final BlackScholesMertonProcess bsmProcess = new BlackScholesMertonProcess(s0, qTS, rTS, volTS);
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, s0, 0.0625, 0.5, 0.0625, 1e-5, 0.3);
        final HullWhiteForwardProcess hwProcess = new HullWhiteForwardProcess(rTS, 0.01, 0.01);
        hwProcess.setForwardMeasureTime(dc.yearFraction(today, maturity));

        final double tol = 0.05;
        final double[] corr = { -0.9, -0.5, 0.0, 0.5, 0.9 };
        final double[] strike = { 100 };

        for (final double i : corr) {
            for (final double j : strike) {
                final HybridHestonHullWhiteProcess jointProcess =
                        new HybridHestonHullWhiteProcess(hestonProcess, hwProcess, i);

                final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, j);
                final Exercise exercise = new EuropeanExercise(maturity);

                final VanillaOption optionHestonHW = new VanillaOption(payoff, exercise);
                optionHestonHW.setPricingEngine(new MakeMCHestonHullWhiteEngine(jointProcess)
                        .withSteps(1)
                        .withAntitheticVariate()
                        .withControlVariate()
                        .withAbsoluteTolerance(tol)
                        .withSeed(42)
                        .value());

                final HullWhite hwModel = new HullWhite(rTS, hwProcess.a(), hwProcess.sigma());

                final VanillaOption optionBsmHW = new VanillaOption(payoff, exercise);
                optionBsmHW.setPricingEngine(new AnalyticBSMHullWhiteEngine(i, bsmProcess, hwModel));

                final double calculated = optionHestonHW.NPV();
                final double error = optionHestonHW.errorEstimate();
                final double expected = optionBsmHW.NPV();

                if (!(Math.abs(calculated - expected) <= (i != 0.0 ? 3 * error : 1e-4))) {
                    error("Failed to reproduce BSM-HW vanilla prices"
                            + "\n   corr:       " + i
                            + "\n   strike:     " + j
                            + "\n   calculated: " + calculated
                            + "\n   error:      " + error
                            + "\n   expected:   " + expected);
                }
            }
        }
    }

    /** Testing Monte-Carlo Heston option pricing. */
    @Test
    public void testMcPureHestonPricing() {
        final DayCounter dc = new Actual360();
        final Date today = today();
        final Date maturity = today.add(new Period(2, TimeUnit.Years));

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> rTS = zeroCurve(today, 100, TimeUnit.Months,
                i -> 0.02 + 0.0002 * Math.exp(Math.sin(i / 10.0)), dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(today, 100, TimeUnit.Months,
                i -> 0.02 + 0.0001 * Math.exp(Math.sin(i / 20.0)), dc);

        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, s0, 0.08, 1.5, 0.0625, 0.5, -0.8);
        final HullWhiteForwardProcess hwProcess = new HullWhiteForwardProcess(rTS, 0.1, 1e-8);
        hwProcess.setForwardMeasureTime(dc.yearFraction(today, maturity.add(new Period(1, TimeUnit.Years))));

        final double tol = 0.001;
        final double[] corr = { -0.45, 0.45, 0.25 };
        final double[] strike = { 100, 75, 50, 150 };

        for (final double i : corr) {
            for (final double j : strike) {
                final HybridHestonHullWhiteProcess jointProcess = new HybridHestonHullWhiteProcess(hestonProcess,
                        hwProcess, i, HybridHestonHullWhiteProcess.Discretization.Euler);

                final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, j);
                final Exercise exercise = new EuropeanExercise(maturity);

                final VanillaOption optionHestonHW = new VanillaOption(payoff, exercise);
                final VanillaOption optionPureHeston = new VanillaOption(payoff, exercise);
                optionPureHeston.setPricingEngine(new AnalyticHestonEngine(new HestonModel(hestonProcess)));

                final double expected = optionPureHeston.NPV();

                optionHestonHW.setPricingEngine(new MakeMCHestonHullWhiteEngine(jointProcess)
                        .withSteps(2)
                        .withAntitheticVariate()
                        .withControlVariate()
                        .withAbsoluteTolerance(tol)
                        .withSeed(42)
                        .value());

                final double calculated = optionHestonHW.NPV();
                final double error = optionHestonHW.errorEstimate();

                if (!(Math.abs(calculated - expected) <= 3 * error) && !(Math.abs(calculated - expected) <= tol)) {
                    error("Failed to reproduce pure heston vanilla prices"
                            + "\n   corr:       " + i
                            + "\n   strike:     " + j
                            + "\n   calculated: " + calculated
                            + "\n   error:      " + error
                            + "\n   expected:   " + expected);
                }
            }
        }
    }

    /** Testing analytic Heston Hull-White option pricing. */
    @Test
    public void testAnalyticHestonHullWhitePricing() {
        final DayCounter dc = new Actual360();
        final Date today = today();
        final Date maturity = today.add(new Period(5, TimeUnit.Years));

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> rTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.03 + 0.0001 * Math.exp(Math.sin(i / 4.0)), dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(today, 40, TimeUnit.Years,
                i -> 0.02 + 0.0002 * Math.exp(Math.sin(i / 3.0)), dc);

        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, s0, 0.08, 1.5, 0.0625, 0.5, -0.8);
        final HestonModel hestonModel = new HestonModel(hestonProcess);

        final HullWhiteForwardProcess hwFwdProcess = new HullWhiteForwardProcess(rTS, 0.01, 0.01);
        hwFwdProcess.setForwardMeasureTime(dc.yearFraction(today, maturity));
        final HullWhite hullWhiteModel = new HullWhite(rTS, hwFwdProcess.a(), hwFwdProcess.sigma());

        final double tol = 0.002;
        final double[] strike = { 80, 120 };

        for (final Option.Type type : new Option.Type[] { Option.Type.Put, Option.Type.Call }) {
            for (final double j : strike) {
                final HybridHestonHullWhiteProcess jointProcess = new HybridHestonHullWhiteProcess(hestonProcess,
                        hwFwdProcess, 0.0, HybridHestonHullWhiteProcess.Discretization.Euler);

                final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, j);
                final Exercise exercise = new EuropeanExercise(maturity);

                final VanillaOption optionHestonHW = new VanillaOption(payoff, exercise);
                optionHestonHW.setPricingEngine(new MakeMCHestonHullWhiteEngine(jointProcess)
                        .withSteps(1)
                        .withAntitheticVariate()
                        .withControlVariate()
                        .withAbsoluteTolerance(tol)
                        .withSeed(42)
                        .value());

                final VanillaOption optionPureHeston = new VanillaOption(payoff, exercise);
                optionPureHeston.setPricingEngine(
                        new AnalyticHestonHullWhiteEngine(hestonModel, hullWhiteModel, 128));

                final double calculated = optionHestonHW.NPV();
                final double error = optionHestonHW.errorEstimate();
                final double expected = optionPureHeston.NPV();

                if (!(Math.abs(calculated - expected) <= 3 * error) && !(Math.abs(calculated - expected) <= tol)) {
                    error("Failed to reproduce hw heston vanilla prices"
                            + "\n   type:       " + type
                            + "\n   strike:     " + j
                            + "\n   calculated: " + calculated
                            + "\n   error:      " + error
                            + "\n   expected:   " + expected);
                }
            }
        }
    }

    /**
     * Testing the pricing of a callable equity product.
     * <p>
     * For the definition of the example product see Alexander Giese, On the Pricing of Auto-Callable Equity Structures
     * in the Presence of Stochastic Volatility and Stochastic Interest Rates.
     */
    @Test
    public void testCallableEquityPricing() {
        final int maturity = 7;
        final DayCounter dc = new Actual365Fixed();
        final Date today = today();

        final Handle<Quote> spot = quote(100.0);
        final Handle<YieldTermStructure> qTS = handle(flatRate(today, 0.04, dc));
        final Handle<YieldTermStructure> rTS = handle(flatRate(today, 0.04, dc));

        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, 0.0625, 1.0, 0.24 * 0.24, 1e-4, 0.0);
        final HullWhiteForwardProcess hwProcess = new HullWhiteForwardProcess(rTS, 0.00883, 0.00526);
        hwProcess.setForwardMeasureTime(
                dc.yearFraction(today, today.add(new Period(maturity + 1, TimeUnit.Years))));

        final HybridHestonHullWhiteProcess jointProcess =
                new HybridHestonHullWhiteProcess(hestonProcess, hwProcess, -0.4);

        final Schedule schedule = new Schedule(today, today.add(new Period(maturity, TimeUnit.Years)),
                new Period(1, TimeUnit.Years), new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);

        final List<Double> times = new ArrayList<>();
        for (int i = 0; i < schedule.size(); ++i) {
            times.add(dc.yearFraction(today, schedule.date(i)));
        }
        for (int i = 0; i <= maturity; ++i) {
            times.set(i, (double) i);
        }
        final TimeGrid grid = new TimeGrid(times);

        final double[] redemption = new double[maturity];
        for (int i = 0; i < maturity; ++i) {
            redemption[i] = 1.07 + 0.03 * i;
        }

        final long seed = 42;
        final MultiPathGenerator<?> generator = new MultiPathGenerator<>(jointProcess, grid,
                new InverseCumulativeRsg<>(new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class,
                        jointProcess.factors() * (grid.size() - 1), seed), new InverseCumulativeNormal()), false);
        final GeneralStatistics stat = new GeneralStatistics();

        double antitheticPayoff = 0;
        final int nrTrails = 40000;
        for (int i = 0; i < nrTrails; ++i) {
            final boolean antithetic = (i % 2) != 0;
            final Sample<MultiPath> sample = antithetic ? generator.antithetic() : generator.next();
            final MultiPath path = sample.value();

            double payoff = 0;
            for (int j = 1; j <= maturity; ++j) {
                if (path.get(0).get(j) > spot.currentLink().value()) {
                    payoff = redemption[j - 1] / jointProcess.numeraire(grid.get(j), states(path, j));
                    break;
                } else if (j == maturity) {
                    payoff = 1.0 / jointProcess.numeraire(grid.get(j), states(path, j));
                }
            }

            if (antithetic) {
                stat.add(0.5 * (antitheticPayoff + payoff));
            } else {
                antitheticPayoff = payoff;
            }
        }

        final double expected = 0.938;
        final double calculated = stat.mean();
        final double error = stat.errorEstimate();

        if (!(Math.abs(expected - calculated) <= 3 * error)) {
            error("Failed to reproduce auto-callable equity structure price"
                    + "\n   calculated: " + calculated
                    + "\n   error:      " + error
                    + "\n   expected:   " + expected);
        }

        // the same simulation in C++, see hhw_callable_equity_probe
        final JSONObject reference = (JSONObject) ReferenceReader.load("processes/hhw_callable_equity")
                .getCase("giese_autocallable_seed42_40k").expectedRaw();
        assertTrue("mean " + calculated, Tolerance.tight(calculated, reference.getDouble("mean")));
        assertTrue("error estimate " + error, Tolerance.tight(error, reference.getDouble("errorEstimate")));
    }

    /** Testing the discretization error of the Heston Hull-White process. */
    @Test
    public void testDiscretizationError() {
        final DayCounter dc = new Actual360();
        final Date today = today();
        final Date maturity = today.add(new Period(10, TimeUnit.Years));
        final double v = 0.25;

        final Handle<Quote> s0 = quote(100.0);
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(flatVol(today, v, dc));
        final Handle<YieldTermStructure> rTS = zeroCurve(today, 31, TimeUnit.Years,
                i -> 0.04 + 0.0001 * Math.exp(Math.sin(i)), dc);
        final Handle<YieldTermStructure> qTS = zeroCurve(today, 31, TimeUnit.Years,
                i -> 0.04 + 0.0001 * Math.exp(Math.sin(i)), dc);

        final BlackScholesMertonProcess bsmProcess = new BlackScholesMertonProcess(s0, qTS, rTS, volTS);
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, s0, v * v, 1, v * v, 1e-6, -0.4);

        final HullWhiteForwardProcess hwProcess = new HullWhiteForwardProcess(rTS, 0.01, 0.01);
        hwProcess.setForwardMeasureTime(20.1472222222222222);

        final double tol = 0.05;
        final double[] corr = { -0.85, 0.5 };
        final double[] strike = { 50, 100, 125 };

        for (final double i : corr) {
            for (final double j : strike) {
                final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, j);
                final Exercise exercise = new EuropeanExercise(maturity);

                final VanillaOption optionBsmHW = new VanillaOption(payoff, exercise);
                final HullWhite hwModel = new HullWhite(rTS, hwProcess.a(), hwProcess.sigma());
                optionBsmHW.setPricingEngine(new AnalyticBSMHullWhiteEngine(i, bsmProcess, hwModel));

                final double expected = optionBsmHW.NPV();

                final VanillaOption optionHestonHW = new VanillaOption(payoff, exercise);
                final HybridHestonHullWhiteProcess jointProcess =
                        new HybridHestonHullWhiteProcess(hestonProcess, hwProcess, i);
                optionHestonHW.setPricingEngine(new MakeMCHestonHullWhiteEngine(jointProcess)
                        .withSteps(1)
                        .withAntitheticVariate()
                        .withAbsoluteTolerance(tol)
                        .withSeed(42)
                        .value());

                final double calculated = optionHestonHW.NPV();
                final double error = optionHestonHW.errorEstimate();

                if (!(Math.abs(calculated - expected) <= 3 * error) && !(Math.abs(calculated - expected) <= 1e-5)) {
                    error("Failed to reproduce discretization error"
                            + "\n   corr:       " + i
                            + "\n   strike:     " + j
                            + "\n   calculated: " + calculated
                            + "\n   error:      " + error
                            + "\n   expected:   " + expected);
                }
            }
        }
    }

    /** Testing the FDM Heston Hull-White engine. */
    @Test
    public void testFdmHestonHullWhiteEngine() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date exerciseDate = new Date(28, Month.March, 2012);
        final DayCounter dc = new Actual365Fixed();

        final Handle<Quote> s0 = quote(100.0);
        final Handle<YieldTermStructure> rTS = handle(flatRate(0.05, dc));
        final Handle<YieldTermStructure> qTS = handle(flatRate(0.02, dc));

        final double vol = 0.30;
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(flatVol(vol, dc));

        final double v0 = vol * vol;
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, s0, v0, 1.0, v0, 0.000001, 0.0);
        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(s0, qTS, rTS, volTS);

        final HullWhiteProcess hwProcess = new HullWhiteProcess(rTS, 0.00883, 0.01);
        final HullWhite hwModel = new HullWhite(rTS, hwProcess.a(), hwProcess.sigma());

        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final double[] corr = { -0.85, 0.5 };
        final double[] strike = { 75, 120, 160 };

        for (final double i : corr) {
            for (final double j : strike) {
                final VanillaOption option =
                        new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, j), exercise);

                option.setPricingEngine(new FdHestonHullWhiteVanillaEngine(new HestonModel(hestonProcess), hwProcess,
                        i, 50, 200, 10, 15, 0, true, FdmSchemeDesc.Hundsdorfer()));
                final double calculated = option.NPV();
                final double calculatedDelta = option.delta();
                final double calculatedGamma = option.gamma();

                option.setPricingEngine(new AnalyticBSMHullWhiteEngine(i, stochProcess, hwModel));

                checkFdm("npv", i, j, calculated, option.NPV(), 0.01);
                checkFdm("delta", i, j, calculatedDelta, option.delta(), 0.001);
                checkFdm("gamma", i, j, calculatedGamma, option.gamma(), 0.001);
            }
        }
    }

    private void checkFdm(final String what, final double corr, final double strike, final double calculated,
            final double expected, final double tol) {
        if (!(Math.abs(calculated - expected) <= tol)) {
            error("Failed to reproduce analytic " + what + " values"
                    + "\n   corr:       " + corr
                    + "\n   strike:     " + strike
                    + "\n   calculated: " + calculated
                    + "\n   expected:   " + expected);
        }
    }

    private record HestonModelData(String name, double v0, double kappa, double theta, double sigma, double rho,
            double r, double q) {

        HestonProcess process() {
            final DayCounter dayCounter = new Actual365Fixed();
            return new HestonProcess(handle(flatRate(r, dayCounter)), handle(flatRate(q, dayCounter)), quote(100.0),
                    v0, kappa, theta, sigma, rho);
        }
    }

    private static final HestonModelData[] HESTON_MODELS = {
        // ADI finite difference schemes for option pricing in the
        // Heston model with correlation, K.J. in t'Hout and S. Foulon,
        new HestonModelData("'t Hout case 1", 0.04, 1.5, 0.04, 0.3, -0.9, 0.025, 0.0),
        new HestonModelData("'t Hout case 2", 0.12, 3.0, 0.12, 0.04, 0.6, 0.01, 0.04),
        new HestonModelData("'t Hout case 3", 0.0707, 0.6067, 0.0707, 0.2928, -0.7571, 0.03, 0.0),
        new HestonModelData("'t Hout case 4", 0.06, 2.5, 0.06, 0.5, -0.1, 0.0507, 0.0469),
        // Efficient numerical methods for pricing American options under
        // stochastic volatility, Samuli Ikonen and Jari Toivanen,
        new HestonModelData("Ikonen-Toivanen", 0.0625, 5, 0.16, 0.9, 0.1, 0.1, 0.0),
        // Not-so-complex logarithms in the Heston model,
        // Christian Kahl and Peter Jäckel
        new HestonModelData("Kahl-Jaeckel", 0.16, 1.0, 0.16, 2.0, -0.8, 0.0, 0.0),
        // self defined test cases
        new HestonModelData("Equity case", 0.07, 2.0, 0.04, 0.55, -0.8, 0.03, 0.035),
        new HestonModelData("high correlation", 0.07, 1.0, 0.04, 0.55, 0.995, 0.02, 0.04),
        new HestonModelData("low Vol-Of-Vol", 0.07, 1.0, 0.04, 0.001, -0.75, 0.04, 0.03),
        new HestonModelData("kappaEqSigRho", 0.07, 0.4, 0.04, 0.5, 0.8, 0.03, 0.03)
    };

    private record SchemeData(String name, FdmSchemeDesc schemeDesc) { }

    private static final SchemeData[] SCHEMES = {
        new SchemeData("HV2", FdmSchemeDesc.Hundsdorfer()),
        new SchemeData("HV1", FdmSchemeDesc.ModifiedHundsdorfer()),
        new SchemeData("CS", FdmSchemeDesc.CraigSneyd()),
        new SchemeData("MCS", FdmSchemeDesc.ModifiedCraigSneyd()),
        new SchemeData("DS", FdmSchemeDesc.Douglas())
    };

    private static final double[] STRIKES = { 75, 85, 90, 95, 100, 105, 110, 115, 120, 125, 130, 140, 150 };

    private static VanillaOption makeVanillaOption(final double strike, final double maturity,
            final Option.Type optionType) {
        final Date exerciseDate = new Settings().evaluationDate()
                .add(new Period((int) (maturity * 365), TimeUnit.Days));
        return new VanillaOption(new PlainVanillaPayoff(optionType, strike), new EuropeanExercise(exerciseDate));
    }

    /** The mean absolute difference between the prices of two engines for calls with all {@link #STRIKES}. */
    private static double averagePriceDifference(final PricingEngine expectedEngine, final PricingEngine engine,
            final double maturity) {
        double avgPriceDiff = 0.0;
        for (final double strike : STRIKES) {
            final VanillaOption option = makeVanillaOption(strike, maturity, Option.Type.Call);
            option.setPricingEngine(expectedEngine);
            final double expected = option.NPV();

            option.setPricingEngine(engine);
            final double calculated = option.NPV();
            avgPriceDiff += Math.abs(expected - calculated) / STRIKES.length;
        }
        return avgPriceDiff;
    }

    /** Testing convergence speed of Heston-Hull-White engine. */
    @Test
    public void testBsmHullWhitePricing() {
        final Date today = new Date(27, Month.December, 2004);
        new Settings().setEvaluationDate(today);

        final double maturity = 5.0;
        final double equityIrCorr = -0.4;
        final int[] listOfTimeStepsPerYear = { 20 };

        final HestonModelData hestonModelData =
                new HestonModelData("BSM-HW Model", 0.09, 1.0, 0.09, Constants.QL_EPSILON, 0.0, 0.04, 0.03);
        final boolean[] controlVariate = { true, false };

        final HestonProcess hp = hestonModelData.process();
        final HestonModel hestonModel = new HestonModel(hp);

        // the parameters of the EUR-2003 Hull-White model
        final HullWhiteProcess hwProcess = new HullWhiteProcess(hp.riskFreeRate(), 0.00883, 0.00631);
        final HullWhite hullWhiteModel = new HullWhite(hp.riskFreeRate(), hwProcess.a(), hwProcess.sigma());

        final BlackScholesMertonProcess bsmProcess = new BlackScholesMertonProcess(hp.s0(), hp.dividendYield(),
                hp.riskFreeRate(), new Handle<BlackVolTermStructure>(flatVol(today, Math.sqrt(hestonModelData.theta()),
                        hp.riskFreeRate().currentLink().dayCounter())));

        final PricingEngine bsmhwEngine = new AnalyticBSMHullWhiteEngine(equityIrCorr, bsmProcess, hullWhiteModel);

        final double[] tolWithCV = { 2e-4, 2e-4, 2e-4, 2e-4, 0.01 };
        final double[] tolWithOutCV = { 5e-3, 5e-3, 5e-3, 5e-3, 0.02 };
        for (int l = 0; l < SCHEMES.length; ++l) {
            for (final boolean i : controlVariate) {
                for (final int u : listOfTimeStepsPerYear) {
                    final int tSteps = (int) (maturity * u);

                    final FdHestonHullWhiteVanillaEngine fdEngine = new FdHestonHullWhiteVanillaEngine(hestonModel,
                            hwProcess, equityIrCorr, tSteps, 400, 2, 10, 0, i, SCHEMES[l].schemeDesc());
                    fdEngine.enableMultipleStrikesCaching(STRIKES);

                    final double avgPriceDiff = averagePriceDifference(bsmhwEngine, fdEngine, maturity);
                    final double tol = i ? tolWithCV[l] : tolWithOutCV[l];
                    if (!(avgPriceDiff <= tol)) {
                        error("Failed to reproduce BSM-Hull-White prices"
                                + "\n   scheme       : " + SCHEMES[l].name()
                                + "\n   model        : " + hestonModelData.name()
                                + "\n   CV           : " + (i ? "on" : "off")
                                + "\n   error        : " + avgPriceDiff
                                + "\n   tolerance    : " + tol);
                    }
                }
            }
        }
    }

    /** Testing spatial convergence speed of Heston engine. */
    @Test
    public void testSpatialDiscretizatinError() {
        new Settings().setEvaluationDate(new Date(27, Month.December, 2004));

        final double maturity = 1.0;
        final int[] listOfTimeStepsPerYear = { 40 };

        final double[] tol = { 0.02, 0.02, 0.02, 0.02, 0.05 };
        for (final int u : listOfTimeStepsPerYear) {
            for (int i = 0; i < SCHEMES.length; ++i) {
                for (final HestonModelData j : HESTON_MODELS) {
                    final HestonModel hestonModel = new HestonModel(j.process());
                    final PricingEngine analyticEngine = new AnalyticHestonEngine(hestonModel, 172);

                    final int tSteps = (int) (maturity * u);
                    final FdHestonVanillaEngine fdEngine = new FdHestonVanillaEngine(hestonModel, tSteps, 200, 40, 0,
                            SCHEMES[i].schemeDesc());
                    fdEngine.enableMultipleStrikesCaching(STRIKES);

                    final double avgPriceDiff = averagePriceDifference(analyticEngine, fdEngine, maturity);
                    if (!(avgPriceDiff <= tol[i])) {
                        error("Failed to reproduce Heston prices"
                                + "\n   scheme    : " + SCHEMES[i].name()
                                + "\n   model     : " + j.name()
                                + "\n   error     : " + avgPriceDiff
                                + "\n   tolerance : " + tol[i]);
                    }
                }
            }
        }
    }

    private static final class HestonHullWhiteCorrelationConstraint extends Constraint {

        HestonHullWhiteCorrelationConstraint(final double equityShortRateCorr) {
            this.impl = new Impl() {
                @Override
                public boolean test(final Array params) {
                    final double rho = params.get(3);
                    return rho * rho + equityShortRateCorr * equityShortRateCorr <= 1.0;
                }
            };
        }
    }

    /**
     * Testing the Heston Hull-White calibration.
     * <p>
     * Calibration of a hybrid Heston-Hull-White model using the finite difference HestonHullWhite pricing engine.
     * <p>
     * Input surface is based on a Heston-Hull-White model with Hull-White: a = 0.00883, sigma = 0.00631 and Heston:
     * nu = 0.12, kappa = 2.0, theta = 0.09, sigma = 0.5, rho = -0.75. Equity short rate correlation: -0.5
     */
    @Test
    public void testHestonHullWhiteCalibration() {
        final DayCounter dc = new Actual365Fixed();
        final Calendar calendar = new Target();
        final Date today = new Date(28, Month.March, 2004);
        new Settings().setEvaluationDate(today);

        final Handle<YieldTermStructure> rTS = handle(flatRate(0.05, dc));

        // assuming, that the Hull-White process is already calibrated
        // on a given set of pure interest rate calibration instruments.
        final HullWhiteProcess hwProcess = new HullWhiteProcess(rTS, 0.00883, 0.00631);
        final HullWhite hullWhiteModel = new HullWhite(rTS, hwProcess.a(), hwProcess.sigma());

        final Handle<YieldTermStructure> qTS = handle(flatRate(0.02, dc));
        final Handle<Quote> s0 = quote(100.0);

        // starting point of the pure Heston calibration
        final double startV0 = 0.2 * 0.2;
        final double startTheta = startV0;
        final double startKappa = 0.5;
        final double startSigma = 0.25;
        final double startRho = -0.5;

        final HestonProcess hestonProcess =
                new HestonProcess(rTS, qTS, s0, startV0, startKappa, startTheta, startSigma, startRho);
        final HestonModel analyticHestonModel = new HestonModel(hestonProcess);
        final PricingEngine analyticHestonEngine = new AnalyticHestonEngine(analyticHestonModel, 164);
        final HestonModel fdmHestonModel = new HestonModel(hestonProcess);

        final double equityShortRateCorr = -0.5;

        final double[] strikes = { 50, 75, 90, 100, 110, 125, 150, 200 };
        final double[] maturities = { 1 / 12., 3 / 12., 0.5, 1.0, 2.0, 3.0, 5.0, 7.5, 10 };

        final double[] vol = {
            0.482627, 0.407617, 0.366682, 0.340110, 0.314266, 0.280241, 0.252471, 0.325552,
            0.464811, 0.393336, 0.354664, 0.329758, 0.305668, 0.273563, 0.244024, 0.244886,
            0.441864, 0.375618, 0.340464, 0.318249, 0.297127, 0.268839, 0.237972, 0.225553,
            0.407506, 0.351125, 0.322571, 0.305173, 0.289034, 0.267361, 0.239315, 0.213761,
            0.366761, 0.326166, 0.306764, 0.295279, 0.284765, 0.270592, 0.250702, 0.222928,
            0.345671, 0.314748, 0.300259, 0.291744, 0.283971, 0.273475, 0.258503, 0.235683,
            0.324512, 0.303631, 0.293981, 0.288338, 0.283193, 0.276248, 0.266271, 0.250506,
            0.311278, 0.296340, 0.289481, 0.285482, 0.281840, 0.276924, 0.269856, 0.258609,
            0.303219, 0.291534, 0.286187, 0.283073, 0.280239, 0.276414, 0.270926, 0.262173
        };

        final List<CalibrationHelper> options = new ArrayList<>();

        for (int i = 0; i < maturities.length; ++i) {
            final Period maturity = new Period((int) Math.round(maturities[i] * 12.0), TimeUnit.Months);
            final Exercise exercise = new EuropeanExercise(today.add(maturity));

            for (int j = 0; j < strikes.length; ++j) {
                final StrikedTypePayoff payoff = new PlainVanillaPayoff(
                        strikes[j] * rTS.currentLink().discount(maturities[i])
                                >= s0.currentLink().value() * qTS.currentLink().discount(maturities[i])
                                        ? Option.Type.Call : Option.Type.Put,
                        strikes[j]);
                final RelinkableHandle<Quote> v =
                        new RelinkableHandle<Quote>(new SimpleQuote(vol[i * strikes.length + j]));

                final BlackCalibrationHelper helper = new HestonModelHelper(maturity, calendar, s0, strikes[j], v,
                        rTS, qTS, BlackCalibrationHelper.CalibrationErrorType.PriceError);
                options.add(helper);
                final double marketValue = helper.marketValue();

                // Improve the quality of the starting point
                // for the full Heston-Hull-White calibration
                final SimpleQuote volQuote = new SimpleQuote();
                final GeneralizedBlackScholesProcess bsProcess = ImpliedVolatilityHelper.clone(
                        new GeneralizedBlackScholesProcess(s0, qTS, rTS,
                                new Handle<BlackVolTermStructure>(flatVol(v.currentLink().value(), dc))), volQuote);

                final VanillaOption dummyOption = new VanillaOption(payoff, exercise);
                final PricingEngine bshwEngine =
                        new AnalyticBSMHullWhiteEngine(equityShortRateCorr, bsProcess, hullWhiteModel);

                final double vt = ImpliedVolatilityHelper.calculate(dummyOption, bshwEngine, volQuote, marketValue,
                        1e-8, 100, 0.0001, 10);

                v.linkTo(new SimpleQuote(vt));

                helper.setPricingEngine(analyticHestonEngine);
            }
        }

        final Constraint corrConstraint = new HestonHullWhiteCorrelationConstraint(equityShortRateCorr);
        final LevenbergMarquardt om = new LevenbergMarquardt(1e-6, 1e-8, 1e-8);
        analyticHestonModel.calibrate(options, om, new EndCriteria(400, 40, 1.0e-8, 1.0e-4, 1.0e-8), corrConstraint,
                null);

        options.clear();
        fdmHestonModel.setParams(analyticHestonModel.params());

        for (int i = 0; i < maturities.length; ++i) {
            final int tGrid = (int) Math.max(5.0, maturities[i] * 5.0);
            final FdHestonHullWhiteVanillaEngine engine = new FdHestonHullWhiteVanillaEngine(fdmHestonModel, hwProcess,
                    equityShortRateCorr, tGrid, 45, 11, 5, 0, true, FdmSchemeDesc.Hundsdorfer());
            engine.enableMultipleStrikesCaching(strikes);

            final Period maturity = new Period((int) Math.round(maturities[i] * 12.0), TimeUnit.Months);

            for (int j = 0; j < strikes.length; ++j) {
                // multiple strikes engine works best if the first option
                // per maturity has the average strike (because the first option
                // is priced first during the calibration and the first pricing
                // is used to calculate the prices for all strikes
                final int js = (j + (strikes.length - 1) / 2) % strikes.length;

                final Handle<Quote> v = quote(vol[i * strikes.length + js]);
                final BlackCalibrationHelper helper = new HestonModelHelper(maturity, calendar, s0, strikes[js], v,
                        rTS, qTS, BlackCalibrationHelper.CalibrationErrorType.PriceError);
                options.add(helper);

                helper.setPricingEngine(engine);
            }
        }

        final LevenbergMarquardt vm = new LevenbergMarquardt(1e-6, 1e-2, 1e-2);
        fdmHestonModel.calibrate(options, vm, new EndCriteria(400, 40, 1.0e-8, 1.0e-4, 1.0e-8), corrConstraint, null);

        checkCalibrated("v0", fdmHestonModel.v0(), 0.12);
        checkCalibrated("theta", fdmHestonModel.theta(), 0.09);
        checkCalibrated("kappa", fdmHestonModel.kappa(), 2.0);
        checkCalibrated("sigma", fdmHestonModel.sigma(), 0.5);
        checkCalibrated("rho", fdmHestonModel.rho(), -0.75);
    }

    private void checkCalibrated(final String name, final double calculated, final double expected) {
        final double relTol = 0.01;
        // C++ divides by the signed value, so that its check of the negative rho can never fail
        if (!(Math.abs(calculated - expected) / Math.abs(expected) <= relTol)) {
            error("Failed to reproduce Heston-Hull-White model"
                    + "\n   " + name + " calculated: " + calculated
                    + "\n   " + name + " expected  : " + expected
                    + "\n   relative tol  : " + relTol);
        }
    }

    /**
     * Testing the H1-HW approximation engine.
     * <p>
     * Example taken from Lech Aleksander Grzelak, Equity and Foreign Exchange Hybrid Models for Pricing Long-Maturity
     * Financial Derivatives.
     */
    @Test
    public void testH1HWPricingEngine() {
        final Date today = new Date(15, Month.July, 2012);
        new Settings().setEvaluationDate(today);
        final Date exerciseDate = new Date(13, Month.July, 2022);
        final DayCounter dc = new Actual365Fixed();

        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final Handle<Quote> s0 = quote(100.0);

        final double r = 0.02;
        final double q = 0.00;
        final double v0 = 0.05;
        final double theta = 0.05;
        final double kappaV = 0.3;
        final double[] sigmaV = { 0.3, 0.6 };
        final double rhoSv = -0.30;
        final double rhoSr = 0.6;
        final double kappaR = 0.01;
        final double sigmaR = 0.01;

        final Handle<YieldTermStructure> rTS = handle(flatRate(today, r, dc));
        final Handle<YieldTermStructure> qTS = handle(flatRate(today, q, dc));

        final Handle<BlackVolTermStructure> flatVolTS =
                new Handle<BlackVolTermStructure>(flatVol(today, 0.20, dc));
        final GeneralizedBlackScholesProcess bsProcess = new GeneralizedBlackScholesProcess(s0, qTS, rTS, flatVolTS);

        final HullWhite hullWhiteModel = new HullWhite(rTS, kappaR, sigmaR);

        final double tol = 0.0001;
        final double[] strikes = { 40, 80, 100, 120, 180 };
        final double[][] expected = {
            { 0.267503, 0.235742, 0.228223, 0.223461, 0.217855 },
            { 0.263626, 0.211625, 0.199907, 0.193502, 0.190025 }
        };

        for (int j = 0; j < sigmaV.length; ++j) {
            final HestonProcess hestonProcess =
                    new HestonProcess(rTS, qTS, s0, v0, kappaV, theta, sigmaV[j], rhoSv);
            final HestonModel hestonModel = new HestonModel(hestonProcess);

            for (int i = 0; i < strikes.length; ++i) {
                final VanillaOption option =
                        new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strikes[i]), exercise);
                option.setPricingEngine(new AnalyticH1HWEngine(hestonModel, hullWhiteModel, rhoSr, 144));
                final double impliedH1HW = option.impliedVolatility(option.NPV(), bsProcess);

                if (!(Math.abs(expected[j][i] - impliedH1HW) <= tol)) {
                    error("Failed to reproduce H1HW implied volatility"
                            + "\n   expected       : " + expected[j][i]
                            + "\n   calculated     : " + impliedH1HW
                            + "\n   tol            : " + tol
                            + "\n   strike         : " + strikes[i]
                            + "\n   sigma          : " + sigmaV[j]);
                }
            }
        }
    }
}
