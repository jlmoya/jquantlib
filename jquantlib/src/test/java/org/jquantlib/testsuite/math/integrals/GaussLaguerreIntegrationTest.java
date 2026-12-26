/*
 Copyright (C) 2026 JQuantLib migration contributors.

 Cross-validation of GaussLaguerreIntegration against C++, see gauss_laguerre_integration_probe.
 */
package org.jquantlib.testsuite.math.integrals;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.GaussLaguerreIntegration;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class GaussLaguerreIntegrationTest {

    @Test
    public void nodesAndWeightsMatchCpp() {
        final ReferenceReader reader = ReferenceReader.load("math/integrals/gauss_laguerre_integration");
        int rules = 0;
        for (final String name : reader.caseNames()) {
            if (!name.startsWith("nodes_weights/")) {
                continue;
            }
            rules++;
            final Case c = reader.getCase(name);
            final JSONObject exp = (JSONObject) c.expectedRaw();
            final JSONArray nodes = exp.getJSONArray("nodes");
            final JSONArray weights = exp.getJSONArray("weights");
            final GaussLaguerreIntegration q =
                    new GaussLaguerreIntegration(c.inputs().getInt("order"), c.inputs().getDouble("s"));
            assertEquals(name, nodes.length(), q.order());
            for (int i = 0; i < q.order(); i++) {
                if (!Tolerance.tight(q.x(i), nodes.getDouble(i))) {
                    fail(name + " node[" + i + "]: java=" + q.x(i) + " cpp=" + nodes.getDouble(i));
                }
                if (!Tolerance.tight(q.weight(i), weights.getDouble(i))) {
                    fail(name + " weight[" + i + "]: java=" + q.weight(i) + " cpp=" + weights.getDouble(i));
                }
            }
        }
        assertEquals("rules in the reference", 8, rules);
    }

    @Test
    public void referenceIntegralsMatchCpp() {
        final ReferenceReader reader = ReferenceReader.load("math/integrals/gauss_laguerre_integration");
        final Case c = reader.getCase("reference_integrals_n128");
        final JSONObject exp = (JSONObject) c.expectedRaw();
        final JSONArray integrals = exp.getJSONArray("integrals");
        final GaussLaguerreIntegration q = new GaussLaguerreIntegration(128);
        for (int i = 0; i < integrals.length(); i++) {
            final JSONObject item = integrals.getJSONObject(i);
            final String name = item.getString("name");
            final double expected = item.getDouble("value");
            final double got;
            switch (name) {
                case "const_one":  got = q.op(constOne()); break;
                case "x":          got = q.op(identity());  break;
                case "x_squared":  got = q.op(squared());   break;
                case "cos":        got = q.op(cos());       break;
                default: throw new IllegalArgumentException("unknown integrand " + name);
            }
            if (!Tolerance.tight(got, expected)) {
                fail(name + ": expected=" + expected + " got=" + got
                        + " diff=" + Math.abs(got - expected));
            }
        }
    }

    /**
     * The quadrature returns {@code Σ wᵢ f(xᵢ)}, and its weights already divide by {@code exp(-x)}, so {@code k!} is the integral
     * of {@code x^k exp(-x)}, weight included.
     */
    @Test
    public void derivedOrders144And160ReproduceFactorialMoments() {
        for (int n : new int[] { 144, 160 }) {
            final GaussLaguerreIntegration q = new GaussLaguerreIntegration(n);
            // ∫₀^∞ 1 * e^{-x} dx = 1 = 0!
            final double m0 = q.op(weighted(0));
            // ∫₀^∞ x * e^{-x} dx = 1 = 1!
            final double m1 = q.op(weighted(1));
            // ∫₀^∞ x² * e^{-x} dx = 2 = 2!
            final double m2 = q.op(weighted(2));
            if (Math.abs(m0 - 1.0) > 1e-12) {
                fail("n=" + n + " moment 0: expected 1.0 got " + m0);
            }
            if (Math.abs(m1 - 1.0) > 1e-12) {
                fail("n=" + n + " moment 1: expected 1.0 got " + m1);
            }
            if (Math.abs(m2 - 2.0) > 1e-12) {
                fail("n=" + n + " moment 2: expected 2.0 got " + m2);
            }
        }
    }

    /** {@code f(x) = x^k * exp(-x)} for analytic moment tests. */
    private static Ops.DoubleOp weighted(final int k) {
        return new Ops.DoubleOp() { public double op(double x) {
            return Math.pow(x, k) * Math.exp(-x);
        } };
    }

    /** The limit belongs to the Heston engine, as in C++. */
    @Test
    public void orderGreaterThan192Rejected() {
        try {
            AnalyticHestonEngine.Integration.gaussLaguerre(193);
            fail("expected order > 192 to throw");
        } catch (final LibraryException expected) {
            // ok
        }
    }

    private static Ops.DoubleOp constOne() { return new Ops.DoubleOp() { public double op(double x){ return 1.0; } }; }
    private static Ops.DoubleOp identity() { return new Ops.DoubleOp() { public double op(double x){ return x; } }; }
    private static Ops.DoubleOp squared()  { return new Ops.DoubleOp() { public double op(double x){ return x * x; } }; }
    private static Ops.DoubleOp cos()      { return new Ops.DoubleOp() { public double op(double x){ return JQuantMath.cos(x); } }; }
}
