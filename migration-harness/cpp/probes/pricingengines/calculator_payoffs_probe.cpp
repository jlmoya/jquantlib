// migration-harness/cpp/probes/pricingengines/calculator_payoffs_probe.cpp
// The payoffs that BlackCalculator and BachelierCalculator know, and the words with which they refuse the others.

#include <ql/version.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/instruments/vanillaswingoption.hpp>
#include <ql/pricingengines/bacheliercalculator.hpp>
#include <ql/pricingengines/blackcalculator.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/calculator_payoffs", QL_VERSION, "calculator_payoffs_probe");
    const auto test = [&](const std::string& name, const ext::shared_ptr<StrikedTypePayoff>& payoff) {
        const auto add = [&](const std::string& calculator, const std::function<json()>& f) {
            try {
                out.addCase(calculator + ", " + name, json::object(), f());
            } catch (const std::exception& e) {
                out.addCase(calculator + ", " + name, json::object(), e.what());
            }
        };
        add("Black", [&]() -> json {
            const BlackCalculator c(payoff, 103.0, 0.25, 0.97);
            return {c.value(), c.alpha(), c.beta(), c.deltaForward()};
        });
        add("Bachelier", [&]() -> json {
            const BachelierCalculator c(payoff, 103.0, 25.0, 0.97);
            return {c.value(), c.alpha(), c.beta(), c.deltaForward()};
        });
    };
    for (const auto type : {Option::Call, Option::Put}) {
        const std::string name = type == Option::Call ? " call" : " put";
        test("plain" + name, ext::make_shared<PlainVanillaPayoff>(type, 100.0));
        test("cash" + name, ext::make_shared<CashOrNothingPayoff>(type, 100.0, 10.0));
        test("asset" + name, ext::make_shared<AssetOrNothingPayoff>(type, 100.0));
        test("gap" + name, ext::make_shared<GapPayoff>(type, 100.0, 95.0));
        test("percentage" + name, ext::make_shared<PercentageStrikePayoff>(type, 1.1));
        test("forward" + name, ext::make_shared<VanillaForwardPayoff>(type, 100.0));
    }
    test("super fund", ext::make_shared<SuperFundPayoff>(100.0, 110.0));
    test("super share", ext::make_shared<SuperSharePayoff>(100.0, 110.0, 5.0));
    out.write();
    return 0;
}
