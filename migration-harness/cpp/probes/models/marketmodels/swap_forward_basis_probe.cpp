// The last two rate fixings are both exercise dates. The number of functions
// advertised by the basis need not be the number of values it produces.
#include <ql/version.hpp>
#include <ql/methods/montecarlo/genericlsregression.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/marketmodels/callability/collectnodedata.hpp>
#include <ql/models/marketmodels/callability/lsstrategy.hpp>
#include <ql/models/marketmodels/callability/nothingexercisevalue.hpp>
#include <ql/models/marketmodels/callability/swapforwardbasissystem.hpp>
#include <ql/models/marketmodels/correlations/expcorrelations.hpp>
#include <ql/models/marketmodels/discounter.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdratepc.hpp>
#include <ql/models/marketmodels/models/flatvol.hpp>
#include <ql/models/marketmodels/products/multistep/multistepswap.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("models/marketmodels/swap_forward_basis", QL_VERSION, "swap_forward_basis_probe");
    const std::vector<Time> rates{0.5, 1.0, 1.5, 2.0}, exercises{0.5, 1.0, 1.5};
    const std::vector<Real> accruals(3, 0.5);
    MultiStepSwap swap(rates, accruals, accruals, {1.0, 1.5, 2.0}, 0.04, false);
    SwapForwardBasisSystem basis(rates, exercises);
    NothingExerciseValue rebate(rates), control(rates);
    const EvolutionDescription evolution(rates, exercises);
    const auto numeraires = moneyMarketMeasure(evolution);
    const auto correlation = ext::make_shared<ExponentialForwardCorrelation>(rates, 0.5, 0.2, 1.0);
    const auto model = ext::make_shared<FlatVol>(std::vector<Volatility>(3, 0.2), correlation, evolution,
                                                3, std::vector<Rate>{0.03, 0.04, 0.05}, std::vector<Spread>(3, 0.0));
    LogNormalFwdRatePc evolver(model, MTBrownianGeneratorFactory(42), numeraires);
    std::vector<std::vector<NodeData>> data;
    collectNodeData(evolver, swap, basis, rebate, control, 1, data);
    std::vector<std::vector<Real>> values;
    for (Size i = 1; i < data.size(); ++i)
        values.push_back(data[i][0].values);

    auto coefficients = values;
    coefficients[1][0] = -1.0;
    LongstaffSchwartzExerciseStrategy strategy(basis, coefficients, evolution, numeraires, rebate, control);
    strategy.reset();
    evolver.startNewPath();
    std::vector<bool> decisions;
    for (Size i = 0; i < exercises.size(); ++i) {
        evolver.advanceStep();
        strategy.nextStep(evolver.currentState());
        decisions.push_back(strategy.exercise(evolver.currentState()));
    }
    out.addCase("all fixings", json{{"rates", rates}, {"exercises", exercises}},
                json{{"functions", basis.numberOfFunctions()}, {"data", basis.numberOfData()},
                     {"values", values}, {"decisions", decisions}});
    out.write();
}
