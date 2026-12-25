package org.jquantlib.testsuite.math.transcendental;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * {@link JQuantMath#erf} against correctly rounded values. Reference:
 * {@code migration-harness/cpp/probes/transcendental/erf_probe.cpp}.
 */
public class JQuantMathErfTest {

    @Test
    public void correctlyRounded() {
        final ReferenceReader.Case values = ReferenceReader.load("math/transcendental/erf").getCase("values");
        final JSONArray x = values.inputs().getJSONArray("x");
        final JSONArray y = (JSONArray) values.expectedRaw();
        for (int i = 0; i < x.length(); i++) {
            assertEquals("erf(" + x.getDouble(i) + ")", y.getDouble(i), JQuantMath.erf(x.getDouble(i)), 0.0);
        }
    }

    @Test
    public void limits() {
        assertEquals(1.0, JQuantMath.erf(Double.POSITIVE_INFINITY), 0.0);
        assertEquals(-1.0, JQuantMath.erf(Double.NEGATIVE_INFINITY), 0.0);
        assertEquals(Double.NaN, JQuantMath.erf(Double.NaN), 0.0);
        assertEquals(Double.MIN_VALUE, JQuantMath.erf(Double.MIN_VALUE), 0.0);
    }
}
