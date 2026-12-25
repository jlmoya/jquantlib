// migration-harness/cpp/probes/math/integrals/tanh_sinh_integral_probe.cpp
// TanhSinhIntegral: value, error estimate and number of evaluations for smooth and singular integrands, infinite
// limits, several tolerances, levels and complements, and the messages of its errors.

#include "../../common.hpp"
#include <ql/math/integrals/tanhsinhintegral.hpp>
#include <ql/version.hpp>
#include <cmath>
#include <limits>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    struct Integrand {
        std::string name;
        std::function<Real(Real)> f;
        Real a, b;
    };

    json result(const TanhSinhIntegral& integral, const Integrand& i) {
        json r;
        try {
            r["value"] = integral(i.f, i.a, i.b);
            r["error"] = integral.absoluteError();
            r["success"] = integral.integrationSuccess();
        } catch (std::exception& e) {
            r = json{{"message", e.what()}};
        }
        r["evaluations"] = integral.numberOfEvaluations();
        return r;
    }

}

int main() {
    jqml_harness::ReferenceWriter out("math/integrals/tanh_sinh_integral", QL_VERSION,
                                      "math/integrals/tanh_sinh_integral_probe.cpp");
    const Real max = std::numeric_limits<Real>::max();
    const Real nan = std::numeric_limits<Real>::quiet_NaN();
    const std::vector<Integrand> integrands = {
        {"constant", [](Real) { return 1.0; }, 0.0, 1.0},
        {"zero", [](Real) { return 0.0; }, 0.0, 1.0},
        {"square", [](Real x) { return x * x; }, 0.0, 1.0},
        {"sine", [](Real x) { return std::sin(x); }, 0.0, M_PI},
        {"odd", [](Real x) { return x * x * x; }, -1.0, 1.0},
        {"gaussian", [](Real x) { return std::exp(-0.5 * x * x); }, -10.0, 10.0},
        {"decay", [](Real x) { return std::exp(-3.0 * x); }, 2.0, 7.0},
        {"root", [](Real x) { return std::sqrt(x); }, 0.0, 2.0},
        {"inverse_root", [](Real x) { return 1.0 / std::sqrt(x); }, 0.0, 1.0},
        {"inverse_root_right", [](Real x) { return 1.0 / std::sqrt(1.0 - x); }, 0.0, 1.0},
        {"logarithm", [](Real x) { return std::log(x); }, 0.0, 1.0},
        {"logarithm_right", [](Real x) { return std::log(3.0 - x); }, 2.0, 3.0},
        {"half_circle", [](Real x) { return std::sqrt(1.0 - x * x); }, -1.0, 1.0},
        {"spike", [](Real x) { return 1.0 / (1.0e-4 + x * x); }, -1.0, 1.0},
        {"kink", [](Real x) { return std::fabs(x - 0.3); }, 0.0, 1.0},
        {"step", [](Real x) { return x > 0.3 ? 1.0 : 0.0; }, 0.0, 1.0},
        {"narrow_range", [](Real x) { return x; }, 1.0, 1.0 + 1.0e-10},
        {"wide_range", [](Real x) { return 1.0 / (1.0 + x * x); }, -1.0e10, 1.0e10},
        {"far_from_zero", [](Real x) { return x * x; }, 1.0e6, 1.0e6 + 1.0},
        {"reversed", [](Real x) { return std::exp(x); }, 1.0, 0.0},
        {"empty_range", [](Real x) { return std::exp(x); }, 1.0, 1.0},
        {"right_unbounded", [](Real x) { return x * std::exp(-x); }, 0.0, max},
        {"right_unbounded_from_2", [](Real x) { return std::exp(-0.5 * x); }, 2.0, max},
        {"left_unbounded", [](Real x) { return std::exp(x); }, -max, 1.0},
        {"unbounded", [](Real x) { return std::exp(-0.5 * x * x); }, -max, max},
        {"unbounded_slow", [](Real x) { return 1.0 / (1.0 + x * x); }, -max, max},
        {"infinity", [](Real x) { return std::exp(-x); }, 0.0, std::numeric_limits<Real>::infinity()},
        {"reversed_unbounded", [](Real x) { return std::exp(-x); }, max, 0.0},
        {"not_integrable", [](Real x) { return 1.0 / x; }, 0.0, 1.0},
        {"not_integrable_twice", [](Real x) { return 1.0 / (x * x); }, 0.0, 1.0},
        {"pole_inside", [](Real x) { return 1.0 / x; }, -1.0, 1.0},
        {"infinite_near_left", [=](Real x) { return x < 0.01 ? max * 10.0 : 1.0; }, 0.0, 1.0},
        {"nan_near_right", [=](Real x) { return x > 0.99 ? nan : 1.0; }, 0.0, 1.0},
        {"nan_near_left", [=](Real x) { return x < 1.0e-6 ? nan : 1.0 / std::sqrt(x); }, 0.0, 1.0},
        {"nan", [=](Real) { return nan; }, 0.0, 1.0},
        {"nan_limit", [](Real x) { return x; }, 0.0, nan}};

    struct Setup {
        std::string name;
        TanhSinhIntegral integral;
    };
    const std::vector<Setup> setups = {{"default", TanhSinhIntegral()},
                                       {"tolerance_1e-3", TanhSinhIntegral(1.0e-3)},
                                       {"tolerance_1e-8", TanhSinhIntegral(1.0e-8)},
                                       {"tolerance_1e-10", TanhSinhIntegral(1.0e-10)},
                                       {"levels_3", TanhSinhIntegral(1.0e-10, 3)},
                                       {"levels_9", TanhSinhIntegral(1.0e-10, 9)},
                                       {"complement_1e-10", TanhSinhIntegral(1.0e-8, 10, 1.0e-10)},
                                       {"complement_1e-3", TanhSinhIntegral(1.0e-8, 10, 1.0e-3)}};
    for (const auto& s : setups)
        for (const auto& i : integrands) out.addCase(s.name + "_" + i.name, {{"setup", s.name}, {"integrand", i.name}},
                                                     result(s.integral, i));
    out.write();
    return 0;
}
