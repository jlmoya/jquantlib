// migration-harness/cpp/probes/math/math_inspectors_probe.cpp
// The inspectors of quadratures, interpolations, the Abcd function and other classes of ql/math, and the swap of a
// nine-point operator.

#include <ql/version.hpp>
#include <ql/math/distributions/normaldistribution.hpp>
#include <ql/math/integrals/gaussianquadratures.hpp>
#include <ql/math/interpolations/all.hpp>
#include <ql/math/interpolations/flatextrapolation2d.hpp>
#include <ql/math/optimization/simplex.hpp>
#include <ql/methods/finitedifferences/meshers/fdmmeshercomposite.hpp>
#include <ql/methods/finitedifferences/meshers/uniform1dmesher.hpp>
#include <ql/methods/finitedifferences/operators/fdmlinearoplayout.hpp>
#include <ql/methods/finitedifferences/operators/ninepointlinearop.hpp>
#include <ql/methods/finitedifferences/operators/secondordermixedderivativeop.hpp>
#include <ql/termstructures/volatility/abcd.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json list(const Array& a) {
        return json(std::vector<Real>(a.begin(), a.end()));
    }

    json list(const Matrix& m) {
        return json(std::vector<Real>(m.begin(), m.end()));
    }

    json text(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

}

int main() {
    ReferenceWriter out("math/math_inspectors", QL_VERSION, "math_inspectors_probe");

    {
        GaussLegendreIntegration legendre(5);
        GaussHermiteIntegration hermite(4);
        out.addCase("quadratures", json::object(),
                    json{{"legendre x", list(legendre.x())}, {"legendre weights", list(legendre.weights())},
                         {"hermite x", list(hermite.x())}, {"hermite weights", list(hermite.weights())}});
        const MultiDimGaussianIntegration grid(
            {2, 3}, [](Size n) { return ext::make_shared<GaussLegendreIntegration>(n); });
        json points = json::array();
        for (const Array& p : grid.x())
            points.push_back(list(p));
        out.addCase("grid", json::object(), json{{"x", points}, {"weights", list(grid.weights())}});
        TabulatedGaussLegendre table(7);
        json orders = json::array({table.order()});
        table.order(12);
        orders.push_back(table.order());
        orders.push_back(TabulatedGaussLegendre().order());
        out.addCase("tabulated orders", json::object(), orders);
    }

    const std::vector<Real> x = {0.5, 1.0, 2.0, 3.5, 5.0, 7.0};
    const std::vector<Real> y = {0.02, 0.03, 0.025, 0.04, 0.035, 0.05};
    {
        json r = json::object();
        const auto add = [&](const std::string& name, const Interpolation& i) {
            r[name] = json{{"x", i.xValues()}, {"y", i.yValues()}};
        };
        add("linear", Linear().interpolate(x.begin(), x.end(), y.begin()));
        add("log-linear", LogLinear().interpolate(x.begin(), x.end(), y.begin()));
        add("backward flat", BackwardFlat().interpolate(x.begin(), x.end(), y.begin()));
        add("forward flat", ForwardFlat().interpolate(x.begin(), x.end(), y.begin()));
        add("convex monotone", ConvexMonotone().interpolate(x.begin(), x.end(), y.begin()));
        add("mixed", MixedLinearCubicNaturalSpline(x.begin(), x.end(), y.begin(), 2));
        add("abcd", AbcdInterpolation(x.begin(), x.end(), y.begin()));
        const LagrangeInterpolation lagrange(x.begin(), x.end(), y.begin());
        add("lagrange", lagrange);
        ChebyshevInterpolation chebyshev(4, [](Real t) { return 1.0 + t + t * t * t; });
        add("chebyshev", chebyshev);
        chebyshev.updateY({0.3, 0.1, 0.4, 0.2});
        add("chebyshev, other values", chebyshev);
        r["polynomials"] = std::vector<Real>{
            lagrange.xMin(), lagrange.xMax(), lagrange(1.5), lagrange(8.0, true), lagrange.derivative(1.5),
            lagrange.derivative(8.0, true), chebyshev.xMin(), chebyshev.xMax(), chebyshev(0.25),
            chebyshev(1.25, true), chebyshev.derivative(0.25), chebyshev.derivative(-1.0),
            chebyshev.derivative(1.25, true)};
        std::vector<Real> moved = y;
        Interpolation linear = LinearInterpolation(x.begin(), x.end(), moved.begin());
        moved[2] = 0.07;
        add("changed data", linear);
        out.addCase("interpolation values", json::object(), r);
    }
    {
        json r = json::object();
        CubicInterpolation spline(x.begin(), x.end(), y.begin(), CubicInterpolation::Spline, false,
                                  CubicInterpolation::FirstDerivative, 0.01, CubicInterpolation::SecondDerivative,
                                  0.0);
        const std::vector<Real> at = {0.6, 1.5, 3.0, 4.0, 6.5};
        const auto values = [&] {
            std::vector<Real> v;
            for (const Real t : at)
                v.push_back(spline(t));
            return v;
        };
        r["constants"] = spline.primitiveConstants();
        r["values"] = values();
        spline.updateLeftConditionValue(-0.02);
        r["before the update"] = values();
        spline.update();
        r["left"] = values();
        spline.updateRightConditionValue(0.03);
        spline.update();
        r["right"] = values();
        r["constants of right"] = spline.primitiveConstants();
        out.addCase("cubic", json{{"at", at}}, r);
    }
    {
        const std::vector<Real> x2 = {1.0, 2.0, 4.0};
        const std::vector<Real> y2 = {0.01, 0.03};
        Matrix z(2, 3);
        for (Size i = 0; i < 2; ++i)
            for (Size j = 0; j < 3; ++j)
                z[i][j] = 0.1 + 0.02 * i + 0.03 * j * j;
        json r = json::object();
        const auto add = [&](const std::string& name, const Interpolation2D& i) {
            r[name] = json{{"x", i.xValues()}, {"y", i.yValues()}, {"z", list(i.zData())}};
        };
        const auto bilinear = ext::make_shared<BilinearInterpolation>(x2.begin(), x2.end(), y2.begin(), y2.end(), z);
        add("bilinear", *bilinear);
        add("flat extrapolator", FlatExtrapolator2D(bilinear));
        out.addCase("interpolation values in two dimensions", json::object(), r);
    }

    out.addCase("simplex", json::object(), Simplex(0.125).lambda());

    {
        json r = json::array();
        const std::vector<Real> at = {1.0e-10, 0.001, 0.02425, 0.3, 0.5, 0.975, 0.999999};
        for (const Real p : at)
            r.push_back(InverseCumulativeNormal::standard_value(p));
        out.addCase("inverse normal", json{{"at", at}}, r);
    }

    const auto abcd = [&](const std::string& name, Real a, Real b, Real c, Real d) {
        AbcdFunction f(a, b, c, d);
        json r = json::object();
        r["maximum location"] = f.maximumLocation();
        r["maximum"] = f.maximumVolatility();
        r["short"] = f.shortTermVolatility();
        r["long"] = f.longTermVolatility();
        r["instantaneous"] =
            std::vector<Real>{f.instantaneousVolatility(0.5, 3.0), f.instantaneousVolatility(4.0, 3.0),
                              f.instantaneousVariance(0.5, 3.0), f.instantaneousCovariance(0.5, 3.0, 2.0)};
        r["primitive"] = std::vector<Real>{f.primitive(0.5, 3.0, 2.0), f.primitive(2.5, 3.0, 2.0),
                                           f.primitive(2.0, 2.0, 5.0)};
        r["volatility"] = std::vector<Real>{f.volatility(0.0, 2.0, 3.0), f.volatility(1.5, 1.5, 3.0)};
        r["covariance"] = std::vector<Real>{f.covariance(0.5, 1.5, 3.0, 2.0), f.covariance(0.5, 4.0, 3.0, 2.0),
                                            f.covariance(2.5, 4.0, 3.0, 2.0)};
        r["derivative"] = std::vector<Real>{f.derivative(0.0), f.derivative(1.5)};
        r["integral"] = f.definiteIntegral(0.5, 2.0);
        r["coefficients"] = f.coefficients();
        r["derivative coefficients"] = f.derivativeCoefficients();
        r["integral coefficients"] = f.definiteIntegralCoefficients(0.5, 2.0);
        r["difference coefficients"] = f.definiteDerivativeCoefficients(0.5, 2.0);
        out.addCase(name, json{{"a", a}, {"b", b}, {"c", c}, {"d", d}}, r);
    };
    abcd("abcd", -0.06, 0.17, 0.54, 0.17);
    abcd("abcd without a hump", 0.1, 0.0, 0.3, 0.05);
    abcd("abcd that grows slowly", 0.05, 0.02, 1.0e-14, 0.1);

    out.addCase("abcd in the wrong order", json::object(), json{
        {"covariance", text([] { AbcdFunction().covariance(2.0, 1.25, 3.0, 4.0); })},
        {"volatility", text([] { AbcdFunction().volatility(2.0, 1.25, 3.0); })},
        {"c", text([] { AbcdFunction(0.1, 0.1, -0.25, 0.1); })},
        {"d", text([] { AbcdFunction(0.1, 0.1, 0.25, -0.05); })},
        {"a+d", text([] { AbcdFunction(-0.2, 0.1, 0.25, 0.05); })},
        {"b", text([] { AbcdFunction(0.1, -0.1, 0.25, 0.05); })}});

    {
        const auto mesher = [](Size n, Size m, Real end) {
            return ext::make_shared<FdmMesherComposite>(ext::make_shared<Uniform1dMesher>(0.0, 1.0, n),
                                                        ext::make_shared<Uniform1dMesher>(0.0, end, m));
        };
        SecondOrderMixedDerivativeOp a(0, 1, mesher(3, 4, 1.0)), b(0, 1, mesher(4, 3, 2.0));
        Array u(12);
        for (Size i = 0; i < 12; ++i)
            u[i] = 1.0 + i * i * 0.5;
        json r = json::object();
        r["a"] = list(a.apply(u));
        r["b"] = list(b.apply(u));
        a.swap(b);
        r["a after swap"] = list(a.apply(u));
        r["b after swap"] = list(b.apply(u));
        out.addCase("nine-point operator", json::object(), r);
    }

    out.write();
    return 0;
}
