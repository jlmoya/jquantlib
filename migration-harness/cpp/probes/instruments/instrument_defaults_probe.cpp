// migration-harness/cpp/probes/instruments/instrument_defaults_probe.cpp
// Instruments with arguments left out, or given with the value that means "not given" in C++.

#include <ql/version.hpp>
#include <ql/cashflows/cmscoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/bonds/cmsratebond.hpp>
#include <ql/instruments/cpicapfloor.hpp>
#include <ql/instruments/cpiswap.hpp>
#include <ql/instruments/zerocouponinflationswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"
#include <functional>

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json refusal(const std::function<void()>& call) {
        try {
            call();
            return "no exception";
        } catch (const std::exception& e) {
            return e.what();
        }
    }
}

int main() {
    ReferenceWriter out("instruments/instrument_defaults", QL_VERSION, "instrument_defaults_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const Schedule schedule(Date(20, October, 2015), Date(20, October, 2018), 1 * Years, TARGET(), Following,
                            Following, DateGeneration::Backward, false);

    json fixings = json::array();
    const CmsRateBond cms(3, 100.0, schedule, ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve), Actual360());
    for (const auto& flow : cms.cashflows())
        if (const auto coupon = ext::dynamic_pointer_cast<CmsCoupon>(flow))
            fixings.push_back(coupon->fixingDate().serialNumber());
    out.addCase("CMS bond, fixing dates", json::object(), fixings);

    const auto index = ext::make_shared<UKRPI>();
    const CPISwap cpi(Swap::Payer, 100.0, true, 0.0, Actual365Fixed(), schedule, Following, 2,
                      ext::make_shared<Euribor6M>(curve), 0.02, 250.0, Actual365Fixed(), schedule, Following,
                      3 * Months, index);
    out.addCase("CPI swap, interpolation is flat", json::object(), cpi.observationInterpolation() == CPI::Flat);

    // 17 September 2022 is a Saturday, 19 September 2022 is a holiday in London only.
    const auto payDate = [&](const Calendar& calendar, BusinessDayConvention convention) {
        const ZeroCouponInflationSwap swap(Swap::Payer, 100.0, Date(17, September, 2015), Date(17, September, 2022),
                                           TARGET(), Preceding, Actual365Fixed(), 0.02, index, 3 * Months, CPI::Flat,
                                           false, calendar, convention);
        return swap.inflationLeg()[0]->date().serialNumber();
    };
    out.addCase("inflation swap, no calendar", json::object(), payDate(Calendar(), ModifiedFollowing));
    out.addCase("inflation swap, null calendar", json::object(), payDate(NullCalendar(), ModifiedFollowing));
    out.addCase("inflation swap, following", json::object(), payDate(UnitedKingdom(), Following));
    out.addCase("inflation swap, modified following", json::object(), payDate(UnitedKingdom(), ModifiedFollowing));

    const auto option = [&](const Calendar& fixing, const Calendar& payment) {
        return refusal([&]() {
            CPICapFloor(Option::Call, 100.0, today, 250.0, Date(17, September, 2020), fixing, Following, payment,
                        Following, 0.02, index, 3 * Months);
        });
    };
    out.addCase("CPI cap, no fixing calendar", json::object(), option(Calendar(), TARGET()));
    out.addCase("CPI cap, no payment calendar", json::object(), option(TARGET(), Calendar()));
    out.write();
    return 0;
}
