// migration-harness/cpp/probes/math/interpolations/cubic_growing_points_probe.cpp
// Every cubic scheme on the first points of a longer range, as a bootstrap uses it while it adds a point at a time:
// the points that follow must not count. After "then" the values have been changed in place and update() called.

#include <ql/version.hpp>
#include <ql/math/interpolations/cubicinterpolation.hpp>
#include <vector>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json evaluate(const Interpolation& f, const std::vector<Real>& at) {
        std::vector<Real> value, derivative, second, integral;
        for (const Real x : at) {
            value.push_back(f(x, true));
            derivative.push_back(f.derivative(x, true));
            second.push_back(f.secondDerivative(x, true));
            integral.push_back(f.primitive(x, true));
        }
        return json{{"value", value}, {"derivative", derivative}, {"second_derivative", second},
                    {"primitive", integral}};
    }
}

int main() {
    ReferenceWriter out("math/interpolations/cubic_growing_points", QL_VERSION, "cubic_growing_points_probe");

    const std::vector<Real> x = {-0.125, 0.8, 1.8, 2.8, 3.8, 4.8, 6.8, 9.8};
    const std::vector<Real> first = {0.029, 0.031, 0.0297, 0.0299, 0.0302, 0.031, 0.0289, 0.036};
    const std::vector<Real> then = {0.031, 0.030, 0.0301, 0.0305, 0.0299, 0.034, 0.0329, 0.030};
    const std::vector<std::pair<std::string, CubicInterpolation::DerivativeApprox>> schemes = {
        {"Spline", CubicInterpolation::Spline},         {"SplineOM1", CubicInterpolation::SplineOM1},
        {"SplineOM2", CubicInterpolation::SplineOM2},   {"Parabolic", CubicInterpolation::Parabolic},
        {"FritschButland", CubicInterpolation::FritschButland}, {"Akima", CubicInterpolation::Akima},
        {"Kruger", CubicInterpolation::Kruger},         {"Harmonic", CubicInterpolation::Harmonic}};

    for (const auto& [name, scheme] : schemes)
        for (const bool monotonic : {false, true})
            for (Size n = scheme == CubicInterpolation::Akima ? 4 : 3; n <= x.size(); ++n) {
                std::vector<Real> at;
                for (Real t = -0.1; t < x[n - 1] + 0.5; t += 0.45)
                    at.push_back(t);
                std::vector<Real> y = first;
                CubicInterpolation f(x.begin(), x.begin() + n, y.begin(), scheme, monotonic,
                                     CubicInterpolation::SecondDerivative, 0.0,
                                     CubicInterpolation::SecondDerivative, 0.0);
                json expected{{"first", evaluate(f, at)}};
                y = then;
                f.update();
                expected["then"] = evaluate(f, at);
                out.addCase(name + (monotonic ? "/monotonic/" : "/plain/") + std::to_string(n),
                            json{{"scheme", name}, {"monotonic", monotonic}, {"points", n}, {"x", x},
                                 {"first", first}, {"then", then}, {"at", at}},
                            expected);
            }
    out.write();
    return 0;
}
