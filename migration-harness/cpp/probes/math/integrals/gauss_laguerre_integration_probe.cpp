// migration-harness/cpp/probes/math/integrals/gauss_laguerre_integration_probe.cpp
// Nodes and weights of GaussLaguerreIntegration for several orders and weight functions, and four integrals at order 128.

#include <ql/version.hpp>
#include <ql/math/integrals/gaussianquadratures.hpp>
#include <ql/math/array.hpp>
#include "../../common.hpp"

#include <cmath>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

double f_const_one(double /*x*/)        { return 1.0; }            // ∫₀^∞ e^{-x} dx = 1
double f_x(double x)                    { return x; }              // ∫₀^∞ x·e^{-x} dx = 1
double f_xsquared(double x)             { return x*x; }            // ∫₀^∞ x²·e^{-x} dx = 2
double f_cos(double x)                  { return std::cos(x); }    // ∫₀^∞ cos(x)·e^{-x} dx = 0.5

template <class Fn>
double integrate(const GaussLaguerreIntegration& q, Fn fn) {
    return q(fn);
}

} // namespace

int main() {
    ReferenceWriter out("math/integrals/gauss_laguerre_integration", QL_VERSION,
                        "gauss_laguerre_integration_probe");

    const std::vector<std::pair<Size, Real>> rules = {{4, 0.0},   {16, 0.0},  {16, 1.0},  {32, 0.9},
                                                      {128, 0.0}, {144, 0.0}, {150, 0.01}, {192, 0.0}};
    for (const auto& [n, s] : rules) {
        GaussLaguerreIntegration rule(n, s);
        out.addCase("nodes_weights/" + std::to_string(n) + "/" + std::to_string(s).substr(0, 4),
                    json{{"order", n}, {"s", s}},
                    json{{"nodes", std::vector<Real>(rule.x().begin(), rule.x().end())},
                         {"weights", std::vector<Real>(rule.weights().begin(), rule.weights().end())}});
    }

    GaussLaguerreIntegration q(128);
    // --- reference integrals at n=128 ---
    json integrals = json::array();
    integrals.push_back({{"name", "const_one"},   {"value", integrate(q, f_const_one)}});
    integrals.push_back({{"name", "x"},           {"value", integrate(q, f_x)}});
    integrals.push_back({{"name", "x_squared"},   {"value", integrate(q, f_xsquared)}});
    integrals.push_back({{"name", "cos"},         {"value", integrate(q, f_cos)}});
    out.addCase("reference_integrals_n128",
                json{{"order", q.order()}},
                json{{"integrals", integrals}});

    out.write();
    return 0;
}
