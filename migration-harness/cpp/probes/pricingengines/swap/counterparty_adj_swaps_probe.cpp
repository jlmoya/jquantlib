// migration-harness/cpp/probes/pricingengines/swap/counterparty_adj_swaps_probe.cpp
// Swaps priced with the default risk of the counterparty and of the investor.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/swap/cvaswapengine.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/swap/counterparty_adj_swaps", QL_VERSION, "counterparty_adj_swaps_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(forward);
    const auto hazard = [&](Rate r) {
        return Handle<DefaultProbabilityTermStructure>(
            ext::make_shared<FlatHazardRate>(0, calendar, r, Actual360()));
    };
    const Handle<DefaultProbabilityTermStructure> counterparty = hazard(0.04), investor = hazard(0.02), none;
    const auto vol = ext::make_shared<SimpleQuote>(0.25);

    const auto swap = [&](Swap::Type type, bool running) {
        const Date start = calendar.advance(today, running ? -18 : 0, Months) + (running ? 0 : 2);
        const auto schedule = [&](const Period& tenor) {
            return Schedule(start, calendar.advance(start, 5 * Years), tenor, calendar, ModifiedFollowing,
                            ModifiedFollowing, DateGeneration::Forward, false);
        };
        const Schedule floating = schedule(6 * Months);
        for (const Date& d : floating) {
            const Date fixing = euribor->fixingDate(d);
            if (fixing < today)
                euribor->addFixing(fixing, 0.025, true);
        }
        return ext::make_shared<VanillaSwap>(type, 1.0e6, schedule(1 * Years), 0.028,
                                             Thirty360(Thirty360::BondBasis), floating, euribor, 0.001,
                                             euribor->dayCounter());
    };

    typedef CounterpartyAdjSwapEngine Engine;
    const Handle<PricingEngine> jamshidian(
        ext::make_shared<JamshidianSwaptionEngine>(ext::make_shared<HullWhite>(discount, 0.05, 0.01)));
    const std::vector<std::pair<std::string, ext::shared_ptr<PricingEngine>>> engines = {
        {"volatility", ext::make_shared<Engine>(discount, 0.2, counterparty, 0.4)},
        {"volatility and investor", ext::make_shared<Engine>(discount, 0.2, counterparty, 0.4, investor, 0.3)},
        {"quote and investor", ext::make_shared<Engine>(discount, Handle<Quote>(vol), counterparty, 0.4, investor,
                                                        0.3)},
        {"swaption engine", ext::make_shared<Engine>(discount, jamshidian, counterparty, 0.4)},
        {"swaption engine and investor", ext::make_shared<Engine>(discount, jamshidian, counterparty, 0.4, investor,
                                                                  0.3)}};
    for (const auto type : {Swap::Payer, Swap::Receiver})
        for (const bool running : {false, true})
            for (const auto& [name, engine] : engines) {
                vol->setValue(0.25);
                const auto s = swap(type, running);
                s->setPricingEngine(engine);
                json expected{{"NPV", s->NPV()}, {"fairRate", s->fairRate()}};
                vol->setValue(0.4);
                expected["NPV with more volatility"] = s->NPV();
                try {
                    s->fairSpread();
                    expected["fairSpread"] = "a value";
                } catch (const std::exception& e) {
                    expected["fairSpread"] = e.what();
                }
                out.addCase(std::string(type == Swap::Payer ? "payer" : "receiver") + (running ? "/running/" : "/new/") +
                                name,
                            json{{"payer", type == Swap::Payer}, {"running", running}, {"engine", name}}, expected);
            }

    const auto refused = [&](const std::string& name, const std::function<ext::shared_ptr<PricingEngine>()>& engine) {
        try {
            const auto s = swap(Swap::Payer, false);
            s->setPricingEngine(engine());
            s->NPV();
            out.addCase("error/" + name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase("error/" + name, json::object(), e.what());
        }
    };
    const Handle<YieldTermStructure> noCurve;
    refused("no discount curve", [&] { return ext::make_shared<Engine>(noCurve, jamshidian, counterparty, 0.4); });
    refused("no counterparty curve",
            [&] { return ext::make_shared<Engine>(discount, jamshidian, none, 0.4, investor); });
    refused("no curve of defaults", [&] { return ext::make_shared<Engine>(discount, jamshidian, none, 0.4); });
    refused("no swaption engine",
            [&] { return ext::make_shared<Engine>(discount, Handle<PricingEngine>(), counterparty, 0.4); });
    out.write();
    return 0;
}
