// migration-harness/cpp/probes/pricingengines/vanilla/discount_curve_change_probe.cpp
// The CEV and SABR engines with a discount curve that changes after the first price.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/vanilla/analyticcevengine.hpp>
#include <ql/pricingengines/vanilla/fdcevvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdsabrvanillaengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/vanilla/discount_curve_change", QL_VERSION, "discount_curve_change_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto rate = ext::make_shared<SimpleQuote>(0.03);
    const Handle<YieldTermStructure> curve(
        ext::make_shared<FlatForward>(today, Handle<Quote>(rate), Actual365Fixed()));
    const auto add = [&](const std::string& name, const ext::shared_ptr<PricingEngine>& engine) {
        rate->setValue(0.03);
        VanillaOption option(ext::make_shared<PlainVanillaPayoff>(Option::Call, 1.05),
                             ext::make_shared<EuropeanExercise>(today + 365));
        option.setPricingEngine(engine);
        json values = json::array({option.NPV()});
        rate->setValue(0.10);
        values.push_back(option.NPV());
        out.addCase(name, json::object(), values);
    };
    add("analytic cev", ext::make_shared<AnalyticCEVEngine>(1.0, 0.3, 0.7, curve));
    add("fd cev", ext::make_shared<FdCEVVanillaEngine>(1.0, 0.3, 0.7, curve, 20, 50));
    add("fd sabr", ext::make_shared<FdSabrVanillaEngine>(1.0, 0.3, 0.7, 0.4, -0.3, curve, 10, 30, 10));
    out.write();
    return 0;
}
