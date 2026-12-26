package org.jquantlib.testsuite.math.transcendental;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.MathTestSupport;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * {@link JQuantMath#sinh}, {@link JQuantMath#cosh} and {@link JQuantMath#tanh} bit for bit against the C sources of
 * CORE-MATH. Reference: {@code migration-harness/cpp/probes/transcendental/hyperbolic_probe.cpp}.
 */
public class JQuantMathHyperbolicTest {

    @Test
    public void sinh() {
        check("sinh", JQuantMath::sinh);
    }

    @Test
    public void cosh() {
        check("cosh", JQuantMath::cosh);
    }

    @Test
    public void tanh() {
        check("tanh", JQuantMath::tanh);
    }

    private static void check(final String name, final DoubleUnaryOperator f) {
        final ReferenceReader.Case values = ReferenceReader.load("math/transcendental/hyperbolic").getCase(name);
        final JSONArray x = values.inputs().getJSONArray("x");
        final JSONArray y = (JSONArray) values.expectedRaw();
        final List<String> wrong = new ArrayList<>();
        for (int i = 0; i < x.length(); i++) {
            final double argument = Double.longBitsToDouble(Long.parseUnsignedLong(x.getString(i), 16));
            final long expected = Long.parseUnsignedLong(y.getString(i), 16);
            final double actual = f.applyAsDouble(argument);
            if (!MathTestSupport.bitsEqual(expected, actual)) {
                wrong.add(name + "(" + argument + ") = " + actual + " instead of " + Double.longBitsToDouble(expected));
            }
        }
        assertEquals(wrong.size() + " of " + x.length() + ": " + wrong.subList(0, Math.min(5, wrong.size())), 0, wrong.size());
    }
}
