// migration-harness/cpp/probes/instruments/make_capfloor_cms_probe.cpp
// Caps, floors and constant-maturity swaps built by MakeCapFloor and MakeCms: the coupons and values for the defaults,
// for every constructor and for every setter, and for setters that take back what another one did.

#include <ql/version.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/coupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/makecapfloor.hpp>
#include <ql/instruments/makecms.hpp>
#include <ql/instruments/swap.hpp>
#include <ql/pricingengines/capfloor/bacheliercapfloorengine.hpp>
#include <ql/pricingengines/capfloor/blackcapfloorengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include <string>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json coupons(const Leg& leg) {
        json out = json::array();
        for (const auto& cf : leg) {
            const auto c = ext::dynamic_pointer_cast<Coupon>(cf);
            out.push_back(json{{"payment", c->date().serialNumber()},
                               {"start", c->accrualStartDate().serialNumber()},
                               {"end", c->accrualEndDate().serialNumber()},
                               {"nominal", c->nominal()},
                               {"accrual_period", c->accrualPeriod()}});
        }
        return out;
    }

    json describe(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

}

int main() {
    ReferenceWriter out("instruments/make_capfloor_cms", QL_VERSION, "make_capfloor_cms_probe");
    const Date today(15, January, 2024);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.030, Actual365Fixed()));
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.025, Actual365Fixed()));
    const auto euribor6m = ext::make_shared<Euribor6M>(forward);
    const auto euribor3m = ext::make_shared<Euribor3M>(forward);
    const auto swapIndex = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, forward);
    const auto black = ext::make_shared<BlackCapFloorEngine>(discount, 0.20, Actual365Fixed());
    const auto bachelier = ext::make_shared<BachelierCapFloorEngine>(discount, 0.01, Actual365Fixed());
    const Date effective(20, March, 2024);

    const auto cap = [&](const std::string& name, MakeCapFloor make) {
        out.addCase("cap/" + name, json::object(), describe([&]() -> json {
            const ext::shared_ptr<CapFloor> capFloor = make;
            const auto& rates = capFloor->type() == CapFloor::Cap ? capFloor->capRates() : capFloor->floorRates();
            return json{{"rates", rates},
                        {"start", capFloor->startDate().serialNumber()},
                        {"maturity", capFloor->maturityDate().serialNumber()},
                        {"leg", coupons(capFloor->floatingLeg())},
                        {"npv", capFloor->NPV()}};
        }));
    };
    const auto make = [&](CapFloor::Type type = CapFloor::Cap) {
        return MakeCapFloor(type, 3 * Years, euribor6m).withPricingEngine(black);
    };
    cap("defaults", make());
    cap("bachelier", make().withPricingEngine(bachelier));
    cap("no engine", MakeCapFloor(CapFloor::Cap, 3 * Years, euribor6m));
    cap("constructor", MakeCapFloor(CapFloor::Cap, 3 * Years, euribor6m, 0.035).withPricingEngine(black));
    cap("constructor, forward start",
        MakeCapFloor(CapFloor::Floor, 3 * Years, euribor6m, 0.035, 1 * Years).withPricingEngine(black));
    cap("withStrike", make().withStrike(0.035));
    cap("withStrike, floor", make(CapFloor::Floor).withStrike(0.035));
    cap("withStrike taken back", make().withStrike(0.035).withStrike(Null<Rate>()));
    cap("withForwardStart", make().withForwardStart(1 * Years));
    cap("withForwardStart, no months", make().withForwardStart(0 * Months));
    cap("withForwardStart taken back", make().withForwardStart(1 * Years).withForwardStart(0 * Days));
    cap("withEffectiveDate", make().withEffectiveDate(effective, false));
    cap("withEffectiveDate, first caplet excluded", make().withEffectiveDate(effective, true));
    cap("effective date, then forward start", make().withEffectiveDate(effective, true).withForwardStart(1 * Years));
    cap("forward start, then effective date", make().withForwardStart(1 * Years).withEffectiveDate(effective, true));
    cap("withNominal", make().withNominal(250.0));
    cap("withTenor", make().withTenor(3 * Months));
    cap("withCalendar", make().withCalendar(UnitedKingdom()).withForwardStart(75 * Days));
    cap("withConvention", make().withForwardStart(4 * Days).withConvention(Preceding));
    cap("withTerminationDateConvention",
        make().withForwardStart(3 * Days).withTerminationDateConvention(Unadjusted));
    cap("withRule", make().withTenor(4 * Months).withForwardStart(1 * Months).withRule(DateGeneration::Forward));
    cap("withEndOfMonth", make().withEffectiveDate(Date(29, February, 2024), false).withEndOfMonth());
    cap("withFirstDate", make().withFirstDate(Date(17, April, 2024)));
    cap("withNextToLastDate",
        make().withRule(DateGeneration::Forward).withNextToLastDate(Date(19, October, 2026)));
    cap("withDayCount", make().withDayCount(Thirty360(Thirty360::BondBasis)));
    cap("asOptionlet", make().asOptionlet());
    cap("asOptionlet false", make().asOptionlet().asOptionlet(false));

    const Handle<SwaptionVolatilityStructure> volatility(
        ext::make_shared<ConstantSwaptionVolatility>(today, TARGET(), Following, 0.16, Actual365Fixed()));
    const auto pricer = ext::make_shared<AnalyticHaganPricer>(volatility, GFunctionFactory::Standard,
                                                              Handle<Quote>(ext::make_shared<SimpleQuote>(0.01)));
    const auto cms = [&](const std::string& name, MakeCms make) {
        out.addCase("cms/" + name, json::object(), describe([&]() -> json {
            const ext::shared_ptr<Swap> swap = make;
            return json{{"start", swap->startDate().serialNumber()},
                        {"maturity", swap->maturityDate().serialNumber()},
                        {"payer", json::array({swap->payer(0), swap->payer(1)})},
                        {"legs", json::array({coupons(swap->leg(0)), coupons(swap->leg(1))})},
                        {"leg_npv", json::array({swap->legNPV(0), swap->legNPV(1)})},
                        {"leg_bps", json::array({swap->legBPS(0), swap->legBPS(1)})}};
        }));
    };
    const auto cmsBase = [&] { return MakeCms(2 * Years, swapIndex, euribor3m).withCmsCouponPricer(pricer); };
    cms("defaults", cmsBase());
    cms("no pricer", MakeCms(2 * Years, swapIndex, euribor3m));
    cms("index of the swap index", MakeCms(2 * Years, swapIndex).withCmsCouponPricer(pricer));
    cms("constructor", MakeCms(2 * Years, swapIndex, euribor3m, 0.001).withCmsCouponPricer(pricer));
    cms("constructor, forward start",
        MakeCms(2 * Years, swapIndex, euribor3m, 0.001, 10 * Days).withCmsCouponPricer(pricer));
    cms("constructor, index of the swap index", MakeCms(2 * Years, swapIndex, 0.001).withCmsCouponPricer(pricer));
    cms("constructor, index of the swap index, forward start",
        MakeCms(2 * Years, swapIndex, 0.001, 1 * Months).withCmsCouponPricer(pricer));
    cms("withIborSpread", cmsBase().withIborSpread(0.002));
    cms("withIborSpread null", cmsBase().withIborSpread(Null<Spread>()));
    cms("withForwardStart", cmsBase().withForwardStart(1 * Months));
    cms("withEffectiveDate", cmsBase().withForwardStart(1 * Months).withEffectiveDate(effective));
    cms("withEffectiveDate taken back", cmsBase().withEffectiveDate(effective).withEffectiveDate(Date()));
    cms("receiveCms", cmsBase().receiveCms());
    cms("receiveCms false", cmsBase().receiveCms().receiveCms(false));
    cms("withNominal", cmsBase().withNominal(250.0));
    cms("withAtmSpread", cmsBase().withIborSpread(0.002).withAtmSpread());
    cms("withAtmSpread, no pricer", MakeCms(2 * Years, swapIndex, euribor3m).withAtmSpread());
    cms("withAtmSpread false", cmsBase().withIborSpread(0.002).withAtmSpread().withAtmSpread(false));
    cms("withDiscountingTermStructure", cmsBase().withDiscountingTermStructure(discount));
    cms("withCmsLegTenor", cmsBase().withCmsLegTenor(6 * Months));
    cms("withCmsLegCalendar", cmsBase().withForwardStart(75 * Days).withCmsLegCalendar(UnitedKingdom()));
    cms("withCmsLegConvention", cmsBase().withForwardStart(3 * Days).withCmsLegConvention(Preceding));
    cms("withCmsLegTerminationDateConvention",
        cmsBase().withForwardStart(3 * Days).withCmsLegTerminationDateConvention(Unadjusted));
    cms("withCmsLegRule",
        cmsBase().withCmsLegTenor(5 * Months).withCmsLegRule(DateGeneration::Forward));
    cms("withCmsLegEndOfMonth", cmsBase().withEffectiveDate(Date(29, February, 2024)).withCmsLegEndOfMonth());
    cms("withCmsLegFirstDate", cmsBase().withCmsLegFirstDate(Date(19, February, 2024)));
    cms("withCmsLegNextToLastDate",
        cmsBase().withCmsLegRule(DateGeneration::Forward).withCmsLegNextToLastDate(Date(17, November, 2025)));
    cms("withCmsLegDayCount", cmsBase().withCmsLegDayCount(Thirty360(Thirty360::BondBasis)));
    cms("withFloatingLegTenor", cmsBase().withFloatingLegTenor(6 * Months));
    cms("withFloatingLegCalendar", cmsBase().withForwardStart(75 * Days).withFloatingLegCalendar(UnitedKingdom()));
    cms("withFloatingLegConvention", cmsBase().withForwardStart(3 * Days).withFloatingLegConvention(Preceding));
    cms("withFloatingLegTerminationDateConvention",
        cmsBase().withForwardStart(3 * Days).withFloatingLegTerminationDateConvention(Unadjusted));
    cms("withFloatingLegRule",
        cmsBase().withFloatingLegTenor(5 * Months).withFloatingLegRule(DateGeneration::Forward));
    cms("withFloatingLegEndOfMonth",
        cmsBase().withEffectiveDate(Date(29, February, 2024)).withFloatingLegEndOfMonth());
    cms("withFloatingLegFirstDate", cmsBase().withFloatingLegFirstDate(Date(19, February, 2024)));
    cms("withFloatingLegNextToLastDate", cmsBase()
                                             .withFloatingLegRule(DateGeneration::Forward)
                                             .withFloatingLegNextToLastDate(Date(17, November, 2025)));
    cms("withFloatingLegDayCount", cmsBase().withFloatingLegDayCount(Thirty360(Thirty360::BondBasis)));

    // from a Saturday: MakeCapFloor asks the index for the spot date, MakeCms moves to the next business day
    Settings::instance().evaluationDate() = Date(13, January, 2024);
    cap("from a Saturday", make().withStrike(0.035));
    cms("from a Saturday", cmsBase());
    out.write();
    return 0;
}
