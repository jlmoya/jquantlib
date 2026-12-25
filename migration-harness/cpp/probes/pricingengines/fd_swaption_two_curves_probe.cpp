// migration-harness/cpp/probes/pricingengines/fd_swaption_two_curves_probe.cpp
// Finite-difference Hull-White and G2 swaption engines when the index forecasts from another curve than the model
// discounts with, for a vanilla and for an overnight indexed swap.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/twofactormodels/g2.hpp>
#include <ql/pricingengines/swaption/fdg2swaptionengine.hpp>
#include <ql/pricingengines/swaption/fdhullwhiteswaptionengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/fd_swaption_two_curves", QL_VERSION, "fd_swaption_two_curves_probe");
    const Date today(15, January, 2024), start(15, January, 2025), end(15, January, 2028);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.045, Actual365Fixed())),
        forward(ext::make_shared<FlatForward>(today, 0.050, Actual365Fixed())),
        other(ext::make_shared<FlatForward>(today, 0.050, Actual360()));
    const auto schedule = [&](const Period& tenor) {
        return MakeSchedule().from(start).to(end).withTenor(tenor).withCalendar(TARGET())
            .withConvention(ModifiedFollowing);
    };
    const auto hw = ext::make_shared<HullWhite>(discount, 0.05, 0.0075);
    const auto g2 = ext::make_shared<G2>(discount, 0.05, 0.0075, 0.10, 0.0060, -0.6);

    const auto emit = [&](const std::string& name, const Handle<YieldTermStructure>& fwd, Swap::Type type, bool ois,
                          bool bermudan) {
        ext::shared_ptr<FixedVsFloatingSwap> swap;
        if (ois)
            swap = ext::make_shared<OvernightIndexedSwap>(type, 1000.0, schedule(1 * Years), 0.048, Actual365Fixed(),
                                                          ext::make_shared<Sofr>(fwd), 0.001, 2);
        else
            swap = ext::make_shared<VanillaSwap>(type, 1000.0, schedule(1 * Years), 0.048,
                                                 Thirty360(Thirty360::BondBasis), schedule(6 * Months),
                                                 ext::make_shared<Euribor6M>(fwd), 0.001, Actual360());
        ext::shared_ptr<Exercise> exercise;
        if (bermudan)
            exercise = ext::make_shared<BermudanExercise>(
                std::vector<Date>{Date(13, January, 2025), Date(13, January, 2026)});
        else
            exercise = ext::make_shared<EuropeanExercise>(Date(13, January, 2025));
        Swaption swaption(swap, exercise);
        json e = json::object();
        const auto value = [&](const ext::shared_ptr<PricingEngine>& engine) -> json {
            try {
                swaption.setPricingEngine(engine);
                return swaption.NPV();
            } catch (std::exception& x) {
                return x.what();
            }
        };
        e["hull_white"] = value(ext::make_shared<FdHullWhiteSwaptionEngine>(hw, 20, 25));
        e["g2"] = value(ext::make_shared<FdG2SwaptionEngine>(g2, 10, 11, 9));
        out.addCase(name, json::object(), e);
    };
    emit("payer", forward, Swap::Payer, false, false);
    emit("receiver", forward, Swap::Receiver, false, false);
    emit("payer_one_curve", discount, Swap::Payer, false, false);
    emit("payer_bermudan", forward, Swap::Payer, false, true);
    emit("overnight_payer", forward, Swap::Payer, true, false);
    emit("overnight_receiver", forward, Swap::Receiver, true, false);
    emit("other_day_counter", other, Swap::Payer, false, false);
    out.write();
    return 0;
}
