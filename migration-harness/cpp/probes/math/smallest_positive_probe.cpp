// migration-harness/cpp/probes/math/smallest_positive_probe.cpp
// The smallest positive number of C++ is the smallest normal one. The Kronrod integral uses it to decide whether an
// integrand is large enough for the lower bound of its error estimate. A missing number is the largest float, not the
// largest double.

#include "../common.hpp"
#include <ql/math/integrals/kronrodintegral.hpp>
#include <ql/qldefines.hpp>
#include <ql/types.hpp>
#include <ql/utilities/null.hpp>
#include <ql/version.hpp>
#include <cfloat>
#include <cmath>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("math/smallest_positive", QL_VERSION, "math/smallest_positive_probe.cpp");
    out.addCase("limits", json::object(),
                {{"DBL_MIN", DBL_MIN},
                 {"DBL_MAX", DBL_MAX},
                 {"QL_MIN_POSITIVE_REAL", QL_MIN_POSITIVE_REAL},
                 {"QL_MIN_REAL", QL_MIN_REAL},
                 {"QL_MAX_REAL", QL_MAX_REAL},
                 {"QL_EPSILON", QL_EPSILON},
                 {"NULL_REAL", Real(Null<Real>())},
                 {"NULL_RATE", Rate(Null<Rate>())},
                 {"NULL_TIME", Time(Null<Time>())},
                 {"NULL_INTEGER", Integer(Null<Integer>())},
                 {"NULL_NATURAL", Natural(Null<Natural>())}});
    for (Real scale : {1.0, 1e-290, 1e-295, 1e-300}) {
        GaussKronrodNonAdaptive integral(1.0e-15, 100, 1.0e-15);
        const Real value = integral([scale](Real x) { return scale * std::sqrt(x); }, 1.0, 3.0);
        out.addCase("kronrod_" + json(scale).dump(), {{"scale", scale}},
                    {{"value", value}, {"error", integral.absoluteError()},
                     {"evaluations", integral.numberOfEvaluations()}});
    }
    out.write();
    return 0;
}
