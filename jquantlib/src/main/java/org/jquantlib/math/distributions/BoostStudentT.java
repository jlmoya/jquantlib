/*
 (C) Copyright John Maddock 2006.
 (C) Copyright Paul A. Bristow 2006, 2012, 2017.
 (C) Copyright Thomas Mang 2012.

 Java port of boost/math/distributions/students_t.hpp.
 Use, modification and distribution are subject to the
 Boost Software License, Version 1.0. (See
 http://www.boost.org/LICENSE_1_0.txt)
 */
package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Boost's Student's t distribution. C++ QuantLib takes it from Boost where it needs more accuracy than its own
 * {@link CumulativeStudentDistribution} and {@link InverseCumulativeStudent} have.
 */
public final class BoostStudentT {

    private static final double EPSILON = Math.ulp(1.0);

    private final double df;
    /** Density at zero. */
    private final double peak;

    public BoostStudentT(final double df) {
        QL.require(df > 0.0 && df < Double.POSITIVE_INFINITY, "degrees of freedom must be positive");
        this.df = df;
        this.peak = 1.0 / (Math.sqrt(df) * BoostGamma.beta(df / 2.0, 0.5));
    }

    /** Density at x. */
    public double pdf(final double x) {
        return peak * JQuantMath.exp(-Math.log1p(x * x / df) * (1.0 + df) / 2.0);
    }

    /** Probability of a value up to x. */
    public double cdf(final double x) {
        return x > 0.0 ? 1.0 - tail(x) : tail(-x);
    }

    /** The x for which {@code cdf(x)} is p. */
    public double quantile(final double p) {
        QL.require(p > 0.0 && p < 1.0, "probability must be between zero and one");
        if (p == 0.5) {
            return 0.0;
        }
        final double q = p > 0.5 ? 1.0 - p : p;
        // The logarithm of the tail is concave in the logarithm of x, so Newton's method converges from any point below.
        double x = (0.5 - q) / peak;
        for (int i = 0; i < 200; i++) {
            final double t = tail(x);
            // at most a factor e at once, so that the tail does not vanish
            final double change = Math.min((JQuantMath.log(t) - JQuantMath.log(q)) * t / (x * pdf(x)), 1.0);
            x *= JQuantMath.exp(change);
            if (Math.abs(change) < 1.0e-9) {
                return p > 0.5 ? x : -x;
            }
        }
        throw new LibraryException("no convergence in the quantile of Student's t distribution");
    }

    /** Probability of a value above x, for x from zero on. */
    private double tail(final double x) {
        final double x2 = x * x;
        if (x2 < 3.0) {
            return 0.5 - 0.5 * incompleteBeta(0.5, df / 2.0, x2 / (df + x2), x2);
        }
        return 0.5 * incompleteBeta(df / 2.0, 0.5, df / (df + x2), x2);
    }

    /** Regularized incomplete beta function at z or 1 - z = x2 / (df + x2), by its continued fraction. */
    private double incompleteBeta(final double a, final double b, final double z, final double x2) {
        if (z == 0.0) {
            return 0.0;
        }
        final double power = JQuantMath.exp(-0.5 * df * Math.log1p(x2 / df));
        final double front = power * Math.sqrt(x2 / (df + x2)) * peak * Math.sqrt(df) / a;
        double c = 1.0;
        double d = 1.0 / (1.0 - (a + b) * z / (a + 1.0));
        double f = d;
        for (int m = 1; m < 100000; m++) {
            final double even = m * (b - m) * z / ((a + 2 * m - 1.0) * (a + 2 * m));
            d = 1.0 / (1.0 + even * d);
            c = 1.0 + even / c;
            f *= d * c;
            final double odd = -(a + m) * (a + b + m) * z / ((a + 2 * m) * (a + 2 * m + 1.0));
            d = 1.0 / (1.0 + odd * d);
            c = 1.0 + odd / c;
            final double delta = d * c;
            f *= delta;
            if (Math.abs(delta - 1.0) <= 4.0 * EPSILON) {
                return front * f;
            }
        }
        throw new LibraryException("no convergence in the incomplete beta function");
    }
}
