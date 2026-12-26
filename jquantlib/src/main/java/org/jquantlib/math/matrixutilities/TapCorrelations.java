/*
 Copyright (C) 2007 François du Vignaud (original C++)
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.math.matrixutilities;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Pseudo square roots of correlation matrices, given by angles. Port of the functions of
 * {@code ql/math/matrixutilities/tapcorrelations.hpp}; any of those with three arguments can be the function of a
 * {@link FrobeniusCostFunction}.
 */
public final class TapCorrelations {

    private TapCorrelations() {
    }

    /** The triangular angles parametrization of Rapisarda, Brigo and Mercurio. */
    public static Matrix triangularAnglesParametrization(final Array angles, final int matrixSize, final int rank) {
        QL.require((rank - 1) * (2 * matrixSize - rank) == 2 * angles.size(),
                "rank-1) * (matrixSize - rank/2) == angles.size()");
        final Matrix m = new Matrix(matrixSize, matrixSize);
        m.set(0, 0, 1.0);
        int k = 0;
        for ( int i = 1; i < matrixSize; ++i ) {
            double sinProduct = 1.0;
            final int bound = Math.min(i, rank - 1);
            for ( int j = 0; j < bound; ++j ) {
                m.set(i, j, JQuantMath.cos(angles.get(k)) * sinProduct);
                sinProduct *= JQuantMath.sin(angles.get(k));
                ++k;
            }
            m.set(i, bound, sinProduct);
        }
        return m;
    }

    /** The parametrization with one angle for every row; the rank is not used. */
    public static Matrix lmmTriangularAnglesParametrization(final Array angles, final int matrixSize,
            final int rank) {
        final Matrix m = new Matrix(matrixSize, matrixSize);
        for ( int i = 0; i < matrixSize; ++i ) {
            final double cosPhi = i > 0 ? JQuantMath.cos(angles.get(i - 1)) : 1.0;
            final double sinPhi = i > 0 ? JQuantMath.sin(angles.get(i - 1)) : 0.0;
            for ( int j = 0; j < i; ++j ) {
                m.set(i, j, sinPhi * m.get(i - 1, j));
            }
            m.set(i, i, cosPhi);
        }
        return m;
    }

    public static Matrix triangularAnglesParametrizationUnconstrained(final Array x, final int matrixSize,
            final int rank) {
        return triangularAnglesParametrization(angles(x), matrixSize, rank);
    }

    public static Matrix lmmTriangularAnglesParametrizationUnconstrained(final Array x, final int matrixSize,
            final int rank) {
        return lmmTriangularAnglesParametrization(angles(x), matrixSize, rank);
    }

    /** The parametrization of rank three with three parameters. */
    public static Matrix triangularAnglesParametrizationRankThree(final double alpha, final double t0,
            final double epsilon, final int nbRows) {
        final Matrix m = new Matrix(nbRows, 3);
        for ( int i = 0; i < nbRows; ++i ) {
            final double t = t0 * (1 - JQuantMath.exp(epsilon * i));
            final double phi = Math.atan(alpha * t);
            m.set(i, 0, JQuantMath.cos(t) * JQuantMath.cos(phi));
            m.set(i, 1, JQuantMath.sin(t) * JQuantMath.cos(phi));
            m.set(i, 2, -JQuantMath.sin(phi));
        }
        return m;
    }

    public static Matrix triangularAnglesParametrizationRankThreeVectorial(final Array parameters,
            final int nbRows) {
        QL.require(parameters.size() == 3, "the parameter array must contain exactly 3 values");
        return triangularAnglesParametrizationRankThree(parameters.get(0), parameters.get(1), parameters.get(2),
                nbRows);
    }

    private static Array angles(final Array x) {
        final Array angles = new Array(x.size());
        for ( int i = 0; i < x.size(); ++i ) {
            angles.set(i, Constants.M_PI * .5 - Math.atan(x.get(i)));
        }
        return angles;
    }
}
