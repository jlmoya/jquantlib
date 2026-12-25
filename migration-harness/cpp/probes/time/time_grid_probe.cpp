// migration-harness/cpp/probes/time/time_grid_probe.cpp
// Time grids from mandatory times, with and without additional steps: the grid, its steps, and the lookup of times.

#include <ql/version.hpp>
#include <functional>
#include <ql/timegrid.hpp>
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

    json describe(const TimeGrid& g) {
        json steps = json::array(), times = json::array(), lookups = json::array();
        for (Size i = 0; i < g.size(); ++i)
            times.push_back(g[i]);
        for (Size i = 0; i + 1 < g.size(); ++i)
            steps.push_back(g.dt(i));
        for (const Time t : {-0.1, 0.0, 0.05, 0.1, 0.1 + 1.0e-16, 0.55, 1.0, 1.9, 2.0, 2.5})
            lookups.push_back({{"t", t},
                               {"index", get([&] { return g.index(t); })},
                               {"closestIndex", g.closestIndex(t)},
                               {"closestTime", g.closestTime(t)}});
        return {{"times", times}, {"dt", steps}, {"mandatoryTimes", g.mandatoryTimes()}, {"lookups", lookups},
                {"front", g.front()}, {"back", g.back()}};
    }
}

int main() {
    ReferenceWriter out("time/time_grid", QL_VERSION, "time_grid_probe");
    const std::vector<std::vector<Time>> times = {
        {}, {0.0}, {1.0}, {-0.5, 1.0}, {0.1, 1.0}, {1.0, 0.1}, {0.0, 0.1, 1.0, 2.0}, {2.0, 0.5, 1.0, 0.5, 1.0},
        {1.0, 1.0 + 2.0e-15, 1.0 + 4.0e-15, 1.0 + 6.0e-15, 1.0 + 8.0e-15, 1.0 + 1.0e-14, 1.0 + 1.2e-14, 2.0},
        {0.0, 0.0}, {0.3, 0.7, 2.0}};
    for (Size n = 0; n < times.size(); ++n) {
        const std::vector<Time>& t = times[n];
        json e = {{"mandatory", get([&] { return describe(TimeGrid(t.begin(), t.end())); })}};
        // without steps the smallest difference is the step: too many of them for the times that are nearly equal
        for (const Size steps : t.size() > 5 ? std::vector<Size>{1, 2, 7, 10} : std::vector<Size>{0, 1, 2, 7, 10})
            e["steps " + std::to_string(steps)] = get([&] { return describe(TimeGrid(t.begin(), t.end(), steps)); });
        out.addCase("times " + std::to_string(n), {{"times", t}}, e);
    }
    for (const Time end : {-1.0, 0.0, 2.0})
        for (const Size steps : {1, 3})
            out.addCase("end " + std::to_string((int)end) + " in " + std::to_string(steps),
                        {{"end", end}, {"steps", steps}}, get([&] { return describe(TimeGrid(end, steps)); }));
    out.write();
    return 0;
}
