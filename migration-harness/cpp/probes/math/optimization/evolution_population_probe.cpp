#include <ql/version.hpp>
#include <ql/math/optimization/constraint.hpp>
#include <ql/math/optimization/problem.hpp>
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include <ql/math/optimization/differentialevolution.hpp>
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
    ReferenceWriter out("math/optimization/evolution_population", QL_VERSION, "evolution_population_probe");
    Sphere sphere;
    BoundaryConstraint bounds(-10.0, 10.0);
    Problem problem(sphere, bounds, Array(1, 5.0));
    DifferentialEvolution::Configuration config;
    config.withInitialPopulation({Array(1, 5.0), Array(1, 4.0), Array(1, 3.0), Array(1, 2.0), Array(1, 1.0)})
          .withStrategy(DifferentialEvolution::BestMemberWithJitter)
          .withCrossoverProbability(1.0).withSeed(127);
    DifferentialEvolution method(config);
    method.minimize(problem, EndCriteria(4, 3, 1e-8, 1e-8, 1e-8));
    out.addCase("populationOrder", {{"seed", 127}, {"iterations", 4}}, sphere.points);
    out.write();
}
