/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

/**
 * Cross-validation of {@link ZabrModel}  against C++ v1.44.1
 * references in {@code migration-harness/references/experimental/volatility/zabr_model.json}.
 */
public class ZabrModelCrossValidationTest {

    private static final String TEST_GROUP = "experimental/volatility/zabr_model";
    private static final ReferenceReader REF = ReferenceReader.load(TEST_GROUP);

    // The full two-dimensional C++ prices differ by 7.724e-12 across macOS and Linux.
    private static final double FULL_GRID = 7.8e-12;

    public ZabrModelCrossValidationTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    private static ZabrModel makeModel(final JSONObject in) {
        return new ZabrModel(
                in.getDouble("expiry"),
                in.getDouble("forward"),
                in.getDouble("alpha"),
                in.getDouble("beta"),
                in.getDouble("nu"),
                in.getDouble("rho"),
                in.getDouble("gamma"));
    }

    private static double[] toDoubleArray(final JSONArray a) {
        final double[] out = new double[a.length()];
        for (int i = 0; i < a.length(); ++i) {
            out[i] = a.getDouble(i);
        }
        return out;
    }

    private static double[] toDoubleArrayInputs(final JSONObject in, final String key) {
        return toDoubleArray(in.getJSONArray(key));
    }

    private void assertVectorClose(final String caseName,
                                   final String label,
                                   final double[] expected,
                                   final double[] actual,
                                   final double tol,
                                   final List<String> failures) {
        if (expected.length != actual.length) {
            failures.add(caseName + " " + label + " length mismatch: "
                    + expected.length + " vs " + actual.length);
            return;
        }
        for (int i = 0; i < expected.length; ++i) {
            final double diff = Math.abs(actual[i] - expected[i]);
            final double tight = Math.min(1e-14 + 1e-12 * Math.abs(expected[i]),
                    1e-12 * Math.max(1.0, Math.abs(expected[i])));
            final double envelope = Math.max(tol, tight);
            if (!(diff <= envelope)) {
                failures.add(caseName + " " + label + "[" + i + "] expected="
                        + expected[i] + " actual=" + actual[i] + " diff=" + diff);
            }
        }
    }

    @Test
    public void lognormalVolatility_gamma1_closedForm_tight() {
        final List<String> failures = new ArrayList<>();
        for (final String name : new String[] {"lognormal_gamma1", "lognormal_beta1_gamma1"}) {
            final Case c = REF.getCase(name);
            final JSONObject in = c.inputs();
            final ZabrModel m = makeModel(in);
            final double[] strikes = toDoubleArrayInputs(in, "strikes");
            final double[] expected = toDoubleArray(
                    ((JSONObject) c.expectedRaw()).getJSONArray("lognormal_vol"));
            final double[] actual = new double[strikes.length];
            for (int i = 0; i < strikes.length; ++i) {
                actual[i] = m.lognormalVolatility(strikes[i]);
            }
            assertVectorClose(name, "lognormal_vol", expected, actual, 0.0, failures);
        }
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void normalVolatility_gamma1_closedForm_tight() {
        final List<String> failures = new ArrayList<>();
        final Case c = REF.getCase("normal_gamma1");
        final JSONObject in = c.inputs();
        final ZabrModel m = makeModel(in);
        final double[] strikes = toDoubleArrayInputs(in, "strikes");
        final double[] expected = toDoubleArray(
                ((JSONObject) c.expectedRaw()).getJSONArray("normal_vol"));
        final double[] actual = new double[strikes.length];
        for (int i = 0; i < strikes.length; ++i) {
            actual[i] = m.normalVolatility(strikes[i]);
        }
        assertVectorClose("normal_gamma1", "normal_vol", expected, actual, 0.0, failures);
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void lognormalVolatility_gammaNot1_runge_kutta_loose() {
        final List<String> failures = new ArrayList<>();
        for (final String name : new String[] {
                "lognormal_gamma075", "lognormal_gamma125", "lognormal_beta1_gamma05"}) {
            final Case c = REF.getCase(name);
            final JSONObject in = c.inputs();
            final ZabrModel m = makeModel(in);
            final double[] strikes = toDoubleArrayInputs(in, "strikes");
            final double[] expected = toDoubleArray(
                    ((JSONObject) c.expectedRaw()).getJSONArray("lognormal_vol"));
            final double[] actual = new double[strikes.length];
            for (int i = 0; i < strikes.length; ++i) {
                actual[i] = m.lognormalVolatility(strikes[i]);
            }
            assertVectorClose(name, "lognormal_vol", expected, actual, 0.0, failures);
        }
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void normalVolatility_gammaNot1_runge_kutta_loose() {
        final List<String> failures = new ArrayList<>();
        for (final String name : new String[] {"normal_gamma075", "normal_gamma05"}) {
            final Case c = REF.getCase(name);
            final JSONObject in = c.inputs();
            final ZabrModel m = makeModel(in);
            final double[] strikes = toDoubleArrayInputs(in, "strikes");
            final double[] expected = toDoubleArray(
                    ((JSONObject) c.expectedRaw()).getJSONArray("normal_vol"));
            final double[] actual = new double[strikes.length];
            for (int i = 0; i < strikes.length; ++i) {
                actual[i] = m.normalVolatility(strikes[i]);
            }
            assertVectorClose(name, "normal_vol", expected, actual, 0.0, failures);
        }
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void localVolatility_allCases_loose() {
        final List<String> failures = new ArrayList<>();
        for (final String name : new String[] {"local_gamma1", "local_gamma075"}) {
            final Case c = REF.getCase(name);
            final JSONObject in = c.inputs();
            final ZabrModel m = makeModel(in);
            final double[] strikes = toDoubleArrayInputs(in, "strikes");
            final double[] expected = toDoubleArray(
                    ((JSONObject) c.expectedRaw()).getJSONArray("local_vol"));
            final double[] actual = new double[strikes.length];
            for (int i = 0; i < strikes.length; ++i) {
                actual[i] = m.localVolatility(strikes[i]);
            }
            assertVectorClose(name, "local_vol", expected, actual, 0.0, failures);
        }
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    @Test
    public void fdPrice_gamma1_dupire_fd_loose() {
        final List<String> failures = new ArrayList<>();
        final Case c = REF.getCase("fd_price_gamma1");
        final JSONObject in = c.inputs();
        final ZabrModel m = makeModel(in);
        final double[] strikes = toDoubleArrayInputs(in, "strikes");
        final double[] expected = toDoubleArray(
                ((JSONObject) c.expectedRaw()).getJSONArray("fd_price"));
        final double[] actual = new double[strikes.length];
        for (int i = 0; i < strikes.length; ++i) {
            actual[i] = m.fdPrice(strikes[i]);
        }
        assertVectorClose("fd_price_gamma1", "fd_price", expected, actual, 0.0, failures);
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /** Cross-validation of {@link ZabrModel#fullFdPrice(double)} against C++. */
    @Test
    public void fullFdPrice_gamma1_full_fd_loose() {
        final List<String> failures = new ArrayList<>();
        for (final String name : new String[] {
                "full_fd_price_gamma1", "full_fd_price_gamma075"}) {
            final Case c = REF.getCase(name);
            final JSONObject in = c.inputs();
            final ZabrModel m = makeModel(in);
            final double[] strikes = toDoubleArrayInputs(in, "strikes");
            final double[] expected = toDoubleArray(
                    ((JSONObject) c.expectedRaw()).getJSONArray("full_fd_price"));
            final double[] actual = new double[strikes.length];
            for (int i = 0; i < strikes.length; ++i) {
                actual[i] = m.fullFdPrice(strikes[i]);
            }
            assertVectorClose(name, "full_fd_price", expected, actual, FULL_GRID, failures);
        }
        assertTrue("Failures:\n" + String.join("\n", failures), failures.isEmpty());
    }
}
