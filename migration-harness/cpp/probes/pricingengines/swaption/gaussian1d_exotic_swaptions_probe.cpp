// migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_exotic_swaptions_probe.cpp
// Non-standard and float-float swaptions in a Gaussian one-factor model: values, exercise probabilities, legs on the
// spread of two swap rates, and what the swaps, swaptions and engines refuse.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/coupons/swapspreadindex.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/floatfloatswap.hpp>
#include <ql/instruments/floatfloatswaption.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/nonstandardswaption.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dfloatfloatswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dnonstandardswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/rebatedexercise.hpp>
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

namespace {
    typedef Gaussian1dNonstandardSwaptionEngine Nonstandard;
    typedef Gaussian1dFloatFloatSwaptionEngine FloatFloat;
    typedef std::vector<Real> Reals;
}

int main() {
    ReferenceWriter out("pricingengines/swaption/gaussian1d_exotic_swaptions", QL_VERSION,
                        "gaussian1d_exotic_swaptions_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const auto flat = [&](Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<YieldTermStructure> curve = flat(0.03), other = flat(0.02), none;
    const Handle<Quote> oas(ext::make_shared<SimpleQuote>(0.004)), noOas;
    const auto model = ext::make_shared<Gsr>(curve, std::vector<Date>{today + 1 * Years, today + 3 * Years},
                                             Reals{0.010, 0.012, 0.014}, 0.02, 15.0);
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto cms8 = ext::make_shared<EuriborSwapIsdaFixA>(8 * Years, curve);
    const auto cms2 = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve);
    const auto spread = ext::make_shared<SwapSpreadIndex>("spread", cms8, cms2, 1.5, -1.2);

    const Date start = calendar.advance(calendar.advance(today, 1 * Years), 2 * Days);
    const auto schedule = [&](const Period& tenor) {
        return Schedule(start, calendar.advance(start, 4 * Years), tenor, calendar, ModifiedFollowing,
                        ModifiedFollowing, DateGeneration::Forward, false);
    };
    const Schedule annual = schedule(1 * Years), semiannual = schedule(6 * Months);
    // one date is over, one is today, three are to come
    std::vector<Date> dates = {today - 30, today};
    for (Integer i = 1; i <= 3; ++i)
        dates.push_back(calendar.advance(today, i, Years));
    const ext::shared_ptr<Exercise> bermudan = ext::make_shared<BermudanExercise>(dates);
    const ext::shared_ptr<Exercise> rebated =
        ext::make_shared<RebatedExercise>(*bermudan, Reals{0.0, 1.0, 0.5, 0.2, -0.3}, 5, calendar);

    const auto nonstandard = [&](Swap::Type type) {
        return ext::make_shared<NonstandardSwap>(type, Reals{100, 80, 60, 40}, Reals{100, 100, 80, 80, 60, 60, 40, 40},
                                                 annual, Reals(4, 0.031), Thirty360(Thirty360::European), semiannual,
                                                 euribor, 1.1, 0.001, Actual360(), true, true);
    };
    const auto none_ = Null<Real>();
    const auto floatFloat = [&](Swap::Type type, const std::string& legs) {
        ext::shared_ptr<InterestRateIndex> first = cms8, second = euribor;
        if (legs == "spread")
            first = spread;
        if (legs == "two spreads")
            first = second = spread;
        const bool isSpread = legs != "cms";
        return ext::make_shared<FloatFloatSwap>(
            type, Reals{100, 80, 60, 40}, Reals{100, 100, 80, 80, 60, 60, 40, 40}, annual, first,
            Thirty360(Thirty360::European), semiannual, second, Actual360(), true, true,
            Reals(4, isSpread ? 2.0 : 0.9), Reals(4, 0.001), isSpread ? Reals(4, 0.035) : Reals(),
            isSpread ? Reals(4, 0.012) : Reals(), Reals(), Reals(8, 0.002), Reals(), Reals(8, 0.005));
    };

    for (const auto type : {Swap::Payer, Swap::Receiver}) {
        for (const int tail : {0, 1, 2}) {
            for (const bool more : {false, true}) {
                const auto& exercise = more ? rebated : bermudan;
                const Handle<YieldTermStructure>& discount = more ? other : none;
                const Handle<Quote>& spreadQuote = more ? oas : noOas;
                const std::string name =
                    std::string(type == Swap::Payer ? "payer" : "receiver") + "/" + std::to_string(tail) +
                    (more ? "/more" : "");
                const json inputs{{"payer", type == Swap::Payer}, {"tail", tail}, {"more", more}};

                NonstandardSwaption swaption(nonstandard(type), exercise);
                json expected;
                for (const auto p : {Nonstandard::None, Nonstandard::Naive, Nonstandard::Digital}) {
                    swaption.setPricingEngine(ext::make_shared<Nonstandard>(model, 24, 5.0, tail > 0, tail > 1,
                                                                            spreadQuote, discount, p));
                    expected["value"].push_back(swaption.NPV());
                    expected["probabilities"].push_back(
                        p == Nonstandard::None ? json::array()
                                               : json(swaption.result<std::vector<Real>>("probabilities")));
                }
                out.addCase("nonstandard/" + name, inputs, expected);

                for (const std::string legs : {"cms", "spread", "two spreads"}) {
                    for (const bool includeToday : {false, true}) {
                        FloatFloatSwaption second(floatFloat(type, legs), exercise);
                        json results;
                        for (const auto p : {FloatFloat::None, FloatFloat::Naive, FloatFloat::Digital}) {
                            second.setPricingEngine(ext::make_shared<FloatFloat>(model, 16, 5.0, tail > 0, tail > 1,
                                                                                 spreadQuote, discount, includeToday,
                                                                                 p));
                            results["value"].push_back(second.NPV());
                            results["underlying"].push_back(second.result<Real>("underlyingValue"));
                            results["probabilities"].push_back(
                                p == FloatFloat::None ? json::array()
                                                      : json(second.result<std::vector<Real>>("probabilities")));
                        }
                        json in = inputs;
                        in["legs"] = legs;
                        in["include_today"] = includeToday;
                        out.addCase("float float/" + legs + "/" + name + (includeToday ? "/today" : ""), in, results);
                    }
                }
            }
        }
    }

    const auto refused = [&](const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase("error/" + name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase("error/" + name, json::object(), e.what());
        }
    };
    const Reals four(4, 1.0), eight(8, 1.0), three(3, 1.0), empty;
    const auto swap = [&](const Reals& nominal1, const Reals& nominal2, const Reals& gearing1, const Reals& gearing2,
                          const Reals& cap1, const Reals& cap2, const Reals& floor1, const Reals& floor2,
                          const ext::shared_ptr<InterestRateIndex>& index1,
                          const ext::shared_ptr<InterestRateIndex>& index2) {
        FloatFloatSwap(Swap::Payer, nominal1, nominal2, annual, index1, Actual360(), semiannual, index2, Actual360(),
                       false, false, gearing1, empty, cap1, floor1, gearing2, empty, cap2, floor2);
    };
    const auto rates = [&](const std::string& name, const Reals& nominal1, const Reals& nominal2,
                           const Reals& gearing1, const Reals& gearing2, const Reals& cap1, const Reals& cap2,
                           const Reals& floor1, const Reals& floor2) {
        refused(name, [&] {
            swap(nominal1, nominal2, gearing1, gearing2, cap1, cap2, floor1, floor2, euribor, euribor);
        });
    };
    rates("nominal1", three, eight, empty, empty, empty, empty, empty, empty);
    rates("nominal2", four, three, empty, empty, empty, empty, empty, empty);
    rates("gearing1", four, eight, three, empty, empty, empty, empty, empty);
    rates("gearing2", four, eight, empty, three, empty, empty, empty, empty);
    rates("cap1", four, eight, empty, empty, three, empty, empty, empty);
    rates("cap2", four, eight, empty, empty, empty, three, empty, empty);
    rates("floor1", four, eight, empty, empty, empty, empty, three, empty);
    rates("floor2", four, eight, empty, empty, empty, empty, empty, three);
    const Reals lateFour = {none_, none_, 0.0525, 0.05}, earlyFour = {0.0525, 0.05, none_, 0.05};
    Reals lateEight(8, none_), earlyEight(8, 0.0475);
    lateEight[5] = 0.0325;
    earlyEight[7] = none_;
    rates("cap1 late", four, eight, empty, empty, lateFour, empty, empty, empty);
    rates("cap1 early", four, eight, empty, empty, earlyFour, empty, empty, empty);
    rates("cap2 late", four, eight, empty, empty, empty, lateEight, empty, empty);
    rates("cap2 early", four, eight, empty, empty, empty, earlyEight, empty, empty);
    rates("floor1 late", four, eight, empty, empty, empty, empty, lateFour, empty);
    rates("floor1 early", four, eight, empty, empty, empty, empty, earlyFour, empty);
    rates("floor2 late", four, eight, empty, empty, empty, empty, empty, lateEight);
    rates("floor2 early", four, eight, empty, empty, empty, empty, empty, earlyEight);
    const auto bma = ext::make_shared<BMAIndex>(curve);
    refused("index1", [&] { swap(four, eight, empty, empty, empty, empty, empty, empty, bma, euribor); });
    refused("index2", [&] { swap(four, eight, empty, empty, empty, empty, empty, empty, euribor, bma); });

    const Handle<SwaptionVolatilityStructure> surface(
        ext::make_shared<ConstantSwaptionVolatility>(0, calendar, Following, 0.2, Actual365Fixed()));
    const auto basket = [&](const auto& underlying, const ext::shared_ptr<PricingEngine>& engine,
                            Settlement::Type settlement, Settlement::Method method) {
        typedef std::conditional_t<
            std::is_same_v<std::decay_t<decltype(*underlying)>, NonstandardSwap>, NonstandardSwaption,
            FloatFloatSwaption> Option;
        Option swaption(underlying, bermudan, settlement, method);
        if (engine != nullptr)
            swaption.setPricingEngine(engine);
        swaption.calibrationBasket(cms8, *surface, BasketGeneratingEngine::Naive);
    };
    const auto price = [&](const auto& underlying, const ext::shared_ptr<PricingEngine>& engine,
                           Settlement::Type settlement, Settlement::Method method) {
        typedef std::conditional_t<
            std::is_same_v<std::decay_t<decltype(*underlying)>, NonstandardSwap>, NonstandardSwaption,
            FloatFloatSwaption> Option;
        Option swaption(underlying, bermudan, settlement, method);
        swaption.setPricingEngine(engine);
        swaption.NPV();
    };
    const auto discounting = ext::make_shared<DiscountingSwapEngine>(curve);
    const auto first = nonstandard(Swap::Payer);
    const auto second = floatFloat(Swap::Payer, "cms");
    const auto firstEngine = ext::make_shared<Nonstandard>(model);
    const auto secondEngine = ext::make_shared<FloatFloat>(model);
    refused("nonstandard/basket without engine",
            [&] { basket(first, nullptr, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("nonstandard/basket with another engine",
            [&] { basket(first, discounting, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("nonstandard/basket with wrong settlement",
            [&] { basket(first, firstEngine, Settlement::Physical, Settlement::ParYieldCurve); });
    refused("nonstandard/par yield curve",
            [&] { price(first, firstEngine, Settlement::Cash, Settlement::ParYieldCurve); });
    refused("nonstandard/another engine",
            [&] { price(first, discounting, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("float float/basket without engine",
            [&] { basket(second, nullptr, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("float float/basket with another engine",
            [&] { basket(second, discounting, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("float float/basket with wrong settlement",
            [&] { basket(second, secondEngine, Settlement::Physical, Settlement::ParYieldCurve); });
    refused("float float/par yield curve",
            [&] { price(second, secondEngine, Settlement::Cash, Settlement::ParYieldCurve); });
    refused("float float/another engine",
            [&] { price(second, discounting, Settlement::Physical, Settlement::PhysicalOTC); });
    refused("nonstandard/no swap", [&] {
        const auto arguments = dynamic_cast<NonstandardSwaption::arguments*>(firstEngine->getArguments());
        firstEngine->reset();
        NonstandardSwaption(first, bermudan).setupArguments(arguments);
        arguments->swap.reset();
        arguments->validate();
    });
    refused("float float/no swap", [&] {
        const auto arguments = dynamic_cast<FloatFloatSwaption::arguments*>(secondEngine->getArguments());
        secondEngine->reset();
        FloatFloatSwaption(second, bermudan).setupArguments(arguments);
        arguments->swap.reset();
        arguments->validate();
    });
    out.write();
    return 0;
}
