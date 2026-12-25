/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The Heston and Hull-White process when its curve is replaced, and the arguments it refuses.
 * Reference: {@code migration-harness/cpp/probes/processes/hybrid_process_update_probe.cpp}.
 */
public class HybridProcessUpdateTest {

    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();
    private static final JSONObject EXPECTED =
            (JSONObject) ReferenceReader.load("processes/hybrid_process_update").getCase("update").expectedRaw();

    private final Settings settings = new Settings();
    private Date savedDate;
    private RelinkableHandle<YieldTermStructure> rates;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        settings.setEvaluationDate(TODAY);
        rates = new RelinkableHandle<YieldTermStructure>(new FlatForward(TODAY, 0.05, DC));
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private HybridHestonHullWhiteProcess process(final double hestonRho, final double sigma, final double corr) {
        final HestonProcess heston = new HestonProcess(rates,
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, DC)),
                new Handle<Quote>(new SimpleQuote(100.0)), 0.04, 1.5, 0.06, 0.5, hestonRho);
        final HullWhiteForwardProcess hullWhite = new HullWhiteForwardProcess(rates, 0.05, sigma);
        hullWhite.setForwardMeasureTime(8.0);
        return new HybridHestonHullWhiteProcess(heston, hullWhite, corr);
    }

    @Test
    public void refusedArguments() {
        final double[][] refused = {{-0.7, 0.02, 0.8}, {0.6, 0.02, 0.8}, {-0.7, 0.0, 0.3}};
        for (int i = 0; i < refused.length; i++) {
            final double[] a = refused[i];
            if ("error".equals(EXPECTED.getString("arguments " + i))) {
                assertThrows("arguments " + i, LibraryException.class, () -> process(a[0], a[1], a[2]));
            } else {
                process(a[0], a[1], a[2]);
            }
        }
    }

    @Test
    public void replacedCurve() {
        final HybridHestonHullWhiteProcess process = process(-0.7, 0.02, 0.4);
        final int[] count = {0};
        final Observer counter = () -> count[0]++;
        process.addObserver(counter);
        final List<String> failures = new ArrayList<>();
        check("before", process, count, failures);
        rates.linkTo(new FlatForward(TODAY, 0.03, DC));
        check("another curve", process, count, failures);
        process.update();
        check("updated", process, count, failures);
        assertTrue(failures.toString(), failures.isEmpty());
    }

    private static void check(final String name, final HybridHestonHullWhiteProcess process, final int[] count,
            final List<String> failures) {
        final Array x = new Array(new double[] {105.0, 0.05, 0.03});
        final Array y = process.evolve(1.0, x, 0.25, new Array(new double[] {0.3, -0.4, 0.8}));
        final double[] actual = {process.numeraire(2.0, x), y.get(0), y.get(1), y.get(2), count[0]};
        final JSONArray expected = EXPECTED.getJSONArray(name);
        assertEquals(expected.length(), actual.length);
        for (int i = 0; i < actual.length; i++) {
            if (!Tolerance.tight(actual[i], expected.getDouble(i))) {
                failures.add(name + "/" + i + ": " + actual[i] + ", C++ " + expected.getDouble(i));
            }
        }
    }
}
