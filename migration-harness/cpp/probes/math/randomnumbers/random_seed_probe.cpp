// migration-harness/cpp/probes/math/randomnumbers/random_seed_probe.cpp
// A generator with seed 0 takes its seed from SeedGenerator, so generators made one after the other differ.

#include <ql/version.hpp>
#include <ql/math/randomnumbers/knuthuniformrng.hpp>
#include <ql/math/randomnumbers/lecuyeruniformrng.hpp>
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include <ql/math/randomnumbers/xoshiro256starstaruniformrng.hpp>
#include <set>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    template <class RNG>
    json firstNumbers() {
        std::set<Real> zero, byDefault;
        for (int i = 0; i < 20; ++i) {
            zero.insert(RNG(0).next().value);
            byDefault.insert(RNG().next().value);
        }
        return {{"seed zero", zero.size()}, {"no seed", byDefault.size()}};
    }
}

int main() {
    ReferenceWriter out("math/randomnumbers/random_seed", QL_VERSION, "random_seed_probe");
    const json inputs = {{"generators", 20}};
    out.addCase("mersenne twister", inputs, firstNumbers<MersenneTwisterUniformRng>());
    out.addCase("knuth", inputs, firstNumbers<KnuthUniformRng>());
    out.addCase("lecuyer", inputs, firstNumbers<LecuyerUniformRng>());
    out.addCase("xoshiro", inputs, firstNumbers<Xoshiro256StarStarUniformRng>());
    out.write();
    return 0;
}
