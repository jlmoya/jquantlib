/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.equity;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.equity.BatesDetJumpModel;
import org.jquantlib.model.equity.BatesDoubleExpModel;
import org.jquantlib.model.equity.BatesDoubleExpModel.BatesDoubleExpDetJumpModel;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.equity.HestonModelHelper;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.FdBatesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.BatesDetJumpEngine;
import org.jquantlib.pricingengines.vanilla.BatesDoubleExpDetJumpEngine;
import org.jquantlib.pricingengines.vanilla.BatesDoubleExpEngine;
import org.jquantlib.pricingengines.vanilla.BatesEngine;
import org.jquantlib.pricingengines.vanilla.JumpDiffusionEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanHestonEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.Merton76Process;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Phase 5h port of {@code test-suite/batesmodel.cpp} v1.42.1 (513 LOC,
 * 4 test cases). All four cases are now body-filled and un-ignored:
 * {@code testAnalyticVsBlack} (Phase 5h.5),
 * {@code testAnalyticAndMcVsJumpDiffusion} +
 * {@code testAnalyticVsMCPricing} (Phase 5h.5-Bates-b/c MC carry),
 * {@code testDAXCalibration} (Phase 4n.5d — LevenbergMarquardt
 * calibration loop with {@link HestonModelHelper}).
 *
 * <p>Phase 5h.5-Bates-d adds {@code testDAXCalibrationDerivedEngines},
 * the deferred derived-engine accuracy block from C++
 * {@code testDAXCalibration:468-508}. C++ folds it into
 * {@code testDAXCalibration}; the Java port splits it out so the fast
 * calibration regression stays isolated from the slower 3 *
 * {@code getCalibrationError} re-pricing pass over 104 helpers.
 *
 * <p>The C++ source file does NOT contain a
 * {@code testFdmHestonBatesEquivalence} case (verified at v1.42.1 @
 * {@code 099987f0ca}, batesmodel.cpp 513 LOC, 4 BOOST_AUTO_TEST_CASE
 * declarations). The original Phase 5h brief that named it deferred was
 * working from a misremembered C++ inventory; nothing to port.
 *
 * <p>Source: {@code test-suite/batesmodel.cpp} v1.42.1 @ {@code 099987f0ca}.
 */
public class BatesModelTest {

    /**
     * Phase 5h.5 port of C++ {@code testAnalyticVsBlack}: collapse all
     * four Bates engines to the Black-Scholes limit and check NPV
     * matches the Black formula.
     *
     * <p>Parameters: Put @ K=30, S0=32, r=10%, q=4%, t=6 months, v0=5%,
     * kappa=5, theta=5%, sigma=1e-4, rho=0, lambda=1e-4, nu=0,
     * delta=1e-4. The DoubleExp variants use lambda=1e-4, nuUp=nuDown=1e-4,
     * p=0.5; det-jump variants use kappaLambda=1, thetaLambda=1e-4.
     */
    @Test
    public void testAnalyticVsBlack() {
        // C++ uses Date::todaysDate(); here we pin to make the test
        // reproducible across runs / suites that twiddle the eval date.
        final Date settlementDate = new Date(22, Month.April, 2026);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final Date exerciseDate = settlementDate.add(180);  // ~6 months

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 30.0);
        final EuropeanExercise exercise = new EuropeanExercise(exerciseDate);

        final YieldTermStructure rCurve = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.1)), dayCounter);
        final YieldTermStructure qCurve = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.04)), dayCounter);
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(32.0));

        final double yearFraction = dayCounter.yearFraction(settlementDate, exerciseDate);
        final double forwardPrice = spot.currentLink().value()
                * Math.exp((0.1 - 0.04) * yearFraction);
        final double expected = BlackFormula.blackFormula(
                payoff.optionType(), payoff.strike(), forwardPrice,
                Math.sqrt(0.05 * yearFraction)) * Math.exp(-0.1 * yearFraction);

        final double v0     = 0.05;
        final double kappa  = 5.0;
        final double theta  = 0.05;
        final double sigma  = 1.0e-4;
        final double rho    = 0.0;
        final double lambda = 1.0e-4;
        final double nu     = 0.0;
        final double delta  = 1.0e-4;

        final BatesProcess process = new BatesProcess(
                new Handle<YieldTermStructure>(rCurve),
                new Handle<YieldTermStructure>(qCurve),
                spot, v0, kappa, theta, sigma, rho, lambda, nu, delta);

        runEngine("BatesEngine", expected,
                  new BatesEngine(new BatesModel(process), 64));

        runEngine("BatesDetJumpEngine", expected,
                  new BatesDetJumpEngine(
                          new BatesDetJumpModel(process, 1.0, 1.0e-4), 64));

        runEngine("BatesDoubleExpEngine", expected,
                  new BatesDoubleExpEngine(
                          new BatesDoubleExpModel(process, 1.0e-4, 1.0e-4, 1.0e-4, 0.5), 64));

        runEngine("BatesDoubleExpDetJumpEngine", expected,
                  new BatesDoubleExpDetJumpEngine(
                          new BatesDoubleExpDetJumpModel(process,
                                  1.0e-4, 1.0e-4, 1.0e-4, 0.5, 1.0, 1.0e-4), 64));
    }

    private static void runEngine(final String label, final double expected,
                                  final PricingEngine engine) {
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 30.0);
        final Date exerciseDate = new Date(22, Month.April, 2026).add(180);
        final EuropeanExercise exercise = new EuropeanExercise(exerciseDate);
        final EuropeanOption option = new EuropeanOption(payoff, exercise);
        option.setPricingEngine(engine);

        final double calculated = option.NPV();
        final double tol = 2.0e-7;
        if (Math.abs(calculated - expected) > tol) {
            fail("failed to reproduce Black price with " + label
                    + "\n    calculated: " + calculated
                    + "\n    expected:   " + expected
                    + "\n    error:      " + Math.abs(calculated - expected));
        }
        assertEquals(label, expected, calculated, tol);
    }

    /**
     * Phase 5h.5-Bates-c port of C++
     * {@code testAnalyticAndMcVsJumpDiffusion}: collapse Bates to a
     * Merton-76 limit (sigma -> 0, kappa fixed, theta = v0) and verify
     * both the analytic {@link BatesEngine} and the Monte-Carlo
     * {@link MCEuropeanHestonEngine}-on-Bates reproduce the
     * {@link JumpDiffusionEngine} (Merton 1976) reference.
     *
     * <p>The settlement date is fixed here, while C++ uses today.
     *
     * <p>Source: {@code test-suite/batesmodel.cpp:194-289} v1.42.1
     * @ {@code 099987f0ca}.
     */
    @Test
    public void testAnalyticAndMcVsJumpDiffusion() {
        final Date settlementDate = new Date(22, Month.April, 2026);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 95.0);

        final YieldTermStructure rTS = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.10)), dayCounter);
        final YieldTermStructure qTS = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.04)), dayCounter);
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));

        final double v0    = 0.0433;
        final SimpleQuote vol = new SimpleQuote(Math.sqrt(v0));
        final BlackVolTermStructure volTS = new BlackConstantVol(
                settlementDate, new NullCalendar(),
                new Handle<Quote>(vol), dayCounter);

        final double kappa = 0.5;
        final double theta = v0;
        final double sigma = 1.0e-4;
        final double rho   = 0.0;

        final SimpleQuote jumpIntensityQ = new SimpleQuote(2.0);
        final SimpleQuote meanLogJumpQ   = new SimpleQuote(-0.2);
        final SimpleQuote jumpVolQ       = new SimpleQuote(0.2);

        final BatesProcess batesProcess = new BatesProcess(
                new Handle<YieldTermStructure>(rTS),
                new Handle<YieldTermStructure>(qTS),
                spot,
                v0, kappa, theta, sigma, rho,
                jumpIntensityQ.value(),
                meanLogJumpQ.value(),
                jumpVolQ.value());

        final Merton76Process mertonProcess = new Merton76Process(
                spot,
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS),
                new Handle<Quote>(jumpIntensityQ),
                new Handle<Quote>(meanLogJumpQ),
                new Handle<Quote>(jumpVolQ));

        final BatesModel batesModel = new BatesModel(batesProcess);

        final PricingEngine batesEngine =
                new BatesEngine(batesModel, 160);

        final double mcTol = 0.1;
        final PricingEngine mcBatesEngine = new MCEuropeanHestonEngine(
                batesProcess,
                /* timeSteps */ McSimulation.NULL_SAMPLES,
                /* timeStepsPerYear */ 2,
                /* antitheticVariate */ true,
                /* requiredSamples */ McSimulation.NULL_SAMPLES,
                /* requiredTolerance */ mcTol,
                /* maxSamples */ McSimulation.NULL_SAMPLES,
                /* seed */ 1234L);

        // C++: JumpDiffusionEngine(mertonProcess, 1e-10, 1000) — same here.
        final PricingEngine mertonEngine =
                new JumpDiffusionEngine(mertonProcess, 1.0e-10, 1000);

        final int[] yearsGrid = { 1, 3, 5 };

        for (final int years : yearsGrid) {
            final Date exerciseDate = settlementDate.add(new Period(years, TimeUnit.Years));
            final EuropeanExercise exercise = new EuropeanExercise(exerciseDate);

            final EuropeanOption batesOption = new EuropeanOption(payoff, exercise);
            batesOption.setPricingEngine(batesEngine);
            final double calculated = batesOption.NPV();

            batesOption.setPricingEngine(mcBatesEngine);
            final double mcCalculated = batesOption.NPV();

            final EuropeanOption mertonOption = new EuropeanOption(payoff, exercise);
            mertonOption.setPricingEngine(mertonEngine);
            final double expected = mertonOption.NPV();

            final double relTol = 2.0e-8;
            final double relError = Math.abs(calculated - expected) / Math.abs(expected);
            if (relError > relTol) {
                fail("failed to reproduce Merton76 price with semi-analytic"
                        + " BatesEngine, years=" + years
                        + " expected=" + expected
                        + " calculated=" + calculated
                        + " relErr=" + relError
                        + " relTol=" + relTol);
            }

            final double mcAbsTol = 3 * mcTol;
            final double mcError = Math.abs(expected - mcCalculated);
            if (mcError > mcAbsTol) {
                fail("failed to reproduce Merton76 price with MC BatesEngine,"
                        + " years=" + years
                        + " expected=" + expected
                        + " calculated=" + mcCalculated
                        + " absErr=" + mcError
                        + " absTol=" + mcAbsTol);
            }
        }
    }

    /**
     * Phase 5h.5-Bates-b port of C++ {@code testAnalyticVsMCPricing}:
     * cross-validate {@link BatesEngine} (analytic Bates) against
     * {@link MCEuropeanHestonEngine} (multi-asset MC of the Bates process)
     * across the four canonical Heston parameter sets ('t Hout case 1,
     * Ikonen-Toivanen, Kahl-Jaeckel, Equity case) — see C++
     * {@code test-suite/batesmodel.cpp::hestonModels}.
     *
     * <p>Source: {@code test-suite/batesmodel.cpp:291-360} v1.42.1
     * @ {@code 099987f0ca}.
     */
    @Test
    public void testAnalyticVsMCPricing() {
        final Date settlementDate = new Date(30, Month.March, 2007);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final Date exerciseDate = new Date(30, Month.March, 2012);

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        final EuropeanExercise exercise = new EuropeanExercise(exerciseDate);

        // Mirror C++ HestonModelData hestonModels[] — see batesmodel.cpp:69-81.
        final double[][] hm = {
            // {v0, kappa, theta, sigma, rho, r, q}
            { 0.04,   1.5, 0.04, 0.30, -0.9, 0.025, 0.0  },  // 't Hout case 1
            { 0.0625, 5.0, 0.16, 0.90,  0.1, 0.10,  0.0  },  // Ikonen-Toivanen
            { 0.16,   1.0, 0.16, 2.00, -0.8, 0.0,   0.0  },  // Kahl-Jaeckel
            { 0.07,   2.0, 0.04, 0.55, -0.8, 0.03,  0.035 }, // Equity case
        };
        final String[] names = {"'t Hout case 1", "Ikonen-Toivanen",
                                "Kahl-Jaeckel", "Equity case"};

        for (int i = 0; i < hm.length; ++i) {
            final YieldTermStructure rTS = new FlatForward(settlementDate,
                    new Handle<Quote>(new SimpleQuote(hm[i][5])), dayCounter);
            final YieldTermStructure qTS = new FlatForward(settlementDate,
                    new Handle<Quote>(new SimpleQuote(hm[i][6])), dayCounter);
            final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));

            final BatesProcess batesProcess = new BatesProcess(
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<YieldTermStructure>(qTS),
                    spot,
                    hm[i][0], hm[i][1], hm[i][2], hm[i][3], hm[i][4],
                    /* lambda */ 2.0, /* nu */ -0.2, /* delta */ 0.1);

            final BatesModel batesModel = new BatesModel(batesProcess);

            final EuropeanOption option = new EuropeanOption(payoff, exercise);

            option.setPricingEngine(new BatesEngine(batesModel, 160));
            final double expected = option.NPV();

            final double mcTolerance = 0.5;
            option.setPricingEngine(new MCEuropeanHestonEngine(
                    batesProcess,
                    /* timeSteps */ McSimulation.NULL_SAMPLES,
                    /* timeStepsPerYear */ 20,
                    /* antitheticVariate */ true,
                    /* requiredSamples */ McSimulation.NULL_SAMPLES,
                    /* requiredTolerance */ mcTolerance,
                    /* maxSamples */ McSimulation.NULL_SAMPLES,
                    /* seed */ 1234L));
            final double mcCalculated = option.NPV();

            final double tol = 3 * mcTolerance;
            final double err = Math.abs(mcCalculated - expected);
            if (err > tol) {
                fail("MCEuropeanHestonEngine vs analytic BatesEngine "
                        + names[i] + " expected=" + expected
                        + " calculated=" + mcCalculated + " absErr=" + err
                        + " tol=" + tol);
            }

            option.setPricingEngine(new FdBatesVanillaEngine(batesModel, 50, 100, 30, 0, FdmSchemeDesc.Hundsdorfer()));
            assertEquals("FdBatesVanillaEngine " + names[i], expected, option.NPV(), 0.2);
        }
    }

    /**
     * Phase 4n.5d port of C++ {@code testDAXCalibration} (Phase 5h.5-Bates-c
     * carry): Bates calibration to DAX implied-vol surface from A. Sepp
     * (2003), "Pricing European-Style Options under Jump Diffusion Processes
     * with Stochastic Volatility: Applications of Fourier Transform"
     * — {@code http://math.ut.ee/~spartak/papers/stochjumpvols.pdf}.
     *
     * <p>Drives a {@link LevenbergMarquardt} loop over 13 strikes x
     * 8 maturities = 104 vol points pinned through {@link HestonModelHelper}
     * (each helper holds an {@link EuropeanOption} with a
     * {@link BatesEngine} pricer). The calibration error metric mirrors
     * C++ {@code getCalibrationError} verbatim:
     * {@code SSE(option->calibrationError() * 100)}.
     *
     * <p><strong>Tolerance & runtime notes:</strong> the C++ test reports
     * {@code expected = 36.6} with {@code tolerance = 2.5}. The Java port
     * uses the same Gauss-Laguerre order, 64.
     *
     * <p><strong>Slow tag (Phase 5 META D8):</strong> this is a slow
     * regression — 104 helpers * ~40 LM iterations * Gauss-Laguerre 64
     * (forward + finite-difference Jacobian) ≈ 25-40s. It runs
     * unconditionally on the standard JUnit profile (no @Ignore /
     * conditional skip), but flagged as "slow" in the JavaDoc per the
     * Phase 5 META D8 directive — splitting the suite into fast vs slow
     * profiles is deferred to the Phase 5 testsuite-restructure.
     *
     * <p><strong>Derived-engines block omitted:</strong> the C++ test
     * additionally repeats getCalibrationError against three derived
     * engines ({@link BatesDetJumpEngine},
     * {@link BatesDoubleExpEngine}, {@link BatesDoubleExpDetJumpEngine}).
     * That block tests the derived-engine pricing accuracy, not the LM
     * calibration; it is deferred to Phase 5h.5-Bates-d to keep this
     * test under 60s wall-clock.
     *
     * <p>Source: {@code test-suite/batesmodel.cpp:362-509} v1.42.1
     * @ {@code 099987f0ca}.
     */
    @Test
    public void testDAXCalibration() {
        // Settlement date pinned to C++ value (the input data is from 2002).
        final Date settlementDate = new Date(5, Month.July, 2002);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new Actual365Fixed();
        final Target calendar = new Target();

        // Maturity offsets (days) — DAX option screen.
        final int[] t = { 13, 41, 75, 165, 256, 345, 524, 703 };
        final double[] r = {
                0.0357, 0.0349, 0.0341, 0.0355,
                0.0359, 0.0368, 0.0386, 0.0401
        };

        final Date[] dates = new Date[t.length + 1];
        final double[] rates = new double[r.length + 1];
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
                new Handle<YieldTermStructure>(new FlatForward(
                    settlementDate,
                    new Handle<Quote>(new SimpleQuote(0.0)),
                    dayCounter));

        // 13 strikes x 8 maturities = 104 implied vols.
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

        final Handle<Quote> s0 =
                new Handle<Quote>(new SimpleQuote(4468.17));
        final double[] strike = {
                3400, 3600, 3800, 4000, 4200, 4400,
                4500, 4600, 4800, 5000, 5200, 5400, 5600
        };

        final double v0     = 0.0433;
        final double kappa  = 1.0;
        final double theta  = v0;
        final double sigma  = 1.0;
        final double rho    = 0.0;
        final double lambda = 1.1098;
        final double nu     = -0.1285;
        final double delta  = 0.1702;

        final BatesProcess process = new BatesProcess(
                riskFreeTS, dividendTS, s0,
                v0, kappa, theta, sigma, rho,
                lambda, nu, delta);

        final BatesModel batesModel = new BatesModel(process);

        final PricingEngine batesEngine = new BatesEngine(batesModel, 64);

        final List<CalibrationHelper> options = new ArrayList<>();

        for (int s = 0; s < 13; ++s) {
            for (int m = 0; m < 8; ++m) {
                final Handle<Quote> volQ = new Handle<Quote>(
                        new SimpleQuote(v[s * 8 + m]));

                // Round to weeks (mirrors C++: Period((t[m]+3)/7, Weeks)).
                final Period maturity = new Period(
                        (t[m] + 3) / 7, TimeUnit.Weeks);

                final HestonModelHelper helper = new HestonModelHelper(
                        maturity, calendar,
                        s0.currentLink().value(), strike[s],
                        volQ, riskFreeTS, dividendTS,
                        BlackCalibrationHelper.CalibrationErrorType.ImpliedVolError);
                helper.setPricingEngine(batesEngine);
                options.add(helper);
            }
        }

        // LevenbergMarquardt with C++ end criteria.
        final LevenbergMarquardt om = new LevenbergMarquardt();
        batesModel.calibrate(
                options,
                om,
                new EndCriteria(400, 40, 1.0e-8, 1.0e-8, 1.0e-8),
                new NoConstraint(),
                /* weights */ null);

        final double expected = 36.6;
        final double calculated = getCalibrationError(options);

        if (Math.abs(calculated - expected) > 2.5) {
            fail("failed to calibrate the bates model"
                    + "\n    calculated: " + calculated
                    + "\n    expected:   " + expected);
        }
    }

    /**
     * Phase 5h.5-Bates-d port of C++ {@code testDAXCalibration:468-508}
     * (the derived-engine accuracy block, deferred from Phase 5h.5-Bates-b
     * to keep {@link #testDAXCalibration} under 60s wall-clock).
     *
     * <p>Replays the DAX implied-vol surface from
     * {@link #testDAXCalibration} and, instead of running the LM
     * calibration, prices the same 104 helpers under three derived
     * engines:
     * <ul>
     *   <li>{@link BatesDetJumpEngine} backed by
     *       {@link BatesDetJumpModel} (lambda, nu, delta from the
     *       enclosing {@link BatesProcess}, defaults
     *       {@code kappaLambda=1.0, thetaLambda=0.1});</li>
     *   <li>{@link BatesDoubleExpEngine} backed by
     *       {@link BatesDoubleExpModel} on a plain
     *       {@link HestonProcess} with {@code lambda=1.0} and the C++
     *       defaults {@code nuUp=nuDown=0.1, p=0.5};</li>
     *   <li>{@link BatesDoubleExpDetJumpEngine} backed by
     *       {@link BatesDoubleExpDetJumpModel} on the same
     *       {@link HestonProcess} with the same jump triplet plus
     *       {@code kappaLambda=1.0, thetaLambda=0.1}.</li>
     * </ul>
     *
     * <p>Verifies each engine's SSE against the C++ reference values
     * 5896.37, 5499.29, 6497.89.
     *
     * <p><strong>Slow tag (Phase 5 META D8):</strong> 104 helpers *
     * 3 derived engines * Gauss-Laguerre 64 forward pass; no LM
     * iterations (just 312 prices + 104 implied-vol root searches).
     * Empirically ~5-15s.
     *
     * <p>Source: {@code test-suite/batesmodel.cpp:468-508} v1.42.1
     * @ {@code 099987f0ca}.
     */
    @Test
    public void testDAXCalibrationDerivedEngines() {
        // Same setup block as testDAXCalibration. Inlined verbatim
        // (rather than factored to a private helper) to keep this test
        // 1:1 readable against C++ batesmodel.cpp:362-509.
        final Date settlementDate = new Date(5, Month.July, 2002);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dayCounter = new Actual365Fixed();
        final Target calendar = new Target();

        final int[] t = { 13, 41, 75, 165, 256, 345, 524, 703 };
        final double[] r = {
                0.0357, 0.0349, 0.0341, 0.0355,
                0.0359, 0.0368, 0.0386, 0.0401
        };

        final Date[] dates = new Date[t.length + 1];
        final double[] rates = new double[r.length + 1];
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
                new Handle<YieldTermStructure>(new FlatForward(
                    settlementDate,
                    new Handle<Quote>(new SimpleQuote(0.0)),
                    dayCounter));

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

        final Handle<Quote> s0 =
                new Handle<Quote>(new SimpleQuote(4468.17));
        final double[] strike = {
                3400, 3600, 3800, 4000, 4200, 4400,
                4500, 4600, 4800, 5000, 5200, 5400, 5600
        };

        // C++ derived-engines block uses: process(... 1.0, -0.1, 0.1)
        // (lambda, nu, delta override; not the calibrated triplet).
        final double v0    = 0.0433;
        final double kappa = 1.0;
        final double theta = v0;
        final double sigma = 1.0;
        final double rho   = 0.0;

        final BatesProcess batesProcess = new BatesProcess(
                riskFreeTS, dividendTS, s0,
                v0, kappa, theta, sigma, rho,
                /* lambda */ 1.0, /* nu */ -0.1, /* delta */ 0.1);

        // The DoubleExp variants take a HestonProcess (not BatesProcess).
        final HestonProcess hestonProcess = new HestonProcess(
                riskFreeTS, dividendTS, s0,
                v0, kappa, theta, sigma, rho);

        // Build the 104 helpers (vol-quote rows). The pricing engine is
        // attached per derived-engine pass below; here we leave it null
        // until the loop sets it. Hold a typed list so we can call
        // setPricingEngine (declared on BlackCalibrationHelper, not on
        // the base CalibrationHelper interface), and a parallel
        // CalibrationHelper view for getCalibrationError().
        final List<HestonModelHelper> helpers = new ArrayList<>();
        final List<CalibrationHelper> options = new ArrayList<>();
        for (int s = 0; s < 13; ++s) {
            for (int m = 0; m < 8; ++m) {
                final Handle<Quote> volQ = new Handle<Quote>(
                        new SimpleQuote(v[s * 8 + m]));
                final Period maturity = new Period(
                        (t[m] + 3) / 7, TimeUnit.Weeks);
                final HestonModelHelper helper = new HestonModelHelper(
                        maturity, calendar,
                        s0.currentLink().value(), strike[s],
                        volQ, riskFreeTS, dividendTS,
                        BlackCalibrationHelper.CalibrationErrorType.ImpliedVolError);
                helpers.add(helper);
                options.add(helper);
            }
        }

        // Three derived engines, three reference SSEs.
        final PricingEngine[] engines = {
            new BatesDetJumpEngine(
                    new BatesDetJumpModel(batesProcess), 64),
            new BatesDoubleExpEngine(
                    new BatesDoubleExpModel(hestonProcess,
                            /* lambda */ 1.0, /* nuUp */ 0.1,
                            /* nuDown */ 0.1, /* p */ 0.5), 64),
            new BatesDoubleExpDetJumpEngine(
                    new BatesDoubleExpDetJumpModel(hestonProcess,
                            /* lambda */ 1.0, /* nuUp */ 0.1,
                            /* nuDown */ 0.1, /* p */ 0.5,
                            /* kappaLambda */ 1.0, /* thetaLambda */ 0.1), 64),
        };

        final String[] engineNames = {
            "BatesDetJumpEngine",
            "BatesDoubleExpEngine",
            "BatesDoubleExpDetJumpEngine",
        };

        final double[] expectedValues = { 5896.37, 5499.29, 6497.89 };
        final double tolerance = 0.1;

        // Collect all 3 results and report any failures together so we
        // see the per-engine drift in one shot (rather than bailing out
        // on the first miss).
        final double[] calculated = new double[engines.length];
        for (int i = 0; i < engines.length; ++i) {
            for (final HestonModelHelper helper : helpers) {
                helper.setPricingEngine(engines[i]);
            }
            calculated[i] = Math.abs(getCalibrationError(options));
        }

        final StringBuilder report = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < engines.length; ++i) {
            final double diff = Math.abs(calculated[i] - expectedValues[i]);
            report.append("\n    ").append(engineNames[i])
                  .append(": calculated=").append(calculated[i])
                  .append(" expected=").append(expectedValues[i])
                  .append(" diff=").append(diff)
                  .append(" tol=").append(tolerance);
            if (diff > tolerance) ok = false;
        }
        if (!ok) {
            fail("failed to calculate prices for derived Bates models" + report.toString());
        }
    }

    /**
     * SSE of {@code (option.calibrationError() * 100)^2} across helpers,
     * mirroring C++ {@code getCalibrationError} (test-suite/batesmodel.cpp
     * lines 49-56).
     */
    private static double getCalibrationError(final List<CalibrationHelper> options) {
        double sse = 0.0;
        for (final CalibrationHelper option : options) {
            final double diff = option.calibrationError() * 100.0;
            sse += diff * diff;
        }
        return sse;
    }
}
