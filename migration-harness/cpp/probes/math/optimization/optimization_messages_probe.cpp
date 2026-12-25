// migration-harness/cpp/probes/math/optimization/optimization_messages_probe.cpp
// What the optimizers and the one-dimensional solvers say when they refuse their arguments.

#include <ql/version.hpp>
#include <ql/math/optimization/constraint.hpp>
#include <ql/math/optimization/costfunction.hpp>
#include <ql/math/optimization/problem.hpp>
#include <ql/math/solvers1d/newton.hpp>
#include <ql/math/solvers1d/newtonsafe.hpp>
#include <ql/utilities/null.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("math/optimization/optimization_messages", QL_VERSION, "optimization_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    class Square : public CostFunction {
      public:
        Array values(const Array& x) const override { return x * x; }
    };

    struct WithoutDerivative {
        Real operator()(Real x) const { return x * x - 2.0; }
        Real derivative(Real) const { return Null<Real>(); }
    };
}

int main() {
    refused("problem, empty constraint", [] {
        Square f;
        Constraint none;
        Problem(f, none, Array(1, 1.0));
    });
    refused("newton, no derivative", [] { Newton().solve(WithoutDerivative(), 1.0e-8, 1.5, 0.0, 3.0); });
    refused("safe newton, no derivative", [] { NewtonSafe().solve(WithoutDerivative(), 1.0e-8, 1.5, 0.0, 3.0); });
    out.write();
    return 0;
}
