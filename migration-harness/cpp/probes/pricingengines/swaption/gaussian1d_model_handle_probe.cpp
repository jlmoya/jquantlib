// migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_model_handle_probe.cpp
// The engines for swaptions in a Gaussian one-factor model that is given in a handle: no model, a first one, a second
// one, and the second one with another volatility.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/floatfloatswap.hpp>
#include <ql/instruments/floatfloatswaption.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/nonstandardswaption.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/calibrationhelpers/swaptionhelper.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/swaption/gaussian1dfloatfloatswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dnonstandardswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/swaption/gaussian1d_model_handle", QL_VERSION, "gaussian1d_model_handle_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const auto flat = [&](Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<YieldTermStructure> forward = flat(0.030), discount = flat(0.045);
    const auto volatility = ext::make_shared<SimpleQuote>(0.012);
    const Handle<Quote> reversion(ext::make_shared<SimpleQuote>(0.02));
    // a horizon of 15 years: with the 60 years of the default the last bit of erf shows
    const auto first = ext::make_shared<Gsr>(flat(0.038), std::vector<Date>(), std::vector<Real>{0.008}, 0.03, 15.0);
    const auto second = ext::make_shared<Gsr>(flat(0.033), std::vector<Date>(),
                                              std::vector<Handle<Quote>>{Handle<Quote>(volatility)}, reversion, 15.0);

    const Date start = calendar.advance(calendar.advance(today, 2, Years), 2, Days),
               end = calendar.advance(start, 5, Years);
    const auto schedule = [&](Integer months) {
        return Schedule(start, end, months * Months, calendar, ModifiedFollowing, ModifiedFollowing,
                        DateGeneration::Backward, false);
    };
    const auto index = ext::make_shared<Euribor>(6 * Months, forward);
    const Date last = calendar.advance(today, 4, Years);
    const auto bermudan = ext::make_shared<BermudanExercise>(
        std::vector<Date>{calendar.advance(today, 2, Years), calendar.advance(today, 3, Years), last});
    const Thirty360 thirty360(Thirty360::BondBasis);

    const auto vanilla = ext::make_shared<VanillaSwap>(Swap::Payer, 1.0, schedule(12), 0.032, thirty360, schedule(6),
                                                       index, 0.0, Actual360());
    const auto nonstandard = ext::make_shared<NonstandardSwap>(
        Swap::Payer, std::vector<Real>{1.0, 0.9, 0.8, 0.7, 0.6},
        std::vector<Real>{1.0, 1.0, 0.9, 0.9, 0.8, 0.8, 0.7, 0.7, 0.6, 0.6}, schedule(12), std::vector<Real>(5, 0.032),
        thirty360, schedule(6), index, 1.0, 0.0, Actual360());
    const auto floatFloat = ext::make_shared<FloatFloatSwap>(
        Swap::Receiver, 1.0, 1.0, schedule(3), ext::make_shared<Euribor>(3 * Months, forward), Actual360(), schedule(6),
        index, Actual360(), false, false, 1.0, 0.001);

    const auto add = [&](const std::string& name, const std::function<Real()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };
    const auto surface = ext::make_shared<ConstantSwaptionVolatility>(0, calendar, Following, 0.20, Actual365Fixed());
    const auto swapIndex = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward, discount);
    // the nominal of the calibration instrument for the last exercise date
    const auto nominal = [&](const BasketGeneratingEngine& engine) {
        const auto basket = engine.calibrationBasket(ext::make_shared<EuropeanExercise>(last), swapIndex, surface,
                                                     BasketGeneratingEngine::MaturityStrikeByDeltaGamma);
        return ext::dynamic_pointer_cast<SwaptionHelper>(basket[0])->underlying()->nominal();
    };

    const auto test = [&](const std::string& name, Option& option, Option& cash, const auto& create) {
        const auto npv = [&] { return option.NPV(); };
        RelinkableHandle<Gaussian1dModel> model;
        const auto engine = create(model);
        // Not for the two floating legs: their value hardly depends on the state, and the fit follows the last bit of it.
        const auto* basket = dynamic_cast<const Gaussian1dNonstandardSwaptionEngine*>(engine.get());
        option.setPricingEngine(engine);
        cash.setPricingEngine(engine);
        add(name + "no model", npv);
        add(name + "no model, par yield curve", [&] { return cash.NPV(); });
        const auto both = [&](const std::string& what) {
            add(name + what, npv);
            if (basket != nullptr)
                add(name + what + ", basket", [&] { return nominal(*basket); });
        };
        model.linkTo(first);
        both("first");
        model.linkTo(second);
        both("second");
        volatility->setValue(0.009);
        both("other volatility");
        volatility->setValue(0.012);
        both("second again");
        option.setPricingEngine(create(ext::shared_ptr<Gaussian1dModel>()));
        add(name + "null pointer", npv);
    };
    Swaption a(vanilla, bermudan), b(vanilla, bermudan, Settlement::Cash, Settlement::ParYieldCurve);
    test("swaption/", a, b, [&](const auto& model) { return ext::make_shared<Gaussian1dSwaptionEngine>(model); });
    test("swaption, discount/", a, b, [&](const auto& model) {
        return ext::make_shared<Gaussian1dSwaptionEngine>(model, 32, 5.0, false, false, discount,
                                                          Gaussian1dSwaptionEngine::Naive);
    });
    NonstandardSwaption c(nonstandard, bermudan), d(nonstandard, bermudan, Settlement::Cash, Settlement::ParYieldCurve);
    test("nonstandard/", c, d,
         [&](const auto& model) { return ext::make_shared<Gaussian1dNonstandardSwaptionEngine>(model); });
    test("nonstandard, discount/", c, d, [&](const auto& model) {
        return ext::make_shared<Gaussian1dNonstandardSwaptionEngine>(model, 32, 5.0, false, false, Handle<Quote>(),
                                                                     discount);
    });
    FloatFloatSwaption e(floatFloat, bermudan), f(floatFloat, bermudan, Settlement::Cash, Settlement::ParYieldCurve);
    test("float float/", e, f,
         [&](const auto& model) { return ext::make_shared<Gaussian1dFloatFloatSwaptionEngine>(model); });
    test("float float, discount/", e, f, [&](const auto& model) {
        return ext::make_shared<Gaussian1dFloatFloatSwaptionEngine>(model, 32, 5.0, false, false, Handle<Quote>(),
                                                                    discount);
    });

    out.write();
    return 0;
}
