#include <ql/version.hpp>
#include <ql/math/interpolations/cubicinterpolation.hpp>
#include <ql/math/interpolations/zabrinterpolation.hpp>
#include <ql/math/matrixutilities/svd.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/rounding_edges", QL_VERSION, "rounding_edges_probe");
    const std::vector<Real> x = {0, 1, 2};
    // The unfiltered slopes just exceed three times the adjacent secant.
    for (const auto& y : std::vector<std::vector<Real>>{
             {0, 1, -2.000000000000001}, {0, 1, 6.000000000000002}, {0, -3.000000000000001, -2.000000000000001}}) {
        using C = CubicInterpolation;
        const C f(x.begin(), x.end(), y.begin(), C::Parabolic, true,
                  C::SecondDerivative, 0, C::SecondDerivative, 0);
        out.addCase(y[1] < 0 ? "right" : y[2] > 0 ? "middle" : "left",
                    json{{"x", x}, {"y", y}},
                    json{{"adjustments", f.monotonicityAdjustments()}, {"a", f.aCoefficients()}});
    }
    for (Real a : {0., 1., 3., 7., 11.}) {
        Matrix column(2, 1);
        column[0][0] = a;
        column[1][0] = 5.;
        out.addCase("column_" + std::to_string(int(a)), json{{"a", a}, {"b", column[1][0]}},
                    SVD(column).singularValues()[0]);
    }
    const std::vector<Real> strikes = {0.03}, vols = {0.2};
    Zabr<ZabrShortMaturityLognormal> factory(5., 0.03, 0.08, 0.70, 0.20, -0.30, 1.,
                                            true, true, true, true, true);
    auto f = factory.interpolate(strikes.begin(), strikes.end(), vols.begin());
    f.update();
    out.addCase("single_strike", json{{"strike", strikes[0]}, {"vol", vols[0]}},
                json{{"points", f.xValues().size()}, {"value", f(strikes[0])}});
    out.write();
}
