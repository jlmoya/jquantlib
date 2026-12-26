#include <ql/version.hpp>
#include <ql/models/shortrate/onefactormodels/blackkarasinski.hpp>
#include <ql/termstructures/yield/discountcurve.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/timegrid.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("model/shortrate/blackkarasinski_dynamics", QL_VERSION, "blackkarasinski_dynamics_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto curve = ext::make_shared<DiscountCurve>(
        std::vector<Date>{today, today + 730, today + 1825}, std::vector<DiscountFactor>{1., 0.94, 0.8},
        Actual365Fixed());
    const BlackKarasinski model(Handle<YieldTermStructure>(curve), 0.1, 0.1);
    const auto dynamics = model.dynamics();
    const TimeGrid grid(curve->maxTime(), 50);
    json rates = json::array(), states = json::array();
    for (Size i = 0; i + 1 < grid.size(); ++i) {
        rates.push_back(dynamics->shortRate(grid[i], 0.125));
        states.push_back(dynamics->variable(grid[i], 0.045));
    }
    out.addCase("short rates", json::object(), rates);
    out.addCase("states", json::object(), states);
    model.tree(TimeGrid(1., 4));
    out.addCase("refit", json::object(), dynamics->shortRate(0.25, 0.125));
    try {
        out.addCase("old grid", json::object(), dynamics->shortRate(grid[1], 0.125));
    } catch (const std::exception& e) {
        out.addCase("old grid", json::object(), e.what());
    }
    out.write();
}
