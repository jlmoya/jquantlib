// migration-harness/cpp/probes/math/interpolations/extra_safety_checks_probe.cpp
// Interpolations with points that are not sorted, when QuantLib is built with its extra safety checks. What they give
// without these checks is in interpolation_messages_probe.cpp.

#define QL_EXTRA_SAFETY_CHECKS
#include <ql/version.hpp>
#include <ql/math/interpolations/bilinearinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/interpolations/extra_safety_checks", QL_VERSION, "extra_safety_checks_probe");
    const std::vector<Real> up{1.0, 2.0, 3.0}, twice{1.0, 1.0, 3.0}, down{3.0, 2.0, 1.0}, y{1.0, 1.5, 1.25};
    const Matrix z(3, 3, 1.0);
    const auto add = [&](const std::string& name, const std::function<Real()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };
    const auto linear = [&](const std::vector<Real>& x) { return LinearInterpolation(x.begin(), x.end(), y.begin()); };
    const auto bilinear = [&](const std::vector<Real>& x, const std::vector<Real>& v) {
        return BilinearInterpolation(x.begin(), x.end(), v.begin(), v.end(), z);
    };
    add("sorted", [&] { return linear(up)(1.5); });
    add("x twice", [&] { return linear(twice)(1.5); });
    add("x twice, extrapolated", [&] { return linear(twice)(1.5, true); });
    add("x downwards", [&] { return linear(down)(1.5); });
    add("two dimensions, sorted", [&] { return bilinear(up, up)(1.5, 1.5); });
    add("two dimensions, x twice", [&] { return bilinear(twice, up)(1.5, 1.5); });
    add("two dimensions, y twice", [&] { return bilinear(up, twice)(1.5, 1.5); });
    add("two dimensions, y downwards, extrapolated", [&] { return bilinear(up, down)(1.5, 1.5, true); });
    add("two dimensions, both, outside of x", [&] { return bilinear(up, down)(0.5, 1.5); });
    out.write();
    return 0;
}
