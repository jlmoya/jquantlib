// migration-harness/cpp/probes/time/time_default_arguments_probe.cpp
// What C++ takes for the arguments that a caller leaves out. The names of the results end with the number of arguments given.

#include <ql/version.hpp>
#include <ql/settings.hpp>
#include <ql/time/asx.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/ecb.hpp>
#include <ql/time/schedule.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json dates(const std::vector<Date>& ds) {
        json j = json::array();
        for (const auto& d : ds) j.push_back(d.serialNumber());
        return j;
    }
    json state(const Schedule& s) {
        return {s.hasTerminationDateBusinessDayConvention(), s.hasTenor(), s.hasRule(), s.hasEndOfMonth(), s.hasIsRegular()};
    }
}

int main() {
    ReferenceWriter out("time/time_default_arguments", QL_VERSION, "time_default_arguments_probe");
    Settings::instance().evaluationDate() = Date(15, September, 2025);
    json j;
    const std::vector<Date> ds{Date(1, March, 2025), Date(1, September, 2025), Date(1, March, 2026)};
    j["Schedule/4"] = state(Schedule(ds, TARGET(), Following, Preceding));
    j["Schedule/5"] = state(Schedule(ds, TARGET(), Following, Preceding, 6 * Months));
    j["Schedule/6"] = state(Schedule(ds, TARGET(), Following, Preceding, 6 * Months, DateGeneration::Forward));
    j["Schedule/7"] = state(Schedule(ds, TARGET(), Following, Preceding, 6 * Months, DateGeneration::Forward, true));
    j["Schedule/9"] = dates(Schedule(Date(20, January, 2025), Date(5, June, 2026), 6 * Months, TARGET(), Following, Following,
                                     DateGeneration::Forward, false, Date(10, March, 2025)).dates());
    const Date from(20, December, 2025), to(5, January, 2026);
    j["Calendar::holidayList/2"] = dates(TARGET().holidayList(from, to));
    // both ends are business days
    const Date first(22, December, 2025), last(5, January, 2026);
    j["Calendar::businessDaysBetween/3"] = {TARGET().businessDaysBetween(first, last, true), TARGET().businessDaysBetween(first, last, false)};
    // Friday 30 January 2026 is the end of the month for the calendar
    j["Calendar::advance/4"] = TARGET().advance(Date(30, January, 2026), 1, Months, Preceding).serialNumber();
    j["ASX::nextDate/1"] = ASX::nextDate("Z5").serialNumber();
    j["ASX::nextCode/1"] = ASX::nextCode("Z5");
    j["ASX::nextCode/2"] = ASX::nextCode("Z5", false);
    j["ECB::nextDates/1"] = dates(ECB::nextDates("DEC23"));
    out.addCase("time", json::object(), j);
    out.write();
    return 0;
}
