/*
 (C) Copyright John Maddock 2008.

 Java port of boost/math/distributions/non_central_chi_squared.hpp.
 Use, modification and distribution are subject to the
 Boost Software License, Version 1.0. (See
 http://www.boost.org/LICENSE_1_0.txt)
 */
package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.util.DataFormatters;

/**
 * Boost's non-central chi-squared distribution. C++ QuantLib takes it from Boost where it needs more accuracy than its own
 * {@link NonCentralCumulativeChiSquareDistribution} has.
 */
public final class BoostNonCentralChiSquared {

    private static final double EPSILON = Math.ulp(1.0);
    private static final int MAX_TERMS = 1000000;
    // Boost 1.92 check_non_centrality: double(LLONG_MAX) minus 200 root iterations rounds to 2^63.
    private static final double MAX_NON_CENTRALITY = 0x1.0p63;
    private static final String CONSTRUCTOR_ERROR =
            "Error in function boost::math::non_central_chi_squared_distribution<double>"
            + "::non_central_chi_squared_distribution(double,double): ";

    private final double k;
    private final double l;

    /**
     * @param df  degrees of freedom
     * @param ncp non-centrality
     */
    public BoostNonCentralChiSquared(final double df, final double ncp) {
        if (!(df > 0.0 && df < Double.POSITIVE_INFINITY)) {
            throw new LibraryException(CONSTRUCTOR_ERROR + "Degrees of freedom argument is "
                    + DataFormatters.number(df, 17) + ", but must be > 0 !");
        }
        if (!(ncp >= 0.0 && ncp <= MAX_NON_CENTRALITY)) {
            throw new LibraryException(CONSTRUCTOR_ERROR + "Non centrality parameter is "
                    + DataFormatters.number(ncp, 17) + ", but must be > 0, and a countable value such that x+1 != x");
        }
        this.k = df;
        this.l = ncp;
    }

    /** Probability of a value up to x. */
    public double cdf(final double x) {
        return cdf(x, false);
    }

    /** Probability of a value above x. */
    public double complement(final double x) {
        return cdf(x, true);
    }

    /** Density at x. */
    public double pdf(final double x) {
        QL.require(x >= 0.0, "argument of the chi-squared distribution must not be negative");
        if (l == 0.0) {
            return BoostGamma.gammaPDerivative(0.5 * k, 0.5 * x) / 2.0;
        }
        if (x == 0.0) {
            return 0.0;
        }
        final double x2 = 0.5 * x;
        final double k2 = 0.5 * k;
        final double l2 = 0.5 * l;
        final long mode = (long) l2;
        final double largest = BoostGamma.gammaPDerivative(mode + 1.0, l2) * BoostGamma.gammaPDerivative(k2 + mode, x2);
        if (largest == 0.0) {
            return 0.0;
        }
        double sum = 0.0;
        double term = largest;
        for (long i = mode;; i++) {
            sum += term;
            if (term / sum < EPSILON) {
                break;
            }
            checkConvergence(i - mode);
            term *= l2 * x2 / ((i + 1) * (k2 + i));
        }
        term = largest;
        for (long i = mode - 1; i >= 0; i--) {
            term *= (i + 1) * (k2 + i) / (l2 * x2);
            sum += term;
            if (term / sum < EPSILON) {
                break;
            }
        }
        return sum / 2.0;
    }

    /** The x for which {@code cdf(x)} is p, by Newton's method on logarithms within a bracket. */
    public double quantile(final double p) {
        QL.require(p >= 0.0 && p < 1.0, "probability must be between zero and one");
        if (p == 0.0) {
            return 0.0;
        }
        final boolean upper = p > 0.5;
        final double target = JQuantMath.log(upper ? 1.0 - p : p);
        double x = firstGuess(p);
        double min = 0.0;
        double max = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 400; i++) {
            final double value = cdf(x, upper);
            final double f = value > 0.0 ? JQuantMath.log(value) - target : Double.NEGATIVE_INFINITY;
            if (f == 0.0) {
                return x;
            }
            if (f > 0.0 != upper) {
                max = x;
            } else {
                min = x;
            }
            final double step = f * value / (x * pdf(x));
            double next = x * JQuantMath.exp(upper ? step : -step);
            if (Math.abs(step) < 1.0e-9) {
                // converges with the second power, so what remains is rounding
                return next;
            }
            if (!(next > min && next < max)) {
                next = max == Double.POSITIVE_INFINITY ? 2.0 * x : min == 0.0 ? x / 16.0 : 0.5 * (min + max);
            }
            x = next;
            if (max - min <= Math.ulp(min)) {
                return x;
            }
        }
        throw new LibraryException("no convergence in the quantile of the non-central chi-squared distribution");
    }

    /** Pearson's approximation, or the first term of the series for very small values. */
    private double firstGuess(final double p) {
        final double c = (k + 3.0 * l) / (k + 2.0 * l);
        final double guess = -(l * l) / (k + 3.0 * l) + c * 2.0 * BoostGamma.gammaPInv(0.5 * (k + 2.0 * l) / (c * c), p);
        if (guess >= 0.005) {
            return guess;
        }
        final double logarithm = JQuantMath.log(2.0) + (JQuantMath.log(p) + l / 2.0 + BoostGamma.lgamma(k / 2.0 + 1.0)) * 2.0 / k;
        return Math.max(JQuantMath.exp(logarithm), Double.MIN_NORMAL);
    }

    private double cdf(final double x, final boolean upper) {
        QL.require(x >= 0.0, "argument of the chi-squared distribution must not be negative");
        if (l == 0.0) {
            return upper ? BoostGamma.gammaQ(0.5 * k, 0.5 * x) : BoostGamma.gammaP(0.5 * k, 0.5 * x);
        }
        if (x == 0.0) {
            return upper ? 1.0 : 0.0;
        }
        if (x == Double.POSITIVE_INFINITY) {
            return upper ? 0.0 : 1.0;
        }
        if (x > k + l) {
            return upper ? upperSum(x, 0.0) : -upperSum(x, -1.0);
        }
        final double start = upper ? -1.0 : 0.0;
        final double sum = l < 200.0 ? ding(x, start) : lowerSum(x, start);
        return upper ? -sum : sum;
    }

    /** Upper probability as a sum outwards from the largest Poisson weight. */
    private double upperSum(final double x, final double start) {
        final double lambda = l / 2.0;
        final double del = k / 2.0;
        final double y = x / 2.0;
        final long mode = Math.round(lambda);
        double poisson = BoostGamma.gammaPDerivative(1.0 + mode, lambda);
        double poissonBack = poisson * mode / lambda;
        double gamma = BoostGamma.gammaQ(del + mode, y);
        double x1 = BoostGamma.gammaPDerivative(del + 1.0 + mode, y);
        double x1Back = x1 * (del + mode) / y;
        double gammaBack = gamma - x1Back;
        double sum = start;
        for (long i = mode;; i++) {
            final double term = poisson * gamma;
            sum += term;
            poisson *= lambda / (i + 1);
            gamma += x1;
            x1 *= y / (del + i + 1);
            if ((sum == 0.0 || Math.abs(term / sum) < EPSILON) && term >= poisson * gamma) {
                break;
            }
            checkConvergence(i - mode);
        }
        for (long i = mode - 1; i >= 0; i--) {
            final double term = poissonBack * gammaBack;
            sum += term;
            poissonBack *= i / lambda;
            x1Back *= (del + i) / y;
            gammaBack -= x1Back;
            if (sum == 0.0 || Math.abs(term / sum) < EPSILON) {
                break;
            }
        }
        return sum;
    }

    /** Lower probability by Ding's method. */
    private double ding(final double x, final double start) {
        double t = BoostGamma.gammaPDerivative(k / 2.0 + 1.0, x / 2.0);
        final double lambda = l / 2.0;
        double v = JQuantMath.exp(-lambda);
        double u = v;
        double sum = start + t * v;
        if (sum == 0.0) {
            return sum;
        }
        double term = 0.0;
        for (int i = 1;; i++) {
            t = t * x / (k + 2.0 * i);
            u = u * lambda / i;
            v += u;
            final double last = term;
            term = v * t;
            sum += term;
            if (Math.abs(term / sum) < EPSILON && term <= last) {
                return sum;
            }
            checkConvergence(i);
        }
    }

    /** Lower probability by the method of Benton and Krishnamoorthy, for a large non-centrality. */
    private double lowerSum(final double y, final double start) {
        final double x = y / 2.0;
        final double del = l / 2.0;
        final long mode = Math.round(del);
        final double a = k / 2.0 + mode;
        double gamma = BoostGamma.gammaP(a, x);
        double gammaBack = gamma;
        double poisson = BoostGamma.gammaPDerivative(mode + 1.0, del);
        double poissonBack = poisson;
        double x1 = BoostGamma.gammaPDerivative(a, x);
        double x1Back = x1 * x / a;
        double sum = start + poisson * gamma;
        if (sum == 0.0) {
            return sum;
        }
        double term = 0.0;
        for (long i = 1; i <= mode; i++) {
            x1Back *= (a - i + 1.0) / x;
            gammaBack += x1Back;
            poissonBack = poissonBack * (mode - i + 1) / del;
            final double last = term;
            term = gammaBack * poissonBack;
            sum += term;
            if (Math.abs(term / sum) < EPSILON && term <= last) {
                break;
            }
        }
        for (long i = 1;; i++) {
            x1 = x1 * x / (a + i - 1.0);
            gamma -= x1;
            poisson = poisson * del / (mode + i);
            term = poisson * gamma;
            sum += term;
            if (Math.abs(term / sum) <= EPSILON) {
                return sum;
            }
            checkConvergence(i);
        }
    }

    private static void checkConvergence(final long terms) {
        if (terms >= MAX_TERMS) {
            throw new LibraryException("no convergence in the non-central chi-squared distribution");
        }
    }
}
