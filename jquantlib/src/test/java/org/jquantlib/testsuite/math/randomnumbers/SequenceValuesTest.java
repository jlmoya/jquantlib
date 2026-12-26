package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.randomnumbers.LatticeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.RandomizedLDS;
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

    @Test
    public void sobolRealSampleIsLiveAndCopiesAreIndependent() {
        for (final boolean gray : new boolean[] { true, false }) {
            final var source = new SobolRsg(3, 42, SobolRsg.DirectionIntegers.Jaeckel, gray);
            final var initial = source.lastSequence();
            final double[] buffer = initial.value();
            final var held = source.nextSequence();
            final double[] snapshot = held.value().clone();
            final var copy = source.copy();

            final var second = source.nextSequence();
            final double[] expected = gray ? new double[] { 0.75, 0.25, 0.75 } : new double[] { 0.5, 0.5, 0.5 };
            assertArrayEquals(expected, held.value(), 0.0);
            assertSame(initial, held);
            assertSame(held, second);
            assertSame(held, source.nextSequence());
            assertSame(held, source.lastSequence());
            assertSame(buffer, held.value());
            assertArrayEquals(new double[] { 0.25, 0.75, 0.25 }, buffer, 0.0);
            assertEquals(1.0, held.weight(), 0.0);

            assertArrayEquals(new double[] { 0.5, 0.5, 0.5 }, snapshot, 0.0);
            assertNotSame(buffer, copy.lastSequence().value());
            assertArrayEquals(snapshot, copy.lastSequence().value(), 0.0);
            assertEquals(1.0, copy.lastSequence().weight(), 0.0);
            assertArrayEquals(expected, copy.nextSequence().value(), 0.0);
            assertArrayEquals(new double[] { 0.25, 0.75, 0.25 }, buffer, 0.0);
        }
    }

    @Test
    public void latticeOwnsTheGeneratingVector() {
        final double[] z = { 1, 3 };
        final var lattice = new LatticeRsg(2, z, 4);
        z[0] = 3;
        lattice.nextSequence();
        assertArrayEquals(new double[] { 0.25, 0.75 }, lattice.nextSequence().value, 0.0);
    }

    @Test
    public void randomizedLatticeRestoresTheOriginalVector() {
        final double[] z = { 1, 3 };
        final var lattice = RandomizedLDS.ofLattice(2, z, 4, 42);
        lattice.nextSequence();
        assertArrayEquals(new double[] { 0.62454011442605406, 0.54654298431705683 }, lattice.nextSequence(), 0.0);
        z[0] = 3;
        lattice.nextRandomizer();
        lattice.nextSequence();
        assertArrayEquals(new double[] { 0.20071431167889386, 0.93343478778842837 }, lattice.nextSequence(), 0.0);
    }

    @Test
    public void latticeRemaindersKeepTheSignOfTheDividend() {
        final var lattice = new LatticeRsg(3, new double[] { -1, -5, 5 }, 4);
        lattice.nextSequence();
        assertArrayEquals(new double[] { -0.25, -0.25, 0.25 }, lattice.nextSequence().value, 0.0);
        lattice.skipTo(2);
        final double[] multiples = lattice.nextSequence().value;
        assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(multiples[0]));
        assertEquals(Double.doubleToRawLongBits(0.0), Double.doubleToRawLongBits(multiples[2]));
    }

    @Test
    public void zeroDimensionDependsOnTheConstructor() {
        final var empty = new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 0, 42L);
        assertEquals(0, empty.dimension());
        assertEquals(0, empty.lastSequence().value().length);
        assertEquals(1.0, empty.lastSequence().weight(), 0.0);
        assertEquals(0, empty.nextSequence().value().length);
        assertEquals(1.0, empty.lastSequence().weight(), 0.0);
        assertEquals(0, empty.nextInt32Sequence().length);
        final var error = assertThrows(LibraryException.class,
                () -> new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 0, new MersenneTwisterUniformRng(42)));
        assertEquals("dimensionality must be greater than 0", error.getMessage());
    }

    @Test
    public void integerDrawsReturnIndependentValues() {
        final var source = new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 3, 42L);
        final long[] first = source.nextInt32Sequence();
        final var copy = source.copy();
        final long[] second = source.nextInt32Sequence();
        assertArrayEquals(new long[] { 1608637542L, 3421126067L, 4083286876L }, first);
        assertArrayEquals(new long[] { 787846414L, 3143890026L, 3348747335L }, second);
        first[0] = 0;
        assertArrayEquals(copy.nextInt32Sequence(), second);
        assertArrayEquals(new double[] { 0.59865848638582975, 0.59685016155708581, 0.15601863863412291 },
                source.nextSequence().value(), 0.0);
    }
}
