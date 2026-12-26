// migration-harness/cpp/probes/math/distributions/cumulative_binomial_probe.cpp
// The binomial distribution and its cumulative distribution for 16 trials.

#include "../../common.hpp"
#include <ql/math/distributions/binomialdistribution.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("math/distributions/cumulative_binomial", QL_VERSION,
                                      "math/distributions/cumulative_binomial_probe.cpp");
    const BigNatural n = 16;
    for (Real p : {0.5, 0.03, 0.8}) {
        const BinomialDistribution binomial(p, n);
        const CumulativeBinomialDistribution cumulative(p, n);
        json probabilities = json::array(), sums = json::array();
        for (BigNatural k = 0; k <= n + 1; ++k) {
            probabilities.push_back(binomial(k));
            sums.push_back(cumulative(k));
        }
        out.addCase("p_" + std::to_string(int(100 * p + 0.5)), {{"p", p}, {"n", n}},
                    json{{"probabilities", probabilities}, {"cumulative", sums}});
    }
    out.write();
    return 0;
}
