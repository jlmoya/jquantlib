package org.jquantlib.testsuite.math.matrixutilities;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

public class CheckedAccessTest {
    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/matrixutilities/checked_access");

    @Test
    public void checkedArrayAccessUsesViewBounds() {
        final Array a = new Array(new double[] {2., 3., 5., 7.}).range(1, 3);
        assertEquals(REFERENCE.getCase("array").expectedDouble(), a.at(1), 0.);
        assertEquals(REFERENCE.getCase("array").expectedDouble(), a.toFortran().at(2), 0.);
        final ReferenceCheck check = new ReferenceCheck();
        check.error("past array", REFERENCE.getCase("past array").expectedRaw(), () -> a.at(2));
        check.error("empty array", REFERENCE.getCase("empty array").expectedRaw(), () -> new Array().at(0));
        check.assertNoDifference();
    }

    @Test
    public void checkedRowIsWritable() {
        final Matrix m = new Matrix(2, 3);
        m.at(1).set(2, 3.);
        assertEquals(REFERENCE.getCase("row").expectedDouble(), m.get(1, 2), 0.);
        final ReferenceCheck check = new ReferenceCheck();
        check.error("past matrix", REFERENCE.getCase("past matrix").expectedRaw(), () -> m.at(2));
        check.error("empty matrix", REFERENCE.getCase("empty matrix").expectedRaw(), () -> new Matrix().at(0));
        check.assertNoDifference();
    }
}
