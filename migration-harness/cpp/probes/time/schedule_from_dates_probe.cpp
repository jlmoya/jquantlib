// migration-harness/cpp/probes/time/schedule_from_dates_probe.cpp
// Schedules built from given dates: which of the optional data they have, and what truncation does to them.

#include <ql/version.hpp>
#include <functional>
#include <ql/settings.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/schedule.hpp>
#include <sstream>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json get(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception&) {
            return "error";
        }
    }

    template <class T>
    std::string text(const T& t) {
        std::ostringstream s;
        s << t;
        return s.str();
    }

    json describe(const Schedule& s) {
        json dates = json::array();
        for (const Date& d : s.dates())
            dates.push_back(d.serialNumber());
        json regular = get([&] {
            json r = json::array();
            for (const bool b : s.isRegular())
                r.push_back(b);
            return r;
        });
        return {{"dates", dates},
                {"isRegular", regular},
                {"hasIsRegular", s.hasIsRegular()},
                {"isRegular1", get([&] { return s.isRegular(1); })},
                {"isRegular9", get([&] { return s.isRegular(9); })},
                {"hasTenor", s.hasTenor()},
                {"tenor", get([&] { return text(s.tenor()); })},
                {"hasRule", s.hasRule()},
                {"rule", get([&] { return text(s.rule()); })},
                {"hasEndOfMonth", s.hasEndOfMonth()},
                {"endOfMonth", get([&] { return s.endOfMonth(); })},
                {"hasTermination", s.hasTerminationDateBusinessDayConvention()},
                {"termination", get([&] { return text(s.terminationDateBusinessDayConvention()); })},
                {"convention", text(s.businessDayConvention())},
                {"calendar", s.calendar().name()},
                {"startDate", get([&] { return s.startDate().serialNumber(); })},
                {"endDate", get([&] { return s.endDate().serialNumber(); })},
                {"previousDate", s.previousDate(Date()).serialNumber()},
                {"nextDate", s.nextDate(Date()).serialNumber()}};
    }
}

int main() {
    ReferenceWriter out("time/schedule_from_dates", QL_VERSION, "schedule_from_dates_probe");
    Settings::instance().evaluationDate() = Date(10, August, 2026);
    const std::vector<Date> dates{Date(30, April, 2026), Date(29, May, 2026), Date(31, July, 2026),
                                  Date(31, August, 2026), Date(30, September, 2026)};
    out.addCase("dates only", json::object(), describe(Schedule(dates)));
    out.addCase("no dates", json::object(), describe(Schedule(std::vector<Date>())));
    out.addCase("convention", json::object(), describe(Schedule(dates, TARGET(), Following)));

    const std::vector<std::pair<std::string, ext::optional<Period>>> tenors{
        {"none", ext::nullopt}, {"1M", Period(1, Months)}, {"1Y", Period(1, Years)}, {"4W", Period(4, Weeks)},
        {"30D", Period(30, Days)}, {"0M", Period(0, Months)}};
    const std::vector<std::pair<std::string, std::vector<bool>>> regulars{
        {"none", {}}, {"four", {false, true, true, true}}, {"three", {true, true, true}}};
    for (const auto& tenor : tenors)
        for (const auto& regular : regulars)
            for (const int endOfMonth : {-1, 0, 1}) {
                const auto make = [&] {
                    return Schedule(dates, TARGET(), ModifiedFollowing,
                                    endOfMonth == 0 ? ext::optional<BusinessDayConvention>(Unadjusted) : ext::nullopt,
                                    tenor.second,
                                    endOfMonth == 1 ? ext::optional<DateGeneration::Rule>(DateGeneration::Backward)
                                                    : ext::nullopt,
                                    endOfMonth < 0 ? ext::optional<bool>() : ext::optional<bool>(endOfMonth == 1),
                                    regular.second);
                };
                json e = get([&] { return describe(make()); });
                if (e != "error") {
                    e = {{"whole", e}};
                    for (const Date& d : {Date(31, July, 2026), Date(15, August, 2026)}) {
                        const std::string s = std::to_string(d.serialNumber());
                        e["until/" + s] = describe(make().until(d));
                        e["after/" + s] = describe(make().after(d));
                    }
                }
                out.addCase(tenor.first + "/" + regular.first + "/" + std::to_string(endOfMonth),
                            json{{"tenor", tenor.first}, {"regular", regular.second}, {"endOfMonth", endOfMonth}}, e);
            }
    out.write();
}
