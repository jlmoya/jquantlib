// migration-harness/cpp/probes/experimental/processes/geman_roncoroni_probe.cpp
// GemanRoncoroniProcess with the parameters of vpp.cpp and with a phase, a jump frequency and a threshold.

#include <ql/version.hpp>
#include <ql/experimental/processes/gemanroncoroniprocess.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/processes/geman_roncoroni", QL_VERSION, "geman_roncoroni_probe");

    // x0, alpha, beta, gamma, delta, eps, zeta, d, k, tau, sig2, a, b, theta1, theta2, theta3, psi
    const std::vector<std::vector<Real>> parameters = {
        {3.3, 3.1, 0.05, -0.09, 0.07, -0.40, -0.40, 1.6, 1.0, 0.5, 10.0, -7.0, -0.3, 35.0, 9.0, 0.10, 1.9},
        {4.0, 4.0, 0.05, 0.5, 0.1, 0.3, 0.7, 1.0, 0.5, 0.1, 0.04, 1.5, 0.5, 1.5, 100.0, 4.0, 1.0}};
    for (Size i = 0; i < parameters.size(); ++i) {
        const auto& p = parameters[i];
        const GemanRoncoroniProcess process(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9], p[10],
                                            p[11], p[12], p[13], p[14], p[15], p[16]);
        json points = json::array(), evolved = json::array();
        for (Time t : {0.0, 0.1, 0.37, 0.8, 1.45}) {
            for (Real x : {2.5, 4.0, 6.5}) {
                points.push_back({t, x, process.drift(t, x), process.diffusion(t, x),
                                  process.expectation(t, x, 0.05), process.stdDeviation(t, x, 0.05),
                                  process.variance(t, x, 0.05)});
                // a rare jump, a frequent jump
                for (Real u : {0.01, 0.99}) {
                    const Array du = {u, 0.3, 0.0};
                    evolved.push_back({t, x, u, process.evolve(t, x, 0.05, -0.7, du)});
                }
            }
        }
        // the process draws the jumps itself, seeded by the first Gaussian number
        json path = json::array();
        Real x = process.x0();
        for (Size step = 0; step < 50; ++step) {
            x = process.evolve(step * 0.02, x, 0.02, std::sin(1.0 + step));
            path.push_back(x);
        }
        out.addCase("parameters " + std::to_string(i), json{{"parameters", p}},
                    json{{"x0", process.x0()}, {"points", points}, {"evolved", evolved}, {"path", path}});
    }
    out.write();
    return 0;
}
