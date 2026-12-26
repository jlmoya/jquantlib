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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.math.integrals;

import java.util.function.DoubleSupplier;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.Ops;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Fourier integration used by pricing engines based on characteristic functions.
 *
 * <p>Wraps a quadrature or an adaptive integrator together with the change of variables that maps the semi-infinite range of the
 * integration onto the domain that the algorithm expects. The decay rate {@code c_inf} of the characteristic function along
 * the contour of the integration drives that mapping.
 *
 * <p>Port of {@code QuantLib::FourierIntegration} (v1.44.1 ql/math/integrals/fourierintegration.{hpp,cpp}).
 */
public class FourierIntegration {

    private enum Algorithm {
        GaussLobatto, GaussKronrod, Simpson, Trapezoid, DiscreteTrapezoid, DiscreteSimpson, GaussLaguerre, GaussLegendre,
        GaussChebyshev, GaussChebyshev2nd, ExpSinh, TanhSinh
    }

    private final Algorithm algorithm_;
    private final Integrator integrator_;
    private final GaussianQuadrature gaussianQuadrature_;

    private FourierIntegration(final Algorithm algorithm, final GaussianQuadrature quadrature) {
        this.algorithm_ = algorithm;
        this.integrator_ = null;
        this.gaussianQuadrature_ = quadrature;
    }

    private FourierIntegration(final Algorithm algorithm, final Integrator integrator) {
        this.algorithm_ = algorithm;
        this.integrator_ = integrator;
        this.gaussianQuadrature_ = null;
    }

    /** As the copy constructor of C++: both use the same integrator, so also the same number of evaluations. */
    protected FourierIntegration(final FourierIntegration other) {
        this.algorithm_ = other.algorithm_;
        this.integrator_ = other.integrator_;
        this.gaussianQuadrature_ = other.gaussianQuadrature_;
    }

    // non-adaptive algorithms based on Gaussian quadrature

    /** With 128 nodes. */
    public static FourierIntegration gaussLaguerre() {
        return gaussLaguerre(128);
    }

    /** With at most 192 nodes. */
    public static FourierIntegration gaussLaguerre(final int integrationOrder) {
        QL.require(integrationOrder <= 192, "maximum integraton order (192) exceeded");
        return new FourierIntegration(Algorithm.GaussLaguerre, new GaussLaguerreIntegration(integrationOrder));
    }

    /** With 128 nodes. */
    public static FourierIntegration gaussLegendre() {
        return gaussLegendre(128);
    }

    public static FourierIntegration gaussLegendre(final int integrationOrder) {
        return new FourierIntegration(Algorithm.GaussLegendre, new GaussLegendreIntegration(integrationOrder));
    }

    /** With 128 nodes. */
    public static FourierIntegration gaussChebyshev() {
        return gaussChebyshev(128);
    }

    public static FourierIntegration gaussChebyshev(final int integrationOrder) {
        return new FourierIntegration(Algorithm.GaussChebyshev, new GaussChebyshevIntegration(integrationOrder));
    }

    /** With 128 nodes. */
    public static FourierIntegration gaussChebyshev2nd() {
        return gaussChebyshev2nd(128);
    }

    public static FourierIntegration gaussChebyshev2nd(final int integrationOrder) {
        return new FourierIntegration(Algorithm.GaussChebyshev2nd, new GaussChebyshev2ndIntegration(integrationOrder));
    }

    // adaptive algorithms; Gatheral's version of a formula has to be used with them

    /** With at most 1000 evaluations and without the estimate of the convergence. */
    public static FourierIntegration gaussLobatto(final double relTolerance, final double absTolerance) {
        return gaussLobatto(relTolerance, absTolerance, 1000);
    }

    /** Without the estimate of the convergence. */
    public static FourierIntegration gaussLobatto(final double relTolerance, final double absTolerance,
            final int maxEvaluations) {
        return gaussLobatto(relTolerance, absTolerance, maxEvaluations, false);
    }

    /**
     * The algorithm is recursive: too large a number of evaluations might result in a stack overflow. A tolerance of
     * {@link Constants#NULL_REAL} is not used.
     */
    public static FourierIntegration gaussLobatto(final double relTolerance, final double absTolerance,
            final int maxEvaluations, final boolean useConvergenceEstimate) {
        return new FourierIntegration(Algorithm.GaussLobatto,
                new GaussLobattoIntegral(maxEvaluations, absTolerance, relTolerance, useConvergenceEstimate));
    }

    // usually these algorithms converge poorly

    /** With at most 1000 evaluations. */
    public static FourierIntegration gaussKronrod(final double absTolerance) {
        return gaussKronrod(absTolerance, 1000);
    }

    public static FourierIntegration gaussKronrod(final double absTolerance, final int maxEvaluations) {
        return new FourierIntegration(Algorithm.GaussKronrod, new GaussKronrodAdaptive(absTolerance, maxEvaluations));
    }

    /** With at most 1000 evaluations. */
    public static FourierIntegration simpson(final double absTolerance) {
        return simpson(absTolerance, 1000);
    }

    public static FourierIntegration simpson(final double absTolerance, final int maxEvaluations) {
        return new FourierIntegration(Algorithm.Simpson, new SimpsonIntegral(absTolerance, maxEvaluations));
    }

    /** With at most 1000 evaluations. */
    public static FourierIntegration trapezoid(final double absTolerance) {
        return trapezoid(absTolerance, 1000);
    }

    public static FourierIntegration trapezoid(final double absTolerance, final int maxEvaluations) {
        return new FourierIntegration(Algorithm.Trapezoid, new TrapezoidIntegral< TrapezoidIntegral.Default >(
                TrapezoidIntegral.Default.class, absTolerance, maxEvaluations));
    }

    /** With 1000 evaluations. */
    public static FourierIntegration discreteSimpson() {
        return discreteSimpson(1000);
    }

    public static FourierIntegration discreteSimpson(final int evaluations) {
        return new FourierIntegration(Algorithm.DiscreteSimpson, new DiscreteSimpsonIntegrator(evaluations));
    }

    /** With 1000 evaluations. */
    public static FourierIntegration discreteTrapezoid() {
        return discreteTrapezoid(1000);
    }

    public static FourierIntegration discreteTrapezoid(final int evaluations) {
        return new FourierIntegration(Algorithm.DiscreteTrapezoid, new DiscreteTrapezoidIntegrator(evaluations));
    }

    /** With a relative tolerance of 1e-8. */
    public static FourierIntegration expSinh() {
        return expSinh(1e-8);
    }

    public static FourierIntegration expSinh(final double relTolerance) {
        return new FourierIntegration(Algorithm.ExpSinh, new ExpSinhIntegral(relTolerance));
    }

    /** With a relative tolerance of 1e-8. */
    public static FourierIntegration tanhSinh() {
        return tanhSinh(1e-8);
    }

    public static FourierIntegration tanhSinh(final double relTolerance) {
        return new FourierIntegration(Algorithm.TanhSinh, new TanhSinhIntegral(relTolerance));
    }

    /**
     * The upper limit of Andersen and Piterbarg: the larger root of {@code c_inf*u + log(u) + log(epsilon)} and, if there is
     * one, of {@code 0.5*v0*t*u*u + log(u) + log(epsilon)}.
     */
    public static double andersenPiterbargIntegrationLimit(final double c_inf, final double epsilon, final double v0,
            final double t) {
        final double logEpsilon = JQuantMath.log(epsilon);

        final double uMaxGuess = -logEpsilon / c_inf;
        final double uMaxStep = 0.1 * uMaxGuess;
        final double uMax = new Brent().solve((Ops.DoubleOp) u -> c_inf * u + JQuantMath.log(u) + logEpsilon,
                Constants.QL_EPSILON * uMaxGuess, uMaxGuess, uMaxStep);

        try {
            final double v0T2 = 0.5 * v0 * t;
            final double uHatMaxGuess = Math.sqrt(-logEpsilon / v0T2);
            final double uHatMax = new Brent().solve((Ops.DoubleOp) u -> v0T2 * u * u + JQuantMath.log(u) + logEpsilon,
                    Constants.QL_EPSILON * uHatMaxGuess, uHatMaxGuess, 0.001 * uHatMaxGuess);
            return CppMath.max(uMax, uHatMax);
        } catch ( final LibraryException e ) {
            return uMax;
        }
    }

    /** The evaluations of the last integration, or the order of a Gaussian quadrature. */
    public int numberOfEvaluations() {
        return integrator_ != null ? integrator_.numberOfEvaluations() : gaussianQuadrature_.order();
    }

    public boolean isAdaptiveIntegration() {
        return switch ( algorithm_ ) {
        case GaussLobatto, GaussKronrod, Simpson, Trapezoid, ExpSinh, TanhSinh -> true;
        default -> false;
        };
    }

    /** Integrates {@code f} from zero to infinity. */
    public double calculate(final double c_inf, final Ops.DoubleOp f) {
        return calculate(c_inf, f, null, 1.0);
    }

    /** Integrates {@code f} from zero to {@code maxBound}, or to infinity for {@link Constants#NULL_REAL}. */
    public double calculate(final double c_inf, final Ops.DoubleOp f, final double maxBound) {
        return calculate(c_inf, f, () -> maxBound);
    }

    public double calculate(final double c_inf, final Ops.DoubleOp f, final DoubleSupplier maxBound) {
        return calculate(c_inf, f, maxBound, 1.0);
    }

    /**
     * Integrates {@code f}.
     *
     * @param c_inf    exponential decay of the integrand, which maps the half line to a finite interval
     * @param maxBound upper limit; {@code null} or a value of {@link Constants#NULL_REAL} stands for infinity. The Gaussian
     *                 quadratures, exp-sinh and tanh-sinh do not use it and integrate to infinity
     * @param scaling  factor on the argument of {@code f}, only used by exp-sinh
     */
    public double calculate(final double c_inf, final Ops.DoubleOp f, final DoubleSupplier maxBound,
            final double scaling) {
        return switch ( algorithm_ ) {
        case GaussLaguerre -> gaussianQuadrature_.op(f);
        case GaussLegendre, GaussChebyshev, GaussChebyshev2nd -> gaussianQuadrature_.op(x -> {
            final double y = (1.0 - x) * c_inf;
            return y > Constants.QL_EPSILON ? f.op(-JQuantMath.log(0.5 - 0.5 * x) / c_inf) / y : 0.0;
        });
        case ExpSinh -> scaling * integrator_.op(x -> f.op(scaling * x), 0.0, Constants.QL_MAX_REAL);
        case TanhSinh -> integrator_.op(f, 0.0, Constants.QL_MAX_REAL);
        case Simpson, Trapezoid, GaussLobatto, GaussKronrod -> finite(f, maxBound, fromUnitInterval(c_inf, f));
        case DiscreteTrapezoid, DiscreteSimpson -> {
            final Ops.DoubleOp mapped = fromUnitInterval(c_inf, f);
            yield finite(f, maxBound, x -> mapped.op(1.0 - x));
        }
        };
    }

    /** Integrates {@code f} to the upper limit, or without one {@code mapped} from zero to one. */
    private double finite(final Ops.DoubleOp f, final DoubleSupplier maxBound, final Ops.DoubleOp mapped) {
        final double upper = maxBound != null ? maxBound.getAsDouble() : Constants.NULL_REAL;
        return upper != Constants.NULL_REAL ? integrator_.op(f, 0.0, upper) : integrator_.op(mapped, 0.0, 1.0);
    }

    private static Ops.DoubleOp fromUnitInterval(final double c_inf, final Ops.DoubleOp f) {
        return x -> x * c_inf > Constants.QL_EPSILON ? f.op(-JQuantMath.log(x) / c_inf) / (x * c_inf) : 0.0;
    }
}
