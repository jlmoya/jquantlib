// migration-harness/cpp/probes/pricingengines/quanto/quanto_results_probe.cpp
// Every result of the quanto and forward engines, given or refused.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/barrieroption/quantodoublebarrieroption.hpp>
#include <ql/instruments/quantobarrieroption.hpp>
#include <ql/instruments/quantoforwardvanillaoption.hpp>
#include <ql/instruments/quantovanillaoption.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/barrier/analyticbarrierengine.hpp>
#include <ql/pricingengines/barrier/analyticdoublebarrierengine.hpp>
#include <ql/pricingengines/forward/forwardengine.hpp>
#include <ql/pricingengines/forward/forwardperformanceengine.hpp>
#include <ql/pricingengines/quanto/quantoengine.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/pricingengines/vanilla/binomialengine.hpp>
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
    template <class F>
    json result(const F& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json results(const OneAssetOption& option) {
        json r;
        r["NPV"] = result([&] { return option.NPV(); });
        r["delta"] = result([&] { return option.delta(); });
        r["deltaForward"] = result([&] { return option.deltaForward(); });
        r["elasticity"] = result([&] { return option.elasticity(); });
        r["gamma"] = result([&] { return option.gamma(); });
        r["theta"] = result([&] { return option.theta(); });
        r["thetaPerDay"] = result([&] { return option.thetaPerDay(); });
        r["vega"] = result([&] { return option.vega(); });
        r["rho"] = result([&] { return option.rho(); });
        r["dividendRho"] = result([&] { return option.dividendRho(); });
        r["strikeSensitivity"] = result([&] { return option.strikeSensitivity(); });
        r["itmCashProbability"] = result([&] { return option.itmCashProbability(); });
        json names = json::array();
        try {
            for (const auto& entry : option.additionalResults())
                names.push_back(entry.first);
        } catch (const std::exception&) {
        }
        r["additional"] = names;
        return r;
    }

    template <class T>
    json quantoResults(const T& option) {
        json r = results(option);
        r["qvega"] = result([&] { return option.qvega(); });
        r["qrho"] = result([&] { return option.qrho(); });
        r["qlambda"] = result([&] { return option.qlambda(); });
        return r;
    }
}

int main() {
    ReferenceWriter out("pricingengines/quanto/quanto_results", QL_VERSION, "quanto_results_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto rate = [&](Rate r) { return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, dc)); };
    const auto vol = [&](Volatility v) {
        return Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), v, dc));
    };
    const auto spot = ext::make_shared<SimpleQuote>(100.0);
    const auto process =
        ext::make_shared<BlackScholesMertonProcess>(Handle<Quote>(spot), rate(0.04), rate(0.08), vol(0.2));
    const Handle<YieldTermStructure> foreign = rate(0.05);
    const Handle<BlackVolTermStructure> fxVol = vol(0.1);
    const Handle<Quote> correlation(ext::make_shared<SimpleQuote>(0.3));
    const auto exercise = ext::make_shared<EuropeanExercise>(today + 182);
    const Date reset = today + 60;

    for (const Option::Type type : {Option::Call, Option::Put}) {
        const std::string name = type == Option::Call ? "call" : "put";
        const auto payoff = ext::make_shared<PlainVanillaPayoff>(type, 102.0);
        {
            QuantoVanillaOption option(payoff, exercise);
            option.setPricingEngine(ext::make_shared<QuantoEngine<VanillaOption, AnalyticEuropeanEngine> >(
                process, foreign, fxVol, correlation));
            out.addCase("vanilla/" + name, json::object(), quantoResults(option));
        }
        {
            QuantoBarrierOption option(Barrier::DownOut, 85.0, 1.0, payoff, exercise);
            option.setPricingEngine(ext::make_shared<QuantoEngine<BarrierOption, AnalyticBarrierEngine> >(
                process, foreign, fxVol, correlation));
            out.addCase("barrier/" + name, json::object(), quantoResults(option));
        }
        {
            QuantoDoubleBarrierOption option(DoubleBarrier::KnockOut, 80.0, 130.0, 0.0, payoff, exercise);
            option.setPricingEngine(
                ext::make_shared<QuantoEngine<DoubleBarrierOption, AnalyticDoubleBarrierEngine> >(
                    process, foreign, fxVol, correlation));
            out.addCase("double barrier/" + name, json::object(), quantoResults(option));
        }
        {
            QuantoForwardVanillaOption option(1.05, reset, payoff, exercise);
            option.setPricingEngine(
                ext::make_shared<
                    QuantoEngine<ForwardVanillaOption, ForwardVanillaEngine<AnalyticEuropeanEngine> > >(
                    process, foreign, fxVol, correlation));
            out.addCase("forward/" + name, json::object(), quantoResults(option));
            option.setPricingEngine(
                ext::make_shared<
                    QuantoEngine<ForwardVanillaOption, ForwardPerformanceVanillaEngine<AnalyticEuropeanEngine> > >(
                    process, foreign, fxVol, correlation));
            out.addCase("performance/" + name, json::object(), quantoResults(option));
        }
        {
            ForwardVanillaOption option(1.05, reset, payoff, exercise);
            option.setPricingEngine(ext::make_shared<ForwardVanillaEngine<AnalyticEuropeanEngine> >(process));
            out.addCase("plain forward/" + name, json::object(), results(option));
            option.setPricingEngine(
                ext::make_shared<ForwardPerformanceVanillaEngine<AnalyticEuropeanEngine> >(process));
            out.addCase("plain performance/" + name, json::object(), results(option));
        }
    }

    // refusals
    json refusals;
    const auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Call, 102.0);
    spot->setValue(0.0);
    {
        QuantoVanillaOption option(payoff, exercise);
        option.setPricingEngine(ext::make_shared<QuantoEngine<VanillaOption, AnalyticEuropeanEngine> >(
            process, foreign, fxVol, correlation));
        refusals["quanto, no spot"] = result([&] { return option.NPV(); });
        ForwardVanillaOption forward(1.05, reset, payoff, exercise);
        forward.setPricingEngine(ext::make_shared<ForwardVanillaEngine<AnalyticEuropeanEngine> >(process));
        refusals["forward, no spot"] = result([&] { return forward.NPV(); });
    }
    spot->setValue(100.0);
    const auto forward = [&](Real moneyness, const Date& resetDate) {
        return result([&] {
            ForwardVanillaOption option(moneyness, resetDate, payoff, exercise);
            option.setPricingEngine(ext::make_shared<ForwardVanillaEngine<AnalyticEuropeanEngine> >(process));
            return option.NPV();
        });
    };
    refusals["forward, null moneyness"] = forward(Null<Real>(), reset);
    refusals["forward, zero moneyness"] = forward(0.0, reset);
    refusals["forward, null date"] = forward(1.05, Date());
    refusals["forward, past date"] = forward(1.05, today - 1);
    refusals["forward, late date"] = forward(1.05, today + 182);
    out.addCase("refusals", json::object(), refusals);
    out.write();
    return 0;
}
