// migration-harness/cpp/probes/instruments/cds_implied_todays_flows_probe.cpp
// CreditDefaultSwap::impliedHazardRate and conventionalSpread when the upfront is paid on the evaluation date: the
// engines they build leave it to the settings whether it still counts.

#include "../common.hpp"
#include <ql/instruments/creditdefaultswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/weekendsonly.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("instruments/cds_implied_todays_flows", QL_VERSION,
                                      "instruments/cds_implied_todays_flows_probe.cpp");
    const Date today(17, June, 2026);
    Settings::instance().evaluationDate() = today;
    const Schedule schedule(Date(20, March, 2026), Date(20, June, 2031), 3 * Months, WeekendsOnly(), Following,
                            Unadjusted, DateGeneration::CDS, false);
    const CreditDefaultSwap cds(Protection::Buyer, 10000000.0, 0.03, 0.01, schedule, Following, Actual360(), true,
                                true, today, today, ext::shared_ptr<Claim>(), Actual360(true));
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    for (const std::string name : {"defaults", "reference_date_events", "todays_cash_flows"}) {
        Settings::instance().includeReferenceDateEvents() = name == "reference_date_events";
        if (name == "todays_cash_flows")
            Settings::instance().includeTodaysCashFlows() = true;
        json expected;
        for (const auto model : {CreditDefaultSwap::Midpoint, CreditDefaultSwap::ISDA}) {
            const std::string suffix = model == CreditDefaultSwap::ISDA ? "_isda" : "_midpoint";
            expected["hazard" + suffix] = cds.impliedHazardRate(0.0, discount, Actual365Fixed(), 0.4, 1e-10, model);
            expected["spread" + suffix] = cds.conventionalSpread(0.4, discount, Actual365Fixed(), model);
        }
        out.addCase(name, json::object(), expected);
    }
    out.write();
    return 0;
}
