/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.pricingengines.vanilla.MakeMCHestonHullWhiteEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess.Discretization;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/** HybridHestonHullWhiteProcess and MCHestonHullWhiteEngine against C++ (hybrid_heston_hull_white_process_probe). */
public class HybridHestonHullWhiteProcessReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("processes/hybrid_heston_hull_white_process");
    private static final Date TODAY = new Date(15, Month.July, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private Handle<YieldTermStructure> rTS;
    private Handle<YieldTermStructure> qTS;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        rTS = curve(0.04);
        qTS = curve(0.02);
    }

    @Test
    public void euler() {
        checkProcess("euler", Discretization.Euler);
    }

    @Test
    public void bsmHullWhite() {
        checkProcess("bsm_hull_white", Discretization.BSMHullWhite);
    }

    /** Without volatility of volatility two entries of the diffusion are 0/0, in C++ too. */
    @Test
    public void diffusionWithoutVolOfVol() {
        final JSONArray isNaN = expected("diffusion_without_vol_of_vol").getJSONArray("isNaN");
        final Matrix m = process(0.0, Discretization.Euler).diffusion(1.0, new Array(new double[] { 100.0, 0.04, 0.04 }));
        for (int i = 0; i < 9; ++i) {
            assertEquals("entry " + i, isNaN.getBoolean(i), Double.isNaN(m.get(i / 3, i % 3)));
        }
    }

    @Test
    public void enginePlain() {
        checkEngine("engine_plain");
    }

    @Test
    public void engineAntithetic() {
        checkEngine("engine_antithetic");
    }

    @Test
    public void engineControlVariate() {
        checkEngine("engine_control_variate");
    }

    @Test
    public void engineTolerance() {
        checkEngine("engine_tolerance");
    }

    @Test
    public void engineNeedsOneKindOfSteps() {
        final HybridHestonHullWhiteProcess process = process(0.5, Discretization.BSMHullWhite);
        assertThrows(LibraryException.class, () -> new MakeMCHestonHullWhiteEngine(process).value());
        final MakeMCHestonHullWhiteEngine both =
                new MakeMCHestonHullWhiteEngine(process).withSteps(2).withStepsPerYear(3);
        assertThrows(LibraryException.class, both::value);
    }

    @Test
    public void hullWhiteProcessRejectsNegativeParameters() {
        assertThrows(LibraryException.class, () -> new HullWhiteProcess(rTS, -0.05, 0.02));
        assertThrows(LibraryException.class, () -> new HullWhiteProcess(rTS, 0.05, -0.02));
    }

    private static Handle<YieldTermStructure> curve(final double level) {
        final Date[] dates = new Date[32];
        final double[] rates = new double[dates.length];
        for (int i = 0; i < dates.length; ++i) {
            dates[i] = TODAY.add(new Period(i, TimeUnit.Years));
            rates[i] = level + 0.0001 * Math.exp(Math.sin(i));
        }
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, DC));
    }

    private HybridHestonHullWhiteProcess process(final double hestonSigma, final Discretization discretization) {
        final HestonProcess heston = new HestonProcess(rTS, qTS, new Handle<Quote>(new SimpleQuote(100.0)),
                0.04, 1.5, 0.06, hestonSigma, -0.7);
        final HullWhiteForwardProcess hullWhite = new HullWhiteForwardProcess(rTS, 0.05, 0.02);
        hullWhite.setForwardMeasureTime(12.0);
        return new HybridHestonHullWhiteProcess(heston, hullWhite, 0.4, discretization);
    }

    private void checkProcess(final String name, final Discretization discretization) {
        final HybridHestonHullWhiteProcess process = process(0.5, discretization);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = expected(name);
        final Array dw = array(in.getJSONArray("dw"));

        check(name + " eta", expected.getDouble("eta"), process.eta());
        check(name + " initial values", expected.getJSONArray("initialValues"), process.initialValues());
        final JSONArray points = expected.getJSONArray("points");
        assertEquals(9, points.length());
        for (int i = 0; i < points.length(); ++i) {
            final JSONObject point = points.getJSONObject(i);
            final double t = point.getDouble("t");
            final Array x = array(point.getJSONArray("x"));
            final String at = name + " at t=" + t + ", x=" + x + ": ";

            check(at + "drift", point.getJSONArray("drift"), process.drift(t, x));
            final Matrix diffusion = process.diffusion(t, x);
            for (int j = 0; j < 9; ++j) {
                check(at + "diffusion " + j, point.getJSONArray("diffusion").getJSONArray(j / 3).getDouble(j % 3),
                        diffusion.get(j / 3, j % 3));
            }
            check(at + "evolve", point.getJSONArray("evolve"), process.evolve(t, x, in.getDouble("dt"), dw));
            check(at + "numeraire", point.getDouble("numeraire"), process.numeraire(t, x));
        }
    }

    private void checkEngine(final String name) {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final HybridHestonHullWhiteProcess process = process(0.5, Discretization.BSMHullWhite);
        final Exercise exercise = new EuropeanExercise(TODAY.add(new Period(5, TimeUnit.Years)));
        process.hullWhiteProcess().setForwardMeasureTime(DC.yearFraction(TODAY, exercise.lastDate()));
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 95.0), exercise);

        final MakeMCHestonHullWhiteEngine maker = new MakeMCHestonHullWhiteEngine(process).withSteps(4)
                .withAntitheticVariate(in.getBoolean("antithetic"))
                .withControlVariate(in.getBoolean("controlVariate")).withSeed(42);
        if (in.has("samples")) {
            maker.withSamples(in.getInt("samples"));
        } else {
            maker.withAbsoluteTolerance(in.getDouble("tolerance"));
        }
        option.setPricingEngine(maker.value());

        check(name + " npv", expected(name).getDouble("npv"), option.NPV());
        check(name + " error estimate", expected(name).getDouble("errorEstimate"), option.errorEstimate());
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static Array array(final JSONArray values) {
        final Array result = new Array(values.length());
        for (int i = 0; i < values.length(); ++i) {
            result.set(i, values.getDouble(i));
        }
        return result;
    }

    private static void check(final String what, final JSONArray expected, final Array actual) {
        assertEquals(what + " size", expected.length(), actual.size());
        for (int i = 0; i < expected.length(); ++i) {
            check(what + " " + i, expected.getDouble(i), actual.get(i));
        }
    }

    private static void check(final String what, final double expected, final double actual) {
        assertTrue(what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }
}
