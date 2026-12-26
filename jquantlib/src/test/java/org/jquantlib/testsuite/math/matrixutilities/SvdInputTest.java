package org.jquantlib.testsuite.math.matrixutilities;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.SVD;
import org.junit.Test;

public class SvdInputTest {
    @Test
    public void columnNormLeavesInputIntact() {
        // QuantLib v1.44.1 svd.cpp:48-55,80-87 scales by the first nonzero entry.
        for (final double first : new double[] { 3.0, 1e-200 }) {
            final Matrix column = new Matrix(new double[][] { { first }, { 4.0 } });
            final double norm = column.svd().singularValues().get(0);
            assertEquals(first == 3.0 ? 5.0 : Double.POSITIVE_INFINITY, norm, 0.0);
            assertEquals(first, column.get(0, 0), 0.0);
            assertEquals(4.0, column.get(1, 0), 0.0);
        }
    }

    @Test
    public void reductionPreservesEveryInputEntry() {
        for (final double[][] entries : new double[][][] {
                { { 3, 4 }, { 5, 6 } },
                { { 3, 4 }, { 5, 6 }, { 7, 8 } },
                { { 3, 4, 5 }, { 6, 7, 8 } } }) {
            final Matrix matrix = new Matrix(entries);
            new SVD(matrix);
            for (int i = 0; i < matrix.rows(); ++i) {
                for (int j = 0; j < matrix.columns(); ++j) {
                    assertEquals(entries[i][j], matrix.get(i, j), 0.0);
                }
            }
        }
    }
}
