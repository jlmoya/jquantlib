/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.ExtendedCoxIngersollRoss;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The Feller constraint of the Cox-Ingersoll-Ross models against C++. Reference:
 * {@code migration-harness/cpp/probes/model/shortrate/cir_feller_constraint_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CirFellerConstraintTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("model/shortrate/cir_feller_constraint");

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;
    private Handle<YieldTermStructure> curve;

    public CirFellerConstraintTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void buildCurve() {
        new Settings().setEvaluationDate(new Date(15, Month.February, 2027));
        curve = new Handle<YieldTermStructure>(
                new FlatForward(new Date(19, Month.February, 2027), 0.04875825, new Actual365Fixed()));
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (name.startsWith("calibration/")) {
            calibrate(in, cpp);
        } else if (name.equals("constructor/no_arguments")) {
            final CoxIngersollRoss model = new CoxIngersollRoss();
            checkArray("params", model.params(), cpp.getJSONArray("params"), 0.0, null);
            checkConstraint(model, in, cpp);
        } else if (cpp.getString("error").isEmpty()) {
            checkConstraint(model(in), in, cpp);
        } else {
            assertThrows(cpp.getString("error"), LibraryException.class, () -> model(in));
        }
    }

    private CoxIngersollRoss model(final JSONObject in) {
        final double r0 = in.getDouble("r0");
        final double theta = in.getDouble("theta");
        final double k = in.getDouble("k");
        final double sigma = in.getDouble("sigma");
        final String flag = in.getString("flag");
        if (in.getBoolean("extended")) {
            return flag.equals("default") ? new ExtendedCoxIngersollRoss(curve, theta, k, sigma, r0)
                    : new ExtendedCoxIngersollRoss(curve, theta, k, sigma, r0, Boolean.parseBoolean(flag));
        }
        return flag.equals("default") ? new CoxIngersollRoss(r0, theta, k, sigma)
                : new CoxIngersollRoss(r0, theta, k, sigma, Boolean.parseBoolean(flag));
    }

    private static void checkConstraint(final CoxIngersollRoss model, final JSONObject in, final JSONObject cpp) {
        final JSONArray trials = in.getJSONArray("trials");
        for (int i = 0; i < trials.length(); i++) {
            assertEquals("theta, k, sigma, r0 = " + trials.getJSONArray(i), cpp.getJSONArray("accepted").getBoolean(i),
                    model.constraint().test(toArray(trials.getJSONArray(i))));
        }
    }

    private void calibrate(final JSONObject in, final JSONObject cpp) {
        final CoxIngersollRoss model = new CoxIngersollRoss(0.05, 0.05, 0.1, 0.05, in.getBoolean("feller"));
        final Euribor6M index = new Euribor6M(curve);
        final JamshidianSwaptionEngine engine = new JamshidianSwaptionEngine(model, curve);
        final List<CalibrationHelper> helpers = new ArrayList<>();
        final List<SwaptionHelper> swaptions = new ArrayList<>();
        for (int start = 1; start <= 5; start++) {
            final SwaptionHelper h = new SwaptionHelper(new Period(start, TimeUnit.Years),
                    new Period(6 - start, TimeUnit.Years),
                    new Handle<Quote>(new SimpleQuote(in.getDouble("vol") * (1.0 - in.getDouble("slope") * start))), index,
                    new Period(1, TimeUnit.Years), new Thirty360(Thirty360.Convention.BondBasis), new Actual360(),
                    curve);
            h.setPricingEngine(engine);
            swaptions.add(h);
            helpers.add(h);
        }
        checkArray("start_values", modelValues(swaptions), cpp.getJSONArray("start_values"), 1.0e-12, null);
        model.calibrate(helpers, new LevenbergMarquardt(1.0e-6, 1.0e-13, 1.0e-13),
                new EndCriteria(10000, 100, 1e-13, 1e-15, 1e-13), new NoConstraint(), null,
                new boolean[] { false, true, false, true });

        // The optimizer differentiates the prices numerically, which amplifies their last digits: beyond 1e-12 is allowed
        // how far C++ itself moves with the last digits of its inputs, as the probe measured it.
        final JSONObject change = cpp.getJSONObject("change");
        assertEquals(cpp.getInt("end_criteria"), model.endCriteria().ordinal());
        checkArray("params", model.params(), cpp.getJSONArray("params"), 1.0e-12, change.getJSONArray("params"));
        checkArray("values", modelValues(swaptions), cpp.getJSONArray("values"), 1.0e-12, change.getJSONArray("values"));
        final double error = cpp.getDouble("error");
        assertEquals("error", error, model.value(model.params(), helpers),
                Math.max(1.0e-12 * error, change.getDouble("error")));
    }

    private static Array modelValues(final List<SwaptionHelper> swaptions) {
        final Array values = new Array(swaptions.size());
        for (int i = 0; i < values.size(); i++) {
            values.set(i, swaptions.get(i).modelValue());
        }
        return values;
    }

    private static Array toArray(final JSONArray a) {
        final Array result = new Array(a.length());
        for (int i = 0; i < a.length(); i++) {
            result.set(i, a.getDouble(i));
        }
        return result;
    }

    /** @param change what is allowed beyond the relative tolerance, or null */
    private static void checkArray(final String what, final Array java, final JSONArray cpp, final double tolerance,
            final JSONArray change) {
        assertEquals(what, cpp.length(), java.size());
        for (int i = 0; i < cpp.length(); i++) {
            assertEquals(what + " " + i, cpp.getDouble(i), java.get(i),
                    Math.max(tolerance * Math.abs(cpp.getDouble(i)), change == null ? 0.0 : change.getDouble(i)));
        }
    }
}
