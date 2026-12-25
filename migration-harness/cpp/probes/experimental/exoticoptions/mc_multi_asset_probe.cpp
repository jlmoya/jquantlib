// migration-harness/cpp/probes/experimental/exoticoptions/mc_multi_asset_probe.cpp
// Monte Carlo engines of the Everest, Himalaya and pagoda options on four correlated assets.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/exoticoptions/mceverestengine.hpp>
#include <ql/experimental/exoticoptions/mchimalayaengine.hpp>
#include <ql/experimental/exoticoptions/mcpagodaengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/exoticoptions/mc_multi_asset", QL_VERSION, "mc_multi_asset_probe");

    const Date today(15, January, 2026);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual360();
    const auto rate = [&](Rate r) { return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, dc)); };
    const std::vector<Real> spots = {100.0, 110.0, 90.0, 105.0}, dividends = {0.01, 0.05, 0.04, 0.03},
                            vols = {0.30, 0.35, 0.25, 0.20};
    std::vector<ext::shared_ptr<StochasticProcess1D>> assets;
    for (Size i = 0; i < 4; ++i)
        assets.push_back(ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(spots[i])), rate(dividends[i]), rate(0.05),
            Handle<BlackVolTermStructure>(
                ext::make_shared<BlackConstantVol>(today, NullCalendar(), vols[i], dc))));
    const Matrix correlation = {{1.0, 0.5, 0.3, 0.1}, {0.5, 1.0, 0.2, 0.4}, {0.3, 0.2, 1.0, 0.6}, {0.1, 0.4, 0.6, 1.0}};
    const auto process = ext::make_shared<StochasticProcessArray>(assets, correlation);

    // six fixings are more than there are assets
    std::vector<Date> fixings;
    for (Integer i = 1; i <= 6; ++i)
        fixings.push_back(today + i * 60);
    EverestOption everest(100.0, 0.10, ext::make_shared<EuropeanExercise>(today + 540));
    HimalayaOption himalaya(fixings, 95.0);
    PagodaOption pagoda(fixings, 50.0, 0.5);

    const auto addCase = [&](const std::string& name, const Instrument& option, bool pseudoRandom) {
        json expected{{"value", option.NPV()}};
        if (pseudoRandom)
            expected["error_estimate"] = option.errorEstimate();
        if (&option == &everest)
            expected["yield"] = everest.yield();
        out.addCase(name, json::object(), expected);
    };
    const Size samples = 1023;
    const BigNatural seed = 42;

    everest.setPricingEngine(MakeMCEverestEngine<>(process).withSteps(1).withSamples(samples).withSeed(seed));
    addCase("everest/one step", everest, true);
    everest.setPricingEngine(MakeMCEverestEngine<>(process).withStepsPerYear(3).withAntitheticVariate()
                                 .withSamples(samples).withSeed(seed));
    addCase("everest/three steps a year, antithetic", everest, true);
    everest.setPricingEngine(MakeMCEverestEngine<LowDiscrepancy>(process).withSteps(2).withSamples(samples)
                                 .withSeed(seed));
    addCase("everest/two steps, low discrepancy", everest, false);

    himalaya.setPricingEngine(MakeMCHimalayaEngine<>(process).withSamples(samples).withSeed(seed));
    addCase("himalaya/plain", himalaya, true);
    himalaya.setPricingEngine(MakeMCHimalayaEngine<>(process).withAntitheticVariate().withSamples(samples)
                                  .withSeed(seed));
    addCase("himalaya/antithetic", himalaya, true);
    himalaya.setPricingEngine(MakeMCHimalayaEngine<LowDiscrepancy>(process).withSamples(samples).withSeed(seed));
    addCase("himalaya/low discrepancy", himalaya, false);

    pagoda.setPricingEngine(MakeMCPagodaEngine<>(process).withSamples(samples).withSeed(seed));
    addCase("pagoda/plain", pagoda, true);
    pagoda.setPricingEngine(MakeMCPagodaEngine<>(process).withAntitheticVariate().withSamples(samples)
                                .withSeed(seed));
    addCase("pagoda/antithetic", pagoda, true);
    pagoda.setPricingEngine(MakeMCPagodaEngine<LowDiscrepancy>(process).withSamples(samples).withSeed(seed));
    addCase("pagoda/low discrepancy", pagoda, false);
    out.write();
    return 0;
}
