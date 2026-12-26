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

import org.jquantlib.math.interpolations.AbstractInterpolation;
import org.jquantlib.math.matrixutilities.Array;

/**
 * Linear interpolation between discrete points with flat extrapolation; one point is enough.
 *
 * <p>C++ parity: {@code LinearFlatInterpolation} in v1.44.1 ql/experimental/shortrate/generalizedhullwhite.hpp.
 */
public class LinearFlatInterpolation extends AbstractInterpolation {

    /** The x values must be sorted. */
    public LinearFlatInterpolation(final Array vx, final Array vy) {
        super.impl = new LinearFlatInterpolationImpl(vx, vy);
        super.impl.update();
    }

    private class LinearFlatInterpolationImpl extends AbstractInterpolation.Impl {

        private final double[] primitiveConst;
        private final double[] s;

        LinearFlatInterpolationImpl(final Array vx, final Array vy) {
            super(vx, vy, new LinearFlat().requiredPoints());
            this.primitiveConst = new double[vx.size()];
            this.s = new double[vx.size()];
        }

        @Override
        public void update() {
            primitiveConst[0] = 0.0;
            for ( int i = 1; i < vx.size(); ++i ) {
                final double dx = vx.get(i) - vx.get(i - 1);
                s[i - 1] = (vy.get(i) - vy.get(i - 1)) / dx;
                primitiveConst[i] = primitiveConst[i - 1] + dx * (vy.get(i - 1) + 0.5 * dx * s[i - 1]);
            }
        }

        @Override
        public double op(final double x) {
            if ( x <= xMin() ) {
                return vy.get(0);
            }
            if ( x >= xMax() ) {
                return vy.get(vx.size() - 1);
            }
            final int i = locate(x);
            return vy.get(i) + (x - vx.get(i)) * s[i];
        }

        @Override
        public double primitive(final double x) {
            final int i = locate(x);
            final double dx = x - vx.get(i);
            return primitiveConst[i] + dx * (vy.get(i) + 0.5 * dx * s[i]);
        }

        @Override
        public double derivative(final double x) {
            if ( !isInRange(x) ) {
                return 0.0;
            }
            return s[locate(x)];
        }

        @Override
        public double secondDerivative(final double x) {
            return 0.0;
        }
    }
}
