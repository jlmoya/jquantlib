/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2013 Yue Tian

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

package org.jquantlib.experimental.barrieroption;

import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;

/**
 * Factory and traits of the Vanna/Volga interpolation: the market data around the three volatilities.
 *
 * <p>C++ parity: {@code VannaVolga} in v1.44.1 ql/experimental/barrieroption/vannavolgainterpolation.hpp, which has no
 * {@code global}: like the other interpolations without a fit it is not global here.
 *
 * @see VannaVolgaInterpolation
 */
public class VannaVolga implements Interpolation.Interpolator {

    private final double spot;
    private final double dDiscount;
    private final double fDiscount;
    private final double T;

    public VannaVolga(final double spot, final double dDiscount, final double fDiscount, final double T) {
        this.spot = spot;
        this.dDiscount = dDiscount;
        this.fDiscount = fDiscount;
        this.T = T;
    }

    @Override
    public final boolean global() {
        return false;
    }

    @Override
    public final int requiredPoints() {
        return 3;
    }

    @Override
    public Interpolation interpolate(final Array vx, final Array vy) {
        return new VannaVolgaInterpolation(vx, vy, spot, dDiscount, fDiscount, T);
    }
}
