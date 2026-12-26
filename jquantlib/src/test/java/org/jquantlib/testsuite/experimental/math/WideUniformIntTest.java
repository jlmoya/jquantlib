package org.jquantlib.testsuite.experimental.math;

import static org.junit.Assert.assertEquals;

import org.jquantlib.experimental.math.StandardRandomEngine;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/** Compare the unsigned Size draws and the stream position after rejection with libc++. */
public class WideUniformIntTest {
    @Test
    public void uniformSize() {
        final ReferenceReader reference = ReferenceReader.load("experimental/math/wide_uniform_int");
        final StandardRandomEngine engine = new StandardRandomEngine(42);
        for (final int bits : new int[] {32, 33, 34, 47, 63, 64}) {
            final long high = (1L << (bits - 1)) + 123;
            for (int i = 0; i < 12; ++i) {
                final String key = bits + "/" + i;
                assertEquals(key, reference.getCase(key).expectedRaw(), Long.toUnsignedString(engine.uniformInt(7, high)));
            }
        }
    }
}
