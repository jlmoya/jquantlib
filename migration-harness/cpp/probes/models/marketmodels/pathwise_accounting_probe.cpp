// migration-harness/cpp/probes/models/marketmodels/pathwise_accounting_probe.cpp
// Prices, pathwise deltas and pathwise vegas of every pathwise product, with the three accounting engines.

#include <ql/version.hpp>
#include <ql/math/statistics/sequencestatistics.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/marketmodels/callability/swapratetrigger.hpp>
#include <ql/models/marketmodels/correlations/expcorrelations.hpp>
#include <ql/models/marketmodels/correlations/timehomogeneousforwardcorrelation.hpp>
#include <ql/models/marketmodels/evolutiondescription.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateeuler.hpp>
#include <ql/models/marketmodels/models/flatvol.hpp>
#include <ql/models/marketmodels/pathwiseaccountingengine.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductcallspecified.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductcaplet.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductcashrebate.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductinversefloater.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductswap.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductswaption.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("models/marketmodels/pathwise_accounting", QL_VERSION, "pathwise_accounting_probe");

    const Size n = 4, factors = 2, paths = 64;
    const std::vector<Time> rateTimes = {0.5, 1.0, 1.5, 2.0, 2.5};
    const std::vector<Time> paymentTimes(rateTimes.begin() + 1, rateTimes.end());
    const std::vector<Time> exerciseTimes(rateTimes.begin(), rateTimes.end() - 1);
    const std::vector<Real> accruals(n, 0.5), strikes = {0.03, 0.035, 0.04, 0.045};
    const std::vector<Rate> forwards = {0.03, 0.036, 0.042, 0.048};
    const std::vector<Volatility> vols = {0.30, 0.25, 0.22, 0.20};
    const EvolutionDescription evolution(rateTimes, exerciseTimes);
    const auto corr = ext::make_shared<TimeHomogeneousForwardCorrelation>(
        exponentialCorrelations(rateTimes, 0.5, 0.2), rateTimes);
    const auto model =
        ext::make_shared<FlatVol>(vols, corr, evolution, factors, forwards, std::vector<Spread>(n, 0.0));
    const std::vector<Size> numeraires = moneyMarketMeasure(evolution);

    std::vector<std::vector<Matrix>> vegaBumps(n);
    for (Size step = 0; step < n; ++step) {
        vegaBumps[step].push_back(0.01 * model->pseudoRoot(step));
        Matrix single(n, factors, 0.0);
        for (Size f = 0; f < factors; ++f)
            single[n - 1][f] = 0.01 * (step + f + 1.0);
        vegaBumps[step].push_back(single);
    }

    const MarketModelPathwiseSwap swap(rateTimes, accruals, strikes, -1.0);
    const SwapRateTrigger trigger(rateTimes, std::vector<Rate>(n, 0.042), exerciseTimes);
    Matrix amounts(swap.numberOfProducts(), n);
    for (Size i = 0; i < amounts.rows(); ++i)
        for (Size j = 0; j < n; ++j)
            amounts[i][j] = 0.001 * (i + 1.0) + 0.0002 * j;
    const MarketModelPathwiseCashRebate rebate(evolution, exerciseTimes, amounts, swap.numberOfProducts());

    const std::vector<Real> fixedMultipliers(n, 1.0), spreads(n, 0.001);
    const std::vector<std::pair<std::string, Clone<MarketModelPathwiseMultiProduct>>> products = {
        {"caplets", MarketModelPathwiseMultiCaplet(rateTimes, accruals, paymentTimes, strikes)},
        {"deflated caplets", MarketModelPathwiseMultiDeflatedCaplet(rateTimes, accruals, paymentTimes, strikes)},
        {"deflated caps", MarketModelPathwiseMultiDeflatedCap(rateTimes, accruals, paymentTimes, 0.04,
                                                              {{0, 2}, {1, 4}})},
        {"swaps", swap},
        {"callable swaps", CallSpecifiedPathwiseMultiProduct(swap, trigger)},
        {"callable swaps with rebate", CallSpecifiedPathwiseMultiProduct(swap, trigger, rebate)},
        {"swaptions", MarketModelPathwiseCoterminalSwaptionsDeflated(rateTimes, strikes)},
        {"numerical swaptions", MarketModelPathwiseCoterminalSwaptionsNumericalDeflated(rateTimes, strikes, 1.0e-4)},
        {"inverse floater", MarketModelPathwiseInverseFloater(rateTimes, accruals, accruals, strikes,
                                                              fixedMultipliers, spreads, paymentTimes, true)}};
    for (const auto& [name, product] : products) {
        const auto evolver = [&] {
            return ext::make_shared<LogNormalFwdRateEuler>(model, MTBrownianGeneratorFactory(42), numeraires);
        };
        json expected;
        PathwiseAccountingEngine engine(evolver(), product, model, 0.985);
        SequenceStatisticsInc stats(product->numberOfProducts() * (n + 1));
        engine.multiplePathValues(stats, paths);
        expected["deltas"] = stats.mean();
        expected["delta_errors"] = stats.errorEstimate();
        std::vector<Real> means, errors;
        PathwiseVegasAccountingEngine vegaEngine(evolver(), product, model, vegaBumps, 0.985);
        vegaEngine.multiplePathValues(means, errors, paths);
        expected["vegas"] = means;
        expected["vega_errors"] = errors;
        PathwiseVegasOuterAccountingEngine outerEngine(evolver(), product, model, vegaBumps, 0.985);
        // this engine leaves the errors of the vegas as they are
        std::vector<Real> outerMeans, outerErrors;
        outerEngine.multiplePathValues(outerMeans, outerErrors, paths);
        expected["outer_vegas"] = outerMeans;
        expected["outer_vega_errors"] = outerErrors;
        out.addCase(name, json{{"paths", paths}}, expected);
    }
    out.write();
    return 0;
}
