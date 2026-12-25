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
import org.jquantlib.math.optimization.ArmijoLineSearch;
import org.jquantlib.math.optimization.Bfgs;
import org.jquantlib.math.optimization.ConjugateGradient;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.GoldsteinLineSearch;
import org.jquantlib.math.optimization.LineSearch;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.optimization.SteepestDescent;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link ConjugateGradient}, {@link SteepestDescent} and {@link Bfgs} against C++, with both line searches. Reference:
 * {@code migration-harness/cpp/probes/math/optimization/linesearchbased_probe.cpp}.
 * <p>
 * The evaluation counts must match exactly, so the port has to follow the same path as C++ and not only end near it.
 */
@RunWith(Parameterized.class)
public class LineSearchBasedMethodTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/optimization/linesearchbased");

    private final String name;

    public LineSearchBasedMethodTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    /** 1 + x + x^2, with the default central-difference gradient. */
    private static final class Parabola extends CostFunction {
        @Override
        public double value(final Array x) {
            return 1.0 + x.get(0) + x.get(0) * x.get(0);
        }

        @Override
        public Array values(final Array x) {
            return new Array(new double[] { value(x) });
        }
    }

    /** Sum of w[i]*(x[i]-c[i])^2, analytic gradient. */
    private static final class Quadratic extends CostFunction {
        private static final double[] C = { 1.0, -2.0, 3.0 };
        private static final double[] W = { 1.0, 4.0, 0.5 };

        @Override
        public double value(final Array x) {
            double f = 0.0;
            for (int i = 0; i < x.size(); i++) {
                final double d = x.get(i) - C[i];
                f += W[i] * d * d;
            }
            return f;
        }

        @Override
        public Array values(final Array x) {
            return new Array(new double[] { value(x) });
        }

        @Override
        public void gradient(final Array g, final Array x) {
            for (int i = 0; i < x.size(); i++) {
                g.set(i, 2.0 * W[i] * (x.get(i) - C[i]));
            }
        }
    }

    /** Two-dimensional Rosenbrock function, analytic gradient. */
    private static final class Rosenbrock extends CostFunction {
        @Override
        public double value(final Array x) {
            final double a = x.get(1) - x.get(0) * x.get(0);
            final double b = 1.0 - x.get(0);
            return 100.0 * a * a + b * b;
        }

        @Override
        public Array values(final Array x) {
            return new Array(new double[] { value(x) });
        }

        @Override
        public void gradient(final Array g, final Array x) {
            final double a = x.get(1) - x.get(0) * x.get(0);
            g.set(0, -400.0 * x.get(0) * a - 2.0 * (1.0 - x.get(0)));
            g.set(1, 200.0 * a);
        }
    }

    private static OptimizationMethod method(final String method, final String search) {
        final LineSearch lineSearch = switch (search) {
            case "armijo" -> new ArmijoLineSearch();
            case "goldstein" -> new GoldsteinLineSearch();
            case "default" -> null;
            default -> throw new AssertionError(search);
        };
        return switch (method) {
            case "ConjugateGradient" -> new ConjugateGradient(lineSearch);
            case "SteepestDescent" -> new SteepestDescent(lineSearch);
            case "BFGS" -> new Bfgs(lineSearch);
            default -> throw new AssertionError(method);
        };
    }

    private static CostFunction costFunction(final String problem) {
        return switch (problem) {
            case "parabola" -> new Parabola();
            case "quadratic", "quadratic_positive", "quadratic_reused" -> new Quadratic();
            case "rosenbrock", "rosenbrock_short" -> new Rosenbrock();
            default -> throw new AssertionError(problem);
        };
    }

    private static Array array(final JSONArray values) {
        final Array a = new Array(values.length());
        for (int i = 0; i < values.length(); i++) {
            a.set(i, values.getDouble(i));
        }
        return a;
    }

    private static void assertTight(final String what, final double expected, final double actual) {
        assertTrue(what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }

    /** The timeout is there because a method that never checks its end criteria would otherwise hang the suite. */
    @Test(timeout = 30_000)
    public void minimizeMatchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();

        final String problemName = in.getString("problem");
        final OptimizationMethod om = method(in.getString("method"), in.getString("lineSearch"));
        final Constraint constraint =
                problemName.equals("quadratic_positive") ? new PositiveConstraint() : new NoConstraint();
        final EndCriteria ec =
                new EndCriteria(in.getInt("maxIterations"), in.getInt("maxStationary"), 1e-8, 1e-8, 1e-8);

        if (in.has("firstStart")) {
            om.minimize(new Problem(costFunction(problemName), constraint, array(in.getJSONArray("firstStart"))), ec);
        }
        final Problem p = new Problem(costFunction(problemName), constraint, array(in.getJSONArray("start")));
        final EndCriteria.Type type = om.minimize(p, ec);

        assertEquals("end criteria", EndCriteria.Type.values()[expected.getInt("endCriteria")], type);
        assertEquals("function evaluations", expected.getInt("functionEvaluation"), p.functionEvaluation());
        assertEquals("gradient evaluations", expected.getInt("gradientEvaluation"), p.gradientEvaluation());
        assertTight("function value", expected.getDouble("functionValue"), p.functionValue());
        assertTight("gradient norm", expected.getDouble("gradientNormValue"), p.gradientNormValue());
        final JSONArray x = expected.getJSONArray("x");
        assertEquals("dimension", x.length(), p.currentValue().size());
        for (int i = 0; i < x.length(); i++) {
            assertTight("x[" + i + "]", x.getDouble(i), p.currentValue().get(i));
        }
    }
}
