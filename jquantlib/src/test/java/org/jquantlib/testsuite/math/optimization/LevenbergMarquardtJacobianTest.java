/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.optimization;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Levenberg-Marquardt with forward differences, with the cost function's default Jacobian and with an analytic one, against
 * C++. Reference: {@code migration-harness/cpp/probes/math/optimization/lm_jacobian_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class LevenbergMarquardtJacobianTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/optimization/lm_jacobian");

    private final String name;

    public LevenbergMarquardtJacobianTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    /** The residuals of the probe, with their exact derivatives. Counts the calls it gets. */
    private static final class Residuals extends CostFunction {
        private final String f;
        private final boolean analytic;
        private int valueCalls;
        private int jacobianCalls;

        private Residuals(final String f, final boolean analytic) {
            this.f = f;
            this.analytic = analytic;
        }

        @Override
        public Array values(final Array x) {
            valueCalls++;
            final double x0 = x.get(0);
            final double x1 = x.get(1);
            if (f.equals("rosenbrock")) {
                return new Array(new double[] {10.0 * (x1 - x0 * x0), 1.0 - x0});
            }
            if (f.equals("powell")) {
                final double x2 = x.get(2);
                final double x3 = x.get(3);
                return new Array(new double[] {x0 + 10.0 * x1, Math.sqrt(5.0) * (x2 - x3),
                        (x1 - 2.0 * x2) * (x1 - 2.0 * x2), Math.sqrt(10.0) * (x0 - x3) * (x0 - x3)});
            }
            final Array r = new Array(8);
            for (int i = 0; i < r.size(); i++) {
                final double t = 0.5 * (i + 1);
                final double noise = 0.01 * (i % 3 - 1.0);
                r.set(i, f.equals("rational")
                        ? x0 / (1.0 + x1 * t) - (3.0 / (1.0 + 0.7 * t) + noise)
                        : x0 * t + Math.sqrt(x1) - (0.3 * t + 0.1 + noise));
            }
            return r;
        }

        @Override
        public void jacobian(final Matrix jac, final Array x) {
            jacobianCalls++;
            if (!analytic) {
                super.jacobian(jac, x);
                return;
            }
            final double x0 = x.get(0);
            final double x1 = x.get(1);
            jac.fill(0.0);
            if (f.equals("rosenbrock")) {
                jac.set(0, 0, -20.0 * x0);
                jac.set(0, 1, 10.0);
                jac.set(1, 0, -1.0);
            } else if (f.equals("powell")) {
                final double x2 = x.get(2);
                final double x3 = x.get(3);
                jac.set(0, 0, 1.0);
                jac.set(0, 1, 10.0);
                jac.set(1, 2, Math.sqrt(5.0));
                jac.set(1, 3, -Math.sqrt(5.0));
                jac.set(2, 1, 2.0 * (x1 - 2.0 * x2));
                jac.set(2, 2, -4.0 * (x1 - 2.0 * x2));
                jac.set(3, 0, 2.0 * Math.sqrt(10.0) * (x0 - x3));
                jac.set(3, 3, -2.0 * Math.sqrt(10.0) * (x0 - x3));
            } else {
                for (int i = 0; i < jac.rows(); i++) {
                    final double t = 0.5 * (i + 1);
                    final boolean rational = f.equals("rational");
                    jac.set(i, 0, rational ? 1.0 / (1.0 + x1 * t) : t);
                    jac.set(i, 1, rational ? -x0 * t / ((1.0 + x1 * t) * (1.0 + x1 * t)) : 0.5 / Math.sqrt(x1));
                }
            }
        }
    }

    private static Array array(final JSONArray a) {
        final Array r = new Array(a.length());
        for (int i = 0; i < a.length(); i++) {
            r.set(i, a.getDouble(i));
        }
        return r;
    }

    private static void assertClose(final String what, final double expected, final double actual) {
        assertTrue(what + ": C++ " + expected + ", Java " + actual, Tolerance.tight(actual, expected));
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final String jacobian = in.getString("jacobian");
        final Residuals f = new Residuals(in.getString("function"), jacobian.equals("analytic"));
        final Array start = array(in.getJSONArray("start"));

        if (name.startsWith("jacobian/")) {
            final Array values = array(expected.getJSONArray("values"));
            final Array matrix = array(expected.getJSONArray("matrix"));
            final Matrix jac = new Matrix(values.size(), start.size());
            final Array actual = f.valuesAndJacobian(jac, start);
            for (int i = 0; i < values.size(); i++) {
                assertClose("value " + i, values.get(i), actual.get(i));
                for (int j = 0; j < start.size(); j++) {
                    assertClose("derivative " + i + "," + j, matrix.get(i * start.size() + j), jac.get(i, j));
                }
            }
            return;
        }

        final Problem problem = new Problem(f, in.getBoolean("positive") ? new PositiveConstraint() : new NoConstraint(), start);
        final LevenbergMarquardt lm = new LevenbergMarquardt(1e-8, 1e-10, 1e-10, !jacobian.equals("none"));
        final EndCriteria.Type type = lm.minimize(problem,
                new EndCriteria(in.getInt("max_iterations"), 2, 1e-10, 1e-10, 1e-10));

        assertEquals("evaluations", expected.getInt("evaluations"), problem.functionEvaluation());
        assertEquals("calls to values", expected.getInt("value_calls"), f.valueCalls);
        assertEquals("calls to jacobian", expected.getInt("jacobian_calls"), f.jacobianCalls);
        assertEquals("reason to stop", expected.getInt("type"), type.ordinal());
        final Array x = array(expected.getJSONArray("x"));
        for (int i = 0; i < x.size(); i++) {
            assertClose("x" + i, x.get(i), problem.currentValue().get(i));
        }
        assertClose("value", expected.getDouble("value"), problem.functionValue());
    }
}
