/*
 Copyright (C) 2009 Jose Aparicio (original C++)
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.math.matrixutilities;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;

/** Port of {@code ql/math/matrixutilities/factorreduction.hpp}. */
public final class FactorReduction {

    private static final double TOLERANCE = 1.0e-6;

    private FactorReduction() {
    }

    public static double[] factorReduction(final Matrix matrix) {
        return factorReduction(matrix, 25);
    }

    /**
     * Correlations of a single factor that approximate the given correlation matrix.
     *
     * @param matrix symmetric correlation matrix, which is not changed
     * @param maxIters iterations after which the search is given up
     */
    public static double[] factorReduction(final Matrix matrix, final int maxIters) {
        QL.require(matrix.rows() == matrix.cols(), "Input matrix is not square");
        final Matrix m = matrix.clone();
        final int n = m.cols();

        double[] previousCorrels = new double[n];
        for ( int column = 0; column < n; ++column ) {
            for ( int row = 0; row < n; ++row ) {
                previousCorrels[column] += m.get(row, column) * m.get(row, column);
            }
            previousCorrels[column] = Math.sqrt((previousCorrels[column] - 1.0) / (n - 1.0));
        }

        int iteration = 0;
        double distance;
        do {
            for ( int column = 0; column < n; ++column ) {
                m.set(column, column, previousCorrels[column]);
            }
            final Array eigenvalues = new SymmetricSchurDecomposition(m).eigenvalues();
            int largest = 0;
            for ( int i = 1; i < n; ++i ) {
                if ( eigenvalues.get(largest) < eigenvalues.get(i) ) {
                    largest = i;
                }
            }
            final double[] newCorrels = new double[n];
            distance = 0.0;
            for ( int column = 0; column < n; ++column ) {
                newCorrels[column] = m.get(largest, column);
                final double d = Math.abs(newCorrels[column] - previousCorrels[column]) / previousCorrels[column];
                if ( column == 0 || distance < d ) {
                    distance = d;
                }
            }
            previousCorrels = newCorrels;
        } while ( distance > TOLERANCE && ++iteration <= maxIters );

        if ( !(iteration < maxIters) ) {
            throw new LibraryException("convergence not reached after " + iteration + " iterations");
        }
        return previousCorrels;
    }
}
