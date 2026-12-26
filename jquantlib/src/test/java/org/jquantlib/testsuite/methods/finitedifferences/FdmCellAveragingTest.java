package org.jquantlib.testsuite.methods.finitedifferences;

import org.jquantlib.instruments.GapPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FdmCellAveragingTest {

    private final FdmMesherComposite mesh = new FdmMesherComposite(new Uniform1dMesher(4.0, 5.0, 3));
    private final FdmLinearOpIterator center = mesh.layout().begin().increment();
    private final GapPayoff gap = new GapPayoff(Option.Type.Call, 60.0, 150.0);

    @Test
    public void negativeGapAccuracyUsesPointValue() {
        // QuantLib v1.44.1 fdminnervaluecalculator.cpp:91-114 and integral.cpp:25-32.
        final FdmLogInnerValue value = new FdmLogInnerValue(gap, mesh, 0);
        assertEquals(-59.982868699478189, value.avgInnerValue(center, 1.0), 1e-14);
    }
}
