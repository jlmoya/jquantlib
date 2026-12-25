// migration-harness/cpp/probes/models/marketmodels/upper_bound_rebate_probe.cpp
// UpperBoundEngine for a receiver swap whose holder is paid the value of the payer swap when it is called.

#include <ql/version.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/math/statistics/statistics.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/marketmodels/browniangenerators/sobolbrowniangenerator.hpp>
#include <ql/models/marketmodels/callability/bermudanswaptionexercisevalue.hpp>
#include <ql/models/marketmodels/callability/nothingexercisevalue.hpp>
#include <ql/models/marketmodels/callability/swapratetrigger.hpp>
#include <ql/models/marketmodels/callability/upperboundengine.hpp>
#include <ql/models/marketmodels/correlations/expcorrelations.hpp>
#include <ql/models/marketmodels/correlations/timehomogeneousforwardcorrelation.hpp>
#include <ql/models/marketmodels/discounter.hpp>
#include <ql/models/marketmodels/evolutiondescription.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdratepc.hpp>
#include <ql/models/marketmodels/models/flatvol.hpp>
#include <ql/models/marketmodels/products/multistep/multistepswap.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("models/marketmodels/upper_bound_rebate", QL_VERSION, "upper_bound_rebate_probe");

    const Size n = 5;
    std::vector<Time> rateTimes;
    for (Size i = 0; i <= n; ++i)
        rateTimes.push_back(0.5 * (i + 1));
    const std::vector<Time> paymentTimes(rateTimes.begin() + 1, rateTimes.end());
    const std::vector<Time> exerciseTimes(rateTimes.begin(), rateTimes.end() - 1);
    const std::vector<Real> accruals(n, 0.5);
    std::vector<Rate> forwards;
    for (Size i = 0; i < n; ++i)
        forwards.push_back(0.03 + 0.005 * i);
    const std::vector<Volatility> vols(n, 0.2);

    const MultiStepSwap swap(rateTimes, accruals, accruals, paymentTimes, 0.04, false);
    const SwapRateTrigger strategy(rateTimes, std::vector<Rate>(n, 0.04), exerciseTimes);
    const NothingExerciseValue nothing(rateTimes);
    const BermudanSwaptionExerciseValue payerValue(
        rateTimes, std::vector<ext::shared_ptr<Payoff>>(
                       n, ext::make_shared<PlainVanillaPayoff>(Option::Call, 0.04)));
    const EvolutionDescription evolution(rateTimes, exerciseTimes);
    const std::vector<Size> numeraires = moneyMarketMeasure(evolution);
    const auto corr = ext::make_shared<TimeHomogeneousForwardCorrelation>(
        exponentialCorrelations(rateTimes, 0.5, 0.2), rateTimes);
    const auto model = ext::make_shared<FlatVol>(vols, corr, evolution, n, forwards, std::vector<Spread>(n, 0.0));

    const auto addCase = [&](const std::string& name, const MarketModelExerciseValue& rebate,
                             const MarketModelExerciseValue& hedgeRebate) {
        const auto evolver = ext::make_shared<LogNormalFwdRatePc>(
            model, SobolBrownianGeneratorFactory(SobolBrownianGenerator::Diagonal, 42), numeraires);
        std::vector<ext::shared_ptr<MarketModelEvolver>> innerEvolvers;
        for (Size s = 0; s < n; ++s)
            innerEvolvers.push_back(
                ext::make_shared<LogNormalFwdRatePc>(model, MTBrownianGeneratorFactory(42 + s), numeraires, s));
        UpperBoundEngine engine(evolver, innerEvolvers, swap, rebate, swap, hedgeRebate, strategy, 0.95);
        Statistics stats;
        engine.multiplePathValues(stats, 63, 64);
        out.addCase(name, json{{"outer_paths", 63}, {"inner_paths", 64}},
                    json{{"mean", stats.mean()}, {"error_estimate", stats.errorEstimate()}});
    };
    addCase("no rebate", nothing, nothing);
    addCase("rebate", payerValue, payerValue);
    addCase("rebate of the hedge only", nothing, payerValue);
    out.write();
    return 0;
}
