// migration-harness/cpp/probes/pricingengines/gjr_garch_kept_moments_probe.cpp
// One GJR-GARCH engine that prices several times: what it keeps between two calculations.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/models/equity/gjrgarchmodel.hpp>
#include <ql/pricingengines/vanilla/analyticgjrgarchengine.hpp>
#include <ql/processes/gjrgarchprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/gjr_garch_kept_moments", QL_VERSION, "gjr_garch_kept_moments_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto rate = ext::make_shared<SimpleQuote>(0.05);
    const auto dividend = ext::make_shared<SimpleQuote>(0.0);
    const auto spot = ext::make_shared<SimpleQuote>(50.0);
    const Handle<YieldTermStructure> rTS(ext::make_shared<FlatForward>(today, Handle<Quote>(rate), Actual365Fixed()));
    const Handle<YieldTermStructure> qTS(
        ext::make_shared<FlatForward>(today, Handle<Quote>(dividend), Actual365Fixed()));
    const auto process = ext::make_shared<GJRGARCHProcess>(rTS, qTS, Handle<Quote>(spot), 9.0e-5, 2.0e-6, 0.024, 0.93,
                                                           0.059, 0.1, 365.0);
    const auto engine = ext::make_shared<AnalyticGJRGARCHEngine>(ext::make_shared<GJRGARCHModel>(process));
    const auto option = [&](Option::Type type, Real strike, Integer days) {
        const auto result = ext::make_shared<VanillaOption>(ext::make_shared<PlainVanillaPayoff>(type, strike),
                                                            ext::make_shared<EuropeanExercise>(today + days));
        result->setPricingEngine(engine);
        return result;
    };
    const auto call = option(Option::Call, 50.0, 30);
    const auto put = option(Option::Put, 47.5, 30);
    const auto longer = option(Option::Call, 50.0, 45);
    const auto price = [&](const std::string& name, const ext::shared_ptr<VanillaOption>& o) {
        out.addCase(name, {{"rate", rate->value()}, {"dividend", dividend->value()}, {"spot", spot->value()}},
                    o->NPV());
    };
    price("call", call);
    rate->setValue(0.01);
    price("call, the rate moved", call);
    price("put after the move", put);
    dividend->setValue(0.03);
    price("call, the dividend yield moved", call);
    spot->setValue(52.0);
    price("call, the spot moved", call);
    price("another exercise date", longer);
    price("back to the first exercise date", put);
    out.write();
    return 0;
}
