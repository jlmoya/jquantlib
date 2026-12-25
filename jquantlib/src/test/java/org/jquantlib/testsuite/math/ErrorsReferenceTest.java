/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.AbstractSolver1D;
import org.jquantlib.math.Beta;
import org.jquantlib.math.GaussianKernel;
import org.jquantlib.math.Ops;
import org.jquantlib.math.copulas.*;
import org.jquantlib.math.distributions.*;
import org.jquantlib.math.integrals.*;
import org.jquantlib.math.interpolations.BilinearInterpolation;
import org.jquantlib.math.interpolations.ConvexMonotoneInterpolation;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.KernelInterpolation;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.interpolations.LogLinearInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.BiCGStab;
import org.jquantlib.math.matrixutilities.CholeskyDecomposition;
import org.jquantlib.math.matrixutilities.GMRES;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.PseudoSqrt;
import org.jquantlib.math.matrixutilities.PseudoSqrt.SalvagingAlgorithm;
import org.jquantlib.math.ode.AdaptiveRungeKutta;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.solvers1D.*;
import org.jquantlib.math.statistics.Histogram;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Arguments that solvers, integrals, distributions, interpolations, copulas, matrices and periods do not accept, and
 * some at the limit that they do. An error of C++ is a {@link LibraryException}. Reference:
 * {@code migration-harness/cpp/probes/math/errors_probe.cpp}.
 */
public class ErrorsReferenceTest {

    private static final JSONObject EXPECTED =
            (JSONObject) ReferenceReader.load("math/errors").getCase("errors").expectedRaw();
    private static final JSONObject SOLVER_TEXTS =
            (JSONObject) ReferenceReader.load("math/errors").getCase("solver texts").expectedRaw();

    private final List<String> failures = new ArrayList<>();
    private final Set<String> called = new TreeSet<>();

    private void call(final String name, final DoubleSupplier f) {
        called.add(name);
        Object actual;
        try {
            actual = f.getAsDouble();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        final Object expected = EXPECTED.get(name);
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void checkFailures() {
        assertEquals(failures.size() + " of " + called.size() + " differ: " + failures, 0, failures.size());
    }

    private record Square(double shift) implements SecondDerivative {

        @Override
        public double op(final double x) {
            return x * x + shift;
        }

        @Override
        public double derivative(final double x) {
            return 2.0 * x;
        }

        @Override
        public double secondDerivative(final double x) {
            return 2.0;
        }
    }

    private void solve(final String name, final DoubleSupplier f) {
        call(name, f);
        String text = "";
        try {
            f.getAsDouble();
        } catch (final RuntimeException e) {
            text = e.getMessage();
        }
        if (!SOLVER_TEXTS.optString(name).equals(text)) {
            failures.add(name + ": " + text + ", C++ " + SOLVER_TEXTS.optString(name));
        }
    }

    private void solver(final String name, final Supplier<AbstractSolver1D<? super Square>> solver) {
        final Square f = new Square(-2.0);
        solve(name + "/too few evaluations", () -> {
            final AbstractSolver1D<? super Square> s = solver.get();
            s.setMaxEvaluations(3);
            return s.solve(f, 1.0e-10, 1.7, 0.0, 2.0);
        });
        solve(name + "/no bracket", () -> solver.get().solve(new Square(1.0), 1.0e-10, 1.0, 0.1));
        solve(name + "/not bracketed", () -> solver.get().solve(f, 1.0e-10, 2.5, 2.0, 3.0));
        solve(name + "/accuracy", () -> solver.get().solve(f, 0.0, 1.5, 0.0, 2.0));
        solve(name + "/range", () -> solver.get().solve(f, 1.0e-10, 1.5, 2.0, 0.0));
        solve(name + "/guess", () -> solver.get().solve(f, 1.0e-10, 2.0, 0.0, 2.0));
        solve(name + "/lower bound", () -> {
            final AbstractSolver1D<? super Square> s = solver.get();
            s.setLowerBound(0.5);
            return s.solve(f, 1.0e-10, 1.5, 0.0, 2.0);
        });
        solve(name + "/upper bound", () -> {
            final AbstractSolver1D<? super Square> s = solver.get();
            s.setUpperBound(1.95);
            return s.solve(f, 1.0e-10, 1.5, 0.0, 2.0);
        });
        solve(name + "/small guess", () -> solver.get().solve(f, 1.0e-10, -0.5, 0.0, 2.0));
    }

    @Test
    public void solvers() {
        solver("Bisection", Bisection::new);
        solver("Brent", Brent::new);
        solver("FalsePosition", FalsePosition::new);
        solver("FiniteDifferenceNewtonSafe", FiniteDifferenceNewtonSafe::new);
        solver("Halley", Halley::new);
        solver("Newton", Newton::new);
        solver("NewtonSafe", NewtonSafe::new);
        solver("Ridder", Ridder::new);
        solver("Secant", Secant::new);
        checkFailures();
    }

    @Test
    public void integrals() {
        final Ops.DoubleOp f = Math::exp;
        call("Simpson", () -> new SimpsonIntegral(1.0e-12, 3).op(f, 0.0, 3.0));
        call("Trapezoid", () -> trapezoid(1.0e-12));
        call("TrapezoidMidPoint",
                () -> new TrapezoidIntegral<>(TrapezoidIntegral.MidPoint.class, 1.0e-12, 3).op(f, 0.0, 3.0));
        call("Trapezoid/accuracy", () -> trapezoid(0.0));
        call("GaussLobatto", () -> new GaussLobattoIntegral(10, 1.0e-12).op(f, 0.0, 3.0));
        call("GaussKronrodAdaptive", () -> new GaussKronrodAdaptive(1.0e-14, 30).op(Math::sqrt, 0.0, 3.0));
        call("GaussKronrodAdaptive/evaluations", () -> new GaussKronrodAdaptive(1.0e-10, 14).op(f, 0.0, 3.0));
        call("Segment", () -> new SegmentIntegral(0).op(f, 0.0, 3.0));
        for (final int order : new int[] {5, 6, 7, 12, 20, 21}) {
            call("TabulatedGaussLegendre/" + order, () -> new TabulatedGaussLegendre(order).evaluate(f));
        }
        checkFailures();
    }

    private static double trapezoid(final double accuracy) {
        return new TrapezoidIntegral<>(TrapezoidIntegral.Default.class, accuracy, 3).op(Math::exp, 0.0, 3.0);
    }

    @Test
    public void distributions() {
        final IncompleteGamma gamma = new IncompleteGamma();
        call("Gamma", () -> new CumulativeGammaDistribution(-1.0).op(1.0));
        call("Gamma/0", () -> new CumulativeGammaDistribution(0.0).op(1.0));
        call("Gamma/negative x", () -> new CumulativeGammaDistribution(1.0).op(-1.0));
        call("GammaFunction", () -> new GammaFunction().logValue(0.0));
        call("IncompleteGamma", () -> gamma.incompleteGammaFunction(0.0, 1.0, 1.0e-13, 100));
        call("IncompleteGamma/negative x", () -> gamma.incompleteGammaFunction(1.0, -1.0, 1.0e-13, 100));
        call("IncompleteGamma/series", () -> gamma.incompleteGammaFunction(5.0, 4.0, 1.0e-13, 3));
        call("IncompleteGamma/fraction", () -> gamma.incompleteGammaFunction(5.0, 7.0, 1.0e-13, 3));
        call("IncompleteBeta", () -> Beta.incompleteBetaFunction(2.0, 3.0, 1.1, 1.0e-16, 100));
        call("IncompleteBeta/a", () -> Beta.incompleteBetaFunction(0.0, 3.0, 0.5, 1.0e-16, 100));
        call("IncompleteBeta/iterations", () -> Beta.incompleteBetaFunction(20.0, 30.0, 0.4, 1.0e-16, 2));
        call("Normal", () -> new NormalDistribution(0.0, 0.0).op(1.0));
        call("InverseNormal/0", () -> new InverseCumulativeNormal().op(0.0));
        call("InverseNormal/1", () -> new InverseCumulativeNormal().op(1.0));
        call("InverseNormal/below", () -> new InverseCumulativeNormal().op(-0.1));
        call("InverseNormal/above", () -> new InverseCumulativeNormal().op(1.1));
        call("MoroInverseNormal", () -> new MoroInverseCumulativeNormal().op(0.0));
        call("Binomial", () -> new BinomialDistribution(1.1, 10).op(3));
        call("Binomial/0", () -> new BinomialDistribution(0.0, 10).op(0));
        call("Binomial/1", () -> new BinomialDistribution(1.0, 10).op(10));
        call("CumulativeBinomial", () -> new CumulativeBinomialDistribution(-0.1, 10).op(3));
        call("Peizer-Pratt", () -> BinomialDistribution.PeizerPrattMethod2Inversion(0.3, 10));
        call("Poisson", () -> new PoissonDistribution(-1.0).op(3));
        call("Poisson/0", () -> new PoissonDistribution(0.0).op(0));
        call("InversePoisson", () -> new InverseCumulativePoisson(0.0).op(0.5));
        call("InversePoisson/above", () -> new InverseCumulativePoisson(1.0).op(1.1));
        call("Student", () -> new StudentDistribution(0).op(1.0));
        call("CumulativeStudent", () -> new CumulativeStudentDistribution(0).op(1.0));
        call("InverseStudent", () -> new InverseCumulativeStudent(3).op(1.1));
        call("NonCentralChiSquare", () -> new NonCentralCumulativeChiSquareDistribution(4.0, 1.0).op(-1.0));
        call("InverseNonCentralChiSquare",
                () -> new InverseNonCentralCumulativeChiSquareDistribution(4.0, 1.0, 1, 1.0e-8).op(0.99));
        call("BivariateNormalDr78", () -> new BivariateCumulativeNormalDistributionDr78(1.1).op(0.0, 0.0));
        call("BivariateNormalWe04DP", () -> new BivariateCumulativeNormalDistributionWe04DP(-1.1).op(0.0, 0.0));
        checkFailures();
    }

    @Test
    public void interpolations() {
        final Array x = new Array(new double[] {1.0, 2.0, 3.0, 4.0});
        final Array y = new Array(new double[] {1.0, 1.5, 1.2, 2.0});
        final Interpolation linear = new LinearInterpolation(x, y);
        call("Linear/below", () -> linear.op(0.9));
        call("Linear/above", () -> linear.op(4.1));
        call("Linear/end", () -> linear.op(4.0));
        call("Linear/extrapolated", () -> linear.op(4.1, true));
        call("Linear/derivative", () -> linear.derivative(0.9));
        call("Linear/primitive", () -> linear.primitive(4.1));
        call("Linear/one point", () -> new LinearInterpolation(new Array(new double[] {1.0}),
                new Array(new double[] {1.0})).op(1.0));
        final Interpolation logLinear = new LogLinearInterpolation(x, y);
        call("LogLinear/primitive", () -> logLinear.primitive(2.5));
        call("LogLinear/below", () -> logLinear.op(0.9));
        call("LogLinear/negative",
                () -> new LogLinearInterpolation(x, new Array(new double[] {1.0, -1.0, 1.0, 1.0})).op(1.5));
        final Interpolation convex = new ConvexMonotoneInterpolation(x, y, 0.3, 0.7, true, false);
        call("ConvexMonotone/derivative", () -> convex.derivative(2.5));
        call("ConvexMonotone/secondDerivative", () -> convex.secondDerivative(2.5));
        final Interpolation kernel = new KernelInterpolation(x, y, new GaussianKernel(0.0, 1.0));
        call("Kernel/primitive", () -> kernel.primitive(2.5));
        call("Kernel/derivative", () -> kernel.derivative(2.5));
        call("Kernel/secondDerivative", () -> kernel.secondDerivative(2.5));
        final BilinearInterpolation bilinear = new BilinearInterpolation(x, x, new Matrix(4, 4).fill(1.0));
        call("Bilinear/below", () -> bilinear.op(0.9, 2.0));
        call("Bilinear/above", () -> bilinear.op(2.0, 4.1));
        call("Bilinear/extrapolated", () -> bilinear.op(2.0, 4.1, true));
        checkFailures();
    }

    private void copula(final String name, final Copula c) {
        call(name + "/first", () -> c.apply(1.1, 0.5));
        call(name + "/second", () -> c.apply(0.5, -0.1));
    }

    @Test
    public void copulas() {
        copula("Clayton", new ClaytonCopula(1.0));
        copula("Frank", new FrankCopula(1.0));
        copula("Galambos", new GalambosCopula(1.0));
        copula("Gaussian", new GaussianCopula(0.5));
        copula("Gumbel", new GumbelCopula(2.0));
        copula("HuslerReiss", new HuslerReissCopula(1.0));
        copula("Independent", new IndependentCopula());
        copula("MarshallOlkin", new MarshallOlkinCopula(1.0, 1.0));
        copula("Max", new MaxCopula());
        copula("Min", new MinCopula());
        copula("Plackett", new PlackettCopula(2.0));
        copula("AliMikhailHaq", new AliMikhailHaqCopula(0.5));
        copula("FarlieGumbelMorgenstern", new FarlieGumbelMorgensternCopula(0.5));
        call("Clayton/theta", () -> new ClaytonCopula(-1.1).apply(0.5, 0.5));
        call("Clayton/0", () -> new ClaytonCopula(0.0).apply(0.5, 0.5));
        call("Frank/theta", () -> new FrankCopula(0.0).apply(0.5, 0.5));
        call("Galambos/theta", () -> new GalambosCopula(-0.1).apply(0.5, 0.5));
        call("Gaussian/rho", () -> new GaussianCopula(1.1).apply(0.5, 0.5));
        call("Gumbel/theta", () -> new GumbelCopula(0.9).apply(0.5, 0.5));
        call("HuslerReiss/theta", () -> new HuslerReissCopula(-0.1).apply(0.5, 0.5));
        call("MarshallOlkin/a1", () -> new MarshallOlkinCopula(-0.1, 1.0).apply(0.5, 0.5));
        call("MarshallOlkin/a2", () -> new MarshallOlkinCopula(1.0, -0.1).apply(0.5, 0.5));
        call("Plackett/theta", () -> new PlackettCopula(-0.1).apply(0.5, 0.5));
        call("Plackett/1", () -> new PlackettCopula(1.0).apply(0.5, 0.5));
        call("AliMikhailHaq/theta", () -> new AliMikhailHaqCopula(1.1).apply(0.5, 0.5));
        call("FarlieGumbelMorgenstern/theta", () -> new FarlieGumbelMorgensternCopula(1.1).apply(0.5, 0.5));
        checkFailures();
    }

    @Test
    public void matricesAndOthers() {
        final Matrix indefinite = new Matrix(new double[][] {{1.0, 2.0}, {2.0, 1.0}});
        final Matrix asymmetric = new Matrix(new double[][] {{1.0, 0.5}, {0.4, 1.0}});
        final BiFunction<Matrix, SalvagingAlgorithm, Double> root = (m, a) -> PseudoSqrt.pseudoSqrt(m, a).get(0, 0);
        call("pseudoSqrt/None", () -> root.apply(indefinite, SalvagingAlgorithm.None));
        call("pseudoSqrt/Spectral", () -> root.apply(indefinite, SalvagingAlgorithm.Spectral));
        call("pseudoSqrt/asymmetric", () -> root.apply(asymmetric, SalvagingAlgorithm.Spectral));
        call("rankReducedSqrt/None",
                () -> PseudoSqrt.rankReducedSqrt(indefinite, 1, 1.0, SalvagingAlgorithm.None).get(0, 0));
        call("rankReducedSqrt/Hypersphere",
                () -> PseudoSqrt.rankReducedSqrt(indefinite, 1, 1.0, SalvagingAlgorithm.Hypersphere).get(0, 0));
        call("rankReducedSqrt/rank",
                () -> PseudoSqrt.rankReducedSqrt(indefinite, 0, 1.0, SalvagingAlgorithm.Spectral).get(0, 0));
        call("rankReducedSqrt/percentage",
                () -> PseudoSqrt.rankReducedSqrt(indefinite, 1, 0.0, SalvagingAlgorithm.Spectral).get(0, 0));
        call("Cholesky", () -> CholeskyDecomposition.CholeskyDecomposition(indefinite, false).get(0, 0));
        final Array b = new Array(new double[] {1.0, 0.0});
        call("GMRES/iterations", () -> new GMRES(indefinite::mul, 0, 1.0e-10).solve(b).x.get(0));
        call("GMRES", () -> new GMRES(indefinite::mul, 1, 1.0e-10).solve(b).x.get(0));
        call("GMRES/restart", () -> new GMRES(indefinite::mul, 1, 1.0e-10).solveWithRestart(2, b).x.get(0));
        call("BiCGstab", () -> new BiCGStab(indefinite::mul, 1, 1.0e-10).solve(b).x.get(0));
        call("RungeKutta/minimal step",
                () -> new AdaptiveRungeKutta(1.0e-12, 1.0e-4, 0.5).solve((x, u) -> u, 1.0, 0.0, 1.0));
        call("Histogram/None",
                () -> new Histogram(new double[] {1.0, 2.0, 2.5, 4.0}, Histogram.Algorithm.None).bins());
        call("Histogram/no data", () -> new Histogram(new double[0], 3).bins());
        final PositiveConstraint positive = new PositiveConstraint();
        call("ConstantParameter", () -> new ConstantParameter(-1.0, positive).get(0.0));
        call("ConstantParameter/0", () -> new ConstantParameter(0.0, positive).get(0.0));
        call("ConstantParameter/1", () -> new ConstantParameter(1.0, positive).get(0.0));
        checkFailures();
    }

    @Test
    public void periods() {
        final List<Period> periods = List.of(new Period(1, TimeUnit.Months), new Period(10, TimeUnit.Days),
                new Period(2, TimeUnit.Weeks), new Period(1, TimeUnit.Years), new Period(0, TimeUnit.Days),
                new Period(0, TimeUnit.Months), new Period(30, TimeUnit.Days));
        for (int i = 0; i < periods.size(); i++) {
            final Period p = periods.get(i);
            for (int j = 0; j < periods.size(); j++) {
                final Period q = periods.get(j);
                final String pair = i + "," + j;
                call("Period/sum length/" + pair, () -> p.add(q).length());
                call("Period/sum units/" + pair, () -> p.add(q).units().ordinal());
                call("Period/difference length/" + pair, () -> p.sub(q).length());
                call("Period/less/" + pair, () -> p.lt(q) ? 1.0 : 0.0);
                call("Period/equal/" + pair, () -> p.eq(q) ? 1.0 : 0.0);
            }
            for (final int d : new int[] {0, 2, 3, 5}) {
                call("Period/divided length/" + i + "/" + d, () -> p.div(d).length());
            }
            call("Period/years/" + i, () -> p.years(p));
            call("Period/months/" + i, () -> p.months(p));
            call("Period/weeks/" + i, () -> p.weeks(p));
            call("Period/days/" + i, () -> p.days(p));
            call("Period/frequency/" + i, () -> p.frequency().toInteger());
        }
        call("Period/no frequency", () -> new Period(Frequency.NoFrequency).length());
        call("Period/other frequency", () -> new Period(Frequency.OtherFrequency).length());
        checkFailures();
    }

    @Test
    public void everyCallOfTheReferenceIsMade() {
        solvers();
        integrals();
        distributions();
        interpolations();
        copulas();
        matricesAndOthers();
        periods();
        assertEquals(EXPECTED.keySet(), called);
    }
}
