// migration-harness/cpp/probes/math/complex_arithmetic_probe.cpp
// Products, quotients, powers, roots, logarithms and exponentials of std::complex<Real>, also with zeros, infinities and NaN,
// where C++ follows annex G of the C standard. Each row is a string with the real and the imaginary part.

#include <ql/types.hpp>
#include <ql/version.hpp>
#include <cmath>
#include <complex>
#include <cstdio>
#include <limits>
#include <random>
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
        json moduli = json::array(), roots = json::array(), logarithms = json::array(), powers = json::array(),
             realPowers = json::array();
        for (const Complex& a : numbers) {
            moduli.push_back(text(std::abs(a)));
            roots.push_back(text(std::sqrt(a)));
            logarithms.push_back(text(std::log(a)));
            for (const Complex& b : numbers) {
                powers.push_back(text(std::pow(a, b)));
                if (b.imag() == 0.0)
                    realPowers.push_back(text(std::pow(a, b.real())));
            }
        }
        out.addCase(name, {{"numbers", inputs}},
                    {{"products", products}, {"quotients", quotients}, {"exponentials", exponentials}, {"moduli", moduli},
                     {"roots", roots}, {"logarithms", logarithms}, {"powers", powers}, {"real_powers", realPowers}});
    }

    // numbers of all sizes and in all directions; some on an axis or very near to it
    void random(ReferenceWriter& out, const std::string& name, Real decades) {
        std::mt19937_64 generator(42);
        const auto uniform = [&](Real low, Real high) {
            return low + (high - low) * (Real(generator() >> 11) * 0x1.0p-53);
        };
        const auto next = [&](Size i) {
            const Real size = std::pow(10.0, uniform(-decades, decades));
            const Real re = uniform(-1.0, 1.0) * size;
            const Real im = uniform(-1.0, 1.0) * size;
            if (i % 5 == 1)
                return Complex(re, i % 2 == 0 ? 0.0 : im * 1e-9);
            if (i % 5 == 2)
                return Complex(i % 2 == 0 ? 0.0 : re * 1e-9, im);
            return Complex(re, im);
        };
        json numbers = json::array(), divisors = json::array(), quotients = json::array(), moduli = json::array(),
             roots = json::array();
        for (Size i = 0; i < 500; ++i) {
            const Complex a = next(i), b = next(i / 5);
            numbers.push_back(text(a));
            divisors.push_back(text(b));
            quotients.push_back(text(a / b));
            moduli.push_back(text(std::abs(a)));
            roots.push_back(text(std::sqrt(a)));
        }
        out.addCase(name, {{"numbers", numbers}, {"divisors", divisors}},
                    {{"quotients", quotients}, {"moduli", moduli}, {"roots", roots}});
    }
}

int main() {
    ReferenceWriter out("math/complex_arithmetic", QL_VERSION, "complex_arithmetic_probe");
    const Real infinity = std::numeric_limits<Real>::infinity();
    write(out, "special values", {0.0, 1.5, -2.0, infinity, -infinity, std::numeric_limits<Real>::quiet_NaN()});
    write(out, "digits", {0.1, -0.7, 3.3, -2.1});
    write(out, "signed zeros", {0.0, -0.0, 1.5, -1.5});
    random(out, "random", 2.0);
    random(out, "random, all sizes", 160.0);
    random(out, "random, extreme sizes", 300.0);
    out.write();
    return 0;
}
