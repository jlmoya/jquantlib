/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.math;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.jquantlib.experimental.math.ParticleSwarmOptimization;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.Problem;
import org.junit.Test;

/**
 * tests for {@link ParticleSwarmOptimization}.
 *
 * <p>Validates that PSO finds the minimum of simple smooth quadratic
 * functions to a few-percent accuracy. Stochastic optimisation is naturally
 * noisy so tolerances are loose.
 */
public class ParticleSwarmOptimizationTest {

    /** Sphere function f(x) = sum_i (x_i - shift)^2, minimum at x = shift. */
    private static class Sphere extends CostFunction {
        private final double shift_;

        Sphere(final double shift) {
            this.shift_ = shift;
        }

        @Override
        public double value(final Array x) {
            double sum = 0.0;
            for (int i = 0; i < x.size(); ++i) {
                final double d = x.get(i) - shift_;
                sum += d * d;
            }
            return sum;
        }

        @Override
        public Array values(final Array x) {
            final Array v = new Array(x.size());
            for (int i = 0; i < x.size(); ++i) {
                final double d = x.get(i) - shift_;
                v.set(i, d * d);
            }
            return v;
        }
    }

    @Test
    public void testFindsMinimumOfSphere() {
        final Sphere cost = new Sphere(0.0);
        final BoundaryConstraint constraint = new BoundaryConstraint(-5.0, 5.0);
        final Array initial = new Array(2);
        initial.set(0, 3.0);
        initial.set(1, -2.0);
        final Problem problem = new Problem(cost, constraint, initial);
        final EndCriteria endCriteria = new EndCriteria(200, 50, 1.0e-8, 1.0e-8, 1.0e-8);

        final ParticleSwarmOptimization.GlobalTopology topology =
                new ParticleSwarmOptimization.GlobalTopology();
        final ParticleSwarmOptimization.TrivialInertia inertia =
                new ParticleSwarmOptimization.TrivialInertia();
        final ParticleSwarmOptimization pso = new ParticleSwarmOptimization(
                30, topology, inertia, 2.05, 2.05, 12345L);

        final EndCriteria.Type ec = pso.minimize(problem, endCriteria);
        assertNotNull(ec);
        // Either MaxIterations or StationaryPoint is acceptable
        assertTrue(ec == EndCriteria.Type.MaxIterations
                || ec == EndCriteria.Type.StationaryPoint);
        // Function value should be small
        assertTrue("function value " + problem.functionValue(),
                problem.functionValue() < 1.0);
        // Each component should be close to 0
        assertTight("x[0]", 0.0, problem.currentValue().get(0), 0.5);
        assertTight("x[1]", 0.0, problem.currentValue().get(1), 0.5);
    }

    /** End-to-end smoke tests that each newly-ported Inertia/Topology variant drives PSO to a low value. */
    private void runVariant(final ParticleSwarmOptimization.Topology topology,
            final ParticleSwarmOptimization.Inertia inertia, final int M) {
        final Sphere cost = new Sphere(0.0);
        final BoundaryConstraint constraint = new BoundaryConstraint(-5.0, 5.0);
        final Array initial = new Array(2);
        initial.set(0, 3.0);
        initial.set(1, -2.0);
        final Problem problem = new Problem(cost, constraint, initial);
        final EndCriteria endCriteria = new EndCriteria(300, 100, 1.0e-8, 1.0e-8, 1.0e-8);
        final ParticleSwarmOptimization pso = new ParticleSwarmOptimization(
                M, topology, inertia, 2.05, 2.05, 12345L);
        final EndCriteria.Type ec = pso.minimize(problem, endCriteria);
        assertNotNull(ec);
        assertTrue("function value " + problem.functionValue(), problem.functionValue() < 1.0);
    }

    @Test
    public void testSimpleRandomInertiaRuns() {
        runVariant(new ParticleSwarmOptimization.GlobalTopology(),
                new ParticleSwarmOptimization.SimpleRandomInertia(0.5, 9L), 30);
    }

    @Test
    public void testAdaptiveInertiaRuns() {
        runVariant(new ParticleSwarmOptimization.GlobalTopology(),
                new ParticleSwarmOptimization.AdaptiveInertia(0.1, 2.0, 5, 2), 30);
    }

    @Test
    public void testLevyFlightInertiaRuns() {
        runVariant(new ParticleSwarmOptimization.GlobalTopology(),
                new ParticleSwarmOptimization.LevyFlightInertia(1.5, 5, 13L), 30);
    }

    @Test
    public void testKNeighborsTopologyRuns() {
        runVariant(new ParticleSwarmOptimization.KNeighbors(2),
                new ParticleSwarmOptimization.TrivialInertia(), 30);
    }

    @Test
    public void testClubsTopologyRuns() {
        // defaultClubs=3, totalClubs=6 exercises the RNG club-assignment + leave/join paths.
        runVariant(new ParticleSwarmOptimization.ClubsTopology(3, 6, 5, 1, 20, 17L),
                new ParticleSwarmOptimization.TrivialInertia(), 30);
    }

    @Test
    public void testDecreasingInertiaConfiguration() {
        final Sphere cost = new Sphere(1.0);
        final BoundaryConstraint constraint = new BoundaryConstraint(-3.0, 3.0);
        final Array initial = new Array(1);
        initial.set(0, 0.0);
        final Problem problem = new Problem(cost, constraint, initial);
        final EndCriteria endCriteria = new EndCriteria(100, 25, 1.0e-8, 1.0e-8, 1.0e-8);

        final ParticleSwarmOptimization.GlobalTopology topology =
                new ParticleSwarmOptimization.GlobalTopology();
        final ParticleSwarmOptimization.DecreasingInertia inertia =
                new ParticleSwarmOptimization.DecreasingInertia(0.5);
        final ParticleSwarmOptimization pso = new ParticleSwarmOptimization(
                20, topology, inertia, 0.9, 1.0, 1.0, 1L);

        final EndCriteria.Type ec = pso.minimize(problem, endCriteria);
        assertNotNull(ec);
        // The C++ probe supplies a linear inertia schedule from 0.9 to 0.45.
        // QuantLib's built-in DecreasingInertia leaves the particle count unset.
        final double solution = problem.currentValue().get(0);
        assertTight("seeded linear inertia", 0.9917284772673156, solution, 1.0);
        // With seed 1 the C++ optimizer stops 0.008271523 from the minimum.
        assertTrue("solution near 1.0 (got " + solution + ")", Math.abs(solution - 1.0) < 0.008272);
    }
}
