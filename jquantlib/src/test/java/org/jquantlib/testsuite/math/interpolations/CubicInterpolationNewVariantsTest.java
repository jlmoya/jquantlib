package org.jquantlib.testsuite.math.interpolations;

import static org.junit.Assert.assertTrue;

import java.util.Collection;
import java.util.function.IntToDoubleFunction;

import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicSplineOvershootingMinimization1;
import org.jquantlib.math.interpolations.CubicSplineOvershootingMinimization2;
import org.jquantlib.math.interpolations.HarmonicCubic;
import org.jquantlib.math.interpolations.HarmonicLogCubic;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/** The harmonic and overshooting-minimization cubics against C++, see cubic_new_variants_probe. */
@RunWith(Parameterized.class)
public class CubicInterpolationNewVariantsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/interpolations/cubic_new_variants");

    private final String name;
    private final JSONObject expected;

    public CubicInterpolationNewVariantsTest(final String name) {
        this.name = name;
        this.expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Array x = array(in.getJSONArray("x"));
        final Array y = array(in.getJSONArray("y"));
        final Array at = array(in.getJSONArray("at"));

        final Interpolation f = switch (in.getString("scheme")) {
            case "Harmonic" -> new HarmonicCubic(x, y);
            case "SplineOM1" -> new CubicSplineOvershootingMinimization1(x, y);
            case "SplineOM2" -> new CubicSplineOvershootingMinimization2(x, y);
            case "HarmonicLog" -> new HarmonicLogCubic(x, y);
            default -> throw new IllegalArgumentException(in.getString("scheme"));
        };

        check("value", i -> f.op(at.get(i)));
        check("derivative", i -> f.derivative(at.get(i)));
        check("second_derivative", i -> f.secondDerivative(at.get(i)));
        if (f instanceof final CubicInterpolation cubic) {
            check("primitive", i -> cubic.primitive(at.get(i)));
            check("a", i -> cubic.aCoefficients().get(i));
            check("b", i -> cubic.bCoefficients().get(i));
            check("c", i -> cubic.cCoefficients().get(i));
        }
    }

    private void check(final String what, final IntToDoubleFunction actual) {
        final JSONArray values = expected.getJSONArray(what);
        for (int i = 0; i < values.length(); i++) {
            assertTrue(name + " " + what + "[" + i + "]: expected " + values.getDouble(i) + ", got " + actual.applyAsDouble(i),
                    Tolerance.tight(actual.applyAsDouble(i), values.getDouble(i)));
        }
    }

    private static Array array(final JSONArray values) {
        final Array result = new Array(values.length());
        for (int i = 0; i < values.length(); i++) {
            result.set(i, values.getDouble(i));
        }
        return result;
    }
}
