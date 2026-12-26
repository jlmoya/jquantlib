/*
 (C) Copyright John Maddock 2006.
 (C) Copyright Paul A. Bristow 2006, 2012, 2017.
 (C) Copyright Thomas Mang 2012.

 Java port of boost/math/distributions/students_t.hpp and boost/math/special_functions/detail/t_distribution_inv.hpp.
 Use, modification and distribution are subject to the
 Boost Software License, Version 1.0. (See
 http://www.boost.org/LICENSE_1_0.txt)
 */
package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Boost's Student's t distribution. C++ QuantLib takes it from Boost where it needs more accuracy than its own
 * {@link CumulativeStudentDistribution} has, and for {@link InverseCumulativeStudent}.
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
        final boolean invert = p > 0.5;
        final double u = invert ? 1.0 - p : p;
        final double x;
        if (df == 1.0) {
            x = -JQuantMath.cos(Math.PI * u) / JQuantMath.sin(Math.PI * u);
        } else if (df == 2.0) {
            x = (2.0 * u - 1.0) / Math.sqrt(2.0 * u * (1.0 - u));
        } else if (df == 4.0) {
            final double rootAlpha = Math.sqrt(4.0 * u * (1.0 - u));
            x = -Math.sqrt(4.0 * JQuantMath.cos(Math.acos(rootAlpha) / 3.0) / rootAlpha - 4.0);
        } else if (df < 3.0) {
            // Boost has other methods here; QuantLib has no such numbers of degrees of freedom
            x = quantileByNewton(u);
        } else if (df >= 1.0e20) {
            x = normalQuantile(u);
        } else {
            x = halleyStep(estimate(u), u);
        }
        return invert ? -x : x;
    }

    private static double normalQuantile(final double u) {
        return -BoostErf.erfcInv(2.0 * u) * Constants.M_SQRT2;
    }

    /** A first value of the quantile for u up to 0.5. */
    private double estimate(final double u) {
        if (df == 6.0 && u >= 1.0e-150) {
            // Boost leaves its loop after one of Newton's steps
            final double a = 4.0 * (u - u * u);
            double p = 6.0 * (1.0 + 0.85498797333834849467655443627193 * (1.0 / Math.cbrt(a) - 1.0));
            final double p2 = p * p;
            final double p4 = p2 * p2;
            final double p5 = p * p4;
            p = 2.0 * (8.0 * a * p5 - 270.0 * p2 + 2187.0) / (5.0 * (4.0 * a * p4 - 216.0 * p - 243.0));
            return -Math.sqrt(p - df);
        }
        return df > 0x10000000 ? normalQuantile(u) : hill(u);
    }

    /**
     * G. W. Hill, Algorithm 396, Student's t-quantiles, Communications of the ACM 13(10), 1970. Boost has some of the
     * constants in single precision.
     */
    private double hill(final double u) {
        final double a = 1.0 / (df - 0.5f);
        final double b = 48.0 / (a * a);
        double c = ((20700.0 * a / b - 98.0) * a - 16.0) * a + 96.36f;
        final double d = ((94.5f / (b + c) - 3.0) / b + 1.0) * Math.sqrt(a * Math.PI / 2.0) * df;
        double y = JQuantMath.pow(d * 2.0 * u, 2.0 / df);
        if (y > 0.05f + a) {
            // expansion about the normal distribution
            final double x = normalQuantile(u);
            y = x * x;
            if (df < 5.0) {
                c += 0.3f * (df - 4.5f) * (x + 0.6f);
            }
            c += (((0.05f * d * x - 5.0) * x - 7.0) * x - 2.0) * x + b;
            y = (((((0.4f * y + 6.3f) * y + 36.0) * y + 94.5f) / c - y - 3.0) / b + 1.0) * x;
            y = Math.expm1(a * y * y);
        } else {
            y = ((1.0 / (((df + 6.0) / (df * y) - 0.089f * d - 0.822f) * (df + 2.0) * 3.0) + 0.5 / (df + 4.0)) * y - 1.0)
                    * (df + 1.0) / (df + 2.0) + 1.0 / y;
        }
        return -Math.sqrt(df * y);
    }

    /**
     * The estimate t &lt; 0 after one step of Halley's method. Far in the tail the cube underflows. Without p1 the step only
     * halves t for three degrees of freedom, and beyond it overflows.
     */
    private double halleyStep(final double t, final double p) {
        final double t2 = t * t;
        final double xb = df / (df + t2);
        final double y = t2 / (df + t2);
        if (t == 0.0 || xb == 0.0) {
            return t;
        }
        final double p0 = tail(-t) - p;
        final double power = JQuantMath.exp(-0.5 * df * Math.log1p(t2 / df));
        final double f1 = power * Math.sqrt(y) * peak * Math.sqrt(df) / (y * xb);
        final double p1 = f1 * Math.sqrt(y * xb * xb * xb / df);
        final double p2 = t * (df + 1.0) / (t * t + df);
        final double x = -t + p0 / (p1 + p0 * p2 / 2.0);
        QL.require(!Double.isInfinite(x), "numeric overflow in the quantile of Student's t distribution");
        return -x;
    }

    private double quantileByNewton(final double q) {
        // The logarithm of the tail is concave in the logarithm of x, so Newton's method converges from any point below.
        double x = (0.5 - q) / peak;
        for (int i = 0; i < 200; i++) {
            final double t = tail(x);
            // at most a factor e at once, so that the tail does not vanish
            final double change = Math.min((JQuantMath.log(t) - JQuantMath.log(q)) * t / (x * pdf(x)), 1.0);
            x *= JQuantMath.exp(change);
            if (Math.abs(change) < 1.0e-9) {
                return -x;
            }
        }
        throw new LibraryException("no convergence in the quantile of Student's t distribution");
    }

    /** Probability of a value above x, for x from zero on. */
    private double tail(final double x) {
        final double x2 = x * x;
        final double z = df / (df + x2);
        final double y = x2 / (df + x2);
        if (x2 < 3.0) {
            return 0.5 - 0.5 * incompleteBeta(0.5, df / 2.0, y, z, x2);
        }
        return 0.5 * incompleteBeta(df / 2.0, 0.5, z, y, x2);
    }

    /** Regularized incomplete beta function at z = 1 - y, by Boost's continued fraction. */
    private double incompleteBeta(final double a, final double b, final double z, final double y, final double x2) {
        if (z == 0.0) {
            return 0.0;
        }
        final double front = JQuantMath.exp(-0.5 * df * Math.log1p(x2 / df)) * Math.sqrt(x2 / (df + x2)) * peak
                * Math.sqrt(df);
        double c = a * (a * y - b * z + 1.0) / (a + 1.0);
        double f = c;
        double d = 0.0;
        for (int m = 1; m < 100000; m++) {
            final double low = a + 2 * m - 1.0;
            final double numerator = (m * (a + m - 1.0) / low) * ((a + b + m - 1.0) / low) * (b - m) * z * z;
            final double denominator = m + m * (b - m) * z / low
                    + (a + m) * (a * y - b * z + 1.0 + m * (2.0 - z)) / (low + 2.0);
            d = 1.0 / (denominator + numerator * d);
            c = denominator + numerator / c;
            final double delta = c * d;
            f *= delta;
            if (Math.abs(delta - 1.0) <= EPSILON) {
                return front / f;
            }
        }
        throw new LibraryException("no convergence in the incomplete beta function");
    }
}
