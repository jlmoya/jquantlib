package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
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
}
