// migration-harness/cpp/probes/instruments/swap_legs_probe.cpp
// What a swap says about its legs, the checks of their number, and deep updates while notifications are off.

#include <ql/version.hpp>
#include <functional>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/instruments/compositeinstrument.hpp>
#include <ql/instruments/swap.hpp>
#include <ql/patterns/observable.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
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

    struct Flow : public SimpleCashFlow {
        Flow(Real amount, const Date& date) : SimpleCashFlow(amount, date) {}
        void deepUpdate() override { ++deepUpdates; }
        int deepUpdates = 0;
    };
}

int main() {
    ReferenceWriter out("instruments/swap_legs", QL_VERSION, "swap_legs_probe");
    const Date today(15, May, 2026);
    Settings::instance().evaluationDate() = today;
    RelinkableHandle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));

    const auto flow = ext::make_shared<Flow>(70.0, Date(15, November, 2026));
    std::vector<Leg> legs(3);
    legs[0] = {flow, ext::make_shared<SimpleCashFlow>(30.0, Date(15, May, 2027))};
    legs[1] = {ext::make_shared<SimpleCashFlow>(80.0, Date(1, June, 2026))};
    legs[2] = {ext::make_shared<SimpleCashFlow>(40.0, Date(15, November, 2027))};
    const auto swap = ext::make_shared<Swap>(legs, std::vector<bool>{true, false, true});
    swap->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(curve));
    CompositeInstrument composite;
    composite.add(swap, 2.0);

    // the swap has its own list of legs
    legs[1].clear();
    json sizes = json::array(), payer = json::array(), legNPV = json::array();
    for (const Leg& leg : swap->legs())
        sizes.push_back(leg.size());
    for (Size j = 0; j < 4; ++j) {
        payer.push_back(get([&] { return swap->payer(j); }));
        legNPV.push_back(get([&] { return swap->legNPV(j); }));
    }
    const Swap two(swap->legs()[0], swap->legs()[1]);
    out.addCase("legs", json::object(),
                {{"numberOfLegs", swap->numberOfLegs()},
                 {"sizes", sizes},
                 {"payer", payer},
                 {"legNPV", legNPV},
                 {"twoLegs", two.numberOfLegs()},
                 {"twoLegsPayer", {two.payer(0), two.payer(1)}},
                 {"fewerPayers", get([&] { return Swap(swap->legs(), {true, false}).numberOfLegs(); })},
                 {"morePayers", get([&] { return Swap(swap->legs(), {true, false, true, false}).numberOfLegs(); })},
                 {"startDateWithoutLegs",
                  get([&] { return Swap(std::vector<Leg>(), {}).startDate().serialNumber(); })}});

    json steps = json::array();
    const auto step = [&](const std::string& name) {
        steps.push_back({{"step", name},
                         {"swap", swap->NPV()},
                         {"composite", composite.NPV()},
                         {"deepUpdates", flow->deepUpdates}});
    };
    step("first");
    ObservableSettings::instance().disableUpdates(false);
    curve.linkTo(ext::make_shared<FlatForward>(today, 0.05, Actual365Fixed()));
    step("new curve");
    composite.update();
    step("composite updated");
    composite.deepUpdate();
    step("composite deeply updated");
    curve.linkTo(ext::make_shared<FlatForward>(today, 0.01, Actual365Fixed()));
    step("another curve");
    swap->deepUpdate();
    step("swap deeply updated");
    ObservableSettings::instance().enableUpdates();
    out.addCase("deepUpdate", json::object(), steps);
    out.write();
    return 0;
}
