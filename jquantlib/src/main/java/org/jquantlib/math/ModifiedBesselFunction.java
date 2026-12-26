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
 */
package org.jquantlib.math;

import org.jquantlib.QL;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Modified Bessel functions of the first and second kind for both real and complex arguments, {@code
 * QuantLib::modifiedBesselFunction_*} (v1.44.1 ql/math/modifiedbessel.{hpp,cpp}).
 *
 * <p>Two regimes per the C++ implementation:
 * <ul>
 *   <li>{@code |x| < 13.0}: Taylor series in {@code Y = x²/4}, weighted
 *       by {@code (x/2)^ν / Γ(1+ν)}. K is a quotient of I at -ν and ν, and near an integer order, where that is 0/0, the
 *       series of Abramowitz and Stegun 9.6.11.</li>
 *   <li>{@code |x| >= 13.0}: 30-term asymptotic expansion of
 *       Hankel/Olver type with two complementary sub-series. K has its own expansion.</li>
 * </ul>
 *
 * <p>Templated unweighted vs exponentially-weighted variants in C++ are
 * implemented in Java as two pairs of static methods sharing a common
 * private kernel. Only the cases actually consumed by JQuantLib (the
 * Heston Fourier-inversion path needs unweighted complex {@code I_ν})
 * are implemented; real-only and exponentially-weighted variants are
 * included for parity with the C++ public surface.
 */
public final class ModifiedBesselFunction {

    private ModifiedBesselFunction() {
    }

    // --- public surface (real) -------------------------------------------

    public static double i(final double nu, final double x) {
        QL.require(x >= 0.0, "negative argument requires complex version of " + "modifiedBesselFunction");
        return realImpl(nu, x, /*expWeighted=*/false);
    }

    public static double iExpWeighted(final double nu, final double x) {
        QL.require(x >= 0.0, "negative argument requires complex version of " + "modifiedBesselFunction");
        return realImpl(nu, x, /*expWeighted=*/true);
    }

    public static double k(final double nu, final double x) {
        return realK(nu, x, /*expWeighted=*/false);
    }

    public static double kExpWeighted(final double nu, final double x) {
        return realK(nu, x, /*expWeighted=*/true);
    }

    // --- public surface (complex) ----------------------------------------

    public static Complex i(final double nu, final Complex z) {
        if ( z.imag() == 0.0 && z.real() >= 0.0 ) {
            return Complex.real(i(nu, z.real()));
        }
        return complexImpl(nu, z, /*expWeighted=*/false);
    }

    public static Complex iExpWeighted(final double nu, final Complex z) {
        if ( z.imag() == 0.0 && z.real() >= 0.0 ) {
            return Complex.real(iExpWeighted(nu, z.real()));
        }
        return complexImpl(nu, z, /*expWeighted=*/true);
    }

    public static Complex k(final double nu, final Complex z) {
        if ( z.imag() == 0.0 && z.real() >= 0.0 ) {
            return Complex.real(k(nu, z.real()));
        }
        return complexK(nu, z, /*expWeighted=*/false);
    }

    public static Complex kExpWeighted(final double nu, final Complex z) {
        if ( z.imag() == 0.0 && z.real() >= 0.0 ) {
            return Complex.real(kExpWeighted(nu, z.real()));
        }
        return complexK(nu, z, /*expWeighted=*/true);
    }

    // --- kernels ---------------------------------------------------------

    private static double realImpl(final double nu, final double x, final boolean expWeighted) {
        if ( Math.abs(x) < 13.0 ) {
            // Taylor series. expWeighted's weightSmallX is exp(-x);
            // unweighted is 1.0.
            final double alpha = JQuantMath.pow(0.5 * x, nu) / new GammaFunction().value(1.0 + nu);
            final double Y = 0.25 * x * x;
            int k = 1;
            double sum = alpha;
            double bk = alpha;
            while ( true ) {
                bk *= Y / (k * (k + nu));
                // Use !(> ...) so NaN/Inf exits the loop (matches C++
                // semantics of `while (std::abs(B_k) > sum*eps)` where
                // NaN-vs-anything compares false → break).
                if ( !(Math.abs(bk) > Math.abs(sum) * Constants.QL_EPSILON) ) {
                    break;
                }
                sum += bk;
                ++k;
                QL.require(k < 1000, "max iterations exceeded");
            }
            return sum * (expWeighted ? JQuantMath.exp(-x) : 1.0);
        } else {
            // Asymptotic expansion (real, real-x).
            double naK = 1.0;
            double sign = 1.0;
            double daK = 1.0;
            double s1 = 1.0;
            double s2 = 1.0;
            for ( int k = 1; k < 30; ++k ) {
                sign *= -1;
                naK *= 4.0 * nu * nu - (2.0 * k - 1.0) * (2.0 * k - 1.0);
                daK *= (8.0 * k) * x;
                final double aK = naK / daK;
                s2 += aK;
                s1 += sign * aK;
            }
            // C++ template specialisation I<Real>::value() returns 0.0,
            // so the i*exp(i*nu*pi)*w2*s2 term cancels out for real x.
            // Result is purely w1*s1 / sqrt(2*pi*x).
            final double w1 = expWeighted ? 1.0 : JQuantMath.exp(x);
            return 1.0 / Math.sqrt(2.0 * Math.PI * x) * (w1 * s1);
        }
    }

    private static double realK(final double nu, final double x, final boolean expWeighted) {
        if ( Math.abs(x) >= 13.0 ) {
            double naK = 1.0;
            double daK = 1.0;
            double s = 1.0;
            for ( int k = 1; k < 30; ++k ) {
                naK *= 4.0 * nu * nu - (2.0 * k - 1.0) * (2.0 * k - 1.0);
                daK *= (8.0 * k) * x;
                s += naK / daK;
            }
            return Math.sqrt(Math.PI / (2.0 * x)) * JQuantMath.exp(expWeighted ? -2.0 * x : -x) * s;
        }
        if ( isNearInteger(nu) ) {
            return realIntegerK(nearestOrder(nu), x) * (expWeighted ? JQuantMath.exp(-x) : 1.0);
        }
        return Math.PI / 2.0 * (realImpl(-nu, x, expWeighted) - realImpl(nu, x, expWeighted))
                / JQuantMath.sin(Math.PI * nu);
    }

    private static Complex complexK(final double nu, final Complex x, final boolean expWeighted) {
        if ( x.abs() >= 13.0 ) {
            double naK = 1.0;
            Complex daK = Complex.ONE;
            Complex s = Complex.ONE;
            for ( int k = 1; k < 30; ++k ) {
                naK *= 4.0 * nu * nu - (2.0 * k - 1.0) * (2.0 * k - 1.0);
                daK = daK.mul(x.mul(8.0 * k));
                s = s.add(quotient(naK, daK));
            }
            return quotient(Math.PI, x.mul(2.0)).sqrt().mul((expWeighted ? x.mul(-2.0) : x.neg()).exp()).mul(s);
        }
        if ( isNearInteger(nu) ) {
            return complexIntegerK(nearestOrder(nu), x).mul(expWeighted ? x.neg().exp() : Complex.ONE);
        }
        return complexImpl(-nu, x, expWeighted).sub(complexImpl(nu, x, expWeighted)).mul(Math.PI / 2.0)
                .div(JQuantMath.sin(Math.PI * nu));
    }

    /** K is even in the order. */
    private static int nearestOrder(final double nu) {
        return (int) Math.floor(Math.abs(nu) + 0.5);
    }

    private static boolean isNearInteger(final double nu) {
        return Math.abs(Math.abs(nu) - Math.floor(Math.abs(nu) + 0.5)) < 1e-9;
    }

    /** The digamma function at a positive integer. */
    private static double digammaInteger(final int m) {
        double s = -0.57721566490153286060651209008240243;
        for ( int j = 1; j < m; ++j ) {
            s += 1.0 / j;
        }
        return s;
    }

    /** K of an integer order, Abramowitz and Stegun 9.6.11, modifiedbessel.cpp:106-155. */
    private static double realIntegerK(final int n, final double x) {
        final double half = 0.5 * x;
        final double y = half * half;

        double sum1 = 0.0;
        if ( n > 0 ) {
            double coeff = 1.0;
            for ( int j = 1; j < n; ++j ) {
                coeff *= j;
            }
            double minusY = 1.0;
            double kFactorial = 1.0;
            for ( int k = 0; k < n; ++k ) {
                if ( k > 0 ) {
                    kFactorial *= k;
                    coeff /= n - k;
                    minusY *= -y;
                }
                sum1 += (coeff / kFactorial) * minusY;
            }
            sum1 *= 0.5 * JQuantMath.pow(half, -(double) n);
        }

        final double sign = n % 2 == 0 ? -1.0 : 1.0;
        final double sum2 = sign * JQuantMath.log(half) * realImpl(n, x, false);

        double sum3 = 0.0;
        double yPower = 1.0;
        double kFactorial = 1.0;
        double nkFactorial = 1.0;
        for ( int j = 1; j <= n; ++j ) {
            nkFactorial *= j;
        }
        double psiK = digammaInteger(1);
        double psiNK = digammaInteger(n + 1);
        for ( int k = 0; k < 1000; ++k ) {
            if ( k > 0 ) {
                kFactorial *= k;
                nkFactorial *= n + k;
                yPower *= y;
                psiK += 1.0 / k;
                psiNK += 1.0 / (n + k);
            }
            final double term = (psiK + psiNK) * yPower / (kFactorial * nkFactorial);
            sum3 += term;
            if ( k > 2 && Math.abs(term) <= Math.abs(sum3) * Constants.QL_EPSILON ) {
                break;
            }
        }
        sum3 *= -sign * 0.5 * JQuantMath.pow(half, n);

        return sum1 + sum2 + sum3;
    }

    /** {@link #realIntegerK} for complex arguments. */
    private static Complex complexIntegerK(final int n, final Complex x) {
        final Complex half = x.mul(0.5);
        final Complex y = half.mul(half);

        Complex sum1 = Complex.ZERO;
        if ( n > 0 ) {
            double coeff = 1.0;
            for ( int j = 1; j < n; ++j ) {
                coeff *= j;
            }
            Complex minusY = Complex.ONE;
            double kFactorial = 1.0;
            for ( int k = 0; k < n; ++k ) {
                if ( k > 0 ) {
                    kFactorial *= k;
                    coeff /= n - k;
                    minusY = minusY.mul(y.neg());
                }
                sum1 = sum1.add(minusY.mul(coeff / kFactorial));
            }
            sum1 = sum1.mul(half.pow(-(double) n).mul(0.5));
        }

        final double sign = n % 2 == 0 ? -1.0 : 1.0;
        final Complex sum2 = half.log().mul(sign).mul(complexImpl(n, x, false));

        Complex sum3 = Complex.ZERO;
        Complex yPower = Complex.ONE;
        double kFactorial = 1.0;
        double nkFactorial = 1.0;
        for ( int j = 1; j <= n; ++j ) {
            nkFactorial *= j;
        }
        double psiK = digammaInteger(1);
        double psiNK = digammaInteger(n + 1);
        for ( int k = 0; k < 1000; ++k ) {
            if ( k > 0 ) {
                kFactorial *= k;
                nkFactorial *= n + k;
                yPower = yPower.mul(y);
                psiK += 1.0 / k;
                psiNK += 1.0 / (n + k);
            }
            final Complex term = yPower.mul(psiK + psiNK).div(kFactorial * nkFactorial);
            sum3 = sum3.add(term);
            if ( k > 2 && term.abs() <= sum3.abs() * Constants.QL_EPSILON ) {
                break;
            }
        }
        sum3 = sum3.mul(half.pow(n).mul(-sign * 0.5));

        return sum1.add(sum2).add(sum3);
    }

    /** a / z in the order of the operations of C++: the expansions for large arguments magnify the last digit. */
    private static Complex quotient(final double a, final Complex z) {
        final int scale = -Math.getExponent(Math.max(Math.abs(z.real()), Math.abs(z.imag())));
        final double c = Math.scalb(z.real(), scale);
        final double d = Math.scalb(z.imag(), scale);
        final double denominator = c * c + d * d;
        return new Complex(Math.scalb(a * c / denominator, scale), Math.scalb(-a * d / denominator, scale));
    }

    private static Complex complexImpl(final double nu, final Complex x, final boolean expWeighted) {
        if ( x.abs() < 13.0 ) {
            final Complex alpha = x.mul(0.5).pow(nu).div(new GammaFunction().value(1.0 + nu));
            final Complex Y = x.mul(x).mul(0.25);
            int k = 1;
            Complex sum = alpha;
            Complex bk = alpha;
            while ( true ) {
                bk = bk.mul(Y.div(k * (k + nu)));
                // Use !(> ...) so NaN/Inf exits the loop (matches C++
                // semantics of `while (std::abs(B_k) > sum*eps)` where
                // NaN-vs-anything compares false → break). Critical for
                // integer-nu inputs where k+nu hits 0 → bk = NaN.
                if ( !(bk.abs() > sum.abs() * Constants.QL_EPSILON) ) {
                    break;
                }
                sum = sum.add(bk);
                ++k;
                QL.require(k < 1000, "max iterations exceeded");
            }
            return sum.mul(expWeighted ? x.neg().exp() : Complex.ONE);
        } else {
            double naK = 1.0;
            double sign = 1.0;
            Complex daK = Complex.ONE;
            Complex s1 = Complex.ONE;
            Complex s2 = Complex.ONE;
            for ( int k = 1; k < 30; ++k ) {
                sign *= -1;
                naK *= 4.0 * nu * nu - (2.0 * k - 1.0) * (2.0 * k - 1.0);
                daK = daK.mul(x.mul(8.0 * k));
                final Complex aK = quotient(naK, daK);
                s2 = s2.add(aK);
                s1 = s1.add(aK.mul(sign));
            }
            final Complex i = Complex.I;
            final Complex w1 = expWeighted ? Complex.ONE : x.exp();
            final Complex w2 = expWeighted ? x.mul(-2.0).exp() : x.neg().exp();
            // 1 / sqrt(2*pi*x) * (w1*s1 + i * exp(i*nu*pi) * w2*s2)
            final Complex pref = quotient(1.0, x.mul(2.0 * Math.PI).sqrt());
            final Complex inuPi = i.mul(nu).mul(Math.PI).exp();
            final Complex t1 = w1.mul(s1);
            final Complex t2 = i.mul(inuPi).mul(w2).mul(s2);
            return pref.mul(t1.add(t2));
        }
    }
}
