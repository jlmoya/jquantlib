/*
 Copyright (C) 2026 JQuantLib migration contributors.

 Cross-validation of the GaussHermiteIntegration family port against
 C++ QuantLib v1.42.1 reference values produced by the
 gauss_hermite_integration_probe. See phase2j.5 Track C.1 design notes.
 */
package org.jquantlib.testsuite.math.integrals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.GaussHermiteIntegration;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

/** Nodes, weights and integrals of Gauss-Hermite integration against C++, see gauss_hermite_integration_probe. */
public class GaussHermiteIntegrationTest {

    @Test
    public void crossValidateAllCases() {
        final ReferenceReader reader = ReferenceReader.load("math/integrals/gauss_hermite_integration");
        final List<String> failures = new ArrayList<>();

        // --- node/weight tables ---
        checkNodesWeights(reader, "nodes_weights_n4",        4,  0.0, failures);
        checkNodesWeights(reader, "nodes_weights_n8",        8,  0.0, failures);
        checkNodesWeights(reader, "nodes_weights_n16",       16, 0.0, failures);
        checkNodesWeights(reader, "nodes_weights_n32",       32, 0.0, failures);
        checkNodesWeights(reader, "nodes_weights_n64",       64, 0.0, failures);
        checkNodesWeights(reader, "nodes_weights_mu05_n16",  16, 0.5, failures);

        // --- reference integrals at n=16, mu=0 ---
        {
            final Case c = reader.getCase("reference_integrals_n16");
            final JSONObject exp = (JSONObject) c.expectedRaw();
            final JSONArray integrals = exp.getJSONArray("integrals");
            final GaussHermiteIntegration q = new GaussHermiteIntegration(16, 0.0);
            for (int i = 0; i < integrals.length(); i++) {
                final JSONObject item = integrals.getJSONObject(i);
                final String name = item.getString("name");
                final double expected = item.getDouble("value");
                final double got;
                switch (name) {
                    case "const_one": got = q.op(constOne()); break;
                    case "x":         got = q.op(identity()); break;
                    case "x_squared": got = q.op(squared());  break;
                    case "cos":       got = q.op(cos());      break;
                    default: throw new IllegalArgumentException("unknown integrand " + name);
                }
                if (!Tolerance.tight(got, expected)) {
                    failures.add("reference_integrals_n16/" + name
                            + ": expected=" + expected + " got=" + got
                            + " diff=" + Math.abs(got - expected));
                }
            }
        }

        // --- exact-degree-7 polynomial at n=4 (must be Gauss-exact) ---
        checkPoly(reader, "poly7_n4",  4,  failures);

        if (!failures.isEmpty()) {
            final StringBuilder sb = new StringBuilder();
            sb.append(failures.size()).append(" GaussHermiteIntegration cross-validation failure(s):\n");
            for (final String f : failures) sb.append("  - ").append(f).append('\n');
            assertTrue(sb.toString(), false);
        }
    }

    private static void checkNodesWeights(final ReferenceReader reader,
                                          final String caseName,
                                          final int n,
                                          final double mu,
                                          final List<String> failures) {
        final Case c = reader.getCase(caseName);
        final JSONObject exp = (JSONObject) c.expectedRaw();
        final JSONArray nodes = exp.getJSONArray("nodes");
        final JSONArray weights = exp.getJSONArray("weights");
        final GaussHermiteIntegration q = new GaussHermiteIntegration(n, mu);
        for (int i = 0; i < q.order(); i++) {
            final double xCpp = nodes.getDouble(i);
            final double wCpp = weights.getDouble(i);
            if (!Tolerance.tight(q.x(i), xCpp)) {
                failures.add(caseName + "/node[" + i + "]: java=" + q.x(i) + " cpp=" + xCpp
                        + " diff=" + Math.abs(q.x(i) - xCpp));
            }
            if (!Tolerance.tight(q.weight(i), wCpp)) {
                failures.add(caseName + "/weight[" + i + "]: java=" + q.weight(i) + " cpp=" + wCpp
                        + " diff=" + Math.abs(q.weight(i) - wCpp));
            }
        }
    }

    private static void checkPoly(final ReferenceReader reader,
                                  final String caseName,
                                  final int n,
                                  final List<String> failures) {
        final Case c = reader.getCase(caseName);
        final JSONObject exp = (JSONObject) c.expectedRaw();
        final double expected = exp.getDouble("value");
        final GaussHermiteIntegration q = new GaussHermiteIntegration(n, 0.0);
        final double got = q.op(poly7());
        if (!Tolerance.tight(got, expected)) {
            failures.add(caseName + ": expected=" + expected + " got=" + got
                    + " diff=" + Math.abs(got - expected));
        }
    }

    // --- integrands (use JQuantMath for transcendentals to match C++ closely) ---
    private static Ops.DoubleOp constOne() {
        return new Ops.DoubleOp() { @Override public double op(final double x) { return 1.0; } };
    }
    private static Ops.DoubleOp identity() {
        return new Ops.DoubleOp() { @Override public double op(final double x) { return x; } };
    }
    private static Ops.DoubleOp squared() {
        return new Ops.DoubleOp() { @Override public double op(final double x) { return x * x; } };
    }
    private static Ops.DoubleOp cos() {
        return new Ops.DoubleOp() { @Override public double op(final double x) { return JQuantMath.cos(x); } };
    }
    private static Ops.DoubleOp poly7() {
        // Matches the probe: 1 + 2x + 3x^2 - 0.5 x^3 + 0.25 x^4 - 0.1 x^5 + 0.05 x^6 + 0.02 x^7
        return new Ops.DoubleOp() {
            @Override
            public double op(final double x) {
                return 1.0 + 2.0 * x + 3.0 * x * x - 0.5 * x * x * x + 0.25 * x * x * x * x
                        - 0.1 * x * x * x * x * x + 0.05 * x * x * x * x * x * x
                        + 0.02 * x * x * x * x * x * x * x;
            }
        };
    }
}
