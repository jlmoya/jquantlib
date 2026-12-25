/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.processes.BlackProcess;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.BlackScholesProcess;
import org.jquantlib.processes.EulerDiscretization;
import org.jquantlib.processes.GarmanKohlagenProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Compares one step of the Black-Scholes processes with C++, on curves with a slope: the step is exact when the
 * volatility does not depend on the strike, and follows the Euler scheme otherwise or when that is forced.
 */
public class BlackScholesProcessTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("processes/black_scholes_process");
    private static final double X = 105.0;
    private static final double DW = 0.7;

    private final Date today = new Date(15, Month.May, 2025);
    private final DayCounter dc = new Actual365Fixed();
    private final Date[] dates = { today, today.add(new Period(6, TimeUnit.Months)),
            today.add(new Period(1, TimeUnit.Years)), today.add(new Period(3, TimeUnit.Years)) };
    private final Date[] volDates = Arrays.copyOfRange(dates, 1, 4);
    private Handle<Quote> spot;
    private Handle<YieldTermStructure> q;
    private Handle<YieldTermStructure> r;
    private Handle<BlackVolTermStructure> flat;
    private Handle<BlackVolTermStructure> curve;

    public BlackScholesProcessTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        spot = new Handle<Quote>(new SimpleQuote(100.0));
        q = new Handle<YieldTermStructure>(new ZeroCurve(dates, new double[] { 0.01, 0.03, 0.02, 0.05 }, dc));
        r = new Handle<YieldTermStructure>(new ZeroCurve(dates, new double[] { 0.02, 0.05, 0.04, 0.06 }, dc));
        flat = new Handle<BlackVolTermStructure>(new BlackConstantVol(today, new NullCalendar(), 0.2, dc));
        curve = new Handle<BlackVolTermStructure>(
                new BlackVarianceCurve(today, volDates, new double[] { 0.2, 0.3, 0.25 }, dc));
    }

    @Test
    public void testExactStep() {
        check("flat", new BlackScholesMertonProcess(spot, q, r, flat));
        check("curve", new BlackScholesMertonProcess(spot, q, r, curve));
        check("noDividend", new BlackScholesProcess(spot, r, curve));
        check("black", new BlackProcess(spot, r, curve));
        check("fx", new GarmanKohlagenProcess(spot, q, r, curve));
    }

    @Test
    public void testEulerStep() {
        final Matrix vols = new Matrix(3, 3);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                vols.set(i, j, 0.25 - 0.02 * i + 0.01 * j);
            }
        }
        final BlackVolTermStructure surface = new BlackVarianceSurface(today, volDates,
                new Array(new double[] { 80.0, 100.0, 120.0 }), vols, dc);
        check("surface", new BlackScholesMertonProcess(spot, q, r, new Handle<>(surface)));
        final LocalVolTermStructure local = new LocalConstantVol(today, 0.35, dc);
        check("localVol", new GeneralizedBlackScholesProcess(spot, q, r, flat, new Handle<>(local)));
        final EulerDiscretization euler = new EulerDiscretization();
        check("curveForced", new BlackScholesMertonProcess(spot, q, r, curve, euler, true));
        check("noDividendForced", new BlackScholesProcess(spot, r, curve, euler, true));
        check("blackForced", new BlackProcess(spot, r, curve, euler, true));
        check("fxForced", new GarmanKohlagenProcess(spot, q, r, curve, euler, true));
    }

    /** The covariance of any one-dimensional process is its own variance, not that of a discretization. */
    @Test
    public void testProcessWithoutDiscretization() {
        check("ornsteinUhlenbeck", new OrnsteinUhlenbeckProcess(0.5, 0.3, 100.0, 90.0));
    }

    private static void check(final String name, final StochasticProcess1D process) {
        final JSONArray steps = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        for (int i = 0; i < steps.length(); i++) {
            final JSONObject step = steps.getJSONObject(i);
            final double t = step.getDouble("t");
            final double dt = step.getDouble("dt");
            final String where = name + ", t " + t + ", ";
            assertClose(where + "drift", step.getDouble("drift"), process.drift(t, X));
            assertClose(where + "diffusion", step.getDouble("diffusion"), process.diffusion(t, X));
            if (step.isNull("expectation")) {
                assertThrows(where + "expectation", LibraryException.class, () -> process.expectation(t, X, dt));
            } else {
                assertClose(where + "expectation", step.getDouble("expectation"), process.expectation(t, X, dt));
            }
            assertClose(where + "stdDeviation", step.getDouble("stdDeviation"), process.stdDeviation(t, X, dt));
            assertClose(where + "variance", step.getDouble("variance"), process.variance(t, X, dt));
            assertClose(where + "evolve", step.getDouble("evolve"), process.evolve(t, X, dt, DW));
            assertClose(where + "covariance", step.getDouble("covariance"),
                    process.covariance(t, new Array(1).fill(X), dt).get(0, 0));
        }
    }

    private static void assertClose(final String message, final double expected, final double calculated) {
        assertEquals(message, expected, calculated, Math.max(1.0e-12 * Math.abs(expected), 1.0e-14));
    }
}
