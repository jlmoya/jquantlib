#include <ql/version.hpp>
#include <ql/pricingengines/vanilla/analytichestonengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/vanilla/heston_static_calculation", QL_VERSION,
                        "heston_static_calculation_probe");
    using Engine = AnalyticHestonEngine;
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto curve = [&](Rate rate) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, rate, Actual365Fixed()));
    };
    const auto process = ext::make_shared<HestonProcess>(
        curve(0.03), curve(0.01), Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)),
        0.04, 1.5, 0.05, 0.35, -0.6);
    const Engine engine(ext::make_shared<HestonModel>(process), Engine::Gatheral,
                        Engine::Integration::gaussLaguerre(64), 1e-25, -0.3);
    const auto integration = Engine::Integration::gaussLaguerre(128);
    const std::map<std::string, Engine::ComplexLogFormula> formulas = {
        {"Gatheral", Engine::Gatheral}, {"BranchCorrection", Engine::BranchCorrection},
        {"AndersenPiterbarg", Engine::AndersenPiterbarg}, {"AndersenPiterbargOptCV", Engine::AndersenPiterbargOptCV},
        {"AsymptoticChF", Engine::AsymptoticChF}, {"OptimalCV", Engine::OptimalCV},
        {"AngledContour", Engine::AngledContour}, {"AngledContourNoCV", Engine::AngledContourNoCV}};
    for (const auto& [name, formula] : formulas) {
        for (auto type : {Option::Call, Option::Put}) {
            const auto key = name + (type == Option::Call ? "Call" : "Put");
            Real value;
            Size evaluations;
            try {
                Engine::doCalculation(0.96, 0.98, 100., 107., 1.25, 1.5, 0.05, 0.35, 0.04, -0.6,
                                      PlainVanillaPayoff(type, 110.), integration, formula,
                                      formula == Engine::Gatheral ? nullptr : &engine, value, evaluations);
                out.addCase(key, json::object(), {{"value", value}, {"evaluations", evaluations}});
            } catch (const std::exception& e) {
                out.addCase(key, json::object(), e.what());
            }
        }
    }
    out.write();
}
