// migration-harness/cpp/probes/pricingengines/forward/variance_swap_notifications_probe.cpp
// The engines for variance swaps do not listen to their process: what a swap hears of a change of the market, which
// price it gives then, and after which calls it gives the new one.

#include <ql/version.hpp>
#include <ql/instruments/varianceswap.hpp>
#include <ql/pricingengines/forward/mcvarianceswapengine.hpp>
#include <ql/pricingengines/forward/replicatingvarianceswapengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    struct Listener : public Observer {
        int told = 0;
        void update() override { ++told; }
    };
}

int main() {
    ReferenceWriter out("pricingengines/forward/variance_swap_notifications", QL_VERSION,
                        "variance_swap_notifications_probe");
    const Date today(16, September, 2015);

    for (const std::string& kind : {"replicating", "monte carlo"}) {
        Settings::instance().evaluationDate() = today;
        const auto spot = ext::make_shared<SimpleQuote>(100.0);
        const auto rate = ext::make_shared<SimpleQuote>(0.05);
        const auto volatility = ext::make_shared<SimpleQuote>(0.2);
        // the volatility and the curves move with the evaluation date
        const auto process = ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(spot),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(0, NullCalendar(), 0.0, Actual365Fixed())),
            Handle<YieldTermStructure>(
                ext::make_shared<FlatForward>(0, NullCalendar(), Handle<Quote>(rate), Actual365Fixed())),
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(
                0, NullCalendar(), Handle<Quote>(volatility), Actual365Fixed())));
        const auto engine = [&]() -> ext::shared_ptr<PricingEngine> {
            if (kind == "replicating")
                return ext::make_shared<ReplicatingVarianceSwapEngine>(
                    process, 5.0, std::vector<Real>{100.0, 105.0, 110.0, 115.0, 120.0, 125.0, 130.0, 135.0},
                    std::vector<Real>{50.0, 55.0, 60.0, 65.0, 70.0, 75.0, 80.0, 85.0, 90.0, 95.0, 100.0});
            return MakeMCVarianceSwapEngine<PseudoRandom>(process).withStepsPerYear(50).withSamples(15).withSeed(42);
        };
        VarianceSwap swap(Position::Long, 0.03, 1000.0, today, today + 180);
        swap.setPricingEngine(engine());
        const auto listener = ext::make_shared<Listener>();
        listener->registerWith(ext::shared_ptr<Observable>(&swap, [](Observable*) {}));

        json steps = json::array();
        const auto step = [&](const std::string& what, const std::function<void()>& change) {
            listener->told = 0;
            change();
            json s{{"what", what}, {"told", listener->told}};
            s["NPV"] = swap.NPV();
            s["variance"] = swap.variance();
            steps.push_back(s);
        };
        step("start", [] {});
        step("volatility", [&] { volatility->setValue(0.3); });
        step("recalculate", [&] { swap.recalculate(); });
        step("rate", [&] { rate->setValue(0.08); });
        step("new engine", [&] { swap.setPricingEngine(engine()); });
        step("spot", [&] { spot->setValue(104.0); });
        step("update of the swap", [&] { swap.update(); });
        step("volatility again", [&] { volatility->setValue(0.25); });
        step("evaluation date", [&] { Settings::instance().evaluationDate() = today + 30; });
        out.addCase(kind, json::object(), steps);
    }
    out.write();
    return 0;
}
