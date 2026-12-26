#include <ql/version.hpp>
#include <ql/math/matrix.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/matrixutilities/checked_access", QL_VERSION, "checked_access_probe");
    const auto check = [&](const std::string& name, auto f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };
    Array a{3., 5.};
    Matrix m(2, 3, 1.);
    check("array", [&] { return a.at(1); });
    check("past array", [&] { return a.at(2); });
    check("empty array", [] { return Array().at(0); });
    check("row", [&] { m.at(1)[2] = a.at(0); return m[1][2]; });
    check("past matrix", [&] { m.at(2); return 0.; });
    check("empty matrix", [] { Matrix().at(0); return 0.; });
    out.write();
}
