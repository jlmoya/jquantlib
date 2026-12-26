// migration-harness/cpp/probes/math/randomnumbers/ziggurat_gaussian_probe.cpp
// Draws of ZigguratGaussianRng over Xoshiro256StarStarUniformRng, some of them through the wedges and the tail.

#include <ql/version.hpp>
#include <ql/math/randomnumbers/xoshiro256starstaruniformrng.hpp>
#include <ql/math/randomnumbers/zigguratgaussianrng.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/randomnumbers/ziggurat_gaussian", QL_VERSION, "ziggurat_gaussian_probe");
    for (const std::uint64_t seed : {1ULL, 42ULL, 123456789ULL}) {
        const ZigguratGaussianRng<Xoshiro256StarStarUniformRng> rng{Xoshiro256StarStarUniformRng(seed)};
        json draws = json::array(), later = json::array();
        for (int i = 0; i < 1000; ++i)
            draws.push_back(rng.nextReal());
        for (int i = 0; i < 10; ++i) {
            for (int j = 0; j < 10000; ++j)
                rng.nextReal();
            later.push_back(rng.nextReal());
        }
        out.addCase("seed " + std::to_string(seed), {{"seed", seed}},
                    {{"draws", draws}, {"every 10001st", later}, {"weight", rng.next().weight}});
    }
    out.write();
    return 0;
}
