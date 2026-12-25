// migration-harness/cpp/probes/math/distributions/inverse_cumulative_normal_ends_probe.cpp
// The inverse of the normal distribution at and next to the probabilities 0 and 1.

#include "../../common.hpp"
#include <ql/math/distributions/normaldistribution.hpp>
#include <ql/version.hpp>
#include <cmath>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("math/distributions/inverse_cumulative_normal_ends", QL_VERSION,
                                      "math/distributions/inverse_cumulative_normal_ends_probe.cpp");
    const Real eps = QL_EPSILON;
    const Real points[] = {0.0,  -0.5 * eps, -2.0 * eps, -0.1, 1e-300,           1e-20,   eps, 0.02425, 0.5,
                           0.97575, 1.0 - eps,  1.0,        1.0 + eps, 1.0 + 40.0 * eps, 1.0 + 50.0 * eps, 1.1};
    int i = 0;
    for (Real x : points) {
        json expected;
        try {
            expected["standard"] = InverseCumulativeNormal::standard_value(x);
            expected["average_and_sigma"] = InverseCumulativeNormal(0.3, 0.5)(x);
        } catch (const std::exception&) {
            expected["fails"] = true;
        }
        out.addCase("point_" + std::to_string(i++), {{"x", x}}, expected);
    }
    out.write();
    return 0;
}
