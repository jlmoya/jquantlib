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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanHestonEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HestonProcess.Discretization;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** {@link MCEuropeanHestonEngine} against C++, see mc_european_heston_probe, and against {@link AnalyticHestonEngine}. */
public class MCEuropeanHestonEngineTest {

    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static HestonProcess process(final double kappa, final double theta, final double sigma, final double rho,
            final Discretization discretization) {
        return new HestonProcess(new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, DC)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, DC)),
                new Handle<Quote>(new SimpleQuote(100.0)), 0.04, kappa, theta, sigma, rho, discretization);
    }

    private static VanillaOption option(final Option.Type type, final double strike, final PricingEngine engine) {
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike),
                new EuropeanExercise(TODAY.add(365)));
        option.setPricingEngine(engine);
        return option;
    }

    /** The same paths as in C++, for each discretization and both kinds of random numbers. */
    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/vanilla/mc_european_heston");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final MakeMCEuropeanHestonEngine make = new MakeMCEuropeanHestonEngine(
                    process(1.2, 0.06, 0.5, -0.6, Discretization.valueOf(in.getString("scheme"))))
                    .withSteps(in.getInt("steps")).withSamples(in.getInt("samples"));
            final boolean lowDiscrepancy = in.getBoolean("low_discrepancy");
            final VanillaOption o = option(Option.Type.Call, 95.0,
                    (lowDiscrepancy ? make.withLowDiscrepancy() : make.withAntitheticVariate().withSeed(1234L)).value());
            check(name, expected.getDouble("npv"), o.NPV());
            if (lowDiscrepancy) {
                assertThrows(name, LibraryException.class, o::errorEstimate);
            } else {
                check(name + " error", expected.getDouble("error"), o.errorEstimate());
            }
        }
    }

    private static void check(final String what, final double expected, final double actual) {
        assertTrue(what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }

    @Test
    public void lowDiscrepancyNumbersGiveNoErrorEstimate() {
        final HestonProcess process = process(1.0, 0.04, 0.20, -0.5, Discretization.QuadraticExponentialMartingale);
        assertThrows(LibraryException.class,
                () -> new MakeMCEuropeanHestonEngine(process).withLowDiscrepancy().withAbsoluteTolerance(0.1));
        assertThrows(LibraryException.class,
                () -> new MakeMCEuropeanHestonEngine(process).withAbsoluteTolerance(0.1).withLowDiscrepancy());
    }

    /** The price must be within 2.34 standard errors of the semi-analytic one, as in C++'s Heston tests. */
    private static void compareWithAnalytic(final Option.Type type) {
        final HestonProcess process = process(1.0, 0.04, 0.20, -0.5, Discretization.QuadraticExponentialMartingale);
        final double expected = option(type, 100.0, new AnalyticHestonEngine(new HestonModel(process))).NPV();
        final VanillaOption o = option(type, 100.0, new MCEuropeanHestonEngine(process, 16, McSimulation.NULL_SAMPLES,
                true, 4000, McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 1234L));
        final boolean call = type == Option.Type.Call;
        check("seeded price", call ? 9.078571528215296 : 6.171921044589046, o.NPV());
        check("seeded error", call ? 0.09482324900504879 : 0.08600619399505423, o.errorEstimate());
        assertEquals(expected, o.NPV(), 2.34 * o.errorEstimate());
        assertTrue("error estimate " + o.errorEstimate(), o.errorEstimate() < 0.02 * expected);
    }

    @Test
    public void testAtmCallVsAnalytic() {
        compareWithAnalytic(Option.Type.Call);
    }

    @Test
    public void testAtmPutVsAnalytic() {
        compareWithAnalytic(Option.Type.Put);
    }

    @Test
    public void testErrorEstimatePositive() {
        final HestonProcess process = process(1.0, 0.04, 0.20, -0.5, Discretization.QuadraticExponentialMartingale);
        final VanillaOption o = option(Option.Type.Call, 100.0, new MCEuropeanHestonEngine(process, 8,
                McSimulation.NULL_SAMPLES, false, 2048, McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 7L));
        assertTrue(o.errorEstimate() > 0.0);
    }
}
