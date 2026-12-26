/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.interpolations;

import static org.junit.Assert.assertFalse;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.math.interpolations.BackwardFlatInterpolation;
import org.jquantlib.math.interpolations.BilinearInterpolation;
import org.jquantlib.math.interpolations.ChebyshevInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.LagrangeInterpolation;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.interpolations.LogMixedLinearCubicNaturalSpline;
import org.jquantlib.math.interpolations.MultiCubicSpline;
import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * What interpolations say when they refuse their arguments, and what they give outside of their range, against C++.
 * Reference: {@code migration-harness/cpp/probes/math/interpolations/interpolation_messages_probe.cpp}.
 */
public class InterpolationMessagesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("math/interpolations/interpolation_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private static Array array(final double... values) {
        return new Array(values);
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static void spline(final BoundaryCondition left, final BoundaryCondition right) {
        new CubicInterpolation(array(1.0, 2.0, 3.0), array(1.0, 1.5, 1.25),
                CubicInterpolation.DerivativeApprox.Spline, false, left, 0.0, right, 0.0).update();
    }

    @Test
    public void oneDimension() {
        final Array ones = array(1.0, 1.5, 1.25);
        refused("linear, one point", () -> new LinearInterpolation(array(1.0), array(1.0)));
        refused("backward flat, no point", () -> new BackwardFlatInterpolation(new Array(0), new Array(0)));
        refused("logarithm of a mixed curve, two points",
                () -> new LogMixedLinearCubicNaturalSpline(array(1.0, 2.0), array(1.0, 1.5), 1));
        refused("Lagrange condition on the left",
                () -> spline(BoundaryCondition.Lagrange, BoundaryCondition.SecondDerivative));
        refused("Lagrange condition on the right",
                () -> spline(BoundaryCondition.SecondDerivative, BoundaryCondition.Lagrange));
        final LinearInterpolation f = new LinearInterpolation(array(1.0, 2.0, 3.0), ones);
        refused("linear, range", () -> f.op(3.123456789));
        final LinearInterpolation g = new LinearInterpolation(array(1.0, 1.0, 2.0), ones);
        final LinearInterpolation h = new LinearInterpolation(array(3.0, 2.0, 1.0), ones);
        check.values("linear, x twice and x downwards",
                REFERENCE.getCase("linear, x twice and x downwards").expectedRaw(),
                () -> new double[] {g.op(1.0), g.op(1.5), h.op(1.5, true), h.op(2.5, true), h.op(3.5, true)});
        refused("linear, x downwards, range", () -> h.op(1.5));
        final SABRInterpolation sabr = new SABRInterpolation(array(0.01, 0.02, 0.03), array(0.3, 0.2, 0.25), 1.0,
                0.02, 0.05, 0.5, 0.3, 0.1, true, true, true, true, false, null, null);
        refused("sabr primitive", () -> sabr.primitive(0.02));
        refused("sabr derivative", () -> sabr.derivative(0.02));
        refused("sabr second derivative", () -> sabr.secondDerivative(0.02));
        check.assertNoDifference();
    }

    @Test
    public void lagrange() {
        final double[] y = {1.0, 1.5, 1.25};
        refused("Lagrange, one point", () -> new LagrangeInterpolation(new double[] {1.0}, y));
        final LagrangeInterpolation f = new LagrangeInterpolation(new double[] {1.0, 2.0, 4.0}, y);
        refused("Lagrange, range", () -> f.op(4.123456789));
        refused("Lagrange derivative, range", () -> f.derivative(0.5));
        refused("Lagrange primitive", () -> f.primitive(2.0));
        refused("Lagrange second derivative", () -> f.secondDerivative(2.0));
        check.values("Lagrange, outside", REFERENCE.getCase("Lagrange, outside").expectedRaw(),
                () -> new double[] {f.op(4.5, true), f.derivative(0.5, true),
                        f.value(new double[] {1.0, 2.0, 3.0}, 5.0)});
        final ChebyshevInterpolation c = new ChebyshevInterpolation(y, ChebyshevInterpolation.PointsType.FirstKind);
        refused("Chebyshev, range", () -> c.op(0.9));
        refused("Chebyshev, one node", () -> new ChebyshevInterpolation(new double[] {1.0},
                ChebyshevInterpolation.PointsType.FirstKind));
        refused("Chebyshev, other length", () -> c.updateY(new double[] {1.0}));
        check.values("Chebyshev, outside", REFERENCE.getCase("Chebyshev, outside").expectedRaw(),
                () -> new double[] {c.op(0.9, true), c.op(0.5)});
        check.assertNoDifference();
    }

    /** Reference: {@code migration-harness/cpp/probes/math/interpolations/extra_safety_checks_probe.cpp}. */
    @Test
    public void extraSafetyChecks() {
        assertFalse("the checks are off, as C++ is built", new Settings().isExtraSafetyChecks());
        new Settings().setExtraSafetyChecks(true);
        final Array up = array(1.0, 2.0, 3.0), twice = array(1.0, 1.0, 3.0), down = array(3.0, 2.0, 1.0);
        final Array y = array(1.0, 1.5, 1.25);
        final Matrix z = new Matrix(3, 3).fill(1.0);
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("sorted", () -> new LinearInterpolation(up, y).op(1.5));
        cases.put("x twice", () -> new LinearInterpolation(twice, y).op(1.5));
        cases.put("x twice, extrapolated", () -> new LinearInterpolation(twice, y).op(1.5, true));
        cases.put("x downwards", () -> new LinearInterpolation(down, y).op(1.5));
        cases.put("two dimensions, sorted", () -> new BilinearInterpolation(up, up, z).op(1.5, 1.5));
        cases.put("two dimensions, x twice", () -> new BilinearInterpolation(twice, up, z).op(1.5, 1.5));
        cases.put("two dimensions, y twice", () -> new BilinearInterpolation(up, twice, z).op(1.5, 1.5));
        cases.put("two dimensions, y downwards, extrapolated",
                () -> new BilinearInterpolation(up, down, z).op(1.5, 1.5, true));
        cases.put("two dimensions, both, outside of x", () -> new BilinearInterpolation(up, down, z).op(0.5, 1.5));
        final ReferenceReader reference = ReferenceReader.load("math/interpolations/extra_safety_checks");
        cases.forEach((name, value) -> {
            final Object expected = reference.getCase(name).expectedRaw();
            if (expected instanceof String) {
                check.error(name, expected, value::getAsDouble);
            } else {
                check.value(name, expected, value);
            }
        });
        check.assertNoDifference();
    }

    @Test
    public void twoDimensions() {
        final Array one = array(1.0);
        final Array two = array(1.0, 2.0);
        final Matrix z = new Matrix(new double[][] {{1.0, 2.0, 4.0}, {3.0, 5.0, 8.0}});
        refused("bilinear, one x", () -> new BilinearInterpolation(one, two, z));
        refused("bilinear, one y", () -> new BilinearInterpolation(two, one, z));
        final String name = "bilinear, x twice and x downwards";
        refused("bilinear, range", () -> new BilinearInterpolation(array(1.0, 1.0, 2.0), two, z).op(2.123456789, 1.5));
        check.values(name, REFERENCE.getCase(name).expectedRaw(), () -> {
            final BilinearInterpolation f = new BilinearInterpolation(array(1.0, 1.0, 2.0), two, z);
            final BilinearInterpolation g = new BilinearInterpolation(array(2.0, 1.0), two, z);
            return new double[] {f.op(1.0, 1.25), f.op(1.5, 1.25), g.op(1.25, 1.25, true), g.op(1.75, 1.25, true)};
        });
        check.assertNoDifference();
    }

    private static MultiCubicSpline spline(final boolean[] extrapolate, final double... first) {
        final double[] knots = {1.0, 2.0, 3.5, 4.0, 5.0};
        final double[] values = new double[first.length * knots.length];
        for ( int i = 0; i < first.length; ++i ) {
            for ( int j = 0; j < knots.length; ++j ) {
                values[i * knots.length + j] = Math.sin(first[i]) * Math.exp(-0.3 * knots[j]);
            }
        }
        return new MultiCubicSpline(new double[][] {first, knots}, values, extrapolate);
    }

    @Test
    public void severalDimensions() {
        refused("spline, three points", () -> spline(null, 1.0, 2.0, 3.0));
        refused("spline, same point twice", () -> spline(null, 1.0, 2.0, 2.0, 3.0, 4.0));
        final MultiCubicSpline inside = spline(null, 1.0, 2.0, 3.5, 4.0, 5.0);
        final MultiCubicSpline everywhere = spline(new boolean[] {true, true}, 1.0, 2.0, 3.5, 4.0, 5.0);
        refused("spline, below", () -> inside.op(new double[] {0.5, 2.0}));
        refused("spline, last point", () -> inside.op(new double[] {2.0, 5.0}));
        check.values("spline, values", REFERENCE.getCase("spline, values").expectedRaw(),
                () -> new double[] {inside.op(new double[] {1.0, 1.0}), inside.op(new double[] {4.75, 2.5}),
                        everywhere.op(new double[] {0.5, 2.5}), everywhere.op(new double[] {1.5, 0.25}),
                        everywhere.op(new double[] {0.5, 0.25})});
        // C++ reads outside of its tables here, with weight zero
        check.value("spline, above", Math.sin(5.0) * Math.exp(-0.3 * 5.0),
                () -> everywhere.op(new double[] {6.0, 7.0}));
        check.assertNoDifference();
    }
}
