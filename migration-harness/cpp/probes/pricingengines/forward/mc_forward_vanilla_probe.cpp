// migration-harness/cpp/probes/pricingengines/forward/mc_forward_vanilla_probe.cpp
//
// Forward-start options with the Monte Carlo engines on a Black-Scholes and on a Heston process, with pseudo-random
// numbers and with a Sobol sequence.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/exercise.hpp>
#include <ql/instruments/forwardvanillaoption.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanbsengine.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanhestonengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("pricingengines/forward/mc_forward_vanilla", QL_VERSION, "mc_forward_vanilla_probe");

    const Date today(12, May, 2025);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.03, dc));
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.01, dc));
    const Handle<BlackVolTermStructure> v(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc));
    const auto bs = ext::make_shared<BlackScholesMertonProcess>(spot, q, r, v);
    const auto heston = ext::make_shared<HestonProcess>(r, q, spot, 0.09, 2.0, 0.05, 0.6, -0.5);

    using BS = MakeMCForwardEuropeanBSEngine<PseudoRandom>;
    using BSSobol = MakeMCForwardEuropeanBSEngine<LowDiscrepancy>;
    using H = MakeMCForwardEuropeanHestonEngine<PseudoRandom>;
    using HSobol = MakeMCForwardEuropeanHestonEngine<LowDiscrepancy>;
    const std::vector<std::pair<std::string, ext::shared_ptr<PricingEngine> > > engines = {
        {"bs", BS(bs).withSteps(10).withSamples(511).withSeed(42)},
        {"bsStepsPerYear", BS(bs).withStepsPerYear(8).withSamples(511).withSeed(42)},
        {"bsBridge", BS(bs).withSteps(10).withSamples(511).withSeed(42).withBrownianBridge(true)},
        {"bsAntithetic", BS(bs).withSteps(10).withSamples(511).withSeed(42).withAntitheticVariate()},
        {"bsSobol", BSSobol(bs).withSteps(10).withSamples(511).withSeed(42)},
        {"heston", H(heston).withSteps(10).withSamples(511).withSeed(42)},
        {"hestonAntithetic", H(heston).withSteps(10).withSamples(511).withSeed(42).withAntitheticVariate()},
        {"hestonControlled", H(heston).withSteps(10).withSamples(511).withSeed(42).withControlVariate(true)},
        {"hestonSobol", HSobol(heston).withSteps(10).withSamples(511).withSeed(42)},
        {"hestonSobolControlled",
         HSobol(heston).withSteps(10).withSamples(511).withSeed(42).withControlVariate(true)}};

    for (const auto& e : engines) {
        json values = json::array();
        for (Option::Type type : {Option::Call, Option::Put}) {
            ForwardVanillaOption option(1.1, today + 6 * Months, ext::make_shared<PlainVanillaPayoff>(type, 0.0),
                                        ext::make_shared<EuropeanExercise>(today + 15 * Months));
            option.setPricingEngine(e.second);
            values.push_back(option.NPV());
        }
        out.addCase(e.first, json{{"moneyness", 1.1}}, values);
    }
    out.write();
    return 0;
}
