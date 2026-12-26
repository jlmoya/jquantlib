// migration-harness/cpp/probes/math/matrixutilities/cholesky_small_pivots_probe.cpp
// The flexible Cholesky decomposition of matrices with a pivot that is small, but not all of them close enough to zero.

#include <ql/version.hpp>
#include <ql/math/matrix.hpp>
#include <ql/math/matrixutilities/choleskydecomposition.hpp>
#include <cmath>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/matrixutilities/cholesky_small_pivots", QL_VERSION, "cholesky_small_pivots_probe");
    json rows = json::array();
    const auto add = [&](Real a, Real b, Real c) {
        Matrix m(2, 2);
        m[0][0] = a;
        m[0][1] = m[1][0] = b;
        m[1][1] = c;
        const Matrix l = CholeskyDecomposition(m, true);
        rows.push_back({a, b, c, l[0][0], l[1][0], l[1][1]});
    };
    // the pivot is the root of the first number: the limit of close_enough is 8.7e-29
    for (Real pivot : {1e-7, 1e-12, 2.3e-16, 2.2e-16, 1e-17, 1e-25, 9e-29, 8e-29, 1e-40})
        for (Real correlation : {0.1, -0.5, 1.0})
            add(pivot * pivot, correlation * pivot, 1.0);
    add(0.0, 0.0, 1.0);
    add(-1e-20, 1e-3, 1.0);
    add(1e-30, 1e-15, 1e-30);
    out.addCase("factors", json::object(), rows);
    out.write();
    return 0;
}
