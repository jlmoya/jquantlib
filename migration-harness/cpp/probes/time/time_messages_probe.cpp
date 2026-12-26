// migration-harness/cpp/probes/time/time_messages_probe.cpp
// What the classes of dates refuse, periods read from text, and Actual/Actual (ISMA) on schedules whose first and last
// periods are irregular.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/settings.hpp>
#include <ql/time/asx.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/time/ecb.hpp>
#include <ql/time/imm.hpp>
#include <ql/time/schedule.hpp>
#include <ql/timegrid.hpp>
#include <ql/timeseries.hpp>
#include <ql/utilities/dataformatters.hpp>
#include <ql/utilities/dataparsers.hpp>
#include <functional>
#include <sstream>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    json dates(const std::vector<Date>& v) {
        json a = json::array();
        for (const Date& d : v)
            a.push_back(d.serialNumber());
        return a;
    }

}

int main() {
    ReferenceWriter out("time/time_messages", QL_VERSION, "time_messages_probe");
    const Date today(16, September, 2015), later(16, September, 2016);
    Settings::instance().evaluationDate() = today;

    Calendar none;
    const DayCounter noCounter;
    out.addCase("empty", json::object(),
                {{"calendar, name", error([&] { none.name(); })},
                 {"calendar, business day", error([&] { none.isBusinessDay(today); })},
                 {"calendar, weekend", error([&] { none.isWeekend(Monday); })},
                 {"calendar, add", error([&] { none.addHoliday(today); })},
                 {"calendar, remove", error([&] { none.removeHoliday(today); })},
                 {"calendar, added", error([&] { none.addedHolidays(); })},
                 {"calendar, removed", error([&] { none.removedHolidays(); })},
                 {"calendar, adjust", error([&] { none.adjust(today); })},
                 {"calendar, unadjusted", error([&] { none.adjust(today, Unadjusted); })},
                 {"calendar, no date", error([&] { none.advance(Date(), 1, Days); })},
                 {"day counter, name", error([&] { noCounter.name(); })},
                 {"day counter, days", error([&] { noCounter.dayCount(today, later); })},
                 {"day counter, fraction", error([&] { noCounter.yearFraction(today, later); })},
                 {"schedule, start", error([&] { Schedule().startDate(); })},
                 {"schedule, end", error([&] { Schedule().endDate(); })},
                 {"schedule, front", error([&] { Schedule().front(); })},
                 {"schedule, back", error([&] { Schedule().back(); })},
                 {"schedule, tenor", error([&] { Schedule().tenor(); })},
                 {"time series, first", error([&] { TimeSeries<Real>().firstDate(); })},
                 {"time series, last", error([&] { TimeSeries<Real>().lastDate(); })}});
    out.addCase("equal", json::object(),
                {{"no counters", noCounter == DayCounter()},
                 {"one counter", noCounter == DayCounter(ActualActual(ActualActual::ISDA))},
                 {"counter and none", DayCounter(ActualActual(ActualActual::ISDA)) == noCounter},
                 {"no calendars", none == Calendar()},
                 {"one calendar", none == Calendar(TARGET())}});
    const Date saturday(19, September, 2015), monday(21, September, 2015);
    out.addCase("days", json::object(),
                {{"backwards", dates(TARGET().holidayList(monday, saturday, true))},
                 {"one day", dates(TARGET().holidayList(saturday, saturday, true))},
                 {"no weekends", dates(TARGET().holidayList(saturday, monday, false))},
                 {"business days", dates(TARGET().businessDayList(saturday, monday))}});

    out.addCase("codes", json::object(),
                {{"IMM, no date", error([&] { IMM::code(today + 1); })},
                 {"IMM, no code", error([&] { IMM::date("A5"); })},
                 {"IMM, no digit", error([&] { IMM::nextDate("UU"); })},
                 {"ASX, no date", error([&] { ASX::code(today); })},
                 {"ASX, no code", error([&] { ASX::date("A5"); })},
                 {"ECB, no date", error([&] { ECB::code(today); })},
                 {"ECB, no code", error([&] { ECB::date("ABC15"); })},
                 {"ECB, no next code", error([&] { ECB::nextCode("MAR1"); })},
                 {"ECB, too late", error([&] { ECB::nextDate(Date(1, January, 2199)); })},
                 {"IMM, lower case", IMM::date("u6").serialNumber()},
                 {"ASX, lower case", ASX::date("u6").serialNumber()},
                 {"ECB, lower case", ECB::date("dec16").serialNumber()},
                 {"IMM, next", IMM::nextCode(std::string("Z9"), true, today)},
                 {"ECB, next", ECB::nextCode("Dec99")}});

    json periods = json::array();
    for (const std::string& s : {"3M", "10d", "-2w", "+6m", "1Y6M", "1y6M3m", "2W3D", " 5 Y", "12M", "1.5Y", "0D3M", "1Y2W",
                                 "3", "", "10", "1Y6", "YY", "1YD", "xY", "-Y", "99999999999D", "3M ", "3X",
                                 // what it refuses, and odd texts that it accepts
                                 "M", "5", "DD", "12", "123", "x1", "1Y6M3", "1Mx", "xM", "xDM", "+M", "-D", "1+M",
                                 "--1M", "+-1M", "YM", "1YM", "1DD", "1.5M", "1 M", " 1M", "1M ", "x12Y", "1x2Y",
                                 "1_0D", "3-5W", "0Y", "0D0M", "007D", "1Y1D", "1M1W", "0Y1W", "1y-6m", "2147483647D",
                                 "2147483648D", "-2147483648D", "99999999999999999999Y",
                                 "1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D",
                                 "1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D1D10D",
                                 "00000000000000000000000000000000000000000000000001",
                                 "000000000000000000000000000000000000000000000000001"}) {
        json e = {{"text", s}};
        try {
            const Period p = PeriodParser::parse(s);
            std::ostringstream units;
            units << p.units();
            e["length"] = p.length();
            e["units"] = units.str();
        } catch (const std::exception& x) {
            e["error"] = x.what();
        }
        periods.push_back(e);
    }
    out.addCase("periods", json::object(), periods);
    out.addCase("conversions", json::object(),
                {{"days to years", error([&] { years(3 * Days); })},
                 {"weeks to years", error([&] { years(3 * Weeks); })},
                 {"days to months", error([&] { months(3 * Days); })},
                 {"weeks to months", error([&] { months(3 * Weeks); })},
                 {"months to weeks", error([&] { weeks(3 * Months); })},
                 {"years to weeks", error([&] { weeks(3 * Years); })},
                 {"months to days", error([&] { days(3 * Months); })},
                 {"years to days", error([&] { days(3 * Years); })},
                 {"sum", error([&] { Period(1, Years) + Period(1, Weeks); })},
                 {"ratio", error([&] { Period(1, Months) / 2; })},
                 {"by zero", error([&] { Period(1, Months) / 0; })},
                 {"comparison", error([&] { (void)(Period(1, Months) < Period(30, Days)); })},
                 {"ISO", error([&] { DateParser::parseISO("2015/09/16"); })},
                 {"ISO, month", error([&] { DateParser::parseISO("2015-13-16"); })}});

    out.addCase("dates", json::object(),
                {{"early year", error([&] { Date(1, January, 1900); })},
                 {"late year", error([&] { Date(1, January, 2200); })},
                 {"month", error([&] { Date(1, Month(13), 2015); })},
                 {"day", error([&] { Date(31, September, 2015); })},
                 {"no day", error([&] { Date(0, February, 2016); })},
                 {"serial number", error([&] { Date(366); })},
                 {"days after", error([&] { Date(31, December, 2199) + 1; })},
                 {"weeks after", error([&] { Date(31, December, 2199) + 2 * Weeks; })},
                 {"months after", error([&] { Date(31, December, 2199) + 1 * Months; })},
                 {"years after", error([&] { Date(31, December, 2199) + 1 * Years; })},
                 {"days before", error([&] { Date(1, January, 1901) - 1; })},
                 {"months before", error([&] { Date(1, January, 1901) - 1 * Months; })},
                 {"years before", error([&] { Date(1, January, 1901) - 2 * Years; })},
                 {"no date", error([&] { Date() + 10; })},
                 {"zeroth", error([&] { Date::nthWeekday(0, Friday, September, 2015); })},
                 {"sixth", error([&] { Date::nthWeekday(6, Friday, September, 2015); })},
                 {"fifth", error([&] { Date::nthWeekday(5, Friday, September, 2015); })}});

    // a long first coupon and a short or long last one: the replaced date is not the last one of the list
    json isma = json::array();
    const ActualActual plain(ActualActual::ISMA);
    for (const Date& first : {Date(), Date(15, November, 2015), Date(15, February, 2016)})
        for (const Date& last : {Date(), Date(15, May, 2017), Date(15, August, 2017)}) {
            const Schedule schedule = MakeSchedule()
                                          .from(Date(5, July, 2015))
                                          .to(Date(5, October, 2017))
                                          .withTenor(3 * Months)
                                          .withCalendar(TARGET())
                                          .withConvention(Unadjusted)
                                          .withFirstDate(first)
                                          .withNextToLastDate(last)
                                          .forwards();
            const ActualActual dc(ActualActual::ISMA, schedule);
            json rows = json::array();
            for (Size i = 1; i < schedule.size(); ++i) {
                const Date a = schedule[i - 1], b = schedule[i];
                json row = {{"from", a.serialNumber()}, {"to", b.serialNumber()}};
                try {
                    row["fraction"] = dc.yearFraction(a, b);
                    row["half"] = dc.yearFraction(a, a + (b - a) / 2);
                } catch (const std::exception& e) {
                    row["error"] = e.what();
                }
                rows.push_back(row);
            }
            isma.push_back({{"dates", dates(schedule.dates())},
                            {"regular", [&] {
                                 json r = json::array();
                                 for (const bool x : schedule.isRegular())
                                     r.push_back(x);
                                 return r;
                             }()},
                            {"rows", rows},
                            {"before", error([&] { dc.yearFraction(Date(5, January, 2010), today); })}});
        }
    out.addCase("isma", json::object(), isma);
    out.addCase("isma without schedule", json::object(),
                {{"no reference period", error([&] { plain.yearFraction(today, later, later, today); })},
                 {"late reference period",
                  error([&] { plain.yearFraction(today, later, today + 10, today + 100); })}});
    out.write();
    return 0;
}
