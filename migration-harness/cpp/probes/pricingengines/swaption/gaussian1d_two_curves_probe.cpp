// migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_two_curves_probe.cpp
// A Gaussian one-factor model with swap indexes that have a discount curve of their own or an overnight index: swap
// rates, smile sections and calibration baskets. Also what a rebated exercise adds to the exotic swaptions.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/floatfloatswap.hpp>
#include <ql/instruments/floatfloatswaption.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/nonstandardswaption.hpp>
#include <ql/instruments/makeswaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/calibrationhelpers/swaptionhelper.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/blackformula.hpp>
#include <ql/pricingengines/swaption/gaussian1dfloatfloatswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dnonstandardswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/rebatedexercise.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/gaussian1dsmilesection.hpp>

#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    // Prices and volatilities of Gaussian1dSmileSection with the nominal set: v1.43 leaves the nominal of a swaption
    // with a given fixing date uninitialised, so the class itself returns prices scaled by whatever is in memory.
    struct Smile {
        Date fixing;
        ext::shared_ptr<SwapIndex> index;
        ext::shared_ptr<Gaussian1dModel> model;
        ext::shared_ptr<PricingEngine> engine;
        Real atm, annuity;

        Smile(const Date& f, const ext::shared_ptr<SwapIndex>& i, const ext::shared_ptr<Gaussian1dModel>& m,
              const ext::shared_ptr<PricingEngine>& e = {})
        : fixing(f), index(i), model(m), engine(e), atm(m->swapRate(f, i->tenor(), Date(), 0.0, i)),
          annuity(m->swapAnnuity(f, i->tenor(), Date(), 0.0, i)) {
            if (engine == nullptr)
                engine = ext::make_shared<Gaussian1dSwaptionEngine>(m, 64, 7.0, true, false,
                                                                    i->discountingTermStructure());
        }
        Real optionPrice(Rate strike, Option::Type type, Real discount = 1.0) const {
            Swaption s = MakeSwaption(index, fixing, strike)
                             .withUnderlyingType(type == Option::Call ? Swap::Payer : Swap::Receiver)
                             .withPricingEngine(engine)
                             .withNominal(1.0);
            return s.NPV() / annuity * discount;
        }
        Real volatility(Rate strike) const {
            const Option::Type type = strike >= atm ? Option::Call : Option::Put;
            return blackFormulaImpliedStdDev(type, strike, atm, optionPrice(strike, type)) /
                   std::sqrt(Actual365Fixed().yearFraction(model->termStructure()->referenceDate(), fixing));
        }
    };
}

int main() {
    ReferenceWriter out("pricingengines/swaption/gaussian1d_two_curves", QL_VERSION, "gaussian1d_two_curves_probe");
    const Date today(3, March, 2025);
    Settings::instance().evaluationDate() = today;
    const Calendar calendar = TARGET();
    const auto flat = [&](Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<YieldTermStructure> forward = flat(0.030), discount = flat(0.045), own = flat(0.038), none;
    // a horizon of 15 years: the payoff over the numeraire of the default 60 years grows so large at the end of the
    // grid that the last bit of erf shows
    const auto model = ext::make_shared<Gsr>(own, std::vector<Date>{Date(3, March, 2027), Date(3, March, 2029)},
                                             std::vector<Real>{0.008, 0.010, 0.012}, 0.02, 15.0);

    const auto one = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward);
    const auto two = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward, discount);
    const auto noForward = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, none, discount);
    const auto empty = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, none);
    const auto noDiscount = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward, none);
    const auto overnight = ext::make_shared<OvernightIndexedSwapIndex>("SofrSwap", 5 * Years, 2, USDCurrency(),
                                                                       ext::make_shared<Sofr>(forward));
    const auto overnightEmpty = ext::make_shared<OvernightIndexedSwapIndex>("SofrSwap", 5 * Years, 2, USDCurrency(),
                                                                            ext::make_shared<Sofr>());
    const std::vector<std::pair<std::string, ext::shared_ptr<SwapIndex>>> indexes = {
        {"one", one},     {"two", two},             {"no_forward", noForward},
        {"empty", empty}, {"overnight", overnight}, {"overnight_empty", overnightEmpty}};

    const Date fixing = calendar.advance(today, 3 * Years), reference = calendar.advance(today, 2 * Years);
    for (const auto& i : indexes) {
        const auto index = i.second;
        json rates = json::array(), annuities = json::array();
        for (const Period& tenor : {5 * Years, 18 * Months})
            for (const Date& ref : {Date(), reference})
                for (Real y : {-1.5, 0.0, 1.0}) {
                    rates.push_back(model->swapRate(fixing, tenor, ref, y, index));
                    annuities.push_back(model->swapAnnuity(fixing, tenor, ref, y, index));
                }
        json section = json::array();
        const auto engine = ext::make_shared<Gaussian1dSwaptionEngine>(model, 32, 5.0, true, true, own);
        for (const auto& e : {ext::shared_ptr<Gaussian1dSwaptionEngine>(), engine}) {
            section.push_back(Gaussian1dSmileSection(fixing, index, model, Actual365Fixed(), e).atmLevel());
            const Smile s(fixing, index, model, e);
            for (Rate k : {0.02, 0.035, 0.05}) {
                section.push_back(s.optionPrice(k, Option::Call));
                section.push_back(s.optionPrice(k, Option::Put, 0.9));
                section.push_back(s.volatility(k));
            }
        }
        out.addCase(i.first, json::object(),
                    {{"swap_rates", rates},
                     {"swap_annuities", annuities},
                     {"section", section},
                     {"surface_volatility", Smile(fixing, index->clone(2 * Years), model).volatility(0.03)}});
    }

    // the exotic swaptions: three exercise dates, with and without rebates
    const Date start = calendar.advance(calendar.advance(today, 2, Years), 2, Days),
               end = calendar.advance(start, 5, Years);
    const Schedule fixed(start, end, 1 * Years, calendar, ModifiedFollowing, ModifiedFollowing,
                         DateGeneration::Backward, false),
        floating(start, end, 6 * Months, calendar, ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward,
                 false),
        quarterly(start, end, 3 * Months, calendar, ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward,
                  false);
    const auto index6m = ext::make_shared<Euribor>(6 * Months, forward);
    const auto index3m = ext::make_shared<Euribor>(3 * Months, forward);
    const std::vector<Real> nominals = {1.0, 0.9, 0.8, 0.7, 0.6};
    std::vector<Real> floatingNominals;
    for (Real n : nominals)
        floatingNominals.insert(floatingNominals.end(), 2, n);
    const Date last = calendar.advance(today, 4, Years);
    const auto bermudan = ext::make_shared<BermudanExercise>(
        std::vector<Date>{calendar.advance(today, 2, Years), calendar.advance(today, 3, Years), last});
    const auto european = ext::make_shared<EuropeanExercise>(last);
    const std::vector<std::pair<std::string, ext::shared_ptr<Exercise>>> exercises = {
        {"plain", bermudan},
        {"one_rebate", ext::make_shared<RebatedExercise>(*european, 0.01, 5, calendar)},
        {"rebates", ext::make_shared<RebatedExercise>(*bermudan, std::vector<Real>{0.01, -0.02, 0.03}, 60, calendar)}};
    const Handle<Quote> oas(ext::make_shared<SimpleQuote>(0.004)), noOas;
    const auto surface = ext::make_shared<ConstantSwaptionVolatility>(0, calendar, Following, 0.20, Actual365Fixed());

    const auto basket = [&](const BasketGeneratingEngine& engine, const ext::shared_ptr<Exercise>& exercise,
                            const ext::shared_ptr<SwapIndex>& index,
                            BasketGeneratingEngine::CalibrationBasketType type) {
        json helpers = json::array();
        try {
            for (const auto& h : engine.calibrationBasket(exercise, index, surface, type)) {
                const auto helper = ext::dynamic_pointer_cast<SwaptionHelper>(h);
                json e;
                e["expiry"] = helper->swaption()->exercise()->date(0).serialNumber(); // builds underlying()
                e["maturity"] = helper->underlying()->maturityDate().serialNumber();
                e["volatility"] = helper->volatility()->value();
                // The fit divides a second difference by 1e-8: the last bit of the model's volatility moves the
                // strike and the nominal by up to 1e-5. They are kept for the last date only, where the exponentials
                // of the C library are all correctly rounded; on the way to the others one is off by 0.5003 ulp.
                if (type == BasketGeneratingEngine::Naive || helper->swaption()->exercise()->date(0) == last) {
                    e["strike"] = helper->underlying()->fixedRate();
                    e["nominal"] = helper->underlying()->nominal();
                    e["market_value"] = helper->marketValue();
                }
                helpers.push_back(e);
            }
        } catch (std::exception& e) {
            return json{{"error", e.what()}};
        }
        return helpers;
    };

    for (const auto& x : exercises)
        for (bool spread : {false, true}) {
            json e;
            const Handle<Quote>& zSpread = spread ? oas : noOas;
            const auto swap = ext::make_shared<NonstandardSwap>(
                Swap::Payer, nominals, floatingNominals, fixed, std::vector<Real>(5, 0.032),
                Thirty360(Thirty360::BondBasis), floating, index6m, 1.0, 0.0, Actual360());
            NonstandardSwaption swaption(swap, x.second);
            const auto engine = ext::make_shared<Gaussian1dNonstandardSwaptionEngine>(model, 64, 7.0, true, false,
                                                                                      zSpread, discount);
            swaption.setPricingEngine(engine);
            e["nonstandard"] = swaption.NPV();

            const auto legs = ext::make_shared<FloatFloatSwap>(Swap::Receiver, 1.0, 1.0, quarterly, index3m,
                                                               Actual360(), floating, index6m, Actual360(), false,
                                                               false, 1.0, 0.001);
            FloatFloatSwaption second(legs, x.second);
            const auto floatFloat = ext::make_shared<Gaussian1dFloatFloatSwaptionEngine>(model, 64, 7.0, true, false,
                                                                                         zSpread, discount);
            second.setPricingEngine(floatFloat);
            e["float_float"] = second.NPV();
            swaption.NPV(); // sets the arguments that the baskets are made for
            for (const auto& i : indexes) {
                if (i.first == "overnight" || i.first == "overnight_empty")
                    continue;
                e["naive_" + i.first] = basket(*engine, x.second, i.second, BasketGeneratingEngine::Naive);
                e["fitted_" + i.first] =
                    basket(*engine, x.second, i.second, BasketGeneratingEngine::MaturityStrikeByDeltaGamma);
            }
            e["naive_no_discount"] = basket(*engine, x.second, noDiscount, BasketGeneratingEngine::Naive);
            out.addCase(x.first + (spread ? "_spread" : ""), json::object(), e);
        }

    out.write();
    return 0;
}
