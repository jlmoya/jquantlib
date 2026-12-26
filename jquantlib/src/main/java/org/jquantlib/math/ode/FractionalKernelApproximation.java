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
import org.jquantlib.math.Ops;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Approximation of the fractional kernel by a sum of exponentials.
 *
 * <p>The kernel {@code K(t) = t^(alpha - 1) / Gamma(alpha)} with {@code alpha} in (0, 1] is the Laplace transform of the measure
 * {@code mu(dx) = x^(-alpha) / (Gamma(alpha) Gamma(1 - alpha)) dx}. For a partition {@code 0 = eta_0 < eta_1 < ... < eta_n} the
 * mass {@code c_i} of each interval is put on its barycentre {@code x_i}, which gives {@code sum c_i exp(-x_i t)}. Both are not
 * negative, so the approximation is completely monotone as the kernel is. For {@code alpha} to one the first interval takes the
 * whole mass, and the approximation becomes the constant kernel.
 *
 * <p>References: E. Abi Jaber, Lifting the Heston model, Quantitative Finance 19(12), 1995-2013 (2019); E. Abi Jaber and O. El
 * Euch, Multifactor approximation of rough volatility models, SIAM Journal on Financial Mathematics 10(2), 309-349 (2019).
 *
 * <p>Port of {@code QuantLib::FractionalKernelApproximation} (v1.44.1 ql/math/ode/fractionalkernelapproximation.hpp:98).
 */
public class FractionalKernelApproximation implements Ops.DoubleOp {

    private final Array c_;
    private final Array x_;

    /**
     * @param alpha order of the kernel, in (0, 1]
     * @param n     number of exponentials
     * @param tMax  end of the interval in which the approximation is used
     */
    public FractionalKernelApproximation(final double alpha, final int n, final double tMax) {
        if ( !(tMax > 0.0) ) {
            throw new LibraryException("tMax (" + number(tMax) + ") must be positive");
        }
        QL.require(n > 0, "at least one factor required");
        // Both ends of the partition have to move with n: the first interval is never divided, and the upper end stands for the
        // singularity at the origin. The exponents are empirical.
        final double etaLo = 1.0 / (Math.sqrt(n) * tMax);
        final double etaHi = 4.0 * JQuantMath.pow(n, 2.5) / tMax;
        if ( !(alpha > 0.0 && alpha <= 1.0) ) {
            throw new LibraryException("fractional order alpha (" + number(alpha) + ") must be in (0, 1]");
        }
        if ( !(etaLo > 0.0 && etaHi >= etaLo) ) {
            throw new LibraryException("partition endpoints (" + number(etaLo) + ", " + number(etaHi)
                    + ") must satisfy 0 < etaLo <= etaHi");
        }

        final double b = 1.0 - alpha;
        final double norm = norm(b);
        c_ = new Array(n);
        x_ = new Array(n);

        // a single node has to be at the fast end, so that [0, eta_1] has the whole mass
        final double eta1 = n == 1 ? etaHi : etaLo;
        c_.set(0, JQuantMath.pow(eta1, b) * norm);
        x_.set(0, b / (1.0 + b) * eta1);
        if ( n == 1 ) {
            return;
        }

        final double dL = JQuantMath.log(etaHi / etaLo) / (n - 1);
        final double r = JQuantMath.exp(dL);
        // with expm1 the differences eta_i^b - eta_{i-1}^b, which cancel for alpha to one, are never formed
        final double weightFactor = Math.expm1(b * dL) * norm;
        final double rateFactor = expm1OverX((1.0 + b) * dL) / expm1OverX(b * dL);
        double eta = eta1;
        for ( int i = 1; i < n; ++i ) {
            c_.set(i, JQuantMath.pow(eta, b) * weightFactor);
            x_.set(i, eta * rateFactor);
            eta *= r;
        }
    }

    /** {@code (exp(y) - 1) / y}, continuous at the origin. */
    private static double expm1OverX(final double y) {
        return Math.abs(y) < 1e-8 ? 1.0 + 0.5 * y : Math.expm1(y) / y;
    }

    /**
     * {@code sin(pi b) / (pi b)}, which is {@code 1 / ((1 - alpha) Gamma(alpha) Gamma(1 - alpha))} for {@code b = 1 - alpha} but
     * does not overflow for {@code alpha} to one.
     */
    private static double norm(final double b) {
        final double y = Math.PI * b;
        return Math.abs(y) < 1e-8 ? 1.0 - y * y / 6.0 : JQuantMath.sin(y) / y;
    }

    /** The weights {@code c_i}. */
    public Array weights() {
        return c_.clone();
    }

    /** The rates {@code x_i} of the mean reversion. */
    public Array rates() {
        return x_.clone();
    }

    public int size() {
        return c_.size();
    }

    /** The approximation at the time {@code t}. */
    @Override
    public double op(final double t) {
        double value = 0.0;
        for ( int i = 0; i < c_.size(); ++i ) {
            value += c_.get(i) * JQuantMath.exp(-x_.get(i) * t);
        }
        return value;
    }
}
