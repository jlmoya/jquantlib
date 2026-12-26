// migration-harness/cpp/probes/math/modified_bessel_probe.cpp
// The modified Bessel functions at and next to orders that are integers, and on both sides of 13, where they change to the
// expansion for large arguments. Infinities and NaN are written as text. "moved" is how far the two kinds move, relative to their
// values, when a part of the argument moves by its last bit: the expansion of the first kind cancels for high orders, and the
// second kind is the difference of two values of the first below 13.

#include <ql/version.hpp>
#include <ql/math/modifiedbessel.hpp>
#include <cmath>
#include <complex>
#include <functional>
#include <type_traits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json number(Real x) {
        if (std::isnan(x))
            return "NaN";
        if (std::isinf(x))
            return x > 0.0 ? "Infinity" : "-Infinity";
        return x;
    }

    json number(const std::complex<Real>& z) { return {number(z.real()), number(z.imag())}; }

    template <class T>
    json value(const std::function<T()>& f) {
        try {
            return number(f());
        } catch (const std::exception& e) {
            return std::string("error: ") + e.what();
        }
    }

    template <class T>
    json row(Real nu, const T& x) {
        return {number(x), value<T>([&] { return modifiedBesselFunction_i(nu, x); }),
                value<T>([&] { return modifiedBesselFunction_k(nu, x); }),
                value<T>([&] { return modifiedBesselFunction_i_exponentiallyWeighted(nu, x); }),
                value<T>([&] { return modifiedBesselFunction_k_exponentiallyWeighted(nu, x); })};
    }

    std::vector<Real> neighbours(Real x) {
        return {std::nextafter(x, -QL_MAX_REAL), std::nextafter(x, QL_MAX_REAL)};
    }

    std::vector<std::complex<Real>> neighbours(const std::complex<Real>& x) {
        std::vector<std::complex<Real>> result;
        for (const Real re : neighbours(x.real()))
            result.emplace_back(re, x.imag());
        for (const Real im : neighbours(x.imag()))
            result.emplace_back(x.real(), im);
        return result;
    }

    // the largest change of f, relative to its value, when a part of the argument moves by its last bit
    template <class T>
    Real moved(const std::function<T(const T&)>& f, const T& x) {
        const Real value = std::abs(f(x));
        Real largest = 0.0;
        for (const T& y : neighbours(x)) {
            // not across 13 or the cut of the logarithm, where the functions jump
            if ((std::abs(y) < 13.0) != (std::abs(x) < 13.0) || (std::real(x) < 0.0 && (std::imag(y) < 0.0) != (std::imag(x) < 0.0)))
                continue;
            const Real change = std::abs(f(y) - f(x)) / value;
            if (std::isfinite(change))
                largest = std::max(largest, change);
        }
        return largest;
    }

    template <class T>
    json moved(Real nu, const T& x) {
        // zero and negative real arguments are refused or have no finite value
        if (std::is_same<T, Real>::value && !(std::real(x) > 0.0))
            return {0.0, 0.0};
        return {moved<T>([&](const T& y) { return modifiedBesselFunction_i(nu, y); }, x),
                moved<T>([&](const T& y) { return modifiedBesselFunction_k(nu, y); }, x)};
    }
}

int main() {
    ReferenceWriter out("math/modified_bessel", QL_VERSION, "modified_bessel_probe");
    const std::vector<Real> real = {0.0, 1.0e-300, 1.0e-10, 0.001, 0.1, 0.5, 1.0, 2.0, 3.7, 7.5, 12.0, 12.999999, 13.0, 13.5, 20.0, 30.0,
                                    100.0, 700.0, -1.0, -20.0};
    const std::vector<std::complex<Real>> complex = {{1.0, 1.0}, {-2.0, 0.5}, {0.0, 3.0}, {0.01, -0.02}, {8.0, -5.0}, {-3.0, 0.0}, {12.0, 5.1},
                                                     {15.0, -3.0}, {-20.0, 1.0}, {0.0, 25.0}, {4.0, 0.0}, {30.0, 0.0}};
    for (const Real nu : {0.0, 1.0, 2.0, 3.0, 5.0, 12.0, 30.0, -1.0, -2.0, -7.0, 1.0e-10, 1.0 + 5.0e-10, 1.0 - 5.0e-10, 1.0 + 2.0e-9,
                          2.0 - 1.1e-9, 1.0e-6, 0.3, 0.5, -0.5, 1.2, 2.3, -2.5, 4.5}) {
        json r = json::array(), c = json::array(), movedReal = json::array(), movedComplex = json::array();
        for (const Real x : real) {
            r.push_back(row<Real>(nu, x));
            movedReal.push_back(moved(nu, x));
        }
        for (const std::complex<Real>& x : complex) {
            c.push_back(row<std::complex<Real>>(nu, x));
            movedComplex.push_back(moved(nu, x));
        }
        out.addCase("order " + json(nu).dump(), {{"nu", nu}},
                    {{"real", r}, {"complex", c}, {"moved", {{"real", movedReal}, {"complex", movedComplex}}}});
    }
    out.write();
    return 0;
}
