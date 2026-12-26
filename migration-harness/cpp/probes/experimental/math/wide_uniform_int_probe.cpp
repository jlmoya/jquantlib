// The Size distribution used by the particle swarm and firefly optimizers.
#include <ql/types.hpp>
#include <ql/version.hpp>
#include <random>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/math/wide_uniform_int", QL_VERSION, "wide_uniform_int_probe");
    std::mt19937 engine(42);
    for (Size bits : {32, 33, 34, 47, 63, 64}) {
        const Size low = 7;
        const Size high = (Size(1) << (bits - 1)) + 123;
        std::uniform_int_distribution<Size> draw(low, high);
        for (int i = 0; i < 12; ++i)
            out.addCase(std::to_string(bits) + "/" + std::to_string(i),
                        {{"low", low}, {"high", std::to_string(high)}}, std::to_string(draw(engine)));
    }
    out.write();
}
