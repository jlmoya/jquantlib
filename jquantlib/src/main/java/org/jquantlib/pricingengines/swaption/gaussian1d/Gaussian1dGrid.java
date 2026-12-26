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
 Copyright (C) 2013, 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.pricingengines.swaption.gaussian1d;

import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;

/**
 * The states of a Gaussian one-factor model at one date, on which the swaption engines carry values from a later date
 * to an earlier one. A value is a cubic spline between the states and is integrated against the normal density.
 */
final class Gaussian1dGrid {

    /** the last state of the integration is this many standard deviations away when a value goes on after the grid */
    private static final double FAR = 100.0;

    private final Gaussian1dModel model;
    private final double stddevs;
    private final int integrationPoints;
    private final boolean extrapolatePayoff;
    private final boolean flatPayoffExtrapolation;
    private final Option.Type type;
    private final Array states;
    private final double[] z;
    private final double[] p;

    /**
     * @param type decides on which side of the grid a value that is not flat there goes on: above it for a call, below
     *             it for a put
     */
    Gaussian1dGrid(final Gaussian1dModel model, final double stddevs, final int integrationPoints,
            final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation, final Option.Type type) {
        this.model = model;
        this.stddevs = stddevs;
        this.integrationPoints = integrationPoints;
        this.extrapolatePayoff = extrapolatePayoff;
        this.flatPayoffExtrapolation = flatPayoffExtrapolation;
        this.type = type;
        this.states = model.yGrid(stddevs, integrationPoints);
        this.z = new double[states.size()];
        for ( int i = 0; i < z.length; i++ ) {
            z[i] = states.get(i);
        }
        this.p = new double[z.length];
    }

    int size() {
        return z.length;
    }

    double state(final int i) {
        return z[i];
    }

    /** The states at the later time as they are reached from the state {@code y} at the earlier one. */
    Array statesFrom(final double y, final double earlier, final double later) {
        return model.yGrid(stddevs, integrationPoints, later, earlier, y);
    }

    CubicInterpolation spline(final double[] values) {
        final CubicInterpolation result = new CubicInterpolation(states, new Array(values),
                CubicInterpolation.DerivativeApprox.Spline, true, CubicInterpolation.BoundaryCondition.Lagrange, 0.0,
                CubicInterpolation.BoundaryCondition.Lagrange, 0.0);
        result.enableExtrapolation();
        return result;
    }

    /**
     * @param later  the value at the later time
     * @param states {@link #statesFrom} for the state at the earlier time
     * @param factor multiplies the value
     */
    double expectation(final CubicInterpolation later, final Array states, final double factor) {
        for ( int i = 0; i < p.length; i++ ) {
            p[i] = later.op(states.get(i), true);
        }
        final CubicInterpolation payoff = spline(p);
        final Array a = payoff.aCoefficients();
        final Array b = payoff.bCoefficients();
        final Array c = payoff.cCoefficients();
        final int last = z.length - 1;
        double result = 0.0;
        for ( int i = 0; i < last; i++ ) {
            result += integral(c.get(i), b.get(i), a.get(i), i, z[i], z[i + 1]) * factor;
        }
        if ( extrapolatePayoff ) {
            if ( flatPayoffExtrapolation ) {
                result += integral(0.0, 0.0, 0.0, last - 1, z[last], FAR) * factor;
                result += integral(0.0, 0.0, 0.0, 0, -FAR, z[0]) * factor;
            } else if ( type == Option.Type.Call ) {
                result += integral(c.get(last - 1), b.get(last - 1), a.get(last - 1), last - 1, z[last], FAR) * factor;
            } else {
                result += integral(c.get(0), b.get(0), a.get(0), 0, -FAR, z[0]) * factor;
            }
        }
        return result;
    }

    private double integral(final double c, final double b, final double a, final int i, final double from,
            final double to) {
        return Gaussian1dModel.gaussianShiftedPolynomialIntegral(0.0, c, b, a, p[i], z[i], from, to);
    }
}
