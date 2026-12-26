/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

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
 Copyright (C) 2003 Ferdinando Ametrano
 Copyright (C) 2004 StatPro Italia srl
 Copyright (C) 2009 Bernd Engelmann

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

package org.jquantlib.experimental.inflation;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.math.interpolations.AbstractInterpolation2D;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.Interpolation2D;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;

/**
 * Polynomial-in-y, cubic-spline-in-x 2D interpolation between discrete points.
 *
 * <p>Mirrors C++ {@code QuantLib::Polynomial2DSpline}
 * ({@code ql/experimental/inflation/polynomial2Dspline.hpp}).
 *
 * <p>Algorithm:
 * <ol>
 *   <li>For each x-column {@code i}, fit a Parabolic (local cubic with parabolic
 *       first-derivative approximation) interpolation in the y direction using
 *       the z-values along that column.</li>
 *   <li>To evaluate at {@code (x, y)}, first build a cross-section by evaluating
 *       each column polynomial at {@code y}, then fit a natural cubic spline over
 *       x on that cross-section and evaluate at {@code x}.</li>
 * </ol>
 *
 * <p><b>Matrix convention:</b> {@code mz[row][col]} = z at (x[col], y[row]),
 * i.e., rows are indexed by y, columns by x. This matches the Java
 * {@link AbstractInterpolation2D.Impl} convention used throughout this codebase.
 *
 * <p><b>Prerequisites:</b> x and y values must be sorted in ascending order.
 *
 * @author JQuantLib migration contributors
 * @see org.jquantlib.experimental.inflation.Polynomial2DSpline.Polynomial interpolator factory
 */
public class Polynomial2DSpline extends AbstractInterpolation2D {

    /**
     * Constructs a 2D polynomial/spline interpolation from the given axes and data matrix.
     *
     * @param vx x-axis values (size N, sorted ascending)
     * @param vy y-axis values (size M, sorted ascending)
     * @param mz z data matrix (M rows x N columns), where mz[y_index][x_index] = z(x,y)
     */
    public Polynomial2DSpline(final Array vx, final Array vy, final Matrix mz) {
        super.impl_ = new Polynomial2DSplineImpl(vx, vy, mz);
    }

    //
    // private inner classes
    //

    /**
     * Factory for creating {@link Polynomial2DSpline} instances.
     *
     * <p>Mirrors C++ {@code QuantLib::Polynomial} factory class.
     */
    public static class Polynomial implements Interpolation2D.Interpolator2D {

        @Override
        public Interpolation2D interpolate(final Array vx, final Array vy, final Matrix mz) {
            return new Polynomial2DSpline(vx, vy, mz);
        }

    }

    //
    // Interpolator2D factory
    //

    /**
     * Implementation of Polynomial2DSpline.
     *
     * <p>Mirrors C++ {@code detail::Polynomial2DSplineImpl}.
     */
    private class Polynomial2DSplineImpl extends AbstractInterpolation2D.Impl {

        private final List<Column> polynomials_ = new ArrayList<>();

        // QuantLib v1.44.1 cubicinterpolation.hpp:780-783 reads the interval's
        // base value through a matrix iterator, but keeps the fitted coefficients.
        private record Column(int index, Array a, Array b, Array c) {
            double value(final Matrix z, final int row, final double dy) {
                return z.get(row, index) + dy * (a.get(row) + dy * (b.get(row) + dy * c.get(row)));
            }
        }

        public Polynomial2DSplineImpl(final Array vx, final Array vy, final Matrix mz) {
            super(vx, vy, mz);
            calculate();
        }

        @Override
        public void calculate() {
            // C++ checks: zData_.rows() == yEnd_ - yBegin_
            QL.require(mz.rows() == vy.size(),
                    "size mismatch of the interpolation data: mz.rows()=" + mz.rows() + " vy.size()=" + vy.size());

            // QuantLib v1.44.1 polynomial2Dspline.hpp:47-64 appends on each
            // update and checks the accumulated section size only in value().
            for ( int i = 0; i < mz.cols(); ++i ) {
                final Array column = new Array(mz.rangeCol(i));
                final CubicInterpolation fit = new CubicInterpolation(vy, column, DerivativeApprox.Parabolic, false,
                        BoundaryCondition.SecondDerivative, 0.0, BoundaryCondition.SecondDerivative, 0.0);
                polynomials_.add(new Column(i, fit.aCoefficients(), fit.bCoefficients(), fit.cCoefficients()));
            }
        }

        @Override
        public double op(final double x, final double y) {
            final int row = locateY(y);
            final double dy = y - vy.get(row);
            final double[] section = new double[polynomials_.size()];
            for ( int i = 0; i < section.length; ++i ) {
                section[i] = polynomials_.get(i).value(mz, row, dy);
            }
            QL.require(section.length == vx.size(), "size mismatch of the interpolation data");

            // Fit a natural cubic spline over x on the cross-section and evaluate.
            // C++: CubicInterpolation(xBegin_, xEnd_, section.begin(),
            //       Spline, true, SecondDerivative, 0.0, SecondDerivative, 0.0)
            final CubicInterpolation spline = new CubicInterpolation(vx, new Array(section), DerivativeApprox.Spline,
                    true, BoundaryCondition.SecondDerivative, 0.0, BoundaryCondition.SecondDerivative, 0.0);
            return spline.op(x, true);
        }

    }

}
