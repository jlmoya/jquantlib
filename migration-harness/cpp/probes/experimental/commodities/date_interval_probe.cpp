// migration-harness/cpp/probes/experimental/commodities/date_interval_probe.cpp
// Dates in a DateInterval with and without its ends, intersections, and how it is written.

#include <ql/version.hpp>
#include <ql/experimental/commodities/dateinterval.hpp>
#include <sstream>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    std::string text(const DateInterval& d) {
        std::ostringstream s;
        s << d;
        return s.str();
    }
}

int main() {
    ReferenceWriter out("experimental/commodities/date_interval", QL_VERSION, "date_interval_probe");
    const Date start(16, September, 2015), end(20, September, 2015);
    const DateInterval interval(start, end), day(start, start), nothing;

    json between = json::object();
    for (Integer i = -1; i <= 5; ++i) {
        const Date d = start + i;
        between[std::to_string(i)] = {interval.isDateBetween(d), interval.isDateBetween(d, true),
                                      interval.isDateBetween(d, false), interval.isDateBetween(d, true, true),
                                      interval.isDateBetween(d, true, false), interval.isDateBetween(d, false, true),
                                      interval.isDateBetween(d, false, false), day.isDateBetween(d),
                                      nothing.isDateBetween(d)};
    }
    between["null"] = {interval.isDateBetween(Date()), nothing.isDateBetween(Date()),
                       nothing.isDateBetween(Date(), false)};
    out.addCase("between", json::object(), between);

    json intersections = json::object();
    const std::vector<std::pair<Integer, Integer>> others = {{-9, -1}, {-9, 0}, {-9, 2}, {1, 2}, {3, 9}, {4, 9},
                                                             {5, 9},   {-9, 9}, {0, 4}};
    for (const auto& o : others) {
        const DateInterval other(start + o.first, start + o.second);
        const DateInterval both = interval.intersection(other);
        intersections[std::to_string(o.first) + " to " + std::to_string(o.second)] = {
            text(both), text(other.intersection(interval)), both == interval, both != interval, both == DateInterval()};
    }
    intersections["nothing"] = {text(interval.intersection(nothing)), text(nothing.intersection(nothing))};
    out.addCase("intersections", json::object(), intersections);

    json refused = json::object();
    const auto message = [&](const std::string& name, const Date& a, const Date& b) {
        try {
            refused[name] = text(DateInterval(a, b));
        } catch (const std::exception& e) {
            refused[name] = std::string("error: ") + e.what();
        }
    };
    message("same day", start, start);
    message("wrong order", end, start);
    message("no start", Date(), end);
    message("no end", start, Date());
    message("neither", Date(), Date());
    out.addCase("constructor", json::object(), refused);
    out.write();
    return 0;
}
