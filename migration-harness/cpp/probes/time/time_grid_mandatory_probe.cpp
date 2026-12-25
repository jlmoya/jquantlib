// migration-harness/cpp/probes/time/time_grid_mandatory_probe.cpp
//
// Time grids through mandatory points, with and without additional steps.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/errors.hpp>
#include <ql/timegrid.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("time/time_grid_mandatory", QL_VERSION, "time_grid_mandatory_probe");

    const std::vector<std::vector<Time> > points = {
        {0.25, 1.0, 2.0},       // the first point is closer to zero than the others are to each other
        {1.5, 1.75, 2.0},       // the first point is further from zero
        {1.5},
        {2.0, 0.5, 0.5, 1.0},   // unsorted and repeated
        {1.0, 1.0 + 4.0e-16, 2.0, 2.0 + 5.0e-16},
        {0.0, 0.3, 1.0},
        {0.0}};
    json cases = json::array();
    for (const auto& p : points) {
        json automatic;
        try {
            const TimeGrid grid(p.begin(), p.end(), 0);
            automatic = std::vector<Time>(grid.begin(), grid.end());
        } catch (Error&) {
            automatic = nullptr;
        }
        const TimeGrid mandatory(p.begin(), p.end());
        const TimeGrid five(p.begin(), p.end(), 5);
        cases.push_back({{"points", p},
                         {"automatic", automatic},
                         {"mandatory", std::vector<Time>(mandatory.begin(), mandatory.end())},
                         {"mandatoryTimes", mandatory.mandatoryTimes()},
                         {"fiveSteps", std::vector<Time>(five.begin(), five.end())}});
    }
    out.addCase("mandatoryPoints", json::object(), cases);
    out.write();
    return 0;
}
