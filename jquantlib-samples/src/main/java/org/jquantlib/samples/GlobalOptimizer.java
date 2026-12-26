/*
 Copyright (C) 2016 Andres Hernandez

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.samples;

import static org.jquantlib.util.DataFormatters.number;

import java.util.StringJoiner;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import org.jquantlib.QL;
import org.jquantlib.experimental.math.FireflyAlgorithm;
import org.jquantlib.experimental.math.FireflyAlgorithm.ExponentialIntensity;
import org.jquantlib.experimental.math.FireflyAlgorithm.LevyFlightWalk;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing.LocalOptimizeScheme;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing.ResetScheme;
import org.jquantlib.experimental.math.ParticleSwarmOptimization;
import org.jquantlib.experimental.math.ParticleSwarmOptimization.KNeighbors;
import org.jquantlib.experimental.math.ParticleSwarmOptimization.LevyFlightInertia;
import org.jquantlib.experimental.math.ProbabilityBoltzmannDownhill;
import org.jquantlib.experimental.math.ReannealingTrivial;
import org.jquantlib.experimental.math.SamplerGaussian;
import org.jquantlib.experimental.math.TemperatureExponential;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.DifferentialEvolution;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NonhomogeneousBoundaryConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.optimization.SimulatedAnnealing;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Compares five global optimizers on the Eggholder, Ackley and Rosenbrock functions.
 * The fireflies draw a new seed on each run. In 30 dimensions the particle swarm also uses
 * random initial direction numbers for its Sobol sequence.
 *
 * <p>C++ parity: Examples/GlobalOptimizer/GlobalOptimizer.cpp (v1.44.1).
 */
public class GlobalOptimizer implements Runnable {

    private static final int SEED = 127;
    private final int[] dimensions;
    private final Integer fireflySeed;

    public GlobalOptimizer() {
        dimensions = new int[] { 3, 10, 30 };
        fireflySeed = null;
    }

    GlobalOptimizer(final int[] dimensions, final int fireflySeed) {
        this.dimensions = dimensions.clone();
        this.fireflySeed = fireflySeed;
    }

    public static void main(final String[] args) {
        new GlobalOptimizer().run();
    }

    @Override
    public void run() {
        System.out.println();
        title("Firefly Algorithm Test");
        firefly();

        title("Hybrid Simulated Annealing Test");
        for ( final int n : dimensions ) {
            gaussianAnnealing(n, 1000.0, n == 3 ? 0.1 : 0.001, n == 3 ? 150 : 1500);
        }

        title("Particle Swarm Optimization Test");
        for ( final int n : dimensions ) {
            particleSwarm(n);
        }

        title("Simulated Annealing Test");
        for ( final int n : dimensions ) {
            simulatedAnnealing(n);
        }

        title("Differential Evolution Test");
        for ( final int n : dimensions ) {
            differentialEvolution(n, n == 3 ? 50 : 15 * n);
        }
    }

    private static void title(final String text) {
        System.out.println("+".repeat(64));
        System.out.println(text);
        System.out.println("-".repeat(64));
    }

    private static double eggholder(final Array x) {
        QL.require(x.size() == 2, "Input size needs to be equal to 2");
        final double a = x.get(0);
        final double p = x.get(1) + 47.0;
        return -p * JQuantMath.sin(Math.sqrt(Math.abs(0.5 * a + p)))
                - a * JQuantMath.sin(Math.sqrt(Math.abs(a - p)));
    }

    private static double ackley(final Array x) {
        double squares = 0.0, cosines = 0.0;
        for ( int i = 0; i < x.size(); ++i ) {
            final double a = x.get(i);
            squares += a * a;
            cosines += JQuantMath.cos(2.0 * Math.PI * a);
        }
        return ackley(squares, cosines);
    }

    // The example keeps the factor 1/2 in both exponents in every dimension.
    private static double ackley(final double squares, final double cosines) {
        return Math.E + 20.0 - 20.0 * JQuantMath.exp(-0.2 * Math.sqrt(0.5 * squares))
                - JQuantMath.exp(0.5 * cosines);
    }

    private static Array ackleyValues(final Array x) {
        final Array y = new Array(x.size());
        for ( int i = 0; i < x.size(); ++i ) {
            final double a = x.get(i);
            y.set(i, ackley(a * a, JQuantMath.cos(2.0 * Math.PI * a)));
        }
        return y;
    }

    private static double rosenbrock(final Array x) {
        QL.require(x.size() > 1, "Input size needs to be higher than 1");
        double result = 0.0;
        for ( int i = 0; i < x.size() - 1; ++i ) {
            final double a = x.get(i);
            final double temp = x.get(i + 1) - a * a;
            result += (a - 1.0) * (a - 1.0) + 100.0 * temp * temp;
        }
        return result;
    }

    private static final class TestFunction extends CostFunction {
        private final ToDoubleFunction<Array> f;
        private final Function<Array, Array> residuals;

        TestFunction(final ToDoubleFunction<Array> f) {
            this(f, null);
        }

        TestFunction(final ToDoubleFunction<Array> f, final Function<Array, Array> residuals) {
            this.f = f;
            this.residuals = residuals;
        }

        @Override
        public double value(final Array x) {
            return f.applyAsDouble(x);
        }

        @Override
        public Array values(final Array x) {
            if ( residuals == null ) {
                throw new IllegalStateException("Invalid function");
            }
            return residuals.apply(x);
        }
    }

    private static void printFunction(final String label, final Problem problem, final Array x) {
        final StringJoiner point = new StringJoiner(", ", label + ":  f(", ") = ");
        for ( int i = 0; i < x.size(); ++i ) {
            point.add(number(x.get(i)));
        }
        System.out.println(point.toString() + number(problem.value(x)));
    }

    private static Constraint box(final int n, final double low, final double high) {
        return new NonhomogeneousBoundaryConstraint(new Array(n).fill(low), new Array(n).fill(high));
    }

    private static void minimize(final OptimizationMethod method, final CostFunction function,
            final int maxSteps, final int staticSteps, final Array start, final Constraint constraint,
            final Array optimum) {
        QL.require(start.size() > 0, "Input size needs to be at least 1");
        final Problem problem = new Problem(function, constraint, start);
        printFunction("Starting point", problem, start);
        method.minimize(problem, new EndCriteria(maxSteps, staticSteps, 1.0e-8, 1.0e-8, 1.0e-8));
        printFunction("End point", problem, problem.currentValue());
        printFunction("Global optimum", problem, optimum);
        System.out.println("=".repeat(64));
    }

    private void firefly() {
        final int agents = 150;
        final double vola = 1.5, intense = 1.0;
        final ExponentialIntensity intensity = new ExponentialIntensity(10.0, 1.0e-8, intense);
        final LevyFlightWalk walk = new LevyFlightWalk(vola, 0.5, 1.0, SEED);
        System.out.println("Function eggholder, Agents: " + agents + ", Vola: " + number(vola)
                + ", Intensity: " + number(intense));
        final FireflyAlgorithm method = fireflySeed == null
                ? new FireflyAlgorithm(agents, intensity, walk, 40)
                : new FireflyAlgorithm(agents, intensity, walk, 40, 1.0, 0.5, fireflySeed);
        minimize(method, new TestFunction(GlobalOptimizer::eggholder), 5000, 1000,
                new Array(2), box(2, -512.0, 512.0), new Array(new double[] { 512.0, 404.2319 }));
    }

    private static void gaussianAnnealing(final int n, final double initialTemp, final double finalTemp,
            final int resetSteps) {
        final ResetScheme reset = ResetScheme.ResetToBestPoint;
        System.out.println("Function: ackley, Dimensions: " + n + ", Initial temp:" + number(initialTemp)
                + ", Final temp:" + number(finalTemp) + ", Reset scheme:" + reset.ordinal()
                + ", Reset steps:" + resetSteps);
        final HybridSimulatedAnnealing method = new HybridSimulatedAnnealing(
                new SamplerGaussian(SEED), new ProbabilityBoltzmannDownhill(SEED),
                new TemperatureExponential(initialTemp, n), new ReannealingTrivial(),
                initialTemp, finalTemp, 50, reset, resetSteps, new LevenbergMarquardt(),
                LocalOptimizeScheme.EveryNewPoint);
        minimize(method, new TestFunction(GlobalOptimizer::ackley, GlobalOptimizer::ackleyValues),
                500, 200, new Array(n).fill(1.5), box(n, -5.0, 5.0), new Array(n));
    }

    private static void particleSwarm(final int n) {
        final int agents = 100, neighbors = 25, threshold = 500;
        System.out.println("Function: rosenbrock, Dimensions: " + n + ", Agents: " + agents
                + ", K-neighbors: " + neighbors + ", Threshold: " + threshold);
        final ParticleSwarmOptimization method = new ParticleSwarmOptimization(agents, new KNeighbors(neighbors),
                new LevyFlightInertia(1.5, threshold, SEED), 2.05, 2.05, (long) SEED);
        minimize(method, new TestFunction(GlobalOptimizer::rosenbrock), 10000, 1000,
                new Array(n), box(n, -1.0, 4.0), new Array(n).fill(1.0));
    }

    private static void simulatedAnnealing(final int n) {
        final double lambda = 0.1, temperature = 350.0, epsilon = 0.99;
        final int iterations = 1000;
        System.out.println("Function ackley, Lambda: " + number(lambda) + ", Temperature: " + number(temperature)
                + ", Epsilon: " + number(epsilon) + ", Iterations: " + iterations);
        final SimulatedAnnealing method = new SimulatedAnnealing(lambda, temperature, epsilon, iterations,
                new MersenneTwisterUniformRng(SEED));
        minimize(method, new TestFunction(GlobalOptimizer::ackley, GlobalOptimizer::ackleyValues),
                10000, 4000, new Array(n).fill(1.5), box(n, -5.0, 5.0), new Array(n));
    }

    private static void differentialEvolution(final int n, final int agents) {
        final double probability = 0.3, stepsizeWeight = 0.6;
        final DifferentialEvolution.Strategy strategy = DifferentialEvolution.Strategy.BestMemberWithJitter;
        System.out.println("Function: rosenbrock, Dimensions: " + n + ", Agents: " + agents
                + ", Probability: " + number(probability) + ", StepsizeWeight: " + number(stepsizeWeight)
                + ", Strategy: " + strategy);
        final DifferentialEvolution.Configuration config = new DifferentialEvolution.Configuration()
                .withBounds(true)
                .withCrossoverProbability(probability)
                .withPopulationMembers(agents)
                .withStepsizeWeight(stepsizeWeight)
                .withStrategy(strategy)
                .withSeed(SEED);
        minimize(new DifferentialEvolution(config), new TestFunction(GlobalOptimizer::rosenbrock),
                5000, 1000, new Array(n), box(n, -4.0, 4.0), new Array(n).fill(1.0));
    }
}
