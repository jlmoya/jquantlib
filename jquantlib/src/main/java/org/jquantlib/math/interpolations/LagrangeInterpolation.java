/*
 Copyright (C) 2016 Klaus Spanderen
 Copyright (C) 2026 JQuantLib migration contributors.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.math.interpolations;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;

/**
 * Barycentric Lagrange interpolation over a fixed set of x-nodes.
 *
 * <p>Java port of {@code ql/math/interpolations/lagrangeinterpolation.hpp} (QuantLib v1.44.1).
 *
 * <p>Implements the barycentric form of Lagrange interpolation:
 * <pre>
 *   P(x) = [sum_i lambda_i/(x-x_i) * y_i] / [sum_i lambda_i/(x-x_i)]
 * </pre>
 * where the barycentric weights are:
 * <pre>
 *   lambda_i = 1 / prod_{j!=i} (cM1*(x_i - x_j))
 *   with cM1 = 4 / (x_{n-1} - x_0)
 * </pre>
 *
 * <p>Two usage modes:
 * <ol>
 *   <li>Fixed y: construct with both x and y arrays, call {@link #op(double)}.</li>
 *   <li>Variable y: construct with x array (y values are placeholders), call
 *       {@link #value(double[], double)} with updated y values. This is the
 *       pattern used by {@code NormalCLVModel.MappingFunction}.</li>
 * </ol>
 *
 * <p>References:
 * J.-P. Berrut and L.N. Trefethen, Barycentric Lagrange Interpolation,
 * SIAM Review, 46(3):501–517, 2004.
 *
 * @author Jose Moya
 */
public class LagrangeInterpolation extends AbstractInterpolation {

    /**
     * Construct with fixed x-nodes and y-values.
     *
     * @param x x-nodes (must be distinct and sorted)
     * @param y y-values at the x-nodes
     */
    public LagrangeInterpolation(final double[] x, final double[] y) {
        this(new Array(x.clone()), new Array(y.clone()));
    }

    /**
     * Construct with fixed x-nodes; y-values will be supplied dynamically via {@link #value(double[], double)}.
     *
     * @param x x-nodes (must be distinct and sorted)
     */
    public LagrangeInterpolation(final double[] x) {
        this(new Array(x.clone()), new Array(x.length));
    }

    /** Refers to the given arrays, so that a later change of the y-values is seen here. */
    public LagrangeInterpolation(final Array vx, final Array vy) {
        super.impl = new LagrangeInterpolationImpl(vx, vy);
        super.impl.update();
    }

    /**
     * Evaluate the interpolation at {@code x} using externally supplied {@code y}-values. This mirrors the C++
     * {@code LagrangeInterpolation::value(const Array&, Real)} method.
     *
     * @param y y-values (same length as x-nodes)
     * @param x query point
     * @return interpolated value
     */
    public double value(final double[] y, final double x) {
        return value(new Array(y), x);
    }

    public double value(final Array y, final double x) {
        return ((LagrangeInterpolationImpl) super.impl).value(y, x);
    }

    private class LagrangeInterpolationImpl extends AbstractInterpolation.Impl {

        /** Barycentric weights. */
        private final double[] lambda_;

        LagrangeInterpolationImpl(final Array vx, final Array vy) {
            super(vx, vy);
            this.lambda_ = new double[vx.size()];
        }

        @Override
        public void update() {
            final int n = lambda_.length;
            final double cM1 = 4.0 / (vx.last() - vx.first());
            for ( int i = 0; i < n; ++i ) {
                lambda_[i] = 1.0;
                final double xi = vx.get(i);
                for ( int j = 0; j < n; ++j ) {
                    if ( i != j ) {
                        lambda_[i] *= cM1 * (xi - vx.get(j));
                    }
                }
                lambda_[i] = 1.0 / lambda_[i];
            }
        }

        @Override
        public double op(final double x) {
            return value(vy, x);
        }

        @Override
        public double derivative(final double x) {
            final int n = lambda_.length;
            double num = 0.0, den = 0.0, numD = 0.0, denD = 0.0;
            for ( int i = 0; i < n; ++i ) {
                final double xi = vx.get(i);

                if ( Closeness.isCloseEnough(x, xi) ) {
                    // When x coincides with a node, use the closed-form
                    // expression from Berrut & Trefethen (2004) eq. 9.4.
                    double p = 0.0;
                    for ( int j = 0; j < n; ++j ) {
                        if ( i != j ) {
                            p += lambda_[j] / (x - vx.get(j)) * (vy.get(j) - vy.get(i));
                        }
                    }
                    return p / lambda_[i];
                }

                final double alpha = lambda_[i] / (x - xi);
                final double alphaD = -alpha / (x - xi);
                num += alpha * vy.get(i);
                den += alpha;
                numD += alphaD * vy.get(i);
                denD += alphaD;
            }
            return (numD * den - num * denD) / (den * den);
        }

        @Override
        public double primitive(final double x) {
            throw new LibraryException("LagrangeInterpolation primitive is not implemented");
        }

        @Override
        public double secondDerivative(final double x) {
            throw new LibraryException("LagrangeInterpolation secondDerivative is not implemented");
        }

        double value(final Array y, final double x) {
            final int n = lambda_.length;

            final double eps = 10.0 * Constants.QL_EPSILON * Math.abs(x);

            // Binary search for nearest node from below
            int lo = 0, hi = n;
            while ( lo < hi ) {
                final int mid = (lo + hi) >>> 1;
                if ( vx.get(mid) < x - eps )
                    lo = mid + 1;
                else
                    hi = mid;
            }
            // QuantLib v1.44.1 lagrangeinterpolation.hpp:116-121 excludes the upper bound.
            // Keep the exact zero node to avoid division by zero when the window collapses.
            if ( lo < n ) {
                final double node = vx.get(lo);
                if ( node - x < eps || (x == 0.0 && node == 0.0) ) {
                    return y.get(lo);
                }
            }

            // Barycentric formula
            double num = 0.0, den = 0.0;
            for ( int i = 0; i < n; ++i ) {
                final double alpha = lambda_[i] / (x - vx.get(i));
                num += alpha * y.get(i);
                den += alpha;
            }
            return num / den;
        }
    }
}
