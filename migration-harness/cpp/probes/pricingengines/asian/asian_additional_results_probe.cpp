// migration-harness/cpp/probes/pricingengines/asian/asian_additional_results_probe.cpp
// What the Turnbull-Wakeman engine and the Heston engine for discrete geometric averages give next to the price.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/asian/analytic_discr_geom_av_price_heston.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/pricingengines/asian/turnbullwakemanasianengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancecurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json results(const Instrument& option) {
        json out{{"NPV", option.NPV()}};
        for (const auto& [name, value] : option.additionalResults()) {
            if (value.type() == typeid(Real))
                out["additional"][name] = ext::any_cast<Real>(value);
            else if (value.type() == typeid(Size))
                out["additional"][name] = ext::any_cast<Size>(value);
            else
                out["additional"][name] = ext::any_cast<std::vector<Real>>(value);
        }
        return out;
    }
}

int main() {
    ReferenceWriter out("pricingengines/asian/asian_additional_results", QL_VERSION, "asian_additional_results_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Actual365Fixed dc;
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.03, dc));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.01, dc));
    const Handle<BlackVolTermStructure> vol(ext::make_shared<BlackVarianceCurve>(
        today, std::vector<Date>{today + 90, today + 400}, std::vector<Volatility>{0.2, 0.25}, dc));
    const auto process = ext::make_shared<BlackScholesMertonProcess>(spot, q, r, vol);
    const auto heston = ext::make_shared<HestonProcess>(r, q, spot, 0.04, 1.5, 0.05, 0.4, -0.6);

    const std::vector<Date> fixings = {today + 30, today + 120, today + 240, today + 360};
    const auto exercise = ext::make_shared<EuropeanExercise>(today + 365);
    for (const auto type : {Option::Call, Option::Put}) {
        for (const Size past : {0, 3}) {
            for (const Real strike : {40.0, 105.0}) {
                const auto payoff = ext::make_shared<PlainVanillaPayoff>(type, strike);
                const json inputs{{"call", type == Option::Call}, {"past", past}, {"strike", strike}};
                const std::string name = std::string(type == Option::Call ? "call" : "put") + "/" +
                                         std::to_string(past) + "/" + std::to_string(int(strike));

                DiscreteAveragingAsianOption arithmetic(Average::Arithmetic, past == 0 ? 0.0 : 310.0, past, fixings,
                                                        payoff, exercise);
                arithmetic.setPricingEngine(ext::make_shared<TurnbullWakemanAsianEngine>(process));
                out.addCase("turnbull wakeman/" + name, inputs, results(arithmetic));

                DiscreteAveragingAsianOption geometric(Average::Geometric, past == 0 ? 1.0 : 1.05e6, past, fixings,
                                                       payoff, exercise);
                geometric.setPricingEngine(
                    ext::make_shared<AnalyticDiscreteGeometricAveragePriceAsianHestonEngine>(heston));
                out.addCase("heston/" + name, inputs, results(geometric));
            }
        }
    }
    DiscreteAveragingAsianOption wrong(Average::Geometric, 1.0, 0, fixings,
                                       ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0), exercise);
    wrong.setPricingEngine(ext::make_shared<TurnbullWakemanAsianEngine>(process));
    try {
        wrong.NPV();
    } catch (const std::exception& e) {
        out.addCase("error/turnbull wakeman geometric", json::object(), e.what());
    }
    out.write();
    return 0;
}
