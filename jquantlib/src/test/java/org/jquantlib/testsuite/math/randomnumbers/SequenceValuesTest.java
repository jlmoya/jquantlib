package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import org.jquantlib.math.randomnumbers.SobolRsg;
import org.junit.Test;

/** Sample and vector semantics of QuantLib v1.44.1, seed 42. */
public class SequenceValuesTest {

    @Test
    public void sobolLastRealSampleBeforeAndAfterIntegerDraws() {
        for (final boolean gray : new boolean[] { true, false }) {
            final var source = new SobolRsg(3, 42, SobolRsg.DirectionIntegers.Jaeckel, gray);
            assertArrayEquals(new double[3], source.lastSequence().value(), 0.0);
            assertEquals(1.0, source.lastSequence().weight(), 0.0);
            final var copy = source.copy();
            assertNotSame(source.lastSequence().value(), copy.lastSequence().value());
            final double[] first = { 0.5, 0.5, 0.5 };
            assertArrayEquals(first, source.nextSequence().value(), 0.0);
            copy.nextInt32Sequence();
            assertArrayEquals(new double[3], copy.lastSequence().value(), 0.0);
            final double[] second = gray ? new double[] { 0.75, 0.25, 0.75 } : first;
            assertArrayEquals(second, copy.nextSequence().value(), 0.0);
            copy.skipTo(5);
            assertArrayEquals(second, copy.lastSequence().value(), 0.0);
            assertArrayEquals(first, source.lastSequence().value(), 0.0);
        }
    }
}
