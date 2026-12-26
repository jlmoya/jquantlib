// migration-harness/cpp/probes/pricingengines/low_discrepancy_engines_probe.cpp
// The Monte Carlo engines of barrier and digital options with Sobol numbers.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/barrier/mcbarrierengine.hpp>
#include <ql/pricingengines/vanilla/mcdigitalengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json result(Instrument& option) {
        json r = {{"NPV", option.NPV()}};
        try {
            r["error"] = option.errorEstimate();
        } catch (const std::exception& e) {
            r["error"] = e.what();
        }
        return r;
    }

    template <class Builder>
    json refusal(const Builder& builder) {
        try {
            Builder(builder).withAbsoluteTolerance(0.01);
            return "no exception";
        } catch (const std::exception& e) {
            return e.what();
        }
    }
}

int main() {
    ReferenceWriter out("pricingengines/low_discrepancy_engines", QL_VERSION, "low_discrepancy_engines_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual360();
    const auto process = [&](Real spot, Rate q, Rate r, Volatility vol) {
        return ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(spot)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, q, dc)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, dc)),
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), vol, dc)));
    };
    const auto european = ext::make_shared<EuropeanExercise>(today + 360);
    const auto bs = process(100.0, 0.02, 0.05, 0.2);
    for (const bool biased : {false, true})
        for (const bool antithetic : {false, true})
            for (const auto& type : {std::make_pair(Barrier::DownOut, 90.0), std::make_pair(Barrier::UpIn, 115.0)}) {
                BarrierOption option(type.first, type.second, 1.0,
                                     ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0), european);
                option.setPricingEngine(MakeMCBarrierEngine<LowDiscrepancy>(bs)
                                            .withSteps(6)
                                            .withBrownianBridge()
                                            .withAntitheticVariate(antithetic)
                                            .withBias(biased)
                                            .withSamples(1023)
                                            .withSeed(5));
                out.addCase(std::string("barrier ") + (type.first == Barrier::UpIn ? "up-in" : "down-out") +
                                (biased ? " biased" : "") + (antithetic ? " antithetic" : ""),
                            json::object(), result(option));
            }
    for (const bool bridge : {false, true}) {
        VanillaOption option(ext::make_shared<CashOrNothingPayoff>(Option::Put, 100.0, 15.0),
                             ext::make_shared<AmericanExercise>(today, today + 180));
        option.setPricingEngine(MakeMCDigitalEngine<LowDiscrepancy>(process(105.0, 0.2, 0.1, 0.2))
                                    .withStepsPerYear(24)
                                    .withBrownianBridge(bridge)
                                    .withSamples(1023)
                                    .withSeed(1));
        out.addCase(std::string("digital") + (bridge ? " with bridge" : ""), json::object(), result(option));
    }
    out.addCase("barrier tolerance", json::object(), refusal(MakeMCBarrierEngine<LowDiscrepancy>(bs)));
    out.addCase("digital tolerance", json::object(), refusal(MakeMCDigitalEngine<LowDiscrepancy>(bs)));
    out.write();
    return 0;
}
