/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.randomnumbers.SobolRsg.DirectionIntegers;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * Every direction integer of every table, as a hash over all dimensions for each of the 32 bits. Reference:
 * {@code migration-harness/cpp/probes/math/randomnumbers/sobol_direction_integers_probe.cpp}.
 */
public class SobolDirectionIntegersTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("math/randomnumbers/sobol_direction_integers");

    @Test
    public void matchCpp() {
        final CppComparison comparison = new CppComparison();
        for (final DirectionIntegers table : DirectionIntegers.values()) {
            final int dimension = REFERENCE.getCase(table.name()).inputs().getInt("dimension");
            final long seed = REFERENCE.getCase(table.name()).inputs().getLong("seed");
            final JSONArray cpp = REFERENCE.getCase(table.name()).expectedArray();
            assertEquals("bits", 32, cpp.length());
            final SobolRsg rsg = new SobolRsg(dimension, seed, table, false);
            for (int bit = 0; bit < 32; bit++) {
                // without the Gray code this is direction integer number bit
                comparison.same(table + ", bit " + bit, hash(rsg.skipTo((1L << bit) - 1L)), cpp.getString(bit));
            }
        }
        comparison.verify();
    }

    /** SobolRsg keeps the 32 bits of C++ in the upper half of a long. */
    private static String hash(final long[] integers) {
        long hash = 0xcbf29ce484222325L;
        for (final long v : integers) {
            hash = (hash ^ v >>> 32) * 1099511628211L;
        }
        return Long.toHexString(hash);
    }
}
