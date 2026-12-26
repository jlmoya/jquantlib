// migration-harness/cpp/probes/math/complex_arithmetic_probe.cpp
// Products, quotients and exponentials of std::complex<Real>, also with zeros, infinities and NaN, where C++ follows annex G of
// the C standard. Each row is a string with the real and the imaginary part.

#include <ql/types.hpp>
#include <ql/version.hpp>
#include <complex>
#include <cstdio>
#include <limits>
#include <vector>
#include "../common.hpp"

using namespace QuantLib;
using jqml_harness::ReferenceWriter;
using json = nlohmann::json;

namespace {
    typedef std::complex<Real> Complex;

    std::string text(const Complex& z) {
        char buffer[80];
        std::snprintf(buffer, sizeof(buffer), "%.17g %.17g", z.real(), z.imag());
        return buffer;
    }

    void write(ReferenceWriter& out, const std::string& name, const std::vector<Real>& values) {
        std::vector<Complex> numbers;
        for (const Real re : values)
            for (const Real im : values)
                numbers.emplace_back(re, im);
        json inputs = json::array(), products = json::array(), quotients = json::array(), exponentials = json::array();
        for (const Complex& a : numbers) {
            inputs.push_back(text(a));
            exponentials.push_back(text(std::exp(a)));
            for (const Complex& b : numbers) {
                products.push_back(text(a * b));
                quotients.push_back(text(a / b));
            }
        }
        out.addCase(name, {{"numbers", inputs}}, {{"products", products}, {"quotients", quotients}, {"exponentials", exponentials}});
    }
}

int main() {
    ReferenceWriter out("math/complex_arithmetic", QL_VERSION, "complex_arithmetic_probe");
    const Real infinity = std::numeric_limits<Real>::infinity();
    write(out, "special values", {0.0, 1.5, -2.0, infinity, -infinity, std::numeric_limits<Real>::quiet_NaN()});
    write(out, "digits", {0.1, -0.7, 3.3, -2.1});
    out.write();
    return 0;
}
