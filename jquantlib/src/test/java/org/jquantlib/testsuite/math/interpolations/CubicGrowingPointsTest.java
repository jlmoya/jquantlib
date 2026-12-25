/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.interpolations;

import java.util.function.DoubleUnaryOperator;

import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * A cubic on the first points of a longer range, as a bootstrap uses it while it adds a point at a time: the points
 * that follow do not count, and changed values count after an update.
 */
public class CubicGrowingPointsTest {

    @Test
    public void usesOnlyThePointsItIsGiven() {
        final ReferenceReader reference = ReferenceReader.load("math/interpolations/cubic_growing_points");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final int n = in.getInt("points");
            final double[] at = numbers(in.getJSONArray("at"));
            final double[] y = numbers(in.getJSONArray("first"));
            final CubicInterpolation f = new CubicInterpolation(new Array(numbers(in.getJSONArray("x")), n),
                    new Array(y, n), DerivativeApprox.valueOf(in.getString("scheme")), in.getBoolean("monotonic"),
                    BoundaryCondition.SecondDerivative, 0.0, BoundaryCondition.SecondDerivative, 0.0);
            compare(check, name + " first", cpp.getJSONObject("first"), f, at);
            final double[] then = numbers(in.getJSONArray("then"));
            System.arraycopy(then, 0, y, 0, y.length);
            f.update();
            compare(check, name + " then", cpp.getJSONObject("then"), f, at);
        }
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final String what, final JSONObject cpp,
            final CubicInterpolation f, final double[] at) {
        values(check, what + " value", cpp.getJSONArray("value"), x -> f.op(x, true), at);
        values(check, what + " derivative", cpp.getJSONArray("derivative"), x -> f.derivative(x, true), at);
        values(check, what + " second derivative", cpp.getJSONArray("second_derivative"),
                x -> f.secondDerivative(x, true), at);
        values(check, what + " primitive", cpp.getJSONArray("primitive"), x -> f.primitive(x, true), at);
    }

    private static void values(final ReferenceCheck check, final String what, final JSONArray cpp,
            final DoubleUnaryOperator f, final double[] at) {
        check.values(what, cpp, () -> java.util.Arrays.stream(at).map(f).toArray());
    }

    private static double[] numbers(final JSONArray values) {
        final double[] numbers = new double[values.length()];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = values.getDouble(i);
        }
        return numbers;
    }
}
