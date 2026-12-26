/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.pricingengines.MCLongstaffSchwartzEngine;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.MCAmericanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCAmericanEngine;
import org.jquantlib.processes.GeometricBrownianMotionProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import java.util.ArrayList;
import java.util.List;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/**
 * Phase 5h.5-MC-AME port of {@code test-suite/mclongstaffschwartzengine.cpp}
 * v1.42.1 (311 LOC, 2 test cases).
 *
 * <p>The two C++ tests are:
 * <ul>
 *   <li>{@code testAmericanOption} — prices an ITM American put on a
 *       single-asset Black-Scholes process via Longstaff-Schwartz MC
 *       ({@code MCAmericanEngine}) and compares to a reference FD price
 *       from {@code FdBlackScholesVanillaEngine}.</li>
 *   <li>{@code testAmericanMaxOption} — prices a multi-asset American
 *       max-of-N call (the "Boyle 1989" basket) using the LS regression
 *       with a custom multi-asset path pricer
 *       ({@code AmericanMaxPathPricer}). Compares to reference values
 *       from Andersen 1999.</li>
 * </ul>
 *
 * <p>Phase 5h.5-MC-AME landed:
 * <ul>
 *   <li>{@link MCAmericanEngine} (single-asset).</li>
 *   <li>{@link org.jquantlib.pricingengines.MCLongstaffSchwartzEngine}
 *       (template base).</li>
 *   <li>{@link LsmBasisSystem.PolynomialType} basis families.</li>
 * </ul>
 *
 * <p>{@code testAmericanMaxOption} (multi-asset American max-of-N call) is
 * body-filled and active as of Phase MC-extras WI-6 — drives
 * {@link MCAmericanMaxEngine} to reproduce the Glasserman 2004 reference
 * values [8.08, 13.90, 21.34] within 2.34 error estimates.
 */
public class MCLongstaffSchwartzEngineTest {

    public MCLongstaffSchwartzEngineTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void multiPathStepChecksMatchCpp() {
        final ReferenceReader ref = ReferenceReader.load("pricingengines/lsm_steps");
        final ReferenceCheck check = new ReferenceCheck();
        final StochasticProcessArray process = new StochasticProcessArray(
                List.of(new GeometricBrownianMotionProcess(100., 0.05, 0.2)), new Matrix(new double[][]{{1.}}));
        for (final String name : ref.caseNames()) {
            final boolean annual = name.equals("per year");
            check.error(name, ref.getCase(name).expectedString(), () -> new MCAmericanMaxEngine(process,
                    annual ? McSimulation.NULL_SAMPLES : 0, annual ? 0 : McSimulation.NULL_SAMPLES,
                    false, true, false, 4096, McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 42L, 1024));
        }
        check.assertNoDifference();
    }

    @Test
    public void testAmericanOption() {
        // Mirrors test-suite/mclongstaffschwartzengine.cpp::testAmericanOption.
        final Option.Type type = Option.Type.Put;
        final double underlying = 36.0;
        final double dividendYield = 0.0;
        final double riskFreeRate = 0.06;
        final double volatility = 0.20;

        final Date today = new Date(15, Month.May, 1998);
        final Date settlementDate = new Date(17, Month.May, 1998);
        new org.jquantlib.Settings().setEvaluationDate(today);

        final Date maturity = new Date(17, Month.May, 1999);
        final DayCounter dayCounter = new Actual365Fixed();
        final Calendar cal = new NullCalendar();

        final Exercise americanExercise = new AmericanExercise(settlementDate, maturity);

        final Handle<YieldTermStructure> flatTermStructure =
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, riskFreeRate, dayCounter));
        final Handle<YieldTermStructure> flatDividendTS =
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, dividendYield, dayCounter));

        // expected results for exercise probability, evaluated with third-party
        // product (using Cox-Rubinstein binomial tree)
        final double[][] expectedExProb = {
            { 0.48013, 0.51678, 0.54598 },
            { 0.75549, 0.67569, 0.65562 } };

        for (int i = 0; i < 2; ++i) {
            for (int j = 0; j < 3; ++j) {
                final Handle<BlackVolTermStructure> flatVolTS = new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(settlementDate, cal, volatility + 0.1 * j, dayCounter));
                final GeneralizedBlackScholesProcess process = new GeneralizedBlackScholesProcess(
                        new Handle<Quote>(new SimpleQuote(underlying)), flatDividendTS, flatTermStructure, flatVolTS);
                final VanillaOption option =
                        new VanillaOption(new PlainVanillaPayoff(type, underlying + 4 * i), americanExercise);

                option.setPricingEngine(new MakeMCAmericanEngine(process)
                        .withSteps(75)
                        .withAntitheticVariate()
                        .withAbsoluteTolerance(0.02)
                        .withSeed(42)
                        .withPolynomialOrder(3)
                        .withBasisSystem(LsmBasisSystem.PolynomialType.Monomial)
                        .value());
                final double calculated = option.NPV();
                final double errorEstimate = option.errorEstimate();
                final double exerciseProbability = (Double) option.additionalResults().get("exerciseProbability");

                option.setPricingEngine(new FdBlackScholesVanillaEngine(process, 401, 200));
                final String what = "i=" + i + ", j=" + j;
                assertEquals("price, " + what, option.NPV(), calculated, 2.34 * errorEstimate);
                assertEquals("exercise probability, " + what, expectedExProb[i][j], exerciseProbability, 0.015);
            }
        }
    }

    @Test
    public void testAmericanMaxOption() {
        // Phase MC-extras WI-6: Java port of test-suite/mclongstaffschwartzengine.cpp
        // ::testAmericanMaxOption.
        // Reference values from "Monte Carlo Methods in Financial Engineering"
        // (Glasserman, 2004 Springer, p. 462): expected = {8.08, 13.90, 21.34}.

        final Option.Type type = Option.Type.Call;
        final double strike = 100.0;
        final double dividendYield = 0.10;
        final double riskFreeRate = 0.05;
        final double volatility = 0.20;

        final Date todaysDate = new Date(15, Month.May, 1998);
        final Date settlementDate = new Date(17, Month.May, 1998);
        new org.jquantlib.Settings().setEvaluationDate(todaysDate);

        final Date maturity = new Date(16, Month.May, 2001);
        final DayCounter dayCounter = new Actual365Fixed();
        final Calendar cal = new NullCalendar();

        final Exercise americanExercise = new AmericanExercise(settlementDate, maturity);

        final Handle<YieldTermStructure> flatTermStructure =
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, riskFreeRate, dayCounter));
        final Handle<YieldTermStructure> flatDividendTS =
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, dividendYield, dayCounter));
        final Handle<BlackVolTermStructure> flatVolTS =
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(settlementDate, cal, volatility, dayCounter));

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, strike);
        final SimpleQuote underlyingQuote = new SimpleQuote(0.0); // re-linked per case
        final Handle<? extends Quote> underlyingH = new Handle<Quote>(underlyingQuote);

        final org.jquantlib.processes.GeneralizedBlackScholesProcess stochasticProcess =
                new org.jquantlib.processes.GeneralizedBlackScholesProcess(
                        underlyingH, flatDividendTS, flatTermStructure, flatVolTS);

        final int numberAssets = 2;
        final Matrix corr = new Matrix(numberAssets, numberAssets);
        final List<StochasticProcess1D> v = new ArrayList<>(numberAssets);
        for (int i = 0; i < numberAssets; ++i) {
            v.add(stochasticProcess);
            corr.set(i, i, 1.0);
        }

        final StochasticProcessArray process = new StochasticProcessArray(v, corr);
        final VanillaOption americanMaxOption = new VanillaOption(payoff, americanExercise);

        // C++ uses 4096 pricing samples + 1024 calibration; we use the same.
        final MCAmericanMaxEngine mc = new MCAmericanMaxEngine(
                process,
                /* timeSteps */ 25,
                /* timeStepsPerYear */ McSimulation.NULL_SAMPLES,
                /* brownianBridge */ false,
                /* antitheticVariate */ true,
                /* controlVariate */ false,
                /* requiredSamples */ 4096,
                /* requiredTolerance */ McSimulation.NULL_TOLERANCE,
                /* maxSamples */ McSimulation.NULL_SAMPLES,
                /* seed */ 42L,
                /* nCalibrationSamples */ 1024);
        americanMaxOption.setPricingEngine(mc);

        final double[] expected = { 8.08, 13.90, 21.34 };
        for (int i = 0; i < 3; ++i) {
            final double underlying = 90.0 + i * 10.0;
            underlyingQuote.setValue(underlying);

            final double calculated = americanMaxOption.NPV();
            assertTrue(mc.simulation_ instanceof MCLongstaffSchwartzEngine.Simulation<?>);
            final double errorEstimate = americanMaxOption.errorEstimate();

            final double tol = 2.34 * errorEstimate;
            assertTrue("S0=" + underlying + ": MC error estimate must be > 0; was "
                    + errorEstimate, errorEstimate > 0.0);
            assertEquals(
                    "S0=" + underlying + ": MC vs Glasserman 2004 reference",
                    expected[i], calculated, tol);
        }
    }
}
