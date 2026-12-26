// migration-harness/cpp/probes/experimental/basismodels/swap_cash_flows_probe.cpp
// The deterministic cash flows of an ibor leg and of a swap without a swaption around them, and a volatility surface
// with the interpolation that is flat in time and linear in the strike.

#include "../../common.hpp"
#include <ql/experimental/basismodels/swaptioncfs.hpp>
#include <ql/experimental/volatility/extendedblackvariancesurface.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/math/interpolations/backwardflatlinearinterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("experimental/basismodels/swap_cash_flows", QL_VERSION, "swap_cash_flows_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto flat = [&](Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<YieldTermStructure> discount = flat(0.02);
    const auto euribor = ext::make_shared<Euribor6M>(flat(0.025));
    const auto amounts = [](const Leg& leg) {
        std::vector<Real> result;
        for (const auto& c : leg)
            result.push_back(c->amount());
        return result;
    };

    // the second swap has begun, the third one has no coupon that starts later
    for (const Date& start : {Date(18, September, 2016), Date(20, March, 2015), Date(20, March, 2013)}) {
        const ext::shared_ptr<VanillaSwap> swap =
            MakeVanillaSwap((start.year() == 2013 ? 32 : 36) * Months, euribor, 0.03)
                .withEffectiveDate(start).withNominal(100.0);
        euribor->addFixing(Date(18, March, 2015), 0.024, true);
        euribor->addFixing(Date(18, March, 2013), 0.024, true);
        for (const bool continuous : {true, false}) {
            const IborLegCashFlows leg(swap->floatingLeg(), discount, continuous);
            const SwapCashFlows both(swap, discount, continuous);
            out.addCase("from " + std::to_string(start.serialNumber()) + (continuous ? ", continuous" : ", simple"),
                        json::object(),
                        {{"leg", amounts(leg.floatLeg())},
                         {"leg times", leg.floatTimes()},
                         {"leg weights", leg.floatWeights()},
                         {"float times", both.floatTimes()},
                         {"float weights", both.floatWeights()},
                         {"fixed leg", amounts(both.fixedLeg())},
                         {"fixed times", both.fixedTimes()},
                         {"fixed weights", both.fixedWeights()},
                         {"annuity weights", both.annuityWeights()}});
        }
    }
    const VanillaSwap::Type payer = Swap::Payer;
    const ext::shared_ptr<VanillaSwap> swap =
        MakeVanillaSwap(2 * Years, euribor, 0.03).withEffectiveDate(Date(18, September, 2016)).withType(payer);
    out.addCase("default", json::object(),
                {{"leg weights", IborLegCashFlows(swap->floatingLeg(), discount).floatWeights()},
                 {"fixed weights", SwapCashFlows(swap, discount).fixedWeights()},
                 {"sizes", {IborLegCashFlows().floatLeg().size(), IborLegCashFlows().floatTimes().size(),
                            SwapCashFlows().fixedLeg().size(), SwapCashFlows().annuityWeights().size()}}});

    std::vector<Handle<Quote>> vols;
    for (const Volatility v : {0.20, 0.21, 0.22, 0.18, 0.19, 0.20, 0.17, 0.175, 0.185})
        vols.emplace_back(ext::make_shared<SimpleQuote>(v));
    ExtendedBlackVarianceSurface surface(today, NullCalendar(), {today + 100, today + 200, today + 400},
                                         {90.0, 100.0, 115.0}, vols, Actual365Fixed());
    surface.setInterpolation<BackwardflatLinear>();
    json variances = json::array();
    for (const Time t : {0.1, 0.3, 100.0 / 365.0, 0.9, 400.0 / 365.0})
        for (const Real k : {90.0, 97.0, 108.0, 115.0})
            variances.push_back(surface.blackVariance(t, k));
    out.addCase("flat in time, linear in the strike", json::object(), {{"variances", variances}});
    out.write();
    return 0;
}
