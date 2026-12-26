/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.processes;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.vanilla.MCHestonHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCHestonHullWhiteEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Before;
import org.junit.Test;

/**
 * What the Heston and Hull-White process and its Monte Carlo engine accept, and what they say when they refuse.
 * Reference: {@code migration-harness/cpp/probes/processes/hybrid_process_refusals_probe.cpp}.
 */
public class HybridProcessRefusalsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("processes/hybrid_process_refusals");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final int NONE = McSimulation.NULL_SAMPLES;
    private static final double NO_TOLERANCE = McSimulation.NULL_TOLERANCE;

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private Handle<YieldTermStructure> flat;
    private Handle<YieldTermStructure> twoYears;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        flat = new Handle<>(new FlatForward(TODAY, 0.03, dc));
        twoYears = new Handle<>(new InterpolatedZeroCurve<>(Linear.class, new Date[] {TODAY, TODAY.add(730)},
                new double[] {0.02, 0.03}, dc));
    }

    private void refused(final String name, final Runnable run) {
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if ("no error".equals(cpp)) {
            check.same(name, cpp, () -> {
                run.run();
                return "no error";
            });
        } else {
            check.error(name, cpp, run);
        }
    }

    private HestonProcess heston(final Handle<YieldTermStructure> rates, final double rho) {
        return new HestonProcess(rates, flat, new Handle<Quote>(new SimpleQuote(100.0)), 0.04, 1.5, 0.06, 0.5, rho);
    }

    private HullWhiteForwardProcess hullWhite(final double sigma, final double time) {
        final HullWhiteForwardProcess p = new HullWhiteForwardProcess(flat, 0.05, sigma);
        p.setForwardMeasureTime(time);
        return p;
    }

    private static HybridHestonHullWhiteProcess make(final HestonProcess heston,
            final HullWhiteForwardProcess hullWhite, final double correlation) {
        return new HybridHestonHullWhiteProcess(heston, hullWhite, correlation);
    }

    @Test
    public void process() {
        refused("process, no Heston process", () -> make(null, hullWhite(0.01, 2.0), 0.1));
        refused("process, no Hull-White process", () -> make(heston(flat, -0.5), null, 0.1));
        refused("process, neither", () -> make(null, null, 0.1));
        refused("process, correlations", () -> make(heston(flat, -0.7), hullWhite(0.01, 2.0), 0.8));
        refused("process, correlation of the Heston process",
                () -> make(heston(flat, -1.2), hullWhite(0.01, 2.0), 0.0));
        refused("process, correlation is not a number",
                () -> make(heston(flat, -0.7), hullWhite(0.01, 2.0), Double.NaN));
        refused("process, full correlations", () -> make(heston(flat, 0.0), hullWhite(0.01, 2.0), 1.0));
        refused("process, no volatility", () -> make(heston(flat, -0.5), hullWhite(0.0, 2.0), 0.1));
        refused("process, negative volatility", () -> make(heston(flat, -0.5), hullWhite(-0.01, 2.0), 0.1));
        refused("process, time beyond the curve", () -> make(heston(twoYears, -0.5), hullWhite(0.01, 3.0), 0.1));
        refused("process, time beyond the curve and correlations",
                () -> make(heston(twoYears, -0.7), hullWhite(0.01, 3.0), 0.8));
        refused("process, negative time and no volatility",
                () -> make(heston(flat, -0.5), hullWhite(0.0, -1.0), 0.1));
        check.assertNoDifference();
    }

    private static MCHestonHullWhiteEngine engine(final HybridHestonHullWhiteProcess process, final int steps,
            final int stepsPerYear, final boolean control, final int samples) {
        return new MCHestonHullWhiteEngine(process, steps, stepsPerYear, false, control, samples, NO_TOLERANCE, NONE,
                42);
    }

    private static void price(final HybridHestonHullWhiteProcess process, final boolean control,
            final Exercise exercise, final int samples) {
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 100.0), exercise);
        option.setPricingEngine(engine(process, 2, NONE, control, samples));
        option.NPV();
    }

    @Test
    public void engine() {
        final HybridHestonHullWhiteProcess process = make(heston(flat, -0.5), hullWhite(0.01, 1.0), 0.1);
        final Exercise european = new EuropeanExercise(TODAY.add(365));
        final Exercise american = new AmericanExercise(TODAY, TODAY.add(365));
        refused("engine, no process", () -> engine(null, 2, NONE, false, 100));
        refused("engine, no steps", () -> engine(process, NONE, NONE, false, 100));
        refused("engine, no process and no steps", () -> engine(null, NONE, NONE, false, 100));
        refused("engine, both steps", () -> engine(process, 2, 2, false, 100));
        refused("engine, zero steps", () -> engine(process, 0, NONE, false, 100));
        refused("engine, zero steps per year", () -> engine(process, NONE, 0, false, 100));
        refused("price, no process", () -> price(null, false, european, 100));
        refused("price, no process, control variate", () -> price(null, true, european, 100));
        refused("price, no process and no samples", () -> price(null, false, european, NONE));
        refused("price, no samples", () -> price(process, false, european, NONE));
        refused("price, no samples, control variate", () -> price(process, true, european, NONE));
        refused("price, American", () -> price(process, false, american, 100));
        refused("price, American, control variate", () -> price(process, true, american, 100));
        refused("price", () -> price(process, false, european, 100));
        check.assertNoDifference();
    }

    @Test
    public void builder() {
        final HybridHestonHullWhiteProcess process = make(heston(flat, -0.5), hullWhite(0.01, 1.0), 0.1);
        refused("builder, no process", () -> new MakeMCHestonHullWhiteEngine(null));
        refused("builder, no process, engine",
                () -> new MakeMCHestonHullWhiteEngine(null).withSteps(2).withSamples(100).value());
        refused("builder, no steps", () -> new MakeMCHestonHullWhiteEngine(process).value());
        refused("builder, both steps",
                () -> new MakeMCHestonHullWhiteEngine(process).withSteps(2).withStepsPerYear(2).value());
        refused("builder, zero steps", () -> new MakeMCHestonHullWhiteEngine(process).withSteps(0).value());
        refused("builder, tolerance after samples",
                () -> new MakeMCHestonHullWhiteEngine(process).withSamples(10).withAbsoluteTolerance(0.1));
        refused("builder, samples after tolerance",
                () -> new MakeMCHestonHullWhiteEngine(process).withAbsoluteTolerance(0.1).withSamples(10));
        refused("builder, tolerance without error estimate", () -> new MakeMCHestonHullWhiteEngine(process)
                .withLowDiscrepancy().withAbsoluteTolerance(0.1));
        check.assertNoDifference();
    }
}
