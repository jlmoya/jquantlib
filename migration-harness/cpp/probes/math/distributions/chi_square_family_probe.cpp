// migration-harness/cpp/probes/math/distributions/chi_square_family_probe.cpp
// The four chi-square classes of C++ over degrees of freedom, non-centrality and argument, with the default budget of
// the inverse and the messages of the values that are not found.

#include "../../common.hpp"
#include <ql/math/distributions/chisquaredistribution.hpp>
#include <ql/version.hpp>
#include <cmath>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    json evaluate(const std::function<Real()>& f) {
        try {
            const Real v = f();
            if (std::isnan(v)) return "nan";
            return v;
        } catch (std::exception& e) {
            return json{{"message", e.what()}};
        }
    }

}

int main() {
    jqml_harness::ReferenceWriter out("math/distributions/chi_square_family", QL_VERSION,
                                      "math/distributions/chi_square_family_probe.cpp");
    const std::vector<Real> arguments = {-1.0, 0.0, 1.0e-8, 0.5, 3.0, 12.0, 45.0, 400.0};
    const std::vector<Real> probabilities = {1.0e-6, 0.01, 0.3, 0.5, 0.9, 0.999, 1.0, 1.5};
    for (Real df : {0.3, 1.0, 4.0, 30.0, 1.0e3}) {
        for (Real ncp : {0.0, 0.1, 2.0, 25.0, 700.0, 2000.0}) {
            json r;
            const NonCentralCumulativeChiSquareDistribution cdf(df, ncp);
            const NonCentralCumulativeChiSquareSankaranApprox sankaran(df, ncp);
            for (Real x : arguments) {
                r["cdf"].push_back(evaluate([&]() { return cdf(x); }));
                r["sankaran"].push_back(evaluate([&]() { return sankaran(x); }));
                r["central"].push_back(evaluate([&]() { return CumulativeChiSquareDistribution(df)(x); }));
            }
            const InverseNonCentralCumulativeChiSquareDistribution inverse(df, ncp);
            const InverseNonCentralCumulativeChiSquareDistribution accurate(df, ncp, 100, 1.0e-13);
            for (Real p : probabilities) {
                r["inverse"].push_back(evaluate([&]() { return inverse(p); }));
                r["accurate_inverse"].push_back(evaluate([&]() { return accurate(p); }));
            }
            out.addCase("df_" + json(df).dump() + "_ncp_" + json(ncp).dump(),
                        {{"df", df}, {"ncp", ncp}, {"arguments", arguments}, {"probabilities", probabilities}}, r);
        }
    }
    // degrees of freedom so large that the first term has a formula of its own
    const NonCentralCumulativeChiSquareDistribution large(4.0e15, 1.0);
    json r;
    for (Real x : {3.9e15, 4.0e15, 4.1e15}) r["cdf"].push_back(evaluate([&]() { return large(x); }));
    out.addCase("large", {{"df", 4.0e15}, {"ncp", 1.0}, {"arguments", {3.9e15, 4.0e15, 4.1e15}}}, r);
    out.write();
    return 0;
}
