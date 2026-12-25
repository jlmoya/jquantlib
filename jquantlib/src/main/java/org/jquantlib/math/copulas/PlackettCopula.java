/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2010 Hachemi Benyahia
 Copyright (C) 2010 DeriveXperts SAS
*/

package org.jquantlib.math.copulas;

import org.jquantlib.lang.exceptions.LibraryException;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Plackett copula.
 *
 * <p>Formula:
 * {@code C(u, v) = ((1 + (theta-1)*(u+v)) -
 *                  sqrt((1 + (theta-1)*(u+v))^2 - 4*u*v*theta*(theta-1)))
 *                / (2*(theta-1))}
 * for {@code theta >= 0, theta != 1}.
 *
 * <p>Java port of v1.42.1 {@code ql/math/copulas/plackettcopula.{hpp,cpp}}.
 */
public final class PlackettCopula implements Copula {

    private final double theta;

    public PlackettCopula(final double theta) {
        if (theta < 0.0) {
            throw new LibraryException("theta (" + number(theta) + ") must be greater or equal to 0");
        }
        if (theta == 1.0) {
            throw new LibraryException("theta (" + number(theta) + ") must be different from 1");
        }
        this.theta = theta;
    }

    @Override
    public double apply(final double u, final double v) {
        if (u < 0.0 || u > 1.0) {
            throw new LibraryException("1st argument (" + number(u) + ") must be in [0,1]");
        }
        if (v < 0.0 || v > 1.0) {
            throw new LibraryException("2nd argument (" + number(v) + ") must be in [0,1]");
        }
        final double t1 = 1.0 + (theta - 1.0) * (u + v);
        return (t1 - Math.sqrt(t1 * t1 - 4.0 * u * v * theta * (theta - 1.0)))
                / (2.0 * (theta - 1.0));
    }
}
