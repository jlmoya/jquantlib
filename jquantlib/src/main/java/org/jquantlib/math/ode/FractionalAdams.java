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
 * Fractional Adams-Bashforth-Moulton predictor-corrector scheme.
 *
 * <p>Solves {@code D^alpha y(t) = f(t, y(t))}, {@code y(0) = y0} for an order {@code alpha} in (0, 1], where {@code D^alpha} is
 * the Caputo fractional derivative. For {@code alpha = 1} it is the classical one-step Adams-Bashforth-Moulton method. The
 * kernel remembers all earlier steps, so the effort grows with the square of the number of steps.
 *
 * <p>Reference: K. Diethelm, N.J. Ford, A.D. Freed, A Predictor-Corrector Approach for the Numerical Solution of Fractional
 * Differential Equations, Nonlinear Dynamics 29, 3-22 (2002).
 *
 * <p>Port of {@code QuantLib::FractionalAdams} (v1.44.1 ql/math/ode/fractionaladams.hpp:54). The template argument of C++ is
 * {@link #solve} for real and {@link #solveComplex} for complex equations.
 */
public class FractionalAdams {

    /** The right hand side {@code f(t, y)} of a real equation. */
    @FunctionalInterface
    public interface OdeFct {
        double apply(double t, double y);
    }

    /** The right hand side {@code f(t, y)} of a complex equation. */
    @FunctionalInterface
    public interface OdeFctC {
        Complex apply(double t, Complex y);
    }

    private final double alpha_;

    public FractionalAdams(final double alpha) {
        if ( !(alpha > 0.0 && alpha <= 1.0) ) {
            throw new LibraryException("fractional order alpha (" + number(alpha) + ") must be in (0, 1]");
        }
        this.alpha_ = alpha;
    }

    /** The solution on the uniform grid {@code 0, tMax / steps, ..., tMax}. */
    public double[] solve(final OdeFct ode, final double y0, final double tMax, final int steps) {
        final Weights w = new Weights(alpha_, tMax, steps);
        final double[] y = new double[steps + 1];
        final double[] f = new double[steps + 1];
        y[0] = y0;
        f[0] = ode.apply(0.0, y0);

        for ( int n = 0; n < steps; ++n ) {
            final double tNext = (n + 1) * w.dt;
            double predictorSum = w.predictor[n] * f[0];
            double correctorSum = w.start(n) * f[0];
            for ( int j = 1; j <= n; ++j ) {
                predictorSum += w.predictor[n - j] * f[j];
                correctorSum += w.corrector[n - j] * f[j];
            }
            correctorSum += ode.apply(tNext, y0 + w.predictorFactor * predictorSum);

            y[n + 1] = y0 + w.correctorFactor * correctorSum;
            f[n + 1] = ode.apply(tNext, y[n + 1]);
        }
        return y;
    }

    /** The solution on the uniform grid {@code 0, tMax / steps, ..., tMax}. */
    public Complex[] solveComplex(final OdeFctC ode, final Complex y0, final double tMax, final int steps) {
        final Weights w = new Weights(alpha_, tMax, steps);
        final Complex[] y = new Complex[steps + 1];
        final double[] re = new double[steps + 1];
        final double[] im = new double[steps + 1];
        y[0] = y0;
        Complex f = ode.apply(0.0, y0);
        re[0] = f.real();
        im[0] = f.imag();

        for ( int n = 0; n < steps; ++n ) {
            final double tNext = (n + 1) * w.dt;
            final double start = w.start(n);
            double predictorRe = w.predictor[n] * re[0];
            double predictorIm = w.predictor[n] * im[0];
            double correctorRe = start * re[0];
            double correctorIm = start * im[0];
            for ( int j = 1; j <= n; ++j ) {
                final double b = w.predictor[n - j];
                final double c = w.corrector[n - j];
                predictorRe += b * re[j];
                predictorIm += b * im[j];
                correctorRe += c * re[j];
                correctorIm += c * im[j];
            }
            f = ode.apply(tNext, y0.add(new Complex(predictorRe, predictorIm).mul(w.predictorFactor)));

            y[n + 1] = y0.add(new Complex(correctorRe, correctorIm).add(f).mul(w.correctorFactor));
            f = ode.apply(tNext, y[n + 1]);
            re[n + 1] = f.real();
            im[n + 1] = f.imag();
        }
        return y;
    }

    /** The quadrature weights. Apart from that of the first point they only depend on the distance to the current step. */
    private static final class Weights {

        private final double alpha;
        private final double dt;
        private final double predictorFactor;
        private final double correctorFactor;
        /** {@code k ^ alpha} and {@code k ^ (alpha + 1)}. */
        private final double[] powers;
        private final double[] nextPowers;
        /** {@code (k + 1) ^ alpha - k ^ alpha}. */
        private final double[] predictor;
        /** {@code (k + 2) ^ (alpha + 1) + k ^ (alpha + 1) - 2 (k + 1) ^ (alpha + 1)}. */
        private final double[] corrector;

        private Weights(final double alpha, final double tMax, final int steps) {
            if ( !(tMax > 0.0) ) {
                throw new LibraryException("tMax (" + number(tMax) + ") must be positive");
            }
            QL.require(steps > 0, "at least one step required");
            this.alpha = alpha;
            dt = tMax / steps;
            final double dtAlpha = JQuantMath.pow(dt, alpha);
            final GammaFunction gamma = new GammaFunction();
            predictorFactor = dtAlpha / gamma.value(alpha + 1.0);
            correctorFactor = dtAlpha / gamma.value(alpha + 2.0);

            powers = new double[steps + 2];
            nextPowers = new double[steps + 2];
            for ( int k = 0; k <= steps + 1; ++k ) {
                powers[k] = JQuantMath.pow(k, alpha);
                nextPowers[k] = powers[k] * k;
            }
            predictor = new double[steps];
            corrector = new double[steps];
            for ( int k = 0; k < steps; ++k ) {
                predictor[k] = powers[k + 1] - powers[k];
                corrector[k] = nextPowers[k + 2] + nextPowers[k] - 2.0 * nextPowers[k + 1];
            }
        }

        /** The weight of the first point in the corrector: {@code n ^ (alpha + 1) - (n - alpha) (n + 1) ^ alpha}. */
        private double start(final int n) {
            return nextPowers[n] - (n - alpha) * powers[n + 1];
        }
    }
}
