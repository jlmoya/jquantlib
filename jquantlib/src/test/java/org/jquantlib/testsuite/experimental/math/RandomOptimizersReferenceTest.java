/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.math;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.experimental.catbonds.BetaRisk;
import org.jquantlib.experimental.catbonds.CatSimulation;
import org.jquantlib.experimental.catbonds.DateRealPair;
import org.jquantlib.experimental.catbonds.FloatingCatBond;
import org.jquantlib.experimental.catbonds.MonteCarloCatBondEngine;
import org.jquantlib.experimental.catbonds.NoOffset;
import org.jquantlib.experimental.catbonds.ProportionalNotionalRisk;
import org.jquantlib.experimental.math.FireflyAlgorithm;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing.LocalOptimizeScheme;
import org.jquantlib.experimental.math.HybridSimulatedAnnealing.ResetScheme;
import org.jquantlib.experimental.math.IsotropicRandomWalk;
import org.jquantlib.experimental.math.LevyFlightDistribution;
import org.jquantlib.experimental.math.ParticleSwarmOptimization;
import org.jquantlib.experimental.math.ProbabilityAlwaysDownhill;
import org.jquantlib.experimental.math.ProbabilityBoltzmann;
import org.jquantlib.experimental.math.ProbabilityBoltzmannDownhill;
import org.jquantlib.experimental.math.ReannealingFiniteDifferences;
import org.jquantlib.experimental.math.ReannealingTrivial;
import org.jquantlib.experimental.math.SamplerCauchy;
import org.jquantlib.experimental.math.SamplerGaussian;
import org.jquantlib.experimental.math.SamplerLogNormal;
import org.jquantlib.experimental.math.SamplerMirrorGaussian;
import org.jquantlib.experimental.math.SamplerRingGaussian;
import org.jquantlib.experimental.math.SamplerVeryFastAnnealing;
import org.jquantlib.experimental.math.StandardRandomEngine;
import org.jquantlib.experimental.math.TemperatureBoltzmann;
import org.jquantlib.experimental.math.TemperatureCauchy;
import org.jquantlib.experimental.math.TemperatureCauchy1D;
import org.jquantlib.experimental.math.TemperatureExponential;
import org.jquantlib.experimental.math.TemperatureVeryFastAnnealing;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NonhomogeneousBoundaryConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The optimizers that draw random numbers, and the cat risk that does, against the numbers of C++. */
public class RandomOptimizersReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/math/random_optimizers");

    private final ReferenceCheck check = new ReferenceCheck();

    /** A valley with many local minima, not symmetric in its coordinates. */
    private static final class Hills extends CostFunction {
        @Override
        public double value(final Array x) {
            double sum = 0.0;
            for (int i = 0; i < x.size(); ++i) {
                final double d = x.get(i) - 0.3 * (i + 1);
                sum += (i + 1) * d * d + 0.5 * (1.0 - Math.cos(4.0 * d));
            }
            return sum;
        }

        @Override
        public Array values(final Array x) {
            final Array y = new Array(x.size());
            for (int i = 0; i < x.size(); ++i) {
                y.set(i, x.get(i) - 0.3 * (i + 1));
            }
            return y;
        }
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static Array lower(final int n) {
        final Array a = new Array(n);
        for (int i = 0; i < n; ++i) {
            a.set(i, -2.0 - i);
        }
        return a;
    }

    private static Array upper(final int n) {
        final Array a = new Array(n);
        for (int i = 0; i < n; ++i) {
            a.set(i, 3.0 + 0.5 * i);
        }
        return a;
    }

    private static double[] numbers(final Array a) {
        final double[] x = new double[a.size()];
        for (int i = 0; i < x.length; ++i) {
            x[i] = a.get(i);
        }
        return x;
    }

    private static double[] draw(final int n, final Supplier<Double> next) {
        final double[] x = new double[n];
        for (int i = 0; i < n; ++i) {
            x[i] = next.get();
        }
        return x;
    }

    private void compareRuns(final String what, final JSONObject cpp, final double relative,
            final OptimizationMethod method, final int n, final int iterations) {
        final JSONArray runs = (JSONArray) cpp.get(what);
        for (int r = 0; r < runs.length(); ++r) {
            final JSONObject run = runs.getJSONObject(r);
            final Problem p = new Problem(new Hills(), new NonhomogeneousBoundaryConstraint(lower(n), upper(n)),
                    new Array(n, 1.0, 0.0));
            final EndCriteria.Type type =
                    method.minimize(p, new EndCriteria(iterations, iterations - 1, 1e-8, 1e-8, 1e-8));
            final String name = what + ", run " + r;
            check.same(name + ", type", run.getInt("type"), type::ordinal);
            check.same(name + ", evaluations", run.getInt("evaluations"), p::functionEvaluation);
            check.value(name + ", value", run.get("value"), relative, p::functionValue);
            check.values(name + ", x", run.get("x"), relative, () -> numbers(p.currentValue()));
        }
    }

    @Test
    public void distributions() {
        final JSONObject cpp = expected("distributions");
        final int n = 12;
        final StandardRandomEngine uniform = new StandardRandomEngine(42);
        check.values("uniform", cpp.get("uniform"), () -> draw(n, uniform::uniform));
        final StandardRandomEngine normal = new StandardRandomEngine(42);
        check.values("normal", cpp.get("normal"), () -> draw(n, () -> normal.normal(0.5, 2.0)));
        final StandardRandomEngine cauchy = new StandardRandomEngine(42);
        check.values("cauchy", cpp.get("cauchy"), () -> draw(n, cauchy::cauchy));
        final StandardRandomEngine exponential = new StandardRandomEngine(42);
        check.values("exponential", cpp.get("exponential"), () -> draw(n, () -> exponential.exponential(0.4)));
        final double[] shapes = {0.4, 1.0, 3.5};
        for (int i = 0; i < shapes.length; ++i) {
            final double shape = shapes[i];
            final StandardRandomEngine gamma = new StandardRandomEngine(42);
            check.values("gamma " + shape, ((JSONArray) cpp.get("gamma")).get(i), () -> draw(n, () -> gamma.gamma(shape)));
        }
        final int[] limits = {1, 2, 4, 5, 100, 1000};
        for (int i = 0; i < limits.length; ++i) {
            final int limit = limits[i];
            final StandardRandomEngine integers = new StandardRandomEngine(42);
            final double[] drawn = new double[n + 1];
            for (int k = 0; k < n; ++k) {
                drawn[k] = integers.uniformInt(1, limit);
            }
            drawn[n] = integers.nextInt32();
            check.values("integers up to " + limit, ((JSONArray) cpp.get("integers")).get(i), () -> drawn);
        }
        check.value("default seed", cpp.get("default seed"), () -> new StandardRandomEngine().nextInt32());
        check.value("seed zero", cpp.get("seed zero"), () -> new StandardRandomEngine(0).nextInt32());
        check.assertNoDifference();
    }

    @Test
    public void isotropicWalk() {
        final JSONArray cpp = (JSONArray) REFERENCE.getCase("isotropic walk").expectedRaw();
        int at = 0;
        for (final int n : new int[] {1, 2, 4}) {
            final IsotropicRandomWalk walk = new IsotropicRandomWalk(new StandardRandomEngine(7),
                    new LevyFlightDistribution(0.5, 1.5)::draw, 1, new double[] {1.0}, 7);
            for (int k = 0; k < 3; ++k) {
                if (k == 0) {
                    walk.setDimension(n);
                } else if (k == 1) {
                    walk.setDimension(n, lower(n), upper(n));
                } else {
                    walk.setDimension(n, numbers(new Array(n, 0.25, 0.0)));
                }
                for (int step = 0; step < 2; ++step) {
                    check.values("dimension " + n + ", weights " + k + ", step " + step, cpp.get(at++), () -> {
                        final double[] x = new double[n];
                        walk.nextReal(x);
                        return x;
                    });
                }
            }
        }
        check.assertNoDifference();
    }

    private void compareSwarm(final String what, final JSONObject cpp, final ParticleSwarmOptimization.Topology topology,
            final ParticleSwarmOptimization.Inertia inertia, final int n, final int iterations) {
        compareRuns(what, cpp, Tolerance.TIGHT_REL,
                new ParticleSwarmOptimization(12, topology, inertia, 2.05, 2.05, 42), n, iterations);
    }

    @Test
    public void particleSwarm() {
        final JSONObject cpp = expected("particle swarm");
        final ParticleSwarmOptimization.Topology global = new ParticleSwarmOptimization.GlobalTopology();
        final ParticleSwarmOptimization.Inertia trivial = new ParticleSwarmOptimization.TrivialInertia();
        compareSwarm("global, trivial", cpp, global, trivial, 3, 15);
        compareSwarm("global, trivial, again", cpp, global, trivial, 3, 5);
        compareSwarm("global, simple random", cpp, global,
                new ParticleSwarmOptimization.SimpleRandomInertia(0.5, 9), 3, 15);
        compareSwarm("global, adaptive", cpp, global,
                new ParticleSwarmOptimization.AdaptiveInertia(0.1, 2.0), 3, 15);
        compareSwarm("global, levy", cpp, global,
                new ParticleSwarmOptimization.LevyFlightInertia(1.5, 2, 13), 3, 15);
        compareSwarm("global, levy, one dimension", cpp, global,
                new ParticleSwarmOptimization.LevyFlightInertia(1.5, 2, 13), 1, 15);
        compareSwarm("neighbors, trivial", cpp, new ParticleSwarmOptimization.KNeighbors(3), trivial, 3, 15);
        compareSwarm("one neighbor, trivial", cpp, new ParticleSwarmOptimization.KNeighbors(), trivial, 2, 15);
        compareSwarm("clubs, trivial", cpp,
                new ParticleSwarmOptimization.ClubsTopology(5, 5, 5, 1, 4, 17), trivial, 3, 15);
        compareRuns("omega", cpp, Tolerance.TIGHT_REL,
                new ParticleSwarmOptimization(10, global, trivial, 0.7, 1.4, 1.5, 3), 2, 15);
        check.assertNoDifference();
    }

    private void compareFireflies(final String what, final JSONObject cpp, final FireflyAlgorithm.Intensity intensity,
            final FireflyAlgorithm.RandomWalk walk, final int mde, final int n, final int iterations) {
        compareRuns(what, cpp, Tolerance.TIGHT_REL,
                new FireflyAlgorithm(12, intensity, walk, mde, 0.6, 0.3, 42), n, iterations);
    }

    @Test
    public void fireflies() {
        final JSONObject cpp = expected("fireflies");
        final FireflyAlgorithm.Intensity exponential = new FireflyAlgorithm.ExponentialIntensity(1.0, 0.1, 0.1);
        final FireflyAlgorithm.Intensity inverse = new FireflyAlgorithm.InverseLawSquareIntensity(1.0, 0.1);
        compareFireflies("exponential, gaussian", cpp, exponential, new FireflyAlgorithm.GaussianWalk(0.5, 0.9, 2), 0, 3,
                10);
        compareFireflies("exponential, levy", cpp, exponential,
                new FireflyAlgorithm.LevyFlightWalk(1.5, 0.05, 0.9, 2), 0, 3, 10);
        compareFireflies("inverse, levy, one dimension", cpp, inverse,
                new FireflyAlgorithm.LevyFlightWalk(1.5, 0.05, 0.9, 2), 0, 1, 10);
        compareFireflies("inverse, decreasing", cpp, inverse,
                new FireflyAlgorithm.DecreasingGaussianWalk(0.5, 0.9, 2), 0, 2, 10);
        compareFireflies("mixed", cpp, exponential, new FireflyAlgorithm.GaussianWalk(0.5, 0.9, 2), 5, 3, 10);
        compareFireflies("mixed, again", cpp, exponential, new FireflyAlgorithm.GaussianWalk(0.5, 0.9, 2), 5, 3, 5);
        compareFireflies("differential evolution", cpp, exponential,
                new FireflyAlgorithm.GaussianWalk(0.5, 0.9, 2), 12, 3, 20);
        check.assertNoDifference();
    }

    @Test
    public void annealing() {
        final JSONObject cpp = expected("annealing");
        final int n = 2;
        final Array lo = lower(n);
        final Array up = upper(n);
        final TemperatureExponential cooling = new TemperatureExponential(2.0, n, 0.9);
        compareRuns("gaussian", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerGaussian(3),
                new ProbabilityBoltzmannDownhill(5), cooling, new ReannealingTrivial(), 2.0, 0.01, 0,
                ResetScheme.NoResetScheme, 0, null), n, 25);
        compareRuns("lognormal", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerLogNormal(3),
                new ProbabilityBoltzmann(5), new TemperatureBoltzmann(0.5, n), new ReannealingTrivial(), 0.5, 0.01, 0,
                ResetScheme.ResetToOrigin, 6, null), n, 25);
        compareRuns("mirror", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerMirrorGaussian(lo, up, 3),
                new ProbabilityBoltzmannDownhill(5), cooling,
                new ReannealingFiniteDifferences(2.0, n, lo, up, 1e-7, 1e-10, 1e-10), 9.0, 0.01, 7,
                ResetScheme.ResetToBestPoint, 5, null), n, 25);
        compareRuns("ring", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerRingGaussian(lo, up, 3),
                new ProbabilityAlwaysDownhill(), new TemperatureCauchy1D(9.0, n), new ReannealingTrivial(), 9.0, 0.01, 0,
                ResetScheme.NoResetScheme, 0, null), n, 25);
        compareRuns("cauchy", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerCauchy(3),
                new ProbabilityBoltzmannDownhill(5), new TemperatureCauchy(2.0, n), new ReannealingTrivial(), 2.0, 0.01,
                0, ResetScheme.NoResetScheme, 0, null), n, 25);
        compareRuns("very fast", cpp, Tolerance.TIGHT_REL,
                new HybridSimulatedAnnealing(new SamplerVeryFastAnnealing(lo, up, 3), new ProbabilityBoltzmannDownhill(5),
                        new TemperatureVeryFastAnnealing(2.0, 1e-3, 30.0, n), new ReannealingTrivial(), 2.0, 0.01, 0,
                        ResetScheme.NoResetScheme, 0, null), n, 25);
        compareRuns("best points", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerGaussian(3),
                new ProbabilityBoltzmannDownhill(5), cooling, new ReannealingFiniteDifferences(2.0, n), 2.0), n, 25);
        compareRuns("default arguments", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerGaussian(3),
                new ProbabilityBoltzmannDownhill(5), cooling), n, 60);
        compareRuns("new points", cpp, Tolerance.TIGHT_REL, new HybridSimulatedAnnealing(new SamplerGaussian(3),
                new ProbabilityBoltzmannDownhill(5), cooling, new ReannealingTrivial(), 2.0, 0.01, 0,
                ResetScheme.NoResetScheme, 0, new LevenbergMarquardt(), LocalOptimizeScheme.EveryNewPoint), n, 10);
        check.assertNoDifference();
    }

    @Test
    public void betaRisk() {
        final JSONObject cpp = expected("beta risk");
        final Date start = new Date(2, Month.January, 2015);
        final Date end = new Date(2, Month.January, 2018);
        final JSONArray simulations = (JSONArray) cpp.get("paths");
        final double[] deviations = {15.0, 4.0};
        for (int s = 0; s < simulations.length(); ++s) {
            final CatSimulation simulation =
                    new BetaRisk(100.0, 1.5, 10.0, deviations[s / 2]).newSimulation(start, end);
            final JSONArray paths = simulations.getJSONArray(s);
            for (int i = 0; i < paths.length(); ++i) {
                check.values("simulation " + s + ", path " + i, paths.get(i), () -> {
                    final List<DateRealPair> path = new ArrayList<>();
                    simulation.nextPath(path);
                    final double[] numbers = new double[2 * path.size()];
                    for (int k = 0; k < path.size(); ++k) {
                        numbers[2 * k] = path.get(k).date.serialNumber();
                        numbers[2 * k + 1] = path.get(k).value;
                    }
                    return numbers;
                });
            }
        }
        check.values("sums", cpp.get("sums"), () -> {
            final CatSimulation simulation = new BetaRisk(100.0, 100.0, 10.0, 15.0).newSimulation(start, end);
            final List<DateRealPair> path = new ArrayList<>();
            final double[] sums = new double[3];
            for (int i = 0; i < 100000; ++i) {
                simulation.nextPath(path);
                double loss = 0.0;
                for (final DateRealPair event : path) {
                    loss += event.value;
                }
                sums[0] += loss;
                sums[1] += loss * loss;
                sums[2] += path.size();
            }
            return sums;
        });
        check.assertNoDifference();
    }

    /** The bond of testCatBondWithGeneratedEventsProportional in test-suite/catbonds.cpp. */
    @Test
    public void catBond() {
        final JSONObject cpp = expected("cat bond");
        final Date today = new Date(22, Month.November, 2004);
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> forward =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.025, new Actual360()));
        final Handle<YieldTermStructure> discount =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, new Actual360()));
        final Schedule schedule = new Schedule(new Date(30, Month.November, 2004), new Date(30, Month.November, 2008),
                new Period(Frequency.Semiannual), new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
        final FloatingCatBond bond = new FloatingCatBond(1, 1000000.0, schedule,
                new USDLibor(new Period(6, TimeUnit.Months), forward), new ActualActual(ActualActual.Convention.ISMA),
                new ProportionalNotionalRisk(new NoOffset(), 500.0, 1500.0), BusinessDayConvention.ModifiedFollowing, 1,
                new Array(0), new Array(0), new Array(0), new Array(0), false, 100.0,
                new Date(30, Month.November, 2004));
        bond.setPricingEngine(new MonteCarloCatBondEngine(new BetaRisk(5000.0, 50.0, 500.0, 500.0), discount));
        PricerSetter.setCouponPricer(bond.cashflows(),
                new BlackIborCouponPricer(new Handle<OptionletVolatilityStructure>()));
        check.value("clean price", cpp.get("clean price"), bond::cleanPrice);
        check.value("loss probability", cpp.get("loss probability"), bond::lossProbability);
        check.value("exhaustion probability", cpp.get("exhaustion probability"), bond::exhaustionProbability);
        check.value("expected loss", cpp.get("expected loss"), bond::expectedLoss);
        check.assertNoDifference();
    }

    @Test
    public void refusals() {
        final JSONObject cpp = expected("refusals");
        final ParticleSwarmOptimization.Topology global = new ParticleSwarmOptimization.GlobalTopology();
        final ParticleSwarmOptimization.Inertia trivial = new ParticleSwarmOptimization.TrivialInertia();
        final Problem p = new Problem(new Hills(), new NonhomogeneousBoundaryConstraint(lower(2), upper(2)),
                new Array(2, 1.0, 0.0));
        final EndCriteria ec = new EndCriteria(5, 4, 1e-8, 1e-8, 1e-8);
        check.error("phi", cpp.get("phi"), () -> new ParticleSwarmOptimization(12, global, trivial, 2.0, 2.0, 42));
        check.error("no topology", cpp.get("no topology"),
                () -> new ParticleSwarmOptimization(12, null, trivial).minimize(p, ec));
        check.error("no inertia", cpp.get("no inertia"),
                () -> new ParticleSwarmOptimization(12, global, null).minimize(p, ec));
        check.error("subpopulation", cpp.get("subpopulation"),
                () -> new FireflyAlgorithm(12, new FireflyAlgorithm.ExponentialIntensity(1.0, 0.1, 0.1),
                        new FireflyAlgorithm.GaussianWalk(0.5), 13));
        check.error("simple random threshold", cpp.get("simple random threshold"),
                () -> new ParticleSwarmOptimization.SimpleRandomInertia(1.0));
        check.error("decreasing threshold", cpp.get("decreasing threshold"),
                () -> new ParticleSwarmOptimization.DecreasingInertia(1.0));
        check.error("no neighbors", cpp.get("no neighbors"), () -> new ParticleSwarmOptimization.KNeighbors(0));
        check.error("many neighbors", cpp.get("many neighbors"),
                () -> new ParticleSwarmOptimization(12, new ParticleSwarmOptimization.KNeighbors(12), trivial)
                        .minimize(p, ec));
        check.error("total clubs", cpp.get("total clubs"),
                () -> new ParticleSwarmOptimization.ClubsTopology(6, 5, 5, 1, 4));
        check.error("default clubs", cpp.get("default clubs"),
                () -> new ParticleSwarmOptimization.ClubsTopology(2, 5, 5, 3, 4));
        check.error("maximum clubs", cpp.get("maximum clubs"),
                () -> new ParticleSwarmOptimization.ClubsTopology(4, 5, 3, 1, 4));
        check.error("more maximum than total clubs", cpp.get("more maximum than total clubs"),
                () -> new ParticleSwarmOptimization.ClubsTopology(4, 5, 6, 1, 4));
        check.error("levy alpha", cpp.get("levy alpha"), () -> new LevyFlightDistribution(1.0, 0.0));
        check.error("walk weights", cpp.get("walk weights"), () -> new IsotropicRandomWalk(new StandardRandomEngine(7),
                new LevyFlightDistribution(1.0, 1.5)::draw, 2, new double[] {1.0}, 7));
        check.error("sampler", cpp.get("sampler"),
                () -> new SamplerGaussian(3).sample(new Array(2), new Array(1), new Array(2)));
        check.assertNoDifference();
        assertEquals("cases", cpp.length(), 15);
    }
}
