#include <ql/version.hpp>
#include <ql/math/matrixutilities/tqreigendecomposition.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/matrixutilities/tqr_iterations", QL_VERSION, "tqr_iterations_probe");
    using Tqr = TqrEigenDecomposition;
    const Array d{4., 3., 2., 1.}, e{0.5, 0.25, 0.125};
    out.addCase("diagonal", json::object(), Tqr(d, Array(3, 0.)).iterations());
    out.addCase("NoShift", json::object(), Tqr(d, e, Tqr::WithEigenVector, Tqr::NoShift).iterations());
    out.addCase("Overrelaxation", json::object(),
                Tqr(d, e, Tqr::WithEigenVector, Tqr::Overrelaxation).iterations());
    out.addCase("CloseEigenValue", json::object(), Tqr(d, e).iterations());
    out.write();
}
