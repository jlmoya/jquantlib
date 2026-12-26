// migration-harness/cpp/probes/math/integrals/multidim_integral_probe.cpp
// MultidimIntegral with a different integrator, interval and role of the variable in each dimension.

#include <ql/version.hpp>
#include <ql/experimental/math/multidimintegrator.hpp>
#include <ql/math/integrals/segmentintegral.hpp>
#include <ql/math/integrals/simpsonintegral.hpp>
#include <ql/math/integrals/trapezoidintegral.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    template <class F>
    std::string refused(const F& f) {
        try {
            f();
            return "accepted";
        } catch (const Error& e) {
            return e.what();
        }
    }
}

int main() {
    ReferenceWriter out("math/integrals/multidim_integral", QL_VERSION, "multidim_integral_probe");
    const ext::shared_ptr<Integrator> simpson = ext::make_shared<SimpsonIntegral>(1.0e-8, 1000);
    const ext::shared_ptr<Integrator> segment = ext::make_shared<SegmentIntegral>(40);
    const ext::shared_ptr<Integrator> trapezoid = ext::make_shared<TrapezoidIntegral<Default>>(1.0e-3, 100);

    const MultidimIntegral one({simpson});
    out.addCase("constant", {}, one([](const std::vector<Real>&) { return 1.0; }, {0.0}, {1.0}));
    out.addCase("one dimension", {}, one([](const std::vector<Real>& x) { return x[0] * x[0] - 0.5 * x[0]; }, {-1.0}, {2.0}));
    const MultidimIntegral two({simpson, segment});
    out.addCase("two dimensions", {},
                two([](const std::vector<Real>& x) { return x[0] * x[1] * x[1] + x[0]; }, {0.0, 1.0}, {1.0, 3.0}));
    const MultidimIntegral three({segment, simpson, trapezoid});
    out.addCase("three dimensions", {},
                three([](const std::vector<Real>& x) { return x[0] / (1.0 + x[1]) + x[2] * x[2] * x[0]; },
                      {0.0, 1.0, -1.0}, {1.0, 2.0, 0.5}));
    out.addCase("too many dimensions", {},
                refused([&] { MultidimIntegral(std::vector<ext::shared_ptr<Integrator>>(16, simpson)); }));
    out.addCase("other dimensions", {}, refused([&] {
                    two([](const std::vector<Real>&) { return 1.0; }, {0.0}, {1.0});
                }));
    out.addCase("limits of different length", {}, refused([&] {
                    two([](const std::vector<Real>&) { return 1.0; }, {0.0, 0.0}, {1.0});
                }));
    out.write();
    return 0;
}
