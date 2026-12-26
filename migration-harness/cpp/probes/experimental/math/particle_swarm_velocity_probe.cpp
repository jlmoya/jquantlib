#include <ql/version.hpp>
#include <ql/math/optimization/constraint.hpp>
#include <ql/math/optimization/problem.hpp>
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include <ql/experimental/math/particleswarmoptimization.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Sphere : public CostFunction {
      public:
        Real value(const Array& x) const override {
            points.emplace_back(x.begin(), x.end());
            return DotProduct(x, x);
        }
        Array values(const Array& x) const override { return x; }

        mutable std::vector<std::vector<Real>> points;
    };
}

int main() {
    ReferenceWriter out("experimental/math/particle_swarm_velocity", QL_VERSION, "particle_swarm_velocity_probe");
    Sphere sphere;
    BoundaryConstraint bounds(-10.0, 10.0);
    Problem problem(sphere, bounds, Array(3, 0.0));
    ParticleSwarmOptimization method(12, ext::make_shared<KNeighbors>(2),
                                     ext::make_shared<TrivialInertia>(), 2.05, 2.05, 127UL);
    method.minimize(problem, EndCriteria(6, 5, 1e-8, 1e-8, 1e-8));
    out.addCase("velocityUpdate", {{"seed", 127}, {"iterations", 6}}, sphere.points);
    out.write();
}
