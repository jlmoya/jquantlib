/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/** Compares the normal deviates made from a Mersenne twister with C++. */
public class InverseCumulativeRngTest {

    @Test
    public void testAgainstCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/randomnumbers/inverse_cumulative_rng");
        for (final long seed : new long[] { 12345L, 42L }) {
            final JSONArray expected = (JSONArray) reference.getCase("seed" + seed).expectedRaw();
            final InverseCumulativeRng<MersenneTwisterUniformRng, InverseCumulativeNormal> rng =
                    new InverseCumulativeRng<MersenneTwisterUniformRng, InverseCumulativeNormal>(
                            new MersenneTwisterUniformRng(seed), new InverseCumulativeNormal());
            for (int i = 0; i < expected.length(); ++i) {
                final double value = expected.getDouble(i);
                assertEquals("seed " + seed + ", draw " + i, value, rng.next().value(), 1.0e-12 * Math.abs(value));
            }
        }
    }
}
