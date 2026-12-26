// migration-harness/cpp/probes/pricingengines/vanilla/named_results_probe.cpp
// Everything AnalyticEuropeanEngine and BjerksundStenslandApproximationEngine give, with the results by name.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/pricingengines/vanilla/bjerksundstenslandengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/vanilla/named_results", QL_VERSION, "named_results_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;

    const auto process = [&](Real spot, Rate q, Rate r, Volatility vol) {
        return ext::make_shared<GeneralizedBlackScholesProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(spot)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, q, Actual365Fixed())),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual360())),
            Handle<BlackVolTermStructure>(
                ext::make_shared<BlackConstantVol>(today, NullCalendar(), vol, Actual365Fixed())));
    };
    const auto results = [](VanillaOption& option) {
        json named = json::object();
        for (const auto& r : option.additionalResults()) {
            if (r.second.type() == typeid(std::string))
                named[r.first] = ext::any_cast<std::string>(r.second);
            else
                named[r.first] = ext::any_cast<Real>(r.second);
        }
        return json{{"value", option.NPV()},
                    {"delta", option.delta()},
                    {"gamma", option.gamma()},
                    {"theta", option.theta()},
                    {"thetaPerDay", option.thetaPerDay()},
                    {"vega", option.vega()},
                    {"rho", option.rho()},
                    {"dividendRho", option.dividendRho()},
                    {"strikeSensitivity", option.strikeSensitivity()},
                    {"named", named}};
    };
    const auto inputs = [](const std::string& engine, Option::Type type, Real spot, Real strike, Rate q, Rate r,
                           Volatility vol, Integer days) {
        return json{{"engine", engine}, {"call", type == Option::Call}, {"spot", spot}, {"strike", strike},
                    {"q", q}, {"r", r}, {"vol", vol}, {"days", days}};
    };

    for (Option::Type type : {Option::Call, Option::Put})
        for (Real strike : {80.0, 100.0, 125.0})
            for (Integer days : {30, 400}) {
                const std::string name = " " + std::to_string(int(type)) + " " + std::to_string(int(strike)) + " " +
                                         std::to_string(days);
                VanillaOption option(ext::make_shared<PlainVanillaPayoff>(type, strike),
                                     ext::make_shared<EuropeanExercise>(today + days));
                const auto p = process(100.0, 0.03, 0.05, 0.2);
                option.setPricingEngine(ext::make_shared<AnalyticEuropeanEngine>(p));
                out.addCase("european" + name, inputs("european", type, 100.0, strike, 0.03, 0.05, 0.2, days),
                            results(option));
                option.setPricingEngine(ext::make_shared<AnalyticEuropeanEngine>(
                    p, Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()))));
                out.addCase("discounted" + name, inputs("discounted", type, 100.0, strike, 0.03, 0.05, 0.2, days),
                            results(option));
            }

    AnalyticEuropeanEngine engine(process(100.0, 0.03, 0.05, 0.2));
    auto* arguments = dynamic_cast<VanillaOption::arguments*>(engine.getArguments());
    arguments->payoff = ext::make_shared<NullPayoff>();
    arguments->exercise = ext::make_shared<EuropeanExercise>(today + 365);
    try {
        engine.calculate();
        out.addCase("no strike", json::object(), "no error");
    } catch (const std::exception& e) {
        out.addCase("no strike", json::object(), e.what());
    }

    struct Case {
        Real spot;
        Rate q, r;
        Volatility vol;
        Integer days;
    };
    for (Option::Type type : {Option::Call, Option::Put})
        for (const Case& c : {Case{100.0, 0.08, 0.05, 0.3, 365}, Case{90.0, 0.04, 0.05, 0.2, 180},
                              Case{110.0, 0.02, 0.05, 0.25, 500}, Case{100.0, 0.0, 0.05, 0.3, 365},
                              Case{100.0, 0.05, 0.0, 0.3, 365}, Case{160.0, 0.1, 0.02, 0.1, 365},
                              Case{60.0, 0.02, 0.1, 0.1, 365}, Case{100.0, 0.01, 0.05, 0.05, 20},
                              Case{100.0, 0.0001, 0.05, 0.1, 40}, Case{100.0, 0.05, 0.0001, 0.1, 40}}) {
            VanillaOption option(ext::make_shared<PlainVanillaPayoff>(type, 100.0),
                                 ext::make_shared<AmericanExercise>(today, today + c.days));
            option.setPricingEngine(
                ext::make_shared<BjerksundStenslandApproximationEngine>(process(c.spot, c.q, c.r, c.vol)));
            const json in = inputs("bjerksund", type, c.spot, 100.0, c.q, c.r, c.vol, c.days);
            out.addCase("bjerksund " + in.dump(), in, results(option));
        }
    out.write();
    return 0;
}
