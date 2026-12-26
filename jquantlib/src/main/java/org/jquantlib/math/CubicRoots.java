/*
 Copyright (C) 2021 Nick Thompson
 Copyright (C) 2026 Jose Moya

 Ported from boost/math/tools/cubic_roots.hpp and boost/math/tools/roots.hpp. Use, modification and distribution are
 subject to the Boost Software License, Version 1.0. (See http://www.boost.org/LICENSE_1_0.txt)
 */

package org.jquantlib.math;

import java.util.Arrays;

import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Real roots of a cubic equation, as {@code boost::math::tools::cubic_roots}, which C++ QuantLib uses.
 *
 * @author Jose Moya
 */
public final class CubicRoots {

    private CubicRoots() {
        // only static members
    }

    /**
     * Solves {@code ax^3 + bx^2 + cx + d = 0}. Follows Numerical Recipes, chapter 5, section 6.
     *
     * @return three values: the real roots in ascending order, then NaN for each root that is missing
     */
    public static double[] cubicRoots(final double a, final double b, final double c, final double d) {
        final double[] roots = { Double.NaN, Double.NaN, Double.NaN };
        if ( a == 0.0 ) {
            if ( b != 0.0 ) {
                System.arraycopy(quadraticRoots(b, c, d), 0, roots, 0, 2);
            } else if ( c != 0.0 ) {
                roots[0] = -d / c;
            } else if ( d == 0.0 ) {
                Arrays.fill(roots, 0.0);
            }
            return roots;
        }
        if ( d == 0.0 ) {
            System.arraycopy(quadraticRoots(a, b, c), 0, roots, 0, 2);
            roots[2] = 0.0;
            Arrays.sort(roots);
            return roots;
        }
        final double p = b / a;
        final double q = c / a;
        final double r = d / a;
        final double Q = (p * p - 3 * q) / 9;
        final double R = (2 * p * p * p - 9 * p * q + 27 * r) / 54;
        if ( R * R < Q * Q * Q ) {
            final double rtQ = Math.sqrt(Q);
            final double theta = Math.acos(R / (Q * rtQ)) / 3;
            final double st = JQuantMath.sin(theta);
            final double ct = JQuantMath.cos(theta);
            roots[0] = -2 * rtQ * ct - p / 3;
            roots[1] = -rtQ * (-ct + Math.sqrt(3.0) * st) - p / 3;
            roots[2] = rtQ * (ct + Math.sqrt(3.0) * st) - p / 3;
        } else {
            final double arg = R * R - Q * Q * Q;
            final double A = (R >= 0.0 ? -1 : 1) * Math.cbrt(Math.abs(R) + Math.sqrt(arg));
            final double B = A != 0.0 ? Q / A : 0.0;
            roots[0] = A + B - p / 3;
            // two equal roots: any rounding moves them into the complex plane, so the comparison is exact
            if ( A == B || arg == 0.0 ) {
                roots[1] = -A - p / 3;
                roots[2] = -A - p / 3;
            }
        }
        // one step of Halley's method for each root
        for ( int i = 0; i < roots.length; i++ ) {
            final double x = roots[i];
            final double f = Math.fma(Math.fma(Math.fma(a, x, b), x, c), x, d);
            final double df = Math.fma(Math.fma(3 * a, x, 2 * b), x, c);
            if ( df != 0.0 ) {
                final double d2f = Math.fma(6 * a, x, 2 * b);
                final double denom = 2 * df * df - f * d2f;
                roots[i] = denom != 0.0 ? x - 2 * f * df / denom : x - f / df;
            }
        }
        Arrays.sort(roots);
        return roots;
    }

    /** The real roots of {@code ax^2 + bx + c = 0} in ascending order, or two NaN. */
    private static double[] quadraticRoots(final double a, final double b, final double c) {
        if ( b == 0.0 ) {
            final double x0 = Math.sqrt(-c / a); // NaN if there is no real root
            return new double[] { -x0, x0 };
        }
        final double w = 4 * a * c;
        final double discriminant = Math.fma(b, b, -w) + Math.fma(-c, 4 * a, w);
        if ( discriminant < 0.0 ) {
            return new double[] { Double.NaN, Double.NaN };
        }
        final double q = -(b + Math.copySign(Math.sqrt(discriminant), b)) / 2.0;
        final double x0 = q / a;
        final double x1 = c / q;
        return x0 < x1 ? new double[] { x0, x1 } : new double[] { x1, x0 };
    }

}
