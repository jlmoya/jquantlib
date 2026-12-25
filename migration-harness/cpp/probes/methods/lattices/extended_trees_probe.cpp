// migration-harness/cpp/probes/methods/lattices/extended_trees_probe.cpp
// Nodes and probabilities of the trees with time-dependent parameters, also where a probability leaves [0, 1].

#include <ql/version.hpp>
#include <cmath>
#include <ql/experimental/lattices/extendedbinomialtree.hpp>
#include <ql/processes/eulerdiscretization.hpp>
#include <ql/stochasticprocess.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    // the logarithm of a price with an interest rate and a volatility that grow with time
    class GrowingProcess : public StochasticProcess1D {
      public:
        GrowingProcess(Volatility v, Rate r)
        : StochasticProcess1D(ext::make_shared<EulerDiscretization>()), v_(v), r_(r) {}
        Real x0() const override { return 100.0; }
        Real drift(Time t, Real x) const override {
            const Real sigma = diffusion(t, x);
            return r_ + 0.01 * t - 0.5 * sigma * sigma;
        }
        Real diffusion(Time t, Real) const override { return v_ * (1.0 + 0.2 * t); }

      private:
        Volatility v_;
        Rate r_;
    };

    json number(Real x) {
        if (std::isnan(x))
            return "NaN";
        if (std::isinf(x))
            return x > 0.0 ? "Infinity" : "-Infinity";
        return x;
    }

    template <class T>
    json tree(const ext::shared_ptr<StochasticProcess1D>& process, Time end, Size steps, Real strike) {
        try {
            const T t(process, end, steps, strike);
            json values = json::array();
            values.push_back(t.columns());
            for (Size i = 0; i < t.columns(); ++i) {
                for (Size j = 0; j < t.size(i); ++j)
                    values.push_back(number(t.underlying(i, j)));
                values.push_back(number(t.probability(i, 0, 0)));
                values.push_back(number(t.probability(i, 0, 1)));
            }
            return values;
        } catch (const std::exception&) {
            return "error";
        }
    }
}

int main() {
    ReferenceWriter out("methods/lattices/extended_trees", QL_VERSION, "extended_trees_probe");
    // the last three have so little volatility for their drift that the jumps cannot follow it
    const std::vector<std::pair<Real, Real>> markets = {{0.20, 0.03}, {0.60, -0.02}, {0.02, 0.10}, {0.001, 0.05},
                                                      {0.0, 0.0}};
    for (Size m = 0; m < markets.size(); ++m) {
        const Volatility v = markets[m].first;
        const Rate r = markets[m].second;
        const auto process = ext::make_shared<GrowingProcess>(v, r);
        for (Size steps : {1, 2, 7}) {
            for (Real strike : {-1.0, 0.0, 1.0, 60.0, 100.0, 170.0, 1.0e4}) {
                const Time end = 1.5;
                json expected = {{"leisenReimer", tree<ExtendedLeisenReimer>(process, end, steps, strike)},
                                 {"joshi4", tree<ExtendedJoshi4>(process, end, steps, strike)}};
                // the others ignore the strike
                if (strike == 100.0) {
                    expected["jarrowRudd"] = tree<ExtendedJarrowRudd>(process, end, steps, strike);
                    expected["coxRossRubinstein"] = tree<ExtendedCoxRossRubinstein>(process, end, steps, strike);
                    expected["additiveEQP"] = tree<ExtendedAdditiveEQPBinomialTree>(process, end, steps, strike);
                    expected["trigeorgis"] = tree<ExtendedTrigeorgis>(process, end, steps, strike);
                    expected["tian"] = tree<ExtendedTian>(process, end, steps, strike);
                }
                out.addCase(std::to_string(m) + "/" + std::to_string(steps) + "/" + std::to_string(int(strike)),
                            {{"volatility", v}, {"rate", r}, {"steps", steps}, {"strike", strike}, {"end", end}},
                            expected);
            }
        }
    }
    out.write();
    return 0;
}
