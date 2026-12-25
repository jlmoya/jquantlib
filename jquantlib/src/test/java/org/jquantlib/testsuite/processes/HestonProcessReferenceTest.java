package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collection;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/** Drift, diffusion and evolution of the Heston process for its nine discretizations, see heston_process_probe. */
@RunWith(Parameterized.class)
public class HestonProcessReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("processes/heston_process");
    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private final String name;

    public HestonProcessReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Handle<YieldTermStructure> curve(final double... rates) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { TODAY, TODAY.add(365), TODAY.add(1095) }, rates, DC));
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final HestonProcess process = new HestonProcess(curve(0.02, 0.04, 0.05), curve(0.01, 0.02, 0.01),
                new Handle<Quote>(new SimpleQuote(100.0)), 0.04, 1.2, 0.05, 0.3, -0.6,
                HestonProcess.Discretization.valueOf(name));
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONArray expected = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        assertEquals(in.getInt("factors"), process.factors());

        final double[][] draws = { { 0.3, -0.8, 0.4 }, { -1.2, 1.5, -0.7 }, { 0.9, -2.2, 1.3 } };
        for (int i = 0; i < expected.length(); ++i) {
            final double v = in.getJSONArray("variances").getDouble(i);
            final JSONObject values = expected.getJSONObject(i);
            final Array x = new Array(new double[] { 95.0, v });

            final Array drift = process.drift(0.3, x);
            final Matrix diffusion = process.diffusion(0.3, x);
            for (int j = 0; j < 2; ++j) {
                check("drift " + j + " at " + v, values.getJSONArray("drift").getDouble(j), drift.get(j));
            }
            for (int j = 0; j < 4; ++j) {
                check("diffusion " + j + " at " + v, values.getJSONArray("diffusion").getDouble(j), diffusion.get(j / 2, j % 2));
            }
            for (int k = 0; k < draws.length; ++k) {
                final Array dw = new Array(java.util.Arrays.copyOf(draws[k], process.factors()));
                final Array y = process.evolve(0.3, x, 0.25, dw);
                for (int j = 0; j < 2; ++j) {
                    check("step " + k + "," + j + " at " + v, values.getJSONArray("steps").getJSONArray(k).getDouble(j), y.get(j));
                }
            }
        }
    }

    private void check(final String what, final double expected, final double actual) {
        assertTrue(name + " " + what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }
}
