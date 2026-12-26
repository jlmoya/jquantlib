// migration-harness/cpp/probes/experimental/swaptions/irregular_swaptions_probe.cpp
//
// Swaptions on swaps with nominals and rates that change, priced with the basket of Hagan.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/cashflows/cashflowvectors.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/swaptions/haganirregularswaptionengine.hpp>
#include <ql/experimental/swaptions/irregularswaption.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/termstructures/volatility/optionlet/constantoptionletvol.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>

#include <sstream>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    template <class F>
    std::string messageOf(F f) {
        try {
            f();
            return "";
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    struct Market {
        Date today = Date(16, September, 2015);
        Handle<YieldTermStructure> curve;
        ext::shared_ptr<IborIndex> index;
        Date start;

        Market() {
            Settings::instance().evaluationDate() = today;
            curve = Handle<YieldTermStructure>(ext::make_shared<ZeroCurve>(
                std::vector<Date>{today, today + 1 * Years, today + 3 * Years, today + 5 * Years, today + 12 * Years},
                std::vector<Rate>{0.010, 0.013, 0.018, 0.022, 0.030}, Actual365Fixed()));
            index = ext::make_shared<Euribor6M>(curve);
            start = TARGET().advance(today, 2 * Years);
        }

        Schedule schedule(const Period& tenor) const {
            return Schedule(start, start + 5 * Years, tenor, TARGET(), ModifiedFollowing, ModifiedFollowing,
                            DateGeneration::Backward, false);
        }

        Leg fixed(const std::vector<Real>& nominals, const std::vector<Rate>& rates) const {
            return FixedRateLeg(schedule(1 * Years)).withNotionals(nominals)
                .withCouponRates(rates, Thirty360(Thirty360::BondBasis));
        }

        Leg floating(const std::vector<Real>& nominals, Spread spread, bool inArrears = false) const {
            std::vector<Real> each;
            for (Real n : nominals) {
                each.push_back(n);
                each.push_back(n);
            }
            Leg leg = IborLeg(schedule(6 * Months), index).withNotionals(each).withSpreads(spread)
                          .withPaymentDayCounter(Actual360()).inArrears(inArrears);
            if (inArrears)
                setCouponPricer(leg, ext::make_shared<BlackIborCouponPricer>(
                                         Handle<OptionletVolatilityStructure>(ext::make_shared<ConstantOptionletVolatility>(
                                             0, TARGET(), ModifiedFollowing, 0.20, Actual365Fixed()))));
            return leg;
        }

        Handle<SwaptionVolatilityStructure> volatility(Volatility v, VolatilityType type = Normal) const {
            return Handle<SwaptionVolatilityStructure>(ext::make_shared<ConstantSwaptionVolatility>(
                0, TARGET(), ModifiedFollowing, v, Actual365Fixed(), type));
        }

        ext::shared_ptr<Exercise> exercise() const { return ext::make_shared<EuropeanExercise>(start); }
    };

    const std::vector<std::pair<std::string, std::vector<Real>>> nominals = {
        {"constant", {100.0, 100.0, 100.0, 100.0, 100.0}},
        {"amortizing", {100.0, 80.0, 60.0, 40.0, 20.0}},
        {"accreting", {100.0, 110.0, 121.0, 133.1, 146.41}},
        {"roller coaster", {100.0, 150.0, 50.0, 75.0, 25.0}}};
    const std::vector<Rate> rates = {0.02, 0.022, 0.025, 0.03, 0.032};

}

int main() {
    ReferenceWriter out("experimental/swaptions/irregular_swaptions", QL_VERSION, "irregular_swaptions_probe");
    const Market market;

    for (const auto& n : nominals)
        for (Spread spread : {0.0, 0.003})
            for (Swap::Type type : {Swap::Payer, Swap::Receiver}) {
                const auto swap = ext::make_shared<IrregularSwap>(type, market.fixed(n.second, rates),
                                                                  market.floating(n.second, spread));
                json e;
                IrregularSwaption swaption(swap, market.exercise());
                for (Volatility v : {0.003, 0.008}) {
                    swaption.setPricingEngine(
                        ext::make_shared<HaganIrregularSwaptionEngine>(market.volatility(v), market.curve));
                    e["prices"].push_back(swaption.NPV());
                }
                HaganIrregularSwaptionEngine::Basket basket(swap, market.curve, market.volatility(0.003));
                const Array weights = basket.compute(0.001);
                e["weights"] = std::vector<Real>(weights.begin(), weights.end());
                e["defect"] = basket(0.001);
                e["lambda"] = basket.lambda();
                for (Size i = 0; i < 5; ++i) {
                    const auto member = basket.component(i);
                    e["fixed rates"].push_back(member->fixedRate());
                    e["maturities"].push_back(member->maturityDate().serialNumber());
                }
                swap->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(market.curve));
                e["swap"] = {swap->NPV(), swap->fixedLegNPV(), swap->floatingLegNPV(), swap->fixedLegBPS(),
                             swap->floatingLegBPS(), swap->fairRate(), swap->fairSpread()};
                out.addCase(n.first + (type == Swap::Payer ? ", payer" : ", receiver") +
                                (spread == 0.0 ? "" : ", spread"),
                            {{"nominals", n.second}, {"spread", spread}, {"type", int(type)}}, e);
            }

    {
        const std::vector<Real>& n = nominals[1].second;
        const auto swap =
            ext::make_shared<IrregularSwap>(Swap::Payer, market.fixed(n, rates), market.floating(n, 0.0));
        const auto priced = [&](const ext::shared_ptr<IrregularSwap>& s, const ext::shared_ptr<Exercise>& exercise,
                                const Handle<SwaptionVolatilityStructure>& volatility) {
            IrregularSwaption swaption(s, exercise);
            swaption.setPricingEngine(ext::make_shared<HaganIrregularSwaptionEngine>(volatility, market.curve));
            return swaption.NPV();
        };
        json e;
        e["bermudan"] = messageOf([&] {
            priced(swap, ext::make_shared<BermudanExercise>(std::vector<Date>{market.start, market.start + 1 * Years}),
                   market.volatility(0.005));
        });
        e["lognormal volatility"] =
            messageOf([&] { priced(swap, market.exercise(), market.volatility(0.2, ShiftedLognormal)); });
        e["in arrears"] = messageOf([&] {
            priced(ext::make_shared<IrregularSwap>(Swap::Payer, market.fixed(n, rates), market.floating(n, 0.0, true)),
                   market.exercise(), market.volatility(0.005));
        });
        e["no swap"] = messageOf([&] {
            IrregularSwaption::arguments arguments;
            arguments.validate();
        });
        e["fixed leg of a basket"] = messageOf([&] {
            HaganIrregularSwaptionEngine::Basket(
                ext::make_shared<IrregularSwap>(Swap::Payer, market.floating(n, 0.0), market.floating(n, 0.0)),
                market.curve, market.volatility(0.005));
        });
        e["floating leg of a basket"] = messageOf([&] {
            HaganIrregularSwaptionEngine::Basket(
                ext::make_shared<IrregularSwap>(Swap::Payer, market.fixed(n, rates), market.fixed(n, rates)),
                market.curve, market.volatility(0.005));
        });
        e["implied volatility"] = messageOf([&] {
            IrregularSwaption swaption(swap, market.exercise());
            swaption.setPricingEngine(
                ext::make_shared<HaganIrregularSwaptionEngine>(market.volatility(0.005), market.curve));
            swaption.impliedVolatility(1.0, market.curve, 0.1);
        });
        e["implied volatility after the exercise"] = messageOf([&] {
            IrregularSwaption swaption(swap, ext::make_shared<EuropeanExercise>(market.today - 1));
            swaption.impliedVolatility(1.0, market.curve, 0.1);
        });
        out.addCase("refusals", {{"evaluation date", "2015-09-16"}}, e);
        json s;
        for (IrregularSettlement::Type t : {IrregularSettlement::Physical, IrregularSettlement::Cash}) {
            std::ostringstream text;
            text << t;
            s.push_back(text.str());
        }
        out.addCase("settlements", {{"types", 2}}, s);
        out.addCase("after the exercise", {{"exercise", "yesterday"}},
                    priced(swap, ext::make_shared<EuropeanExercise>(market.today - 1), market.volatility(0.005)));
    }

    out.write();
    return 0;
}
