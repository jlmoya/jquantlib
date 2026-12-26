/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.integrals.GaussHermiteIntegration;
import org.jquantlib.math.integrals.GaussLegendreIntegration;
import org.jquantlib.math.integrals.MultiDimGaussianIntegration;
import org.jquantlib.math.integrals.TabulatedGaussLegendre;
import org.jquantlib.math.interpolations.AbcdInterpolation;
import org.jquantlib.math.interpolations.BilinearInterpolation;
import org.jquantlib.math.interpolations.ChebyshevInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.FlatExtrapolator;
import org.jquantlib.math.interpolations.FlatExtrapolator2D;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation2D;
import org.jquantlib.math.interpolations.LagrangeInterpolation;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation.MixedLinearCubicNaturalSpline;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.ConvexMonotone;
import org.jquantlib.math.interpolations.factories.ForwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.SecondOrderMixedDerivativeOp;
import org.jquantlib.termstructures.volatility.AbcdFunction;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The inspectors of quadratures, interpolations, the Abcd function and other classes of the math package, and the swap
 * of a nine-point operator, against C++. Reference:
 * {@code migration-harness/cpp/probes/math/math_inspectors_probe.cpp}.
 */
public class MathInspectorsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/math_inspectors");
    private static final double[] X = {0.5, 1.0, 2.0, 3.5, 5.0, 7.0};
    private static final double[] Y = {0.02, 0.03, 0.025, 0.04, 0.035, 0.05};

    private final ReferenceCheck check = new ReferenceCheck();

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] list(final Array a) {
        return IntStream.range(0, a.size()).mapToDouble(a::get).toArray();
    }

    private static double[] list(final Matrix m) {
        return IntStream.range(0, m.rows() * m.cols()).mapToDouble(i -> m.get(i / m.cols(), i % m.cols())).toArray();
    }

    @Test
    public void quadratures() {
        final JSONObject cpp = (JSONObject) expected("quadratures");
        final GaussLegendreIntegration legendre = new GaussLegendreIntegration(5);
        final GaussHermiteIntegration hermite = new GaussHermiteIntegration(4);
        check.values("legendre x", cpp.get("legendre x"), () -> list(legendre.x()));
        check.values("legendre weights", cpp.get("legendre weights"), () -> list(legendre.weights()));
        check.values("hermite x", cpp.get("hermite x"), () -> list(hermite.x()));
        check.values("hermite weights", cpp.get("hermite weights"), () -> list(hermite.weights()));

        final JSONObject cppGrid = (JSONObject) expected("grid");
        final MultiDimGaussianIntegration grid =
                new MultiDimGaussianIntegration(new int[] {2, 3}, GaussLegendreIntegration::new);
        check.values("grid weights", cppGrid.get("weights"), () -> list(grid.weights()));
        final JSONArray points = cppGrid.getJSONArray("x");
        check.same("grid size", points.length(), () -> grid.x().size());
        for (int i = 0; i < points.length(); ++i) {
            final int point = i;
            check.values("grid point " + i, points.get(i), () -> list(grid.x().get(point)));
        }

        final TabulatedGaussLegendre table = new TabulatedGaussLegendre(7);
        final int first = table.order();
        table.order(12);
        check.same("tabulated orders", expected("tabulated orders").toString(), () -> new JSONArray(
                new int[] {first, table.order(), new TabulatedGaussLegendre().order()}).toString());
        check.assertNoDifference();
    }

    @Test
    public void interpolationValues() {
        final JSONObject cpp = (JSONObject) expected("interpolation values");
        final Array x = new Array(X);
        final Array y = new Array(Y.clone());
        interpolation(cpp, "linear", new Linear().interpolate(x, y));
        interpolation(cpp, "log-linear", new LogLinear().interpolate(x, y));
        interpolation(cpp, "backward flat", new BackwardFlat().interpolate(x, y));
        interpolation(cpp, "forward flat", new ForwardFlat().interpolate(x, y));
        interpolation(cpp, "convex monotone", new ConvexMonotone().interpolate(x, y));
        interpolation(cpp, "mixed", new MixedLinearCubicNaturalSpline(x, y, 2));
        interpolation(cpp, "abcd", new AbcdInterpolation(x, y));
        interpolation(cpp, "linear", new FlatExtrapolator(new Linear().interpolate(x, y)));
        final LagrangeInterpolation lagrange = new LagrangeInterpolation(X, Y);
        interpolation(cpp, "lagrange", lagrange);
        final ChebyshevInterpolation chebyshev = new ChebyshevInterpolation(4, t -> 1.0 + t + t * t * t);
        interpolation(cpp, "chebyshev", chebyshev);
        chebyshev.updateY(new double[] {0.3, 0.1, 0.4, 0.2});
        interpolation(cpp, "chebyshev, other values", chebyshev);
        check.values("polynomials", cpp.get("polynomials"),
                () -> new double[] {lagrange.xMin(), lagrange.xMax(), lagrange.op(1.5), lagrange.op(8.0, true),
                        lagrange.derivative(1.5), lagrange.derivative(8.0, true), chebyshev.xMin(), chebyshev.xMax(),
                        chebyshev.op(0.25), chebyshev.op(1.25, true), chebyshev.derivative(0.25),
                        chebyshev.derivative(-1.0), chebyshev.derivative(1.25, true)});
        final Array moved = new Array(Y.clone());
        final Interpolation linear = new LinearInterpolation(x, moved);
        moved.set(2, 0.07);
        interpolation(cpp, "changed data", linear);
        check.assertNoDifference();
    }

    private void interpolation(final JSONObject cpp, final String name, final Interpolation i) {
        check.values(name + ", x", cpp.getJSONObject(name).get("x"), i::xValues);
        check.values(name + ", y", cpp.getJSONObject(name).get("y"), i::yValues);
    }

    @Test
    public void interpolationValuesInTwoDimensions() {
        final JSONObject cpp = (JSONObject) expected("interpolation values in two dimensions");
        final Matrix z = new Matrix(2, 3);
        for (int i = 0; i < 2; ++i) {
            for (int j = 0; j < 3; ++j) {
                z.set(i, j, 0.1 + 0.02 * i + 0.03 * j * j);
            }
        }
        final Interpolation2D bilinear = new BilinearInterpolation(new Array(new double[] {1.0, 2.0, 4.0}),
                new Array(new double[] {0.01, 0.03}), z);
        interpolation2D(cpp.getJSONObject("bilinear"), bilinear);
        interpolation2D(cpp.getJSONObject("flat extrapolator"), new FlatExtrapolator2D(bilinear));
        check.assertNoDifference();
    }

    private void interpolation2D(final JSONObject cpp, final Interpolation2D i) {
        check.values("x", cpp.get("x"), i::xValues);
        check.values("y", cpp.get("y"), i::yValues);
        check.values("z", cpp.get("z"), () -> list(i.zData()));
    }

    @Test
    public void cubicWithOtherEndValues() {
        final JSONObject cpp = (JSONObject) expected("cubic");
        final double[] at = {0.6, 1.5, 3.0, 4.0, 6.5};
        final CubicInterpolation spline = new CubicInterpolation(new Array(X), new Array(Y.clone()), DerivativeApprox.Spline,
                false, BoundaryCondition.FirstDerivative, 0.01, BoundaryCondition.SecondDerivative, 0.0);
        check.values("constants", cpp.get("constants"), () -> list(spline.primitiveConstants()));
        check.values("values", cpp.get("values"), () -> DoubleStream.of(at).map(spline::op).toArray());
        spline.updateLeftConditionValue(-0.02);
        check.values("before the update", cpp.get("before the update"),
                () -> DoubleStream.of(at).map(spline::op).toArray());
        spline.update();
        check.values("left", cpp.get("left"), () -> DoubleStream.of(at).map(spline::op).toArray());
        spline.updateRightConditionValue(0.03);
        spline.update();
        check.values("right", cpp.get("right"), () -> DoubleStream.of(at).map(spline::op).toArray());
        check.values("constants of right", cpp.get("constants of right"), () -> list(spline.primitiveConstants()));
        check.assertNoDifference();
    }

    @Test
    public void simplexAndInverseNormal() {
        check.value("simplex", expected("simplex"), () -> new Simplex(0.125).lambda());
        final double[] at = {1.0e-10, 0.001, 0.02425, 0.3, 0.5, 0.975, 0.999999};
        check.values("inverse normal", expected("inverse normal"),
                () -> DoubleStream.of(at).map(InverseCumulativeNormal::standardValue).toArray());
        check.assertNoDifference();
    }

    @Test
    public void abcd() {
        abcd("abcd", new AbcdFunction());
        abcd("abcd", new AbcdFunction(-0.06, 0.17, 0.54, 0.17));
        abcd("abcd without a hump", new AbcdFunction(0.1, 0.0, 0.3, 0.05));
        abcd("abcd that grows slowly", new AbcdFunction(0.05, 0.02, 1.0e-14, 0.1));
        check.assertNoDifference();
    }

    private void abcd(final String name, final AbcdFunction f) {
        final JSONObject cpp = (JSONObject) expected(name);
        check.value(name + ", maximum location", cpp.get("maximum location"), f::maximumLocation);
        check.value(name + ", maximum", cpp.get("maximum"), f::maximumVolatility);
        check.value(name + ", short", cpp.get("short"), f::shortTermVolatility);
        check.value(name + ", long", cpp.get("long"), f::longTermVolatility);
        check.values(name + ", instantaneous", cpp.get("instantaneous"),
                () -> new double[] {f.instantaneousVolatility(0.5, 3.0), f.instantaneousVolatility(4.0, 3.0),
                        f.instantaneousVariance(0.5, 3.0), f.instantaneousCovariance(0.5, 3.0, 2.0)});
        check.values(name + ", primitive", cpp.get("primitive"),
                () -> new double[] {f.primitive(0.5, 3.0, 2.0), f.primitive(2.5, 3.0, 2.0),
                        f.primitive(2.0, 2.0, 5.0)});
        check.values(name + ", volatility", cpp.get("volatility"),
                () -> new double[] {f.volatility(0.0, 2.0, 3.0), f.volatility(1.5, 1.5, 3.0)});
        check.values(name + ", covariance", cpp.get("covariance"),
                () -> new double[] {f.covariance(0.5, 1.5, 3.0, 2.0), f.covariance(0.5, 4.0, 3.0, 2.0),
                        f.covariance(2.5, 4.0, 3.0, 2.0)});
        check.values(name + ", derivative", cpp.get("derivative"),
                () -> new double[] {f.derivative(0.0), f.derivative(1.5)});
        check.value(name + ", integral", cpp.get("integral"), () -> f.definiteIntegral(0.5, 2.0));
        check.values(name + ", coefficients", cpp.get("coefficients"), f::coefficients);
        check.values(name + ", derivative coefficients", cpp.get("derivative coefficients"),
                f::derivativeCoefficients);
        check.values(name + ", integral coefficients", cpp.get("integral coefficients"),
                () -> f.definiteIntegralCoefficients(0.5, 2.0));
        check.values(name + ", difference coefficients", cpp.get("difference coefficients"),
                () -> f.definiteDerivativeCoefficients(0.5, 2.0));
    }

    @Test
    public void abcdInTheWrongOrder() {
        final JSONObject cpp = (JSONObject) expected("abcd in the wrong order");
        check.error("covariance", cpp.get("covariance"), () -> new AbcdFunction().covariance(2.0, 1.25, 3.0, 4.0));
        check.error("volatility", cpp.get("volatility"), () -> new AbcdFunction().volatility(2.0, 1.25, 3.0));
        check.error("c", cpp.get("c"), () -> new AbcdFunction(0.1, 0.1, -0.25, 0.1));
        check.error("d", cpp.get("d"), () -> new AbcdFunction(0.1, 0.1, 0.25, -0.05));
        check.error("a+d", cpp.get("a+d"), () -> new AbcdFunction(-0.2, 0.1, 0.25, 0.05));
        check.error("b", cpp.get("b"), () -> new AbcdFunction(0.1, -0.1, 0.25, 0.05));
        check.assertNoDifference();
    }

    @Test
    public void ninePointOperator() {
        final JSONObject cpp = (JSONObject) expected("nine-point operator");
        final SecondOrderMixedDerivativeOp a = new SecondOrderMixedDerivativeOp(0, 1, mesher(3, 4, 1.0));
        final SecondOrderMixedDerivativeOp b = new SecondOrderMixedDerivativeOp(0, 1, mesher(4, 3, 2.0));
        final Array u = new Array(12);
        for (int i = 0; i < 12; ++i) {
            u.set(i, 1.0 + i * i * 0.5);
        }
        check.values("a", cpp.get("a"), () -> list(a.apply(u)));
        check.values("b", cpp.get("b"), () -> list(b.apply(u)));
        a.swap(b);
        check.values("a after swap", cpp.get("a after swap"), () -> list(a.apply(u)));
        check.values("b after swap", cpp.get("b after swap"), () -> list(b.apply(u)));
        check.assertNoDifference();
    }

    private static FdmMesher mesher(final int n, final int m, final double end) {
        return new FdmMesherComposite(new Uniform1dMesher(0.0, 1.0, n), new Uniform1dMesher(0.0, end, m));
    }
}
