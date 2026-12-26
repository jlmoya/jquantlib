package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;

import org.jquantlib.experimental.volatility.Zabr;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.SVD;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class RoundingEdgesTest {
    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/rounding_edges");

    @Test
    public void testHymanAdjustments() {
        for (final String name : new String[]{"left", "middle", "right"}) {
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            final JSONObject expected = (JSONObject) c.expectedRaw();
            final CubicInterpolation cubic = new CubicInterpolation(
                    array(c.inputs().getJSONArray("x")), array(c.inputs().getJSONArray("y")),
                    DerivativeApprox.Parabolic, true, BoundaryCondition.SecondDerivative, 0.0,
                    BoundaryCondition.SecondDerivative, 0.0);
            final boolean[] flags = cubic.monotonicityAdjustments();
            for (int i = 0; i < flags.length; ++i) {
                assertEquals(name + " " + i, expected.getJSONArray("adjustments").getBoolean(i), flags[i]);
            }
            for (int i = 0; i < flags.length - 1; ++i) {
                assertEquals(name + " " + i, expected.getJSONArray("a").getDouble(i), cubic.aCoefficients().get(i), 0.0);
            }
        }
    }

    private static Array array(final JSONArray values) {
        final Array result = new Array(values.length());
        for (int i = 0; i < result.size(); ++i) {
            result.set(i, values.getDouble(i));
        }
        return result;
    }

    @Test
    public void testColumnNorm() {
        for (final String name : REFERENCE.caseNames()) {
            if (name.startsWith("column_")) {
                final ReferenceReader.Case c = REFERENCE.getCase(name);
                final Matrix column = new Matrix(new double[][]{{c.inputs().getDouble("a")}, {c.inputs().getDouble("b")}});
                assertEquals(name, c.expectedDouble(), new SVD(column).singularValues().get(0), 0.0);
            }
        }
    }

    @Test
    public void testZabrSingleStrike() {
        final ReferenceReader.Case c = REFERENCE.getCase("single_strike");
        final JSONObject expected = (JSONObject) c.expectedRaw();
        final double strike = c.inputs().getDouble("strike");
        final Zabr factory = new Zabr(5.0, 0.03, 0.08, 0.70, 0.20, -0.30, 1.0, true, true, true, true, true);
        assertEquals(expected.getInt("points"), factory.requiredPoints());
        final Interpolation f = factory.interpolate(new Array(new double[]{strike}),
                new Array(new double[]{c.inputs().getDouble("vol")}));
        f.update();
        assertEquals(expected.getDouble("value"), f.op(strike), 1e-14);
    }
}
