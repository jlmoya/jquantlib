// migration-harness/cpp/probes/math/randomnumbers/next_real_probe.cpp
// MersenneTwisterUniformRng::nextReal, alone and between the other two ways to draw from the same generator.

#include <ql/version.hpp>
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/randomnumbers/next_real", QL_VERSION, "next_real_probe");
    for (const unsigned long seed : {42UL, 1UL, 123456789UL}) {
        const MersenneTwisterUniformRng rng(seed);
        json reals = json::array(), mixed = json::array();
        for (int i = 0; i < 20; ++i)
            reals.push_back(rng.nextReal());
        for (int i = 0; i < 5; ++i) {
            mixed.push_back(rng.next().value);
            mixed.push_back(rng.nextReal());
            mixed.push_back(rng.nextInt32());
        }
        out.addCase("seed " + std::to_string(seed), {{"seed", seed}}, {{"reals", reals}, {"mixed", mixed}});
    }
    out.write();
    return 0;
}
