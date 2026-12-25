/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.ConjugateGradient;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.shortrate.onefactormodels.ExtendedCoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * {@code CalibratedModel}: results kept from a calibration with free, fixed and weighted parameters, its checks, and
 * the default arguments of {@link ExtendedCoxIngersollRoss}. Reference:
 * {@code migration-harness/cpp/probes/model/calibrated_model_probe.cpp}.
 */
public class CalibratedModelReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("model/calibrated_model");
    private static final double[] TIMES = {1.0, 3.0, 5.0, 10.0};
    private static final double[] RATES = {0.042, 0.038, 0.03, 0.015};

    private final List<String> failures = new ArrayList<>();
    private Vasicek model;
    private List<CalibrationHelper> helpers;
    private boolean loose;

    @Before
    public void setUp() {
        newModel();
    }

    private void newModel() {
        final Vasicek m = new Vasicek(0.04, 0.2, 0.05, 0.06, 0.01);
        model = m;
        helpers = new ArrayList<>();
        for (int i = 0; i < TIMES.length; i++) {
            final double t = TIMES[i];
            final double price = Math.exp(-RATES[i] * t);
            helpers.add(() -> 100.0 * (m.discountBond(0.0, t, 0.04) / price - 1.0));
        }
    }

    private void check(final String name, final Object expected, final Supplier<Object> f) {
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        if (expected instanceof JSONArray && actual instanceof Array) {
            final JSONArray e = (JSONArray) expected;
            final Array a = (Array) actual;
            check(name + "/size", e.length(), a::size);
            for (int i = 0; i < Math.min(e.length(), a.size()); i++) {
                final int k = i;
                check(name + "/" + i, e.get(i), () -> a.get(k));
            }
            return;
        }
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? (loose ? Tolerance.loose(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                        : Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue()))
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private static double[] weights(final JSONArray a) {
        return a.isEmpty() ? null : a.toList().stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray();
    }

    private static boolean[] fixed(final JSONArray a) {
        final boolean[] result = new boolean[a.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = a.getBoolean(i);
        }
        return result;
    }

    @Test
    public void calibrations() {
        int cases = 0;
        for (final String name : REFERENCE.caseNames()) {
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            if (!c.inputs().has("method")) {
                continue;
            }
            cases++;
            newModel();
            final String type = c.inputs().getString("method");
            // methods with numerical derivatives: C++ moves by 6e-10 when the last bit of a target price changes
            loose = !"Simplex".equals(type);
            final OptimizationMethod method = switch (type) {
                case "Simplex" -> new Simplex(0.01);
                case "ConjugateGradient" -> new ConjugateGradient();
                default -> new LevenbergMarquardt(1.0e-8, 1.0e-8, 1.0e-8, type.endsWith("Jacobian"));
            };
            final int iterations = c.inputs().getInt("iterations");
            final int[] notifications = new int[1];
            final Observer observer = () -> notifications[0]++;
            model.addObserver(observer);
            model.calibrate(helpers, method, new EndCriteria(iterations, 2, 1.0e-10, 1.0e-10, 1.0e-10),
                    new NoConstraint(), weights(c.inputs().getJSONArray("weights")),
                    fixed(c.inputs().getJSONArray("fixed")));
            final JSONObject e = (JSONObject) c.expectedRaw();
            check(name + "/params", e.get("params"), model::params);
            check(name + "/problemValues", e.get("problemValues"), model::problemValues);
            check(name + "/functionEvaluation", e.get("functionEvaluation"), model::functionEvaluation);
            check(name + "/endCriteria", e.get("endCriteria"), () -> model.endCriteria().ordinal());
            check(name + "/value", e.get("value"), () -> model.value(model.params(), helpers));
            check(name + "/notifications", e.get("notifications"), () -> notifications[0]);
        }
        assertEquals(16, cases);
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    private void checkCalibration(final String name, final double[] weights, final boolean[] fixed,
            final List<CalibrationHelper> instruments) {
        check(name, ((JSONObject) REFERENCE.getCase("checks").expectedRaw()).get(name), () -> {
            model.calibrate(instruments, new LevenbergMarquardt(), new EndCriteria(10, 5, 1.0e-10, 1.0e-10, 1.0e-10),
                    new NoConstraint(), weights, fixed);
            return "ok";
        });
    }

    @Test
    public void checks() {
        checkCalibration("noInstruments", null, null, new ArrayList<>());
        checkCalibration("fewerWeights", new double[] {1.0, 1.0}, null, helpers);
        checkCalibration("moreWeights", new double[] {1.0, 1.0, 1.0, 1.0, 1.0}, null, helpers);
        checkCalibration("fewerFixed", null, new boolean[] {true, false}, helpers);
        checkCalibration("allFixed", null, new boolean[] {true, true, true, true}, helpers);
        final JSONObject e = (JSONObject) REFERENCE.getCase("checks").expectedRaw();
        for (final String name : Arrays.asList("fewerParams", "params", "moreParams")) {
            newModel();
            check(name, e.get(name), () -> {
                model.setParams(new Array("params".equals(name) ? 4 : "fewerParams".equals(name) ? 3 : 5).fill(0.1));
                return model.params();
            });
        }
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    @Test
    public void defaultArgumentsOfExtendedCoxIngersollRoss() {
        final Handle<YieldTermStructure> curve = new Handle<>(
                new FlatForward(new Date(15, Month.May, 2026), 0.03, new Actual365Fixed()));
        final List<ExtendedCoxIngersollRoss> models = Arrays.asList(new ExtendedCoxIngersollRoss(curve),
                new ExtendedCoxIngersollRoss(curve, 0.12), new ExtendedCoxIngersollRoss(curve, 0.12, 0.2),
                new ExtendedCoxIngersollRoss(curve, 0.12, 0.2, 0.15),
                new ExtendedCoxIngersollRoss(curve, 0.12, 0.2, 0.15, 0.04));
        final JSONArray expected = REFERENCE.getCase("extendedCoxIngersollRoss").expectedArray();
        for (int i = 0; i < models.size(); i++) {
            final ExtendedCoxIngersollRoss m = models.get(i);
            final JSONObject e = expected.getJSONObject(i);
            check(i + "/params", e.get("params"), m::params);
            check(i + "/option", e.get("option"), () -> m.discountBondOption(Option.Type.Call, 0.9, 1.0, 4.0));
            check(i + "/feller", e.get("feller"), () -> m.constraint().test(new Array(4).fill(0.5)));
        }
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }
}
