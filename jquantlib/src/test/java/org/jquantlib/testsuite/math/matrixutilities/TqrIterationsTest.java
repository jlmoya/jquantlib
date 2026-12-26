package org.jquantlib.testsuite.math.matrixutilities;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.matrixutilities.TqrEigenDecomposition;
import org.jquantlib.math.matrixutilities.TqrEigenDecomposition.EigenVectorCalculation;
import org.jquantlib.math.matrixutilities.TqrEigenDecomposition.ShiftStrategy;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

public class TqrIterationsTest {
    @Test
    public void countQrSteps() {
        final ReferenceReader ref = ReferenceReader.load("math/matrixutilities/tqr_iterations");
        final double[] diagonal = {4., 3., 2., 1.};
        final double[] sub = {0.5, 0.25, 0.125};
        assertEquals(ref.getCase("diagonal").expectedLong(),
                new TqrEigenDecomposition(diagonal, new double[3]).iterations());
        for ( final ShiftStrategy shift : ShiftStrategy.values() ) {
            final var decomposition = new TqrEigenDecomposition(diagonal, sub, EigenVectorCalculation.WithEigenVector,
                    shift);
            assertEquals(shift.name(), ref.getCase(shift.name()).expectedLong(), decomposition.iterations());
        }
    }
}
