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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2026 Colin Alberts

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

package org.jquantlib.math.ode;

import static org.jquantlib.util.DataFormatters.number;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Quadrature weights of the product-trapezoidal Riemann-Liouville integral.
 *
 * <p>The weights depend only on the order {@code alpha} of the integration and on the number of steps. Those who integrate
 * repeatedly on the same grid, as the characteristic function of the rough Heston model does once for each quadrature node, can
 * build them once.
 *
 * <p>Port of {@code QuantLib::RiemannLiouvilleWeights} (v1.44.1 ql/math/ode/fractionaladams.hpp:131).
 */
public class RiemannLiouvilleWeights {

    private final double alpha_;
    private final int steps_;
    private final double gamma_;
    /** The last value of the grid has the weight one, which is not stored. */
    private final double[] w_;

    public RiemannLiouvilleWeights(final double alpha, final int steps) {
        requireOrder(alpha);
        QL.require(steps > 0, "at least one grid step required");
        this.alpha_ = alpha;
        this.steps_ = steps;
        this.gamma_ = new GammaFunction().value(alpha + 2.0);
        this.w_ = new double[steps];

        // m ^ (alpha + 1)
        final double[] powers = new double[steps + 2];
        for ( int m = 0; m <= steps + 1; ++m ) {
            powers[m] = JQuantMath.pow(m, alpha + 1.0);
        }
        w_[0] = powers[steps - 1] - (steps - 1 - alpha) * JQuantMath.pow(steps, alpha);
        for ( int j = 1; j < steps; ++j ) {
            final int k = steps - j;
            w_[j] = powers[k + 1] + powers[k - 1] - 2.0 * powers[k];
        }
    }

    /**
     * The Riemann-Liouville fractional integral of order {@code alpha >= 0} of a function with the values {@code y} on a uniform
     * grid.
     *
     * <p>The piecewise linear interpolation is integrated against the kernel. For {@code alpha = 1} this is the trapezoidal rule,
     * and for {@code alpha} to zero it is the last value. The weights are built at every call.
     *
     * <p>Port of {@code QuantLib::riemannLiouvilleIntegral} (v1.44.1 ql/math/ode/fractionaladams.hpp:206).
     */
    public static double riemannLiouvilleIntegral(final double[] y, final double alpha, final double dt) {
        requireArguments(y.length, alpha, dt);
        return new RiemannLiouvilleWeights(alpha, y.length - 1).integrate(y, dt);
    }

    /** The same integral of a complex function. */
    public static Complex riemannLiouvilleIntegral(final Complex[] y, final double alpha, final double dt) {
        requireArguments(y.length, alpha, dt);
        return new RiemannLiouvilleWeights(alpha, y.length - 1).integrate(y, dt);
    }

    public double alpha() {
        return alpha_;
    }

    /** The integral over the whole grid of a function with the values {@code y} at points with the distance {@code dt}. */
    public double integrate(final double[] y, final double dt) {
        requireGrid(y.length, dt);
        double sum = 0.0;
        for ( int j = 0; j < steps_; ++j ) {
            sum += w_[j] * y[j];
        }
        sum += y[steps_];
        return JQuantMath.pow(dt, alpha_) / gamma_ * sum;
    }

    /** The same integral of a complex function. */
    public Complex integrate(final Complex[] y, final double dt) {
        requireGrid(y.length, dt);
        double re = 0.0;
        double im = 0.0;
        for ( int j = 0; j < steps_; ++j ) {
            re += w_[j] * y[j].real();
            im += w_[j] * y[j].imag();
        }
        return new Complex(re, im).add(y[steps_]).mul(JQuantMath.pow(dt, alpha_) / gamma_);
    }

    private static void requireArguments(final int size, final double alpha, final double dt) {
        requireOrder(alpha);
        QL.require(size >= 2, "at least two grid values required");
        requireSpacing(dt);
    }

    private static void requireOrder(final double alpha) {
        if ( !(alpha >= 0.0) ) {
            throw new LibraryException("integration order alpha (" + number(alpha) + ") must be non-negative");
        }
    }

    private void requireGrid(final int size, final double dt) {
        if ( size != steps_ + 1 ) {
            throw new LibraryException(
                    "grid size (" + size + ") does not match the weights (" + (steps_ + 1) + " values expected)");
        }
        requireSpacing(dt);
    }

    private static void requireSpacing(final double dt) {
        if ( !(dt > 0.0) ) {
            throw new LibraryException("grid spacing dt (" + number(dt) + ") must be positive");
        }
    }
}
