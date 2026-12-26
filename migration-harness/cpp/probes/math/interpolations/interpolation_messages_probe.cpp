// migration-harness/cpp/probes/math/interpolations/interpolation_messages_probe.cpp
// What interpolations say when they refuse their arguments, and what they give outside of their range.

#include <ql/version.hpp>
#include <ql/math/interpolations/all.hpp>
#include <ql/math/interpolations/chebyshevinterpolation.hpp>
#include <ql/math/interpolations/lagrangeinterpolation.hpp>
#include <functional>
#include <list>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("math/interpolations/interpolation_messages", QL_VERSION, "interpolation_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    void oneDimension() {
        const std::vector<Real> one{1.0}, two{1.0, 2.0}, three{1.0, 2.0, 3.0}, ones{1.0, 1.5, 1.25};
        refused("linear, one point", [&] { LinearInterpolation(one.begin(), one.end(), ones.begin()); });
        refused("backward flat, no point", [&] { BackwardFlatInterpolation(one.begin(), one.begin(), ones.begin()); });
        refused("logarithm of a mixed curve, two points", [&] {
            LogMixedLinearCubicNaturalSpline(two.begin(), two.end(), ones.begin(), 1);
        });
        const auto lagrange = [&](CubicInterpolation::BoundaryCondition left,
                                  CubicInterpolation::BoundaryCondition right) {
            CubicInterpolation f(three.begin(), three.end(), ones.begin(), CubicInterpolation::Spline, false, left, 0.0,
                                 right, 0.0);
            f.update();
        };
        refused("Lagrange condition on the left",
                [&] { lagrange(CubicInterpolation::Lagrange, CubicInterpolation::SecondDerivative); });
        refused("Lagrange condition on the right",
                [&] { lagrange(CubicInterpolation::SecondDerivative, CubicInterpolation::Lagrange); });
        const LinearInterpolation f(three.begin(), three.end(), ones.begin());
        refused("linear, range", [&] { f(3.123456789); });
        const std::vector<Real> twice{1.0, 1.0, 2.0}, down{3.0, 2.0, 1.0};
        const LinearInterpolation g(twice.begin(), twice.end(), ones.begin());
        const LinearInterpolation h(down.begin(), down.end(), ones.begin());
        out.addCase("linear, x twice and x downwards", json::object(),
                    json{g(1.0), g(1.5), h(1.5, true), h(2.5, true), h(3.5, true)});
        refused("linear, x downwards, range", [&] { h(1.5); });
        const std::vector<Real> strikes{0.01, 0.02, 0.03}, volatilities{0.3, 0.2, 0.25};
        SABRInterpolation sabr(strikes.begin(), strikes.end(), volatilities.begin(), 1.0, 0.02, 0.05, 0.5, 0.3, 0.1,
                               true, true, true, true);
        refused("sabr primitive", [&] { sabr.primitive(0.02); });
        refused("sabr derivative", [&] { sabr.derivative(0.02); });
        refused("sabr second derivative", [&] { sabr.secondDerivative(0.02); });
    }

    void lagrange() {
        const Array one{1.0}, x{1.0, 2.0, 4.0}, y{1.0, 1.5, 1.25};
        refused("Lagrange, one point", [&] { LagrangeInterpolation(one.begin(), one.end(), y.begin()); });
        const LagrangeInterpolation f(x.begin(), x.end(), y.begin());
        refused("Lagrange, range", [&] { f(4.123456789); });
        refused("Lagrange derivative, range", [&] { f.derivative(0.5); });
        refused("Lagrange primitive", [&] { f.primitive(2.0); });
        refused("Lagrange second derivative", [&] { f.secondDerivative(2.0); });
        out.addCase("Lagrange, outside", json::object(),
                    json{f(4.5, true), f.derivative(0.5, true), f.value(Array{1.0, 2.0, 3.0}, 5.0)});
        ChebyshevInterpolation c(y, ChebyshevInterpolation::FirstKind);
        refused("Chebyshev, range", [&] { c(0.9); });
        refused("Chebyshev, one node", [&] { ChebyshevInterpolation(one, ChebyshevInterpolation::FirstKind); });
        refused("Chebyshev, other length", [&] { c.updateY(one); });
        out.addCase("Chebyshev, outside", json::object(), json{c(0.9, true), c(0.5)});
    }

    void twoDimensions() {
        const std::vector<Real> one{1.0}, two{1.0, 2.0}, three{1.0, 1.0, 2.0}, down{2.0, 1.0};
        const Matrix z{{1.0, 2.0, 4.0}, {3.0, 5.0, 8.0}};
        refused("bilinear, one x", [&] {
            BilinearInterpolation(one.begin(), one.end(), two.begin(), two.end(), z);
        });
        refused("bilinear, one y", [&] {
            BilinearInterpolation(two.begin(), two.end(), one.begin(), one.end(), z);
        });
        const BilinearInterpolation f(three.begin(), three.end(), two.begin(), two.end(), z);
        refused("bilinear, range", [&] { f(2.123456789, 1.5); });
        const BilinearInterpolation g(down.begin(), down.end(), two.begin(), two.end(), z);
        out.addCase("bilinear, x twice and x downwards", json::object(),
                    json{f(1.0, 1.25), f(1.5, 1.25), g(1.25, 1.25, true), g(1.75, 1.25, true)});
    }

    void severalDimensions() {
        const std::vector<Real> knots{1.0, 2.0, 3.5, 4.0, 5.0};
        std::list<std::vector<std::vector<Real>>> grids;
        std::list<MultiCubicSpline<2>::data_table> tables;
        const auto spline = [&](const std::vector<Real>& first, const std::vector<bool>& extrapolate) {
            const std::vector<Size> size{first.size(), knots.size()};
            MultiCubicSpline<2>::data_table values(size);
            for (Size i = 0; i < size[0]; ++i)
                for (Size j = 0; j < size[1]; ++j)
                    values[i][j] = std::sin(first[i]) * std::exp(-0.3 * knots[j]);
            // the spline refers to its grid and values
            grids.push_back({first, knots});
            tables.push_back(values);
            return MultiCubicSpline<2>(grids.back(), tables.back(), extrapolate);
        };
        const auto at = [](Real x, Real y) { return std::vector<Real>{x, y}; };
        refused("spline, three points", [&] { spline({1.0, 2.0, 3.0}, {}); });
        refused("spline, same point twice", [&] { spline({1.0, 2.0, 2.0, 3.0, 4.0}, {}); });
        const auto inside = spline(knots, {});
        const auto everywhere = spline(knots, {true, true});
        refused("spline, below", [&] { inside(at(0.5, 2.0)); });
        refused("spline, last point", [&] { inside(at(2.0, 5.0)); });
        out.addCase("spline, values", json::object(),
                    json{inside(at(1.0, 1.0)), inside(at(4.75, 2.5)), everywhere(at(0.5, 2.5)),
                         everywhere(at(1.5, 0.25)), everywhere(at(0.5, 0.25))});
    }
}

int main() {
    oneDimension();
    lagrange();
    twoDimensions();
    severalDimensions();
    out.write();
    return 0;
}
