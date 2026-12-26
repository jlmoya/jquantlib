package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.InverseCumulative;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.junit.Test;

public class InverseCumulativeRsgTest {

    @Test
    public void defaultNormalAfterUniformDraw() {
        final var source = new RandomSequenceGenerator<MersenneTwisterUniformRng>(
                MersenneTwisterUniformRng.class, 3, 42L);
        source.nextSequence();
        final var normal = new InverseCumulativeRsg<RandomSequenceGenerator<MersenneTwisterUniformRng>,
                InverseCumulativeNormal>(source);
        // QuantLib v1.44.1, inversecumulativersg.hpp:73-76,85-91.
        assertArrayEquals(new double[] { -0.9023526306658766, 0.6188546400812096, 0.7711500362518082 },
                normal.nextSequence().value(), 1e-14);
    }

    private static final class Quantile implements InverseCumulative {
        double width = 1.0;

        @Override
        public double op(final double u) {
            return width * u;
        }
    }

    @Test
    public void explicitInverseKeepsItsInitialWidth() {
        final var source = new RandomSequenceGenerator<MersenneTwisterUniformRng>(
                MersenneTwisterUniformRng.class, 3, 42L);
        final var quantile = new Quantile();
        final var inverse = new InverseCumulativeRsg<>(source, quantile);
        quantile.width = 2.0;
        assertEquals(0.37454011442605406, inverse.nextSequence().value()[0], 0.0);
    }

    @Test
    public void scalarInverseKeepsItsInitialWidth() {
        final var quantile = new Quantile();
        final var inverse = new InverseCumulativeRng<>(new MersenneTwisterUniformRng(42), quantile);
        quantile.width = 2.0;
        assertEquals(0.37454011442605406, inverse.next().value(), 0.0);
    }
}
