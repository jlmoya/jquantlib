// migration-harness/cpp/probes/math/randomnumbers/inverse_cumulative_rng_probe.cpp
//
// The first normal deviates of PseudoRandom::rng_type for two seeds.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/math/randomnumbers/rngtraits.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("math/randomnumbers/inverse_cumulative_rng", QL_VERSION, "inverse_cumulative_rng_probe");
    for (BigNatural seed : {12345UL, 42UL}) {
        const PseudoRandom::rng_type rng((PseudoRandom::urng_type(seed)));
        std::vector<Real> values;
        for (Size i = 0; i < 20; ++i)
            values.push_back(rng.next().value);
        out.addCase("seed" + std::to_string(seed), json{{"seed", seed}}, values);
    }
    out.write();
    return 0;
}
