/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2006 Ferdinando Ametrano
 Copyright (C) 2007 Marco Bianchetti
 Copyright (C) 2007 François du Vignaud
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2006 Mario Pucci
 Copyright (C) 2006 StatPro Italia srl
 Copyright (C) 2014 Peter Caspers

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

package org.jquantlib.math.interpolations;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;

/**
 * Factory and traits of the SABR interpolation: everything but the points.
 *
 * <p>C++ parity: {@code SABR} in v1.44.1 ql/math/interpolations/sabrinterpolation.hpp. C++ has no
 * {@code requiredPoints} here; the interpolation itself accepts one point.
 *
 * @see SABRInterpolation
 */
public class SABR implements Interpolation.Interpolator {

    private final double t;
    private final double forward;
    private final double alpha;
    private final double beta;
    private final double nu;
    private final double rho;
    private final boolean alphaIsFixed;
    private final boolean betaIsFixed;
    private final boolean nuIsFixed;
    private final boolean rhoIsFixed;
    private final boolean vegaWeighted;
    private final EndCriteria endCriteria;
    private final OptimizationMethod optMethod;
    private final double errorAccept;
    private final boolean useMaxError;
    private final int maxGuesses;
    private final double shift;

    /** The default arguments of C++: not weighted by vega, which the interpolation alone is by default. */
    public SABR(final double t, final double forward, final double alpha, final double beta, final double nu,
            final double rho, final boolean alphaIsFixed, final boolean betaIsFixed, final boolean nuIsFixed,
            final boolean rhoIsFixed) {
        this(t, forward, alpha, beta, nu, rho, alphaIsFixed, betaIsFixed, nuIsFixed, rhoIsFixed, false, null, null,
                0.0020, false, 50, 0.0);
    }

    public SABR(final double t, final double forward, final double alpha, final double beta, final double nu,
            final double rho, final boolean alphaIsFixed, final boolean betaIsFixed, final boolean nuIsFixed,
            final boolean rhoIsFixed, final boolean vegaWeighted, final EndCriteria endCriteria,
            final OptimizationMethod optMethod, final double errorAccept, final boolean useMaxError,
            final int maxGuesses, final double shift) {
        this.t = t;
        this.forward = forward;
        this.alpha = alpha;
        this.beta = beta;
        this.nu = nu;
        this.rho = rho;
        this.alphaIsFixed = alphaIsFixed;
        this.betaIsFixed = betaIsFixed;
        this.nuIsFixed = nuIsFixed;
        this.rhoIsFixed = rhoIsFixed;
        this.vegaWeighted = vegaWeighted;
        this.endCriteria = endCriteria;
        this.optMethod = optMethod;
        this.errorAccept = errorAccept;
        this.useMaxError = useMaxError;
        this.maxGuesses = maxGuesses;
        this.shift = shift;
    }

    @Override
    public final boolean global() {
        return true;
    }

    @Override
    public final int requiredPoints() {
        return 1;
    }

    /** As in C++, the parameters are only calibrated by {@link Interpolation#update()}. */
    @Override
    public Interpolation interpolate(final Array vx, final Array vy) {
        return new SABRInterpolation(vx, vy, t, forward, alpha, beta, nu, rho, alphaIsFixed, betaIsFixed,
                nuIsFixed, rhoIsFixed, vegaWeighted, endCriteria, optMethod, errorAccept, useMaxError, maxGuesses,
                shift);
    }
}
