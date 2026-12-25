// migration-harness/cpp/probes/instruments/make_vanilla_swap_tenor_probe.cpp
// The tenor and day counter that MakeVanillaSwap chooses for the fixed leg, also for tenors that C++ cannot compare.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/currencies/asia.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/currencies/oceania.hpp>
#include <ql/indexes/iborindex.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json described(const MakeVanillaSwap& maker) {
        try {
            const ext::shared_ptr<VanillaSwap> swap = maker;
            json dates = json::array();
            for (const Date& d : swap->fixedSchedule().dates())
                dates.push_back(d.serialNumber());
            return {{"dates", dates}, {"day counter", swap->fixedDayCount().name()}, {"rate", swap->fixedRate()}};
        } catch (const std::exception& e) {
            return e.what();
        }
    }

}

int main() {
    ReferenceWriter out("instruments/make_vanilla_swap_tenor", QL_VERSION, "make_vanilla_swap_tenor_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
    const std::vector<Currency> currencies = {EURCurrency(), USDCurrency(), GBPCurrency(), JPYCurrency(),
                                              AUDCurrency(), HKDCurrency(), THBCurrency(), NOKCurrency()};
    const std::vector<Period> tenors = {12 * Months, 1 * Years,   365 * Days,  52 * Weeks, 367 * Days,
                                        18 * Months, 47 * Months, 48 * Months, 4 * Years,  1461 * Days,
                                        209 * Weeks, 210 * Weeks};
    for (const Currency& c : currencies) {
        const auto index = ext::make_shared<IborIndex>("Test", 6 * Months, 2, c, TARGET(), ModifiedFollowing, false,
                                                       Actual360(), curve);
        for (const Period& t : tenors) {
            json in = {{"currency", c.code()}, {"length", t.length()}, {"unit", int(t.units())}};
            std::ostringstream name;
            name << "tenor/" << c.code() << "/" << t;
            out.addCase(name.str(), in, described(MakeVanillaSwap(t, index)));
        }
        for (Integer days : {200, 365, 366, 380, 1445, 1446, 1461, 1480}) {
            json in = {{"currency", c.code()}, {"days", days}};
            out.addCase("end/" + c.code() + "/" + std::to_string(days), in,
                        described(MakeVanillaSwap(5 * Years, index).withTerminationDate(Date(18, September, 2015) + days)));
        }
    }
    const auto index = ext::make_shared<IborIndex>("Test", 6 * Months, 2, EURCurrency(), TARGET(), ModifiedFollowing,
                                                   false, Actual360(), curve);
    out.addCase("fixed tenor of no length", json::object(),
                described(MakeVanillaSwap(5 * Years, index).withFixedLegTenor(0 * Months)));
    out.addCase("both dates and days", json::object(),
                described(MakeVanillaSwap(5 * Years, index).withSettlementDays(2).withEffectiveDate(today)));
    out.addCase("end of month", json::object(),
                described(MakeVanillaSwap(13 * Months, index)
                              .withEffectiveDate(Date(29, February, 2016))
                              .withMaturityEndOfMonth()));
    out.addCase("end of month in weeks", json::object(),
                described(MakeVanillaSwap(52 * Weeks, index)
                              .withEffectiveDate(Date(29, February, 2016))
                              .withMaturityEndOfMonth()));
    out.addCase("no curve", json::object(),
                described(MakeVanillaSwap(5 * Years, ext::make_shared<IborIndex>("Test", 6 * Months, 2, EURCurrency(),
                                                                                 TARGET(), ModifiedFollowing, false,
                                                                                 Actual360()))));
    out.write();
    return 0;
}
