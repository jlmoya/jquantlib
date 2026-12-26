package org.jquantlib.testsuite.math.transcendental;

import org.json.JSONObject;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.MathTestSupport;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Bit-exact checks against CORE-MATH cr_pow in math/transcendental/pow.json. */
public class JQuantMathPowTest {

    @Test
    public void pow_bitExactAgainstCoreMathProbe() {
        final ReferenceReader ref = ReferenceReader.load("math/transcendental/pow");
        final List<String> mismatches = new ArrayList<>();
        int validated = 0;
        for (String name : ref.caseNames()) {
            validated++;
            final ReferenceReader.Case c = ref.getCase(name);
            final double x = readDouble(c.inputs(), "x");
            final double y = readDouble(c.inputs(), "y");
            final long expectedBits = MathTestSupport.parseHexBits(
                ((JSONObject) c.expectedRaw()).getString("y_bits"));
            final double actual = JQuantMath.pow(x, y);
            if (!MathTestSupport.bitsEqual(expectedBits, actual)) {
                mismatches.add(String.format(
                    "case=%s x=%s y=%s expected=0x%016x actual=0x%016x (=%s)",
                    name, x, y, expectedBits, Double.doubleToRawLongBits(actual), actual));
            }
        }
        if (validated == 0) {
            throw new AssertionError(
                "No cases validated; reference set may be missing. total="
                + ref.caseNames().size());
        }
        if (!mismatches.isEmpty()) {
            final StringBuilder sb = new StringBuilder();
            sb.append(mismatches.size()).append(" of ").append(validated)
              .append(" validated cases mismatched. First 5:\n");
            for (int i = 0; i < Math.min(5, mismatches.size()); ++i) {
                sb.append("  ").append(mismatches.get(i)).append('\n');
            }
            throw new AssertionError(sb.toString());
        }
    }

    private static double readDouble(JSONObject inputs, String key) {
        final Object raw = inputs.get(key);
        if (raw instanceof String) {
            return Double.parseDouble((String) raw);
        }
        return ((Number) raw).doubleValue();
    }
}
