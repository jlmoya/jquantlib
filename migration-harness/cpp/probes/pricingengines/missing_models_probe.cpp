// migration-harness/cpp/probes/pricingengines/missing_models_probe.cpp
// Engines that are made with a null model, or with a model that has no curve: with which words they refuse to price,
// and which of their other conditions they look at before.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/instruments/makecapfloor.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/gaussian1dmodel.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/twofactormodels/g2.hpp>
#include <ql/pricingengines/capfloor/analyticcapfloorengine.hpp>
#include <ql/pricingengines/capfloor/gaussian1dcapfloorengine.hpp>
#include <ql/pricingengines/capfloor/mchullwhiteengine.hpp>
#include <ql/pricingengines/capfloor/treecapfloorengine.hpp>
#include <ql/pricingengines/swaption/fdg2swaptionengine.hpp>
#include <ql/pricingengines/swaption/fdhullwhiteswaptionengine.hpp>
#include <ql/pricingengines/swaption/g2swaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1djamshidianswaptionengine.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
#include <ql/pricingengines/swaption/treeswaptionengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/missing_models", QL_VERSION, "missing_models_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto index = ext::make_shared<Euribor6M>(curve);
    const Date first(18, September, 2016), last(18, September, 2019);
    const auto schedule = [&](Integer months) {
        return Schedule(first, last, months * Months, calendar, ModifiedFollowing, ModifiedFollowing,
                        DateGeneration::Forward, false);
    };
    const auto swap = [&](Spread spread) {
        return ext::make_shared<VanillaSwap>(Swap::Payer, 100.0, schedule(12), 0.03, Thirty360(Thirty360::BondBasis),
                                             schedule(6), index, spread, Actual360());
    };
    const auto european = ext::make_shared<EuropeanExercise>(Date(16, September, 2016));
    const auto bermudan = ext::make_shared<BermudanExercise>(
        std::vector<Date>{Date(16, September, 2016), Date(18, September, 2017)});

    typedef std::function<ext::shared_ptr<PricingEngine>()> Factory;
    const auto refused = [&](const std::string& name, Instrument& instrument, const Factory& engine) {
        try {
            instrument.setPricingEngine(engine());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), std::string("constructor: ") + e.what());
            return;
        }
        try {
            instrument.NPV();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };

    const auto swaptions = [&](const std::string& engineName, const Factory& engine) {
        Swaption plain(swap(0.0), european), several(swap(0.0), bermudan), spread(swap(0.001), european),
            cash(swap(0.0), european, Settlement::Cash, Settlement::ParYieldCurve);
        refused(engineName + ", European", plain, engine);
        refused(engineName + ", Bermudan", several, engine);
        refused(engineName + ", spread", spread, engine);
        refused(engineName + ", par yield curve", cash, engine);
    };
    const ext::shared_ptr<HullWhite> noHullWhite;
    const ext::shared_ptr<G2> noG2;
    const ext::shared_ptr<Gaussian1dModel> noGaussian;
    swaptions("Jamshidian", [&] { return ext::make_shared<JamshidianSwaptionEngine>(noHullWhite); });
    swaptions("Jamshidian with curve", [&] { return ext::make_shared<JamshidianSwaptionEngine>(noHullWhite, curve); });
    swaptions("Gaussian1d Jamshidian", [&] { return ext::make_shared<Gaussian1dJamshidianSwaptionEngine>(noGaussian); });
    swaptions("finite differences, Hull-White", [&] { return ext::make_shared<FdHullWhiteSwaptionEngine>(noHullWhite); });
    swaptions("finite differences, G2", [&] { return ext::make_shared<FdG2SwaptionEngine>(noG2); });
    swaptions("G2", [&] { return ext::make_shared<G2SwaptionEngine>(noG2, 6.0, 16); });
    swaptions("tree", [&] { return ext::make_shared<TreeSwaptionEngine>(noHullWhite, 10, curve); });

    RelinkableHandle<YieldTermStructure> lost(*curve);
    const auto hullWhite = ext::make_shared<HullWhite>(lost);
    const auto g2 = ext::make_shared<G2>(lost);
    try {
        lost.reset();
    } catch (const std::exception& e) { // the model wants to follow its curve
        out.addCase("a Hull-White model loses its curve", json::object(), e.what());
    }
    swaptions("Jamshidian, model without curve", [&] { return ext::make_shared<JamshidianSwaptionEngine>(hullWhite, curve); });
    swaptions("finite differences, Hull-White without curve",
              [&] { return ext::make_shared<FdHullWhiteSwaptionEngine>(hullWhite); });
    swaptions("finite differences, G2 without curve", [&] { return ext::make_shared<FdG2SwaptionEngine>(g2); });

    const auto caps = [&](const std::string& engineName, const Factory& engine) {
        const ext::shared_ptr<CapFloor> cap = MakeCapFloor(CapFloor::Cap, 3 * Years, index, 0.03, 0 * Days);
        refused(engineName, *cap, engine);
        const Leg leg = IborLeg(schedule(6), index).withNotionals(100.0).withSpreads(0.001);
        Cap spread(leg, {0.03});
        refused(engineName + ", spread", spread, engine);
    };
    caps("analytic cap", [&] { return ext::make_shared<AnalyticCapFloorEngine>(noHullWhite); });
    caps("Gaussian1d cap", [&] { return ext::make_shared<Gaussian1dCapFloorEngine>(noGaussian); });
    caps("tree cap", [&] { return ext::make_shared<TreeCapFloorEngine>(noHullWhite, 10, curve); });
    caps("Monte Carlo cap", [&] { return ext::make_shared<MCHullWhiteCapFloorEngine<>>(
        noHullWhite, false, false, 128, Null<Real>(), 1000, 42); });
    caps("Monte Carlo cap, no samples", [&] { return ext::make_shared<MCHullWhiteCapFloorEngine<>>(
        noHullWhite, false, false, Null<Size>(), Null<Real>(), 1000, 42); });
    caps("Monte Carlo cap by its maker", [&]() -> ext::shared_ptr<PricingEngine> {
        return MakeMCHullWhiteCapFloorEngine<>(noHullWhite).withSamples(128).withSeed(42);
    });
    caps("Monte Carlo cap, model without curve", [&] { return ext::make_shared<MCHullWhiteCapFloorEngine<>>(
        hullWhite, false, false, 128, Null<Real>(), 1000, 42); });

    out.write();
    return 0;
}
