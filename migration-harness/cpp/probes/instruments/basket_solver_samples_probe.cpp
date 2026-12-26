// QuantLib v1.44.1 test-suite/basketoption.cpp:1808-1834. One continuous stream for all four strategies.
#include "../common.hpp"
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include <ql/pricingengines/basket/singlefactorbsmbasketengine.hpp>
#include <ql/version.hpp>

using namespace QuantLib;

int main() {
    jqml_harness::ReferenceWriter out("instruments/basket_solver_samples", QL_VERSION, "basket_solver_samples_probe");
    using Solver = detail::SumExponentialsRootSolver;
    MersenneTwisterUniformRng mt(42);
    for (auto strategy : {Solver::Brent, Solver::Newton, Solver::Ridder, Solver::Halley}) {
        const char* names[] = {"Ridder", "Newton", "Brent", "Halley"};
        for (Size i = 0; i < 10000; ++i) {
            const auto draw = mt.nextInt32();
            if (i == 0)
                out.addCase(names[strategy], {{"seed", 42}, {"samples", 10000}}, draw);
            const Size n = (draw % 10) + 1;
            // Offset, n coefficient and volatility pairs, then the strike.
            for (Size j = 0; j < 2*n + 2; ++j)
                mt.nextReal();
        }
    }
    out.write();
}
