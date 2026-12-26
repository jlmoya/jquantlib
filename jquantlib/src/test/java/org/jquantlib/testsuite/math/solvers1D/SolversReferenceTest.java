/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.solvers1D;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.math.AbstractSolver1D;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.SecondDerivative;
import org.jquantlib.math.solvers1D.Bisection;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.solvers1D.FalsePosition;
import org.jquantlib.math.solvers1D.FiniteDifferenceNewtonSafe;
import org.jquantlib.math.solvers1D.Halley;
import org.jquantlib.math.solvers1D.Newton;
import org.jquantlib.math.solvers1D.NewtonSafe;
import org.jquantlib.math.solvers1D.Ridder;
import org.jquantlib.math.solvers1D.Secant;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Roots and evaluations of every 1-D solver against C++. Reference:
 * {@code migration-harness/cpp/probes/math/solvers1d/solvers_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class SolversReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/solvers1d/solvers");

    private final String name;

    public SolversReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONArray results = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("results");
        final List<String> failures = new ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            final JSONObject cpp = results.getJSONObject(i);
            final Parabola f = new Parabola(in.getDouble("scale"), in.getDouble("root"), in.getDouble("other"));
            double root = Double.NaN;
            try {
                root = solve(name.substring(0, name.indexOf('/')), f, in, cpp);
            } catch (final RuntimeException e) {
                if (!e.getMessage().equals(cpp.optString("message"))) {
                    failures.add(e + ", C++ " + cpp);
                }
            }
            if (cpp.getBoolean("error") ? !Double.isNaN(root) : !Tolerance.tight(root, cpp.getDouble("root"))) {
                failures.add("root " + root + ", C++ " + cpp);
            } else if (f.evaluations != cpp.getInt("evaluations") || !Tolerance.tight(f.last, cpp.getDouble("last"))) {
                failures.add(f.evaluations + " evaluations, the last at " + f.last + ", C++ " + cpp);
            }
        }
        assertTrue(failures.size() + " differences: " + failures, failures.isEmpty());
    }

    private static double solve(final String solver, final Parabola f, final JSONObject in, final JSONObject cpp) {
        return switch (solver) {
            case "Bisection" -> solve(new Bisection(), f, in, cpp);
            case "Brent" -> solve(new Brent(), f, in, cpp);
            case "FalsePosition" -> solve(new FalsePosition(), f, in, cpp);
            case "FiniteDifferenceNewtonSafe" -> solve(new FiniteDifferenceNewtonSafe(), f, in, cpp);
            case "Halley" -> solve(new Halley(), f, in, cpp);
            case "Newton" -> solve(new Newton(), f, in, cpp);
            case "NewtonSafe" -> solve(new NewtonSafe(), f, in, cpp);
            case "Ridder" -> solve(new Ridder(), f, in, cpp);
            case "Secant" -> solve(new Secant(), f, in, cpp);
            default -> throw new AssertionError("unknown solver " + solver);
        };
    }

    private static <F extends Ops.DoubleOp> double solve(final AbstractSolver1D<F> solver, final F f,
            final JSONObject in, final JSONObject cpp) {
        solver.setMaxEvaluations(in.getInt("max_evaluations"));
        final double accuracy = cpp.getDouble("accuracy");
        final double guess = cpp.getDouble("guess");
        return cpp.getBoolean("bracketed")
                ? solver.solve(f, accuracy, guess, in.getDouble("x_min"), in.getDouble("x_max"))
                : solver.solve(f, accuracy, guess, in.getDouble("step"));
    }

    /** {@code scale (x - root) (x + other)}, which counts its evaluations. */
    private static final class Parabola implements SecondDerivative {

        private final double scale;
        private final double root;
        private final double other;
        private int evaluations;
        private double last;

        private Parabola(final double scale, final double root, final double other) {
            this.scale = scale;
            this.root = root;
            this.other = other;
        }

        @Override
        public double op(final double x) {
            evaluations++;
            last = x;
            return scale * ((x - root) * (x + other));
        }

        @Override
        public double derivative(final double x) {
            return scale * ((x - root) + (x + other));
        }

        @Override
        public double secondDerivative(final double x) {
            return scale * 2.0;
        }
    }
}
