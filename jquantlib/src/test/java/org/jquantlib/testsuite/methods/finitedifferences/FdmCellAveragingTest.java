package org.jquantlib.testsuite.methods.finitedifferences;

import org.jquantlib.instruments.GapPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.utilities.FdmCellAveragingInnerValue;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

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

    @Test
    public void endpointMappingErrorUsesPointValue() {
        final FdmCellAveragingInnerValue value = new FdmCellAveragingInnerValue(gap, mesh, 0, x -> {
            if (x == 4.25) {
                throw new LibraryException("endpoint");
            }
            return JQuantMath.exp(x);
        });
        assertEquals(-59.982868699478189, value.avgInnerValue(center, 1.0), 1e-14);
    }

    @Test
    public void interiorMappingFailurePropagates() {
        final IllegalStateException failure = new IllegalStateException("interior");
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 60.0);
        final FdmCellAveragingInnerValue value = new FdmCellAveragingInnerValue(call, mesh, 0, x -> {
            if (x == 4.375) {
                throw failure;
            }
            return JQuantMath.exp(x);
        });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> value.avgInnerValue(center, 1.0)));
    }

    @Test
    public void logEndpointPayoffErrorUsesPointValue() {
        final FdmLogInnerValue value = logCallFailingAt(4.75, new LibraryException("endpoint"));
        assertEquals(30.017131300521811, value.avgInnerValue(center, 1.0), 1e-14);
    }

    @Test
    public void logInteriorPayoffFailurePropagates() {
        final IllegalStateException failure = new IllegalStateException("interior");
        final FdmLogInnerValue value = logCallFailingAt(4.375, failure);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> value.avgInnerValue(center, 1.0)));
    }

    private FdmLogInnerValue logCallFailingAt(final double x, final RuntimeException failure) {
        final double level = JQuantMath.exp(x);
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 60.0) {
            @Override
            public double get(final double price) {
                if (price == level) {
                    throw failure;
                }
                return super.get(price);
            }
        };
        return new FdmLogInnerValue(call, mesh, 0);
    }
}
