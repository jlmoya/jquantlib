// migration-harness/cpp/probes/processes/hybrid_process_refusals_probe.cpp
// What the Heston and Hull-White process and its Monte Carlo engine accept, and what they say when they refuse.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/vanilla/mchestonhullwhiteengine.hpp>
#include <ql/processes/hybridhestonhullwhiteprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("processes/hybrid_process_refusals", QL_VERSION, "hybrid_process_refusals_probe");
    const Date today(16, September, 2015);

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    typedef ext::shared_ptr<HybridHestonHullWhiteProcess> Process;
    typedef MCHestonHullWhiteEngine<PseudoRandom> Engine;
}

int main() {
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<YieldTermStructure> flat(ext::make_shared<FlatForward>(today, 0.03, dc));
    const Handle<YieldTermStructure> twoYears(ext::make_shared<ZeroCurve>(
        std::vector<Date>{today, today + 730}, std::vector<Rate>{0.02, 0.03}, dc));
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));

    const auto heston = [&](const Handle<YieldTermStructure>& r, Real rho) {
        return ext::make_shared<HestonProcess>(r, flat, spot, 0.04, 1.5, 0.06, 0.5, rho);
    };
    const auto hullWhite = [&](const Handle<YieldTermStructure>& r, Real sigma, Time T) {
        const auto p = ext::make_shared<HullWhiteForwardProcess>(r, 0.05, sigma);
        p->setForwardMeasureTime(T);
        return p;
    };
    const auto make = [](const ext::shared_ptr<HestonProcess>& h, const ext::shared_ptr<HullWhiteForwardProcess>& w,
                         Real corr) { return ext::make_shared<HybridHestonHullWhiteProcess>(h, w, corr); };

    refused("process, no Heston process", [&] { make(nullptr, hullWhite(flat, 0.01, 2.0), 0.1); });
    refused("process, no Hull-White process", [&] { make(heston(flat, -0.5), nullptr, 0.1); });
    refused("process, neither", [&] { make(nullptr, nullptr, 0.1); });
    refused("process, correlations", [&] { make(heston(flat, -0.7), hullWhite(flat, 0.01, 2.0), 0.8); });
    refused("process, correlation of the Heston process",
            [&] { make(heston(flat, -1.2), hullWhite(flat, 0.01, 2.0), 0.0); });
    refused("process, correlation is not a number",
            [&] { make(heston(flat, -0.7), hullWhite(flat, 0.01, 2.0), std::nan("")); });
    refused("process, full correlations", [&] { make(heston(flat, 0.0), hullWhite(flat, 0.01, 2.0), 1.0); });
    refused("process, no volatility", [&] { make(heston(flat, -0.5), hullWhite(flat, 0.0, 2.0), 0.1); });
    refused("process, negative volatility", [&] { make(heston(flat, -0.5), hullWhite(flat, -0.01, 2.0), 0.1); });
    refused("process, time beyond the curve", [&] { make(heston(twoYears, -0.5), hullWhite(flat, 0.01, 3.0), 0.1); });
    refused("process, time beyond the curve and correlations",
            [&] { make(heston(twoYears, -0.7), hullWhite(flat, 0.01, 3.0), 0.8); });
    refused("process, negative time and no volatility",
            [&] { make(heston(flat, -0.5), hullWhite(flat, 0.0, -1.0), 0.1); });

    const Process process = make(heston(flat, -0.5), hullWhite(flat, 0.01, 1.0), 0.1);
    const Size none = Null<Size>();
    const auto price = [&](const Process& p, bool control, const ext::shared_ptr<Exercise>& exercise, Size samples,
                           Real tolerance) {
        VanillaOption option(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0), exercise);
        option.setPricingEngine(ext::make_shared<Engine>(p, 2, none, false, control, samples, tolerance, none, 42));
        option.NPV();
    };
    const auto european = ext::make_shared<EuropeanExercise>(today + 365);
    const auto american = ext::make_shared<AmericanExercise>(today, today + 365);

    refused("engine, no process", [&] { Engine(nullptr, 2, none, false, false, 100, Null<Real>(), none, 42); });
    refused("engine, no steps", [&] { Engine(process, none, none, false, false, 100, Null<Real>(), none, 42); });
    refused("engine, no process and no steps",
            [&] { Engine(nullptr, none, none, false, false, 100, Null<Real>(), none, 42); });
    refused("engine, both steps", [&] { Engine(process, 2, 2, false, false, 100, Null<Real>(), none, 42); });
    refused("engine, zero steps", [&] { Engine(process, 0, none, false, false, 100, Null<Real>(), none, 42); });
    refused("engine, zero steps per year",
            [&] { Engine(process, none, 0, false, false, 100, Null<Real>(), none, 42); });
    refused("price, no process", [&] { price(nullptr, false, european, 100, Null<Real>()); });
    refused("price, no process, control variate", [&] { price(nullptr, true, european, 100, Null<Real>()); });
    refused("price, no process and no samples", [&] { price(nullptr, false, european, none, Null<Real>()); });
    refused("price, no samples", [&] { price(process, false, european, none, Null<Real>()); });
    refused("price, no samples, control variate", [&] { price(process, true, european, none, Null<Real>()); });
    refused("price, American", [&] { price(process, false, american, 100, Null<Real>()); });
    refused("price, American, control variate", [&] { price(process, true, american, 100, Null<Real>()); });
    refused("price", [&] { price(process, false, european, 100, Null<Real>()); });

    typedef MakeMCHestonHullWhiteEngine<PseudoRandom> Make;
    refused("builder, no process", [&] { Make(nullptr); });
    refused("builder, no process, engine",
            [&] { ext::shared_ptr<PricingEngine> e = Make(nullptr).withSteps(2).withSamples(100); });
    refused("builder, no steps", [&] { ext::shared_ptr<PricingEngine> e = Make(process); });
    refused("builder, both steps",
            [&] { ext::shared_ptr<PricingEngine> e = Make(process).withSteps(2).withStepsPerYear(2); });
    refused("builder, zero steps", [&] { ext::shared_ptr<PricingEngine> e = Make(process).withSteps(0); });
    refused("builder, tolerance after samples", [&] { Make(process).withSamples(10).withAbsoluteTolerance(0.1); });
    refused("builder, samples after tolerance", [&] { Make(process).withAbsoluteTolerance(0.1).withSamples(10); });
    refused("builder, tolerance without error estimate",
            [&] { MakeMCHestonHullWhiteEngine<LowDiscrepancy>(process).withAbsoluteTolerance(0.1); });
    out.write();
    return 0;
}
