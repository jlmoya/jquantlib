// migration-harness/cpp/probes/models/marketmodels/callable_swaps_and_greeks_probe.cpp
// The simulations of testCallableSwapNaif, testCallableSwapLS, testCallableSwapAnderson and testGreeks in
// marketmodel.cpp. Those tests only compare the prices with each other, or print them.

#include <ql/version.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/math/optimization/simplex.hpp>
#include <ql/math/statistics/sequencestatistics.hpp>
#include <ql/methods/montecarlo/genericlsregression.hpp>
#include <ql/models/marketmodels/accountingengine.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/marketmodels/browniangenerators/sobolbrowniangenerator.hpp>
#include <ql/models/marketmodels/callability/collectnodedata.hpp>
#include <ql/models/marketmodels/callability/lsstrategy.hpp>
#include <ql/models/marketmodels/callability/nothingexercisevalue.hpp>
#include <ql/models/marketmodels/callability/parametricexerciseadapter.hpp>
#include <ql/models/marketmodels/callability/swapbasissystem.hpp>
#include <ql/models/marketmodels/callability/swapratetrigger.hpp>
#include <ql/models/marketmodels/callability/triggeredswapexercise.hpp>
#include <ql/models/marketmodels/callability/upperboundengine.hpp>
#include <ql/models/marketmodels/correlations/expcorrelations.hpp>
#include <ql/models/marketmodels/correlations/timehomogeneousforwardcorrelation.hpp>
#include <ql/models/marketmodels/evolutiondescription.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateballand.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateeuler.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateeulerconstrained.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateipc.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdratepc.hpp>
#include <ql/models/marketmodels/models/abcdvol.hpp>
#include <ql/models/marketmodels/models/flatvol.hpp>
#include <ql/models/marketmodels/products/multiproductcomposite.hpp>
#include <ql/models/marketmodels/products/multistep/callspecifiedmultiproduct.hpp>
#include <ql/models/marketmodels/products/multistep/exerciseadapter.hpp>
#include <ql/models/marketmodels/products/multistep/multistepnothing.hpp>
#include <ql/models/marketmodels/products/multistep/multistepoptionlets.hpp>
#include <ql/models/marketmodels/products/multistep/multistepswap.hpp>
#include <ql/models/marketmodels/proxygreekengine.hpp>
#include <ql/models/marketmodels/utilities.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/simpledaycounter.hpp>
#include <ql/time/schedule.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Size paths = 32767, trainingPaths = 8191;
    const unsigned long seed = 42;

    std::vector<Time> rateTimes, paymentTimes;
    std::vector<Real> accruals;
    std::vector<Rate> forwards;
    std::vector<DiscountFactor> discounts;
    std::vector<Volatility> vols;

    void setup() {
        const Date today(16, September, 2015); // the evaluation date of the C++ test suite
        const Schedule dates(today, today + 5 * Years, Period(Semiannual), NullCalendar(), Following, Following,
                             DateGeneration::Backward, false);
        for (Size i = 1; i < dates.size(); ++i)
            rateTimes.push_back(SimpleDayCounter().yearFraction(today, dates[i]));
        paymentTimes.assign(rateTimes.begin() + 1, rateTimes.end());
        discounts.push_back(0.95);
        for (Size i = 0; i < paymentTimes.size(); ++i) {
            accruals.push_back(rateTimes[i + 1] - rateTimes[i]);
            forwards.push_back(0.03 + 0.0010 * i);
            discounts.push_back(discounts[i] / (1.0 + forwards[i] * accruals[i]));
        }
        vols = {0.15541283, 0.18719678, 0.20890740, 0.22318179, 0.23212717, 0.23731450, 0.23988649, 0.24066384,
                0.24023111};
    }

    ext::shared_ptr<MarketModel> makeModel(const std::string& name, const EvolutionDescription& evolution,
                                           Size factors, Spread forwardBump = 0.0, Volatility volBump = 0.0) {
        std::vector<Rate> f(forwards);
        std::vector<Volatility> v(vols);
        for (auto& x : f)
            x += forwardBump;
        for (auto& x : v)
            x += volBump;
        const auto corr = ext::make_shared<TimeHomogeneousForwardCorrelation>(
            exponentialCorrelations(evolution.rateTimes(), 0.5, 0.2), evolution.rateTimes());
        const std::vector<Spread> displacements(f.size(), 0.0);
        if (name == "Flat")
            return ext::make_shared<FlatVol>(v, corr, evolution, factors, f, displacements);
        return ext::make_shared<AbcdVol>(0.0, 0.0, 1.0, 1.0, v, corr, evolution, factors, f, displacements);
    }

    ext::shared_ptr<MarketModelEvolver> makeEvolver(const std::string& name, const ext::shared_ptr<MarketModel>& model,
                                                    const std::vector<Size>& numeraires,
                                                    const BrownianGeneratorFactory& factory, Size initialStep = 0) {
        if (name == "Pc")
            return ext::make_shared<LogNormalFwdRatePc>(model, factory, numeraires, initialStep);
        if (name == "Balland")
            return ext::make_shared<LogNormalFwdRateBalland>(model, factory, numeraires, initialStep);
        return ext::make_shared<LogNormalFwdRateIpc>(model, factory, numeraires, initialStep);
    }

    void callableSwaps(ReferenceWriter& out, const std::string& strategyName, const std::vector<Size>& testedFactors) {
        MultiStepSwap payerSwap(rateTimes, accruals, accruals, paymentTimes, 0.04, true);
        MultiStepSwap receiverSwap(rateTimes, accruals, accruals, paymentTimes, 0.04, false);
        const std::vector<Time> exerciseTimes(rateTimes.begin(), rateTimes.end() - 1);
        const SwapRateTrigger naif(rateTimes, std::vector<Rate>(exerciseTimes.size(), 0.04), exerciseTimes);
        NothingExerciseValue control(rateTimes), nullRebate(rateTimes);
        SwapBasisSystem basisSystem(rateTimes, exerciseTimes);
        TriggeredSwapExercise parametricForm(rateTimes, exerciseTimes,
                                                   std::vector<Rate>(exerciseTimes.size(), 0.04));
        const CallSpecifiedMultiProduct dummy(receiverSwap, naif, ExerciseAdapter(nullRebate));
        const EvolutionDescription evolution = dummy.evolution();
        const std::vector<Size> numeraires = strategyName == "Naif" ? moneyMarketPlusMeasure(evolution, 5) :
                                             strategyName == "LS"   ? moneyMarketMeasure(evolution) :
                                                                      terminalMeasure(evolution);
        for (const std::string modelName : {"Flat", "Abcd"})
            for (const Size factors : testedFactors)
                for (const std::string evolverName : {"Pc", "Balland", "Ipc"}) {
                    if (evolverName == "Ipc" && !isInTerminalMeasure(evolution, numeraires))
                        continue;
                    const auto model = makeModel(modelName, evolution, factors);
                    auto evolver = makeEvolver(evolverName, model, numeraires,
                                               SobolBrownianGeneratorFactory(SobolBrownianGenerator::Diagonal, seed));
                    const Real numeraireValue = discounts[evolver->numeraires().front()];
                    json expected;

                    Clone<ExerciseStrategy<CurveState>> strategy;
                    std::vector<std::vector<NodeData>> data;
                    std::vector<std::vector<Real>> parameters;
                    if (strategyName == "Naif") {
                        strategy = naif;
                    } else if (strategyName == "LS") {
                        collectNodeData(*evolver, receiverSwap, basisSystem, nullRebate, control, trainingPaths, data);
                        genericLongstaffSchwartzRegression(data, parameters);
                        strategy = LongstaffSchwartzExerciseStrategy(basisSystem, parameters, evolution, numeraires,
                                                                     nullRebate, control);
                    } else {
                        collectNodeData(*evolver, receiverSwap, parametricForm, nullRebate, control, trainingPaths,
                                        data);
                        Simplex om(0.01);
                        const Real firstPass = genericEarlyExerciseOptimization(
                            data, parametricForm, parameters, EndCriteria(1000, 100, 1e-8, 1e-16, 1e-8), om);
                        expected["first_pass_value"] = firstPass * numeraireValue;
                        strategy = ParametricExerciseAdapter(parametricForm, parameters);
                    }
                    if (!parameters.empty())
                        expected["parameters"] = parameters;

                    MultiProductComposite all;
                    all.add(payerSwap);
                    all.add(receiverSwap);
                    all.add(CallSpecifiedMultiProduct(MultiStepNothing(evolution), *strategy, payerSwap));
                    all.add(CallSpecifiedMultiProduct(receiverSwap, *strategy, ExerciseAdapter(nullRebate)));
                    all.finalize();
                    AccountingEngine engine(evolver, all, numeraireValue);
                    SequenceStatisticsInc stats(all.numberOfProducts());
                    engine.multiplePathValues(stats, paths);
                    expected["means"] = stats.mean();
                    expected["error_estimates"] = stats.errorEstimate();

                    evolver = makeEvolver(evolverName, model, numeraires,
                                          SobolBrownianGeneratorFactory(SobolBrownianGenerator::Diagonal, seed + 142));
                    std::vector<ext::shared_ptr<MarketModelEvolver>> innerEvolvers;
                    const std::valarray<bool> isExerciseTime =
                        isInSubset(evolution.evolutionTimes(), strategy->exerciseTimes());
                    for (Size s = 0; s < isExerciseTime.size(); ++s)
                        if (isExerciseTime[s])
                            innerEvolvers.push_back(
                                makeEvolver(evolverName, model, numeraires, MTBrownianGeneratorFactory(seed + s), s));
                    UpperBoundEngine upper(evolver, innerEvolvers, receiverSwap, nullRebate, receiverSwap, nullRebate,
                                           *strategy, numeraireValue);
                    Statistics upperStats;
                    upper.multiplePathValues(upperStats, 255, 256);
                    expected["upper_bound"] = {upperStats.mean(), upperStats.errorEstimate()};

                    out.addCase(strategyName + "/" + modelName + "/" + std::to_string(factors) + "/" + evolverName,
                                json{{"paths", paths}, {"training_paths", trainingPaths}}, expected);
                }
    }

    void greeks(ReferenceWriter& out) {
        const Size n = forwards.size();
        std::vector<ext::shared_ptr<Payoff>> payoffs(n);
        for (Size i = 0; i < n; ++i)
            payoffs[i] = ext::make_shared<CashOrNothingPayoff>(Option::Call, forwards[i], 0.01);
        const MultiStepOptionlets product(rateTimes, accruals, paymentTimes, payoffs);
        const EvolutionDescription& evolution = product.evolution();
        const std::vector<Size> numeraires = moneyMarketMeasure(evolution);
        const SobolBrownianGeneratorFactory factory(SobolBrownianGenerator::Diagonal, seed);
        std::vector<Size> starts, ends;
        for (Size i = 0; i < evolution.evolutionTimes().size(); ++i) {
            starts.push_back(i);
            ends.push_back(i + 1);
        }
        for (const Size factors : {Size(4), Size(8), n}) {
            const auto evolver =
                ext::make_shared<LogNormalFwdRateEuler>(makeModel("Abcd", evolution, factors), factory, numeraires);
            const auto constrained = [&](Spread forwardBump, Volatility volBump) {
                auto e = ext::make_shared<LogNormalFwdRateEulerConstrained>(
                    makeModel("Abcd", evolution, factors, forwardBump, volBump), factory, numeraires);
                e->setConstraintType(starts, ends);
                return ext::shared_ptr<ConstrainedEvolver>(e);
            };
            const Real h = 1.0e-6, dv = 1.0e-4;
            const std::vector<std::vector<ext::shared_ptr<ConstrainedEvolver>>> evolvers{
                {constrained(-h, 0.0), constrained(h, 0.0)}, {constrained(0.0, -dv), constrained(0.0, dv)}};
            const std::vector<std::vector<std::vector<Real>>> weights{
                {{0.0, -1.0 / (2.0 * h), 1.0 / (2.0 * h)}, {-2.0 / (h * h), 1.0 / (h * h), 1.0 / (h * h)}},
                {{0.0, -1.0 / (2.0 * dv), 1.0 / (2.0 * dv)}}};
            SequenceStatisticsInc stats(product.numberOfProducts());
            std::vector<std::vector<SequenceStatisticsInc>> greekStats{{stats, stats}, {stats}};
            ProxyGreekEngine engine(evolver, evolvers, weights, starts, ends, product,
                                    discounts[evolver->numeraires().front()]);
            engine.multiplePathValues(stats, greekStats, paths);
            out.addCase("Greeks/" + std::to_string(factors), json{{"paths", paths}},
                        json{{"values", stats.mean()}, {"value_errors", stats.errorEstimate()},
                             {"deltas", greekStats[0][0].mean()}, {"delta_errors", greekStats[0][0].errorEstimate()},
                             {"gammas", greekStats[0][1].mean()}, {"gamma_errors", greekStats[0][1].errorEstimate()},
                             {"vegas", greekStats[1][0].mean()}, {"vega_errors", greekStats[1][0].errorEstimate()}});
        }
    }
}

int main() {
    ReferenceWriter out("models/marketmodels/callable_swaps_and_greeks", QL_VERSION,
                        "callable_swaps_and_greeks_probe");
    setup();
    callableSwaps(out, "Naif", {4, forwards.size()});
    callableSwaps(out, "LS", {4, forwards.size()});
    callableSwaps(out, "Anderson", {4, 8, forwards.size()});
    greeks(out);
    out.write();
    return 0;
}
