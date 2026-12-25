// migration-harness/cpp/probes/pricingengines/blackformula/arguments_probe.cpp
// Every Black and Bachelier formula over a grid that holds valid, limiting and refused arguments ("error" where C++
// throws), and the elasticities of BlackCalculator.

#include <ql/version.hpp>
#include <cmath>
#include <functional>
#include <ql/instruments/payoffs.hpp>
#include <ql/pricingengines/blackcalculator.hpp>
#include <ql/pricingengines/blackformula.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json get(const std::function<Real()>& f) {
        try {
            const Real x = f();
            if (std::isnan(x))
                return "nan";
            if (std::isinf(x))
                return x > 0.0 ? "inf" : "-inf";
            return x;
        } catch (const std::exception&) {
            return "error";
        }
    }
}

int main() {
    ReferenceWriter out("pricingengines/blackformula/arguments", QL_VERSION, "arguments_probe");

    const std::vector<Real> strikes = {-0.03, -0.01, 0.0, 0.03, 0.05}, forwards = {-0.03, -0.01, 0.0, 0.03, 0.05},
                            stdDevs = {-0.1, 0.0, 0.2}, discounts = {0.0, 0.95}, displacements = {-0.01, 0.0, 0.02},
                            prices = {-0.001, 0.0, 0.001, 0.025};
    const json inputs = {{"strikes", strikes},     {"forwards", forwards},           {"stdDevs", stdDevs},
                         {"discounts", discounts}, {"displacements", displacements}, {"prices", prices}};

    json f = json::object();
    for (const Option::Type type : {Option::Call, Option::Put})
        for (Real k : strikes)
            for (Real fwd : forwards)
                for (Real s : stdDevs)
                    for (Real df : discounts)
                        for (Real d : displacements) {
                            f["blackFormula"].push_back(get([&] { return blackFormula(type, k, fwd, s, df, d); }));
                            f["forwardDerivative"].push_back(
                                get([&] { return blackFormulaForwardDerivative(type, k, fwd, s, df, d); }));
                            f["cashItmProbability"].push_back(
                                get([&] { return blackFormulaCashItmProbability(type, k, fwd, s, d); }));
                            f["assetItmProbability"].push_back(
                                get([&] { return blackFormulaAssetItmProbability(type, k, fwd, s, d); }));
                            f["stdDevDerivative"].push_back(
                                get([&] { return blackFormulaStdDevDerivative(k, fwd, s, df, d); }));
                            f["volDerivative"].push_back(
                                get([&] { return blackFormulaVolDerivative(k, fwd, s, 2.0, df, d); }));
                            f["stdDevSecondDerivative"].push_back(
                                get([&] { return blackFormulaStdDevSecondDerivative(k, fwd, s, df, d); }));
                            f["bachelier"].push_back(get([&] { return bachelierBlackFormula(type, k, fwd, s, df); }));
                            f["bachelierForwardDerivative"].push_back(
                                get([&] { return bachelierBlackFormulaForwardDerivative(type, k, fwd, s, df); }));
                            f["bachelierStdDevDerivative"].push_back(
                                get([&] { return bachelierBlackFormulaStdDevDerivative(k, fwd, s, df); }));
                            f["bachelierAssetItmProbability"].push_back(
                                get([&] { return bachelierBlackFormulaAssetItmProbability(type, k, fwd, s); }));
                        }
    out.addCase("formulas", inputs, f);

    // the short forms with a payoff
    const auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Put, 0.04);
    out.addCase("payoffs", json::object(),
                {{"cashItmProbability", blackFormulaCashItmProbability(payoff, 0.05, 0.2, 0.01)},
                 {"assetItmProbability", blackFormulaAssetItmProbability(payoff, 0.05, 0.2, 0.01)},
                 {"stdDevDerivative", blackFormulaStdDevDerivative(payoff, 0.05, 0.2)},
                 {"stdDevDerivativeDiscounted", blackFormulaStdDevDerivative(payoff, 0.05, 0.2, 0.95)},
                 {"stdDevSecondDerivative", blackFormulaStdDevSecondDerivative(payoff, 0.05, 0.2, 0.95, 0.01)},
                 {"forwardDerivative", blackFormulaForwardDerivative(payoff, 0.05, 0.2, 0.95, 0.01)}});

    json implied = json::object();
    for (const Option::Type type : {Option::Call, Option::Put})
        for (Real k : strikes)
            for (Real fwd : forwards)
                for (Real price : prices)
                    for (Real df : discounts)
                        for (Real d : displacements) {
                            implied["approximation"].push_back(get(
                                [&] { return blackFormulaImpliedStdDevApproximation(type, k, fwd, price, df, d); }));
                            implied["chambers"].push_back(get(
                                [&] { return blackFormulaImpliedStdDevChambers(type, k, fwd, price, 0.002, df, d); }));
                            implied["approximationRS"].push_back(get(
                                [&] { return blackFormulaImpliedStdDevApproximationRS(type, k, fwd, price, df, d); }));
                            implied["solved"].push_back(get([&] {
                                return blackFormulaImpliedStdDev(type, k, fwd, price, df, d, 0.3, 1.0e-10, 100);
                            }));
                        }
    out.addCase("implied", inputs, implied);

    // spot and forward small enough for a value below the machine epsilon
    json elasticities = json::array();
    for (const Option::Type type : {Option::Call, Option::Put})
        for (Real strike : {1.0e-17, 80.0, 100.0, 1000.0})
            for (Real forward : {1.0e-17, 100.0})
                for (Real stdDev : {0.0, 0.2, 0.5}) {
                    const BlackCalculator c(type, strike, forward, stdDev, 0.9);
                    elasticities.push_back({{"type", type == Option::Call ? "call" : "put"},
                                            {"strike", strike},
                                            {"forward", forward},
                                            {"stdDev", stdDev},
                                            {"elasticity", get([&] { return c.elasticity(1.1 * forward); })},
                                            {"elasticityForward", get([&] { return c.elasticityForward(); })}});
                }
    out.addCase("elasticities", json::object(), elasticities);
    out.write();
    return 0;
}
