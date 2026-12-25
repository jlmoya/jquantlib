// The first sequences of SobolBrownianBridgeRsg and Burley2020SobolBrownianBridgeRsg, for several orderings, seeds and
// direction integers and with the default arguments of C++.

#include <ql/version.hpp>
#include <ql/math/randomnumbers/sobolbrownianbridgersg.hpp>
#include "../../common.hpp"

#include <vector>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

template <class Rsg>
json emitSequences(Rsg& rsg, int nSeq) {
    json arr = json::array();
    for (int k = 0; k < nSeq; ++k) {
        const auto& s = rsg.nextSequence();
        json row = json::array();
        for (Real v : s.value) row.push_back(v);
        arr.push_back(row);
    }
    return arr;
}

} // namespace

int main() {
    ReferenceWriter out("math/randomnumbers/sobol_brownian_bridge_rsg",
                        QL_VERSION,
                        "sobol_brownian_bridge_rsg_probe");

    // (1) factors=2 steps=4 Diagonal seed=0 Jaeckel
    {
        SobolBrownianBridgeRsg rsg(2, 4, SobolBrownianGenerator::Diagonal, 0UL,
                                   SobolRsg::Jaeckel);
        out.addCase("f2s4_diagonal_seed0_jaeckel",
                    json{{"factors", 2}, {"steps", 4},
                         {"ordering", "Diagonal"}, {"seed", 0},
                         {"directionIntegers", "Jaeckel"},
                         {"nSequences", 5}},
                    json{{"dimension", rsg.dimension()},
                         {"sequences", emitSequences(rsg, 5)}});
    }

    // (2) factors=2 steps=4 Factors seed=42 Jaeckel
    {
        SobolBrownianBridgeRsg rsg(2, 4, SobolBrownianGenerator::Factors, 42UL,
                                   SobolRsg::Jaeckel);
        out.addCase("f2s4_factors_seed42_jaeckel",
                    json{{"factors", 2}, {"steps", 4},
                         {"ordering", "Factors"}, {"seed", 42},
                         {"directionIntegers", "Jaeckel"},
                         {"nSequences", 3}},
                    json{{"dimension", rsg.dimension()},
                         {"sequences", emitSequences(rsg, 3)}});
    }

    // (3) factors=3 steps=8 Steps seed=12345 Jaeckel
    {
        SobolBrownianBridgeRsg rsg(3, 8, SobolBrownianGenerator::Steps, 12345UL,
                                   SobolRsg::Jaeckel);
        out.addCase("f3s8_steps_seed12345_jaeckel",
                    json{{"factors", 3}, {"steps", 8},
                         {"ordering", "Steps"}, {"seed", 12345},
                         {"directionIntegers", "Jaeckel"},
                         {"nSequences", 3}},
                    json{{"dimension", rsg.dimension()},
                         {"sequences", emitSequences(rsg, 3)}});
    }

    // (4) the default arguments
    {
        SobolBrownianBridgeRsg rsg(3, 8);
        out.addCase("f3s8_defaults",
                    json{{"factors", 3}, {"steps", 8}, {"nSequences", 5}},
                    json{{"dimension", rsg.dimension()},
                         {"sequences", emitSequences(rsg, 5)}});
    }
    {
        Burley2020SobolBrownianBridgeRsg rsg(3, 8);
        out.addCase("burley2020_f3s8_defaults",
                    json{{"factors", 3}, {"steps", 8}, {"nSequences", 5}},
                    json{{"dimension", rsg.dimension()},
                         {"sequences", emitSequences(rsg, 5)}});
    }

    out.write();
    return 0;
}
