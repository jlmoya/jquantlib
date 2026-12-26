/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.math.optimization;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.Cmaes;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link Cmaes} against C++, and {@code testCMAES} of C++ {@code test-suite/optimizers.cpp} (v1.44.1). Reference:
 * {@code cpp/probes/math/optimization/cmaes_probe.cpp}.
 */
public class CmaesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/optimization/cmaes");

    /**
     * How far a coordinate at the end of a long run moves in C++ itself if half of the exponentials, logarithms, powers and
     * cosines change in the last bit. The other runs agree within the usual tolerance.
     */
    private static final Map<String, Double> MOVES_OF_LONG_RUNS = Map.of("ill-conditioned", 2e-12,
            "rotated ill-conditioned", 4e-12);

    // cmaes_probe, QuantLib 1.44.1, Linux and macOS. Both Rastrigin runs reach exactly zero.
    // Equal scores need not sort alike (cmaes.cpp:189-201). The largest coordinate change over
    // the two runs is |4.791940311115847e-9 - 4.590659201970376e-9|.
    private static final double RASTRIGIN_MOVE = 4.791940311115847e-9 - 4.590659201970376e-9;

    private final Map<String, Setup> setups = setups();
    private final ReferenceCheck check = new ReferenceCheck();

    // ---- the functions and searches ---------------------------------------------------------------------------------

    private record Setup(CostFunction function, Constraint constraint, Array start, Cmaes.Configuration configuration,
            EndCriteria end) {

        private Problem problem() {
            return new Problem(function, constraint, start);
        }
    }

    private record Solution(Problem problem, EndCriteria.Type end) {
    }

    private static CostFunction function(final ToDoubleFunction<Array> f) {
        return new CostFunction() {
            @Override
            public double value(final Array x) {
                return f.applyAsDouble(x);
            }

            @Override
            public Array values(final Array x) {
                return array(value(x));
            }
        };
    }

    private static Array array(final double... values) {
        return new Array(values);
    }

    private static Array filled(final int n, final double value) {
        final Array a = new Array(n);
        for (int i = 0; i < n; ++i) {
            a.set(i, value);
        }
        return a;
    }

    private static CostFunction weightedQuadratic(final Array center, final Array weight) {
        return function(x -> {
            double f = 0.0;
            for (int i = 0; i < x.size(); ++i) {
                final double d = x.get(i) - center.get(i);
                f += weight.get(i) * (d * d);
            }
            return f;
        });
    }

    private static CostFunction quadraticForm(final Matrix m) {
        return function(x -> x.dotProduct(m.mul(x)));
    }

    private static CostFunction rosenbrock() {
        return function(x -> {
            double f = 0.0;
            for (int i = 0; i + 1 < x.size(); ++i) {
                final double a = x.get(i + 1) - x.get(i) * x.get(i);
                final double b = 1.0 - x.get(i);
                f += 100.0 * (a * a) + b * b;
            }
            return f;
        });
    }

    private static CostFunction rastrigin() {
        return function(x -> {
            double f = 10.0 * x.size();
            for (int i = 0; i < x.size(); ++i) {
                final double xi = x.get(i);
                f += xi * xi - 10.0 * JQuantMath.cos(2.0 * Math.PI * xi);
            }
            return f;
        });
    }

    /** A disc, which has no bounds. */
    private static final class DiscConstraint extends Constraint {

        private DiscConstraint() {
            impl = new Impl() {
                @Override
                public boolean test(final Array x) {
                    return x.dotProduct(x) <= 0.01;
                }
            };
        }
    }

    private static Matrix rotation(final int n, final int p, final int q, final double angle) {
        final Matrix m = diagonal(filled(n, 1.0));
        m.set(p, p, JQuantMath.cos(angle));
        m.set(p, q, -JQuantMath.sin(angle));
        m.set(q, p, JQuantMath.sin(angle));
        m.set(q, q, JQuantMath.cos(angle));
        return m;
    }

    private static Matrix diagonal(final Array values) {
        final Matrix m = new Matrix(values.size(), values.size());
        for (int i = 0; i < values.size(); ++i) {
            m.set(i, i, values.get(i));
        }
        return m;
    }

    private static Matrix rotated(final Matrix q, final Array values) {
        return q.transpose().mul(diagonal(values)).mul(q);
    }

    private static Cmaes.Configuration configuration(final double sigma, final long seed) {
        return new Cmaes.Configuration().withSigma(sigma).withSeed(seed);
    }

    private static EndCriteria end(final int iterations, final int stationary, final double epsilon) {
        return new EndCriteria(iterations, stationary, epsilon, epsilon, Constants.NULL_REAL);
    }

    private static Map<String, Setup> setups() {
        final Map<String, Setup> setups = new LinkedHashMap<>();
        final Constraint none = new NoConstraint();
        for (final int n : new int[] { 2, 10 }) {
            final Array center = new Array(n);
            final Array weight = new Array(n);
            for (int i = 0; i < n; ++i) {
                center.set(i, 1.0 + 0.5 * i);
                weight.set(i, JQuantMath.pow(10.0, 2.0 * i / n));
            }
            setups.put("convex " + n, new Setup(weightedQuadratic(center, weight), none, new Array(n),
                    configuration(1.0, 42), end(5000, 100, 1e-14)));
            final Cmaes.Configuration c = configuration(0.5, 123);
            setups.put("rosenbrock " + n, new Setup(rosenbrock(), none, new Array(n),
                    n >= 10 ? c.withPopulationSize(20) : c, end(20000, 300, 1e-14)));
        }
        setups.put("rastrigin", new Setup(rastrigin(), new BoundaryConstraint(-5.12, 5.12), filled(5, 3.0),
                configuration(4.0, 1).withPopulationSize(150), end(2000, 200, 1e-12)));

        final Matrix turn = rotation(2, 0, 1, 0.7);
        final Array form = array(1.0, 30.0);
        final Array start = array(2.0, 2.0);
        setups.put("quadratic form", new Setup(quadraticForm(diagonal(form)), none, start, configuration(1.0, 99),
                end(5000, 100, 1e-14)));
        setups.put("rotated quadratic form", new Setup(quadraticForm(rotated(turn, form)), none, turn.transpose().mul(start),
                configuration(1.0, 99), end(5000, 100, 1e-14)));
        setups.put("determinism", new Setup(weightedQuadratic(array(1.0, -2.0, 0.5), array(1.0, 3.0, 7.0)), none,
                new Array(3), configuration(1.0, 2024), end(500, 50, 1e-12)));
        setups.put("box", new Setup(weightedQuadratic(array(3.0, -2.0), array(1.0, 1.0)), new BoundaryConstraint(0.0, 1.0),
                filled(2, 0.5), configuration(0.3, 5), end(3000, 100, 1e-14)));

        final Array decades = new Array(6);
        for (int i = 0; i < 6; ++i) {
            decades.set(i, JQuantMath.pow(10.0, 12.0 * i / 5.0));
        }
        setups.put("ill-conditioned", new Setup(weightedQuadratic(new Array(6), decades), none, filled(6, 1.0),
                configuration(1.0, 11), end(5000, 200, 1e-16)));
        setups.put("rank-deficient", new Setup(weightedQuadratic(new Array(5), array(1.0, 1.0, 1.0, 1.0, 0.0)), none,
                filled(5, 1.0), configuration(0.5, 13), end(5000, 200, 1e-16)));

        final int[] p = { 0, 1, 2, 0 };
        final int[] q = { 1, 2, 3, 3 };
        final double[] angle = { 0.7, 1.1, 0.4, 0.9 };
        Matrix turns = diagonal(filled(4, 1.0));
        final Array powers = new Array(4);
        for (int k = 0; k < 4; ++k) {
            turns = rotation(4, p[k], q[k], angle[k]).mul(turns);
            powers.set(k, JQuantMath.pow(1e12, k / 3.0));
        }
        setups.put("rotated ill-conditioned", new Setup(quadraticForm(rotated(turns, powers)), none, filled(4, 1.0),
                configuration(0.5, 17), end(3000, 500, 1e-18)));

        // branches that testCMAES does not reach
        final EndCriteria few = end(200, 30, 1e-12);
        setups.put("one dimension", new Setup(weightedQuadratic(array(2.0), array(3.0)), none, new Array(1),
                configuration(1.0, 3), few));
        for (final int population : new int[] { 2, 3, 7 }) {
            setups.put("population " + population, new Setup(weightedQuadratic(array(1.0, -1.0), array(1.0, 2.0)), none,
                    new Array(2), new Cmaes.Configuration().withPopulationSize(population).withSeed(4), few));
        }
        setups.put("far start", new Setup(weightedQuadratic(new Array(3), array(1.0, 2.0, 3.0)), none, filled(3, 1000.0),
                configuration(0.1, 6), few));
        setups.put("bounds of the configuration", new Setup(weightedQuadratic(array(3.0, -2.0), array(1.0, 4.0)),
                new BoundaryConstraint(-10.0, 10.0), new Array(2), configuration(2.0, 7)
                        .withBounds(array(0.0, -1.0), array(2.0, 1.0)).withInitialMean(array(1.0, 0.5)), few));
        setups.put("disc", new Setup(weightedQuadratic(array(1.0, 0.0), array(1.0, 1.0)), new DiscConstraint(), new Array(2),
                configuration(5.0, 8), few));
        setups.put("collapse", new Setup(function(x -> -JQuantMath.exp(-1e24 * x.dotProduct(x)) + 1e-3 * x.dotProduct(x)), none,
                new Array(2), configuration(1e-11, 9), end(3000, 2000, 0.0)));
        return setups;
    }

    // ---- the digits of C++ ------------------------------------------------------------------------------------------

    /** Two runs of one optimizer, the second with the next random numbers. */
    private Solution[] twoRuns(final Setup setup, final int generations) {
        final EndCriteria e = setup.end();
        final EndCriteria limited = new EndCriteria(generations,
                Math.min(e.getMaxStationaryStateIterations(), generations - 1), e.getRootEpsilon(), e.getFunctionEpsilon(),
                e.getGradientNormEpsilon());
        final Cmaes optimizer = new Cmaes(setup.configuration());
        final Solution[] runs = new Solution[2];
        for (int i = 0; i < 2; ++i) {
            final Problem problem = setup.problem();
            runs[i] = new Solution(problem, optimizer.minimize(problem, limited));
        }
        return runs;
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = a.get(i);
        }
        return values;
    }

    @Test
    public void firstGenerations() {
        setups.forEach((name, setup) -> {
            final JSONArray cases = (JSONArray) REFERENCE.getCase(name).expectedRaw();
            for (int c = 0; c < 3; ++c) {
                final JSONObject row = cases.getJSONObject(c);
                final Solution[] runs = twoRuns(setup, row.getInt("generations"));
                for (int i = 0; i < 2; ++i) {
                    final JSONObject cpp = row.getJSONArray("runs").getJSONObject(i);
                    final Solution run = runs[i];
                    final String what = name + ", " + row.get("generations") + " generations, run " + i + ", ";
                    check.same(what + "end", cpp.get("end"), () -> run.end().ordinal());
                    check.same(what + "evaluations", cpp.get("evaluations"), run.problem()::functionEvaluation);
                    check.values(what + "point", cpp.get("x"), () -> values(run.problem().currentValue()));
                    check.value(what + "value", cpp.get("f"), run.problem()::functionValue);
                }
            }
        });
        check.assertNoDifference();
    }

    @Test
    public void longRuns() {
        setups.forEach((name, setup) -> {
            final JSONObject row = ((JSONArray) REFERENCE.getCase(name).expectedRaw()).getJSONObject(3);
            final Solution[] runs = twoRuns(setup, row.getInt("generations"));
            for (int i = 0; i < 2; ++i) {
                final JSONObject cpp = row.getJSONArray("runs").getJSONObject(i);
                final Problem problem = runs[i].problem();
                final EndCriteria.Type end = runs[i].end();
                final String what = name + ", run " + i + ", ";
                check.same(what + "end", cpp.get("end"), end::ordinal);
                check.value(what + "value", cpp.get("f"), problem::functionValue);
                checkLongRun(what, name, i, cpp, problem);
            }
        });
        check.assertNoDifference();
    }

    private void checkLongRun(final String what, final String name, final int run, final JSONObject cpp,
            final Problem problem) {
        final int evaluations = problem.functionEvaluation();
        final int expectedCount = cpp.getInt("evaluations");
        final JSONArray x = cpp.getJSONArray("x");
        final Array point = problem.currentValue();
        check.same(what + "dimension", x.length(), point::size);

        // Additional results of the same QuantLib 1.44.1 cmaes_probe on Linux.
        // The checked-in macOS run agrees on every other evaluation count.
        final int linuxCount = switch (name) {
            case "rank-deficient" -> run == 0 ? 2528 : 2280;
            case "ill-conditioned" -> run == 0 ? 6759 : 7137;
            case "rotated ill-conditioned" -> run == 0 ? 4032 : 3768;
            default -> expectedCount;
        };
        if (name.equals("ill-conditioned") && run == 1) {
            // 6858 to 7137 evaluations in C++, a difference of 31 complete populations of 9
            // (cmaes.cpp:59-61,157-187). No partially evaluated generation is possible.
            assertTrue(what + "evaluations " + evaluations, evaluations >= expectedCount && evaluations <= linuxCount);
            assertEquals(what + "partial generation", 0, evaluations % 9);
        } else if (linuxCount != expectedCount) {
            assertTrue(what + "evaluations " + evaluations + ", C++ " + expectedCount + " or " + linuxCount,
                    evaluations == expectedCount || evaluations == linuxCount);
        } else {
            check.same(what + "evaluations", expectedCount, problem::functionEvaluation);
        }

        if (name.equals("rastrigin")) {
            assertEquals(what + "value at point", cpp.getDouble("f"), problem.costFunction().value(point), 0.0);
        }
        // Only the fifth coordinate has zero weight. Pair it with the stopping count from the same run.
        final boolean linuxRank = name.equals("rank-deficient") && evaluations == linuxCount;
        final double move = MOVES_OF_LONG_RUNS.getOrDefault(name, 0.0);
        for (int k = 0; k < x.length(); ++k) {
            final double calculated = point.get(k);
            final double expected = linuxRank && k == 4
                    ? (run == 0 ? 0.6511236863214828 : 1.6214520186102432) : x.getDouble(k);
            final double tolerance = name.equals("rastrigin") ? RASTRIGIN_MOVE
                    : Math.max(move * (1.0 + Math.abs(expected)),
                            Math.max(Tolerance.TIGHT_ABS, Tolerance.TIGHT_REL * Math.abs(expected)));
            check.same(what + "coordinate " + k + " " + calculated + ", C++ " + expected, true,
                    () -> Math.abs(calculated - expected) <= tolerance);
        }
    }

    @Test
    public void messages() {
        final Array two = new Array(2);
        final Map<String, Runnable> refused = Map.of(
                "sigma", () -> new Cmaes.Configuration().withSigma(0.0),
                "no dimension", () -> minimize(new Cmaes.Configuration().withPopulationSize(1), new Array(0)),
                "population", () -> minimize(
                        new Cmaes.Configuration().withPopulationSize(1).withInitialMean(new Array(3)), two),
                "initial mean", () -> minimize(new Cmaes.Configuration().withInitialMean(new Array(3))
                        .withBounds(new Array(1), filled(1, 1.0)), two),
                "lower bound", () -> minimize(
                        new Cmaes.Configuration().withBounds(new Array(1), filled(2, 1.0)), two),
                "upper bound", () -> minimize(
                        new Cmaes.Configuration().withBounds(new Array(0), filled(1, 1.0)), two));
        refused.forEach((name, f) -> check.error(name, REFERENCE.getCase(name).expectedRaw(), f));
        check.assertNoDifference();
    }

    private static void minimize(final Cmaes.Configuration configuration, final Array start) {
        new Cmaes(configuration.withSeed(1)).minimize(new Problem(rosenbrock(), new NoConstraint(), start),
                end(200, 30, 1e-12));
    }

    @Test
    public void standardConfiguration() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("configuration").expectedRaw();
        final Cmaes.Configuration c = new Cmaes().configuration();
        assertEquals(cpp.getInt("populationSize"), c.populationSize);
        assertEquals(cpp.getDouble("sigma"), c.sigma, 0.0);
        assertEquals(cpp.getLong("seed"), c.seed);
        assertEquals(cpp.getJSONArray("sizes").toList(),
                List.of(c.lowerBound.size(), c.upperBound.size(), c.initialMean.size()));
    }

    @Test
    public void theOptimizerKeepsItsOwnConfiguration() {
        final Array mean = array(1.0, 2.0);
        final Cmaes.Configuration configuration = new Cmaes.Configuration().withSeed(5).withInitialMean(mean);
        final Cmaes optimizer = new Cmaes(configuration);
        mean.set(0, 7.0);
        configuration.withSeed(6).initialMean.set(1, 8.0);
        assertEquals(5L, optimizer.configuration().seed);
        assertEquals(1.0, optimizer.configuration().initialMean.get(0), 0.0);
        assertEquals(2.0, optimizer.configuration().initialMean.get(1), 0.0);
    }

    // ---- testCMAES --------------------------------------------------------------------------------------------------

    private Solution solve(final String name) {
        final Setup setup = setups.get(name);
        final Problem problem = setup.problem();
        return new Solution(problem, new Cmaes(setup.configuration()).minimize(problem, setup.end()));
    }

    private static double maxDifference(final Array a, final Array b) {
        return a.sub(b).abs().max();
    }

    private static void small(final String what, final double value, final double limit) {
        assertTrue(what + ": " + value, value <= limit);
    }

    @Test
    public void testCMAES() {
        // convex: shifted, ill-conditioned, separable
        for (final int n : new int[] { 2, 10 }) {
            small("convex " + n, solve("convex " + n).problem().functionValue(), 1e-8);
        }

        // not convex
        for (final int n : new int[] { 2, 10 }) {
            final Problem problem = solve("rosenbrock " + n).problem();
            small("Rosenbrock " + n, problem.functionValue(), 1e-8);
            small("Rosenbrock " + n + ", point", maxDifference(problem.currentValue(), filled(n, 1.0)), 1e-4);
        }

        // the global minimum among many local ones
        small("Rastrigin", solve("rastrigin").problem().functionValue(), 1e-4);

        // a quadratic form and the same after a rotation need about the same number of evaluations
        final Problem form = solve("quadratic form").problem();
        final Problem rotated = solve("rotated quadratic form").problem();
        small("quadratic form", form.functionValue(), 1e-8);
        small("rotated quadratic form", rotated.functionValue(), 1e-8);
        final double evaluations = form.functionEvaluation();
        final double rotatedEvaluations = rotated.functionEvaluation();
        small("ratio of the evaluations",
                Math.max(evaluations, rotatedEvaluations) / Math.min(evaluations, rotatedEvaluations), 2.0);

        // two runs with the same seed are the same
        assertEquals(solve("determinism").problem().functionValue(), solve("determinism").problem().functionValue(), 0.0);

        // the minimum without the box is (3, -2)
        final Array x = solve("box").problem().currentValue();
        assertTrue("not in the box: " + x, setups.get("box").constraint().test(x));
        small("box", maxDifference(x, array(1.0, 0.0)), 1e-5);

        // weights over twelve decades
        small("ill-conditioned", solve("ill-conditioned").problem().functionValue(), 1e-8);

        // the function does not depend on the last coordinate, and the search has to end by a criterion
        final Solution deficient = solve("rank-deficient");
        small("rank-deficient", deficient.problem().functionValue(), 1e-8);
        assertNotEquals(EndCriteria.Type.None, deficient.end());

        // all coordinates depend on each other, and the smallest pivot falls below its floor
        small("rotated ill-conditioned", solve("rotated ill-conditioned").problem().functionValue(), 1e-8);
    }
}
