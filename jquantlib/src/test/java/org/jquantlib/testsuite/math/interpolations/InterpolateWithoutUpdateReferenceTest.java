/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.interpolations;

import static org.junit.Assert.assertTrue;

import org.jquantlib.math.interpolations.Abcd;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation.Behavior;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.ConvexMonotone;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.ForwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogCubic;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.interpolations.factories.LogMixedLinearCubic;
import org.jquantlib.math.interpolations.factories.MixedLinearCubic;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link Interpolation#interpolateWithoutUpdate} against C++ for every factory with an update flag. Reference:
 * {@code migration-harness/cpp/probes/math/interpolations/interpolate_without_update_probe.cpp}.
 */
public class InterpolateWithoutUpdateReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("math/interpolations/interpolate_without_update");

    private static final BoundaryCondition NATURAL = BoundaryCondition.SecondDerivative;

    private static double[] array(final JSONArray values) {
        final double[] result = new double[values.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.getDouble(i);
        }
        return result;
    }

    private static void check(final String name, final Interpolation.Interpolator factory) {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final double[] points = array(in.getJSONArray("points"));
        final Interpolation interpolation = Interpolation.interpolateWithoutUpdate(factory,
                new Array(array(in.getJSONArray("x"))), new Array(array(in.getJSONArray("y"))));
        check(name + " before", interpolation, points, cpp.getJSONArray("before"));
        interpolation.update();
        check(name + " after", interpolation, points, cpp.getJSONArray("after"));
    }

    private static void check(final String what, final Interpolation interpolation, final double[] points,
            final JSONArray cpp) {
        for (int i = 0; i < cpp.length(); i++) {
            final double java = interpolation.op(points[i]);
            assertTrue(what + " at " + points[i] + ": " + java + ", C++ " + cpp.getDouble(i),
                    Tolerance.tight(java, cpp.getDouble(i)));
        }
    }

    @Test
    public void localInterpolators() {
        check("Linear", new Linear());
        check("BackwardFlat", new BackwardFlat());
        check("ForwardFlat", new ForwardFlat());
        check("LogLinear", new LogLinear());
    }

    @Test
    public void cubicInterpolators() {
        check("Cubic", new Cubic(DerivativeApprox.Spline, false, NATURAL, 0.0, NATURAL, 0.0));
        check("LogCubic", new LogCubic(DerivativeApprox.Spline, false, NATURAL, 0.0, NATURAL, 0.0));
    }

    @Test
    public void mixedInterpolators() {
        for (final Behavior behavior : Behavior.values()) {
            check("MixedLinearCubic/" + behavior, new MixedLinearCubic(2, behavior, DerivativeApprox.Spline, false,
                    NATURAL, 0.0, NATURAL, 0.0));
        }
        check("LogMixedLinearCubic", new LogMixedLinearCubic(2, Behavior.ShareRanges, DerivativeApprox.Spline, false,
                NATURAL, 0.0, NATURAL, 0.0));
    }

    @Test
    public void convexMonotone() {
        check("ConvexMonotone", new ConvexMonotone());
    }

    @Test
    public void abcd() {
        check("Abcd", new Abcd(-0.06, 0.17, 0.54, 0.17, false, false, false, false));
    }
}
