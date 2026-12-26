/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2010 SunTrust Bank
 Copyright (C) 2010, 2014 Cavit Hafizoglu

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

package org.jquantlib.experimental.shortrate;

import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;

/**
 * Factory and traits of the linear interpolation with flat extrapolation.
 *
 * <p>C++ parity: {@code LinearFlat} in v1.44.1 ql/experimental/shortrate/generalizedhullwhite.hpp.
 *
 * @see LinearFlatInterpolation
 */
public class LinearFlat implements Interpolation.Interpolator {

    @Override
    public final boolean global() {
        return false;
    }

    @Override
    public final int requiredPoints() {
        return 1;
    }

    @Override
    public Interpolation interpolate(final Array vx, final Array vy) {
        return new LinearFlatInterpolation(vx, vy);
    }
}
