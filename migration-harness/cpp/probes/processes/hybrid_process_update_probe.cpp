// migration-harness/cpp/probes/processes/hybrid_process_update_probe.cpp
// The Heston and Hull-White process when its curve is replaced, and the arguments it refuses.

#include <ql/version.hpp>
#include <ql/patterns/observable.hpp>
#include <ql/processes/hybridhestonhullwhiteprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Counter : public Observer {
      public:
        int count = 0;
        void update() override { ++count; }
    };
}

int main() {
    ReferenceWriter out("processes/hybrid_process_update", QL_VERSION, "hybrid_process_update_probe");
    const Date today(15, January, 2026);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    RelinkableHandle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.05, dc));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.02, dc));
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));

    const auto make = [&](Real hestonRho, Real sigma, Real corr) {
        const auto heston = ext::make_shared<HestonProcess>(r, q, spot, 0.04, 1.5, 0.06, 0.5, hestonRho);
        const auto hullWhite = ext::make_shared<HullWhiteForwardProcess>(r, 0.05, sigma);
        hullWhite->setForwardMeasureTime(8.0);
        return ext::make_shared<HybridHestonHullWhiteProcess>(heston, hullWhite, corr);
    };
    json expected = json::object();
    const std::vector<std::vector<Real>> refused = {{-0.7, 0.02, 0.8}, {0.6, 0.02, 0.8}, {-0.7, 0.0, 0.3}};
    for (Size i = 0; i < refused.size(); ++i) {
        try {
            make(refused[i][0], refused[i][1], refused[i][2]);
            expected["arguments " + std::to_string(i)] = "accepted";
        } catch (const std::exception&) {
            expected["arguments " + std::to_string(i)] = "error";
        }
    }

    const auto process = make(-0.7, 0.02, 0.4);
    Counter counter;
    counter.registerWith(process);
    const Array x = {105.0, 0.05, 0.03}, dw = {0.3, -0.4, 0.8};
    const auto state = [&](const std::string& name) {
        const Array y = process->evolve(1.0, x, 0.25, dw);
        expected[name] = {process->numeraire(2.0, x), y[0], y[1], y[2], counter.count};
    };
    state("before");
    r.linkTo(ext::make_shared<FlatForward>(today, 0.03, dc));
    state("another curve");
    process->update();
    state("updated");
    out.addCase("update", json::object(), expected);
    out.write();
    return 0;
}
