// migration-harness/cpp/probes/cashflows/coupon_pricers_probe.cpp
// Pricers of floating coupons: which volatility they follow after it was replaced, what they and the coupons refuse,
// and the simple cash flows without date or amount.

#include <ql/version.hpp>
#include <ql/cashflows/blackovernightindexedcouponpricer.hpp>
#include <ql/cashflows/cmscoupon.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/optionlet/constantoptionletvol.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    class Counter : public Observer {
      public:
        int count = 0;
        void update() override { ++count; }
    };

    template <class Volatility, class Pricer>
    json followed(const std::function<ext::shared_ptr<Volatility>(const Handle<Quote>&)>& make,
                  const ext::shared_ptr<Pricer>& pricer,
                  const std::function<void(const Handle<Volatility>&)>& set) {
        auto first = ext::make_shared<SimpleQuote>(0.1), second = ext::make_shared<SimpleQuote>(0.2);
        RelinkableHandle<Volatility> h1(make(Handle<Quote>(first))), h2(make(Handle<Quote>(second)));
        Counter counter;
        counter.registerWith(pricer);
        json counts = json::array();
        auto count = [&](const std::function<void()>& f) {
            counter.count = 0;
            f();
            counts.push_back(counter.count);
        };
        count([&] { set(h1); });
        count([&] { first->setValue(0.11); });
        count([&] { second->setValue(0.21); });
        count([&] { set(h2); });
        count([&] { first->setValue(0.12); });
        count([&] { second->setValue(0.22); });
        count([&] { h1.linkTo(ext::shared_ptr<Volatility>()); });
        count([&] { h2.linkTo(ext::shared_ptr<Volatility>()); });
        count([&] { set(Handle<Volatility>()); });
        count([&] { second->setValue(0.23); });
        return counts;
    }

}

int main() {
    ReferenceWriter out("cashflows/coupon_pricers", QL_VERSION, "coupon_pricers_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    auto e6 = ext::make_shared<Euribor6M>(curve);
    auto swap = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    auto estr = ext::make_shared<Estr>(curve);

    auto black = ext::make_shared<BlackIborCouponPricer>();
    auto overnight = ext::make_shared<BlackCompoundingOvernightIndexedCouponPricer>();
    auto hagan = ext::make_shared<AnalyticHaganPricer>(Handle<SwaptionVolatilityStructure>(), GFunctionFactory::Standard,
                                                       Handle<Quote>(ext::make_shared<SimpleQuote>(0.0)));
    const std::function<ext::shared_ptr<OptionletVolatilityStructure>(const Handle<Quote>&)> optionlet =
        [&](const Handle<Quote>& q) {
            return ext::make_shared<ConstantOptionletVolatility>(today, TARGET(), Following, q, Actual365Fixed());
        };
    const std::function<ext::shared_ptr<SwaptionVolatilityStructure>(const Handle<Quote>&)> swaption =
        [&](const Handle<Quote>& q) {
            return ext::make_shared<ConstantSwaptionVolatility>(today, TARGET(), Following, q, Actual365Fixed());
        };
    out.addCase("notifications", json::object(),
                {{"ibor", followed<OptionletVolatilityStructure>(
                              optionlet, black,
                              [&](const Handle<OptionletVolatilityStructure>& h) { black->setCapletVolatility(h); })},
                 {"overnight", followed<OptionletVolatilityStructure>(optionlet, overnight,
                                                                      [&](const Handle<OptionletVolatilityStructure>& h) {
                                                                          overnight->setCapletVolatility(h);
                                                                      })},
                 {"cms", followed<SwaptionVolatilityStructure>(
                             swaption, hagan,
                             [&](const Handle<SwaptionVolatilityStructure>& h) { hagan->setSwaptionVolatility(h); })}});

    const Date start(18, September, 2016), end(18, March, 2017);
    auto ibor = [&] { return ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, e6); };
    auto cms = [&] { return ext::make_shared<CmsCoupon>(end, 100.0, start, end, 2, swap); };
    auto on = [&](RateAveraging::Type averaging) {
        return ext::make_shared<OvernightIndexedCoupon>(end, 100.0, start, end, estr, 1.0, 0.0, Date(), Date(),
                                                        DayCounter(), false, averaging);
    };
    // the period of this index has no time from the 30th to the 31st
    auto monthEnd = ext::make_shared<IborIndex>("End", 1 * Days, 0, EURCurrency(), NullCalendar(), Unadjusted, false,
                                                Thirty360(Thirty360::European), curve);
    auto noTime = ext::make_shared<IborCoupon>(Date(31, October, 2016), 100.0, Date(30, October, 2016),
                                               Date(31, October, 2016), 0, monthEnd, 1.0, 0.0, Date(), Date(),
                                               Actual360());
    noTime->setPricer(black);
    auto past = ext::make_shared<IborCoupon>(end, 100.0, Date(18, March, 2015), end, 2, e6);
    past->setPricer(black);
    auto noCurve = ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, ext::make_shared<Euribor6M>());
    noCurve->setPricer(black);
    auto noAccrual = ext::make_shared<IborCoupon>(start, 100.0, start, start, 2, e6);
    noAccrual->setPricer(black);
    auto withCmsPricer = ibor();
    withCmsPricer->setPricer(hagan);
    auto withIborPricer = cms();
    withIborPricer->setPricer(black);
    auto onCompound = on(RateAveraging::Compound), onSimple = on(RateAveraging::Simple);
    auto averaging = ext::make_shared<BlackAveragingOvernightIndexedCouponPricer>();
    const Handle<OptionletVolatilityStructure> vol(optionlet(Handle<Quote>(ext::make_shared<SimpleQuote>(0.1))));
    auto effective = ext::make_shared<BlackCompoundingOvernightIndexedCouponPricer>(vol, true);
    auto effectiveAveraging = ext::make_shared<BlackAveragingOvernightIndexedCouponPricer>(vol, true);
    overnight->initialize(*onCompound);
    effective->initialize(*onCompound);
    averaging->initialize(*onSimple);
    effectiveAveraging->initialize(*onSimple);
    auto good = ibor();
    good->setPricer(black);
    auto capped = ext::make_shared<BlackIborCouponPricer>();
    capped->initialize(*good);
    auto uncurved = ext::make_shared<BlackIborCouponPricer>();
    uncurved->initialize(*[&] {
        past->setPricer(uncurved);
        return past;
    }());

    json aggregate = json::object();
    auto messages = [&](const std::string& name, const OvernightIndexedCouponPricer& p) {
        const FloatingRateCouponPricer& base = p;
        aggregate[name] = {error([&] { p.swapletPrice(); }),          error([&] { p.capletPrice(0.03); }),
                           error([&] { base.capletRate(0.03); }),     error([&] { p.floorletPrice(0.03); }),
                           error([&] { base.floorletRate(0.03); }),   error([&] { p.capletRate(0.03, true); }),
                           error([&] { p.floorletRate(0.03, false); })};
    };
    messages("compounding", CompoundingOvernightIndexedCouponPricer());
    messages("averaging", ArithmeticAveragedOvernightIndexedCouponPricer());
    out.addCase("no options", json::object(), aggregate);

    out.addCase(
        "refused", json::object(),
        {{"rate without pricer", error([&] { ibor()->rate(); })},
         {"fixing without pricer", error([&] { ibor()->indexFixing(); })},
         {"end date without pricer", error([&] { ibor()->fixingEndDate(); })},
         {"fixing with a CMS pricer", error([&] { withCmsPricer->indexFixing(); })},
         {"CMS coupon with an Ibor pricer", error([&] { withIborPricer->rate(); })},
         {"no time", error([&] { noTime->indexFixing(); })},
         {"no time of the index", error([&] { monthEnd->fixing(Date(30, October, 2016)); })},
         {"no time of the index, no curve", error([&] {
              IborIndex("End", 1 * Days, 0, EURCurrency(), NullCalendar(), Unadjusted, false,
                        Thirty360(Thirty360::European))
                  .fixing(Date(30, October, 2016));
          })},
         {"past fixing missing", error([&] { past->indexFixing(); })},
         {"no curve", error([&] { noCurve->indexFixing(); })},
         {"no accrual", error([&] { noAccrual->rate(); })},
         {"no volatility", error([&] { capped->capletRate(0.03); })},
         {"compounding, no volatility", error([&] { overnight->capletRate(0.03); })},
         {"averaging, no volatility", error([&] { averaging->capletRate(0.03); })},
         {"compounding, effective and daily", error([&] { effective->capletRate(0.03, true); })},
         {"averaging, effective and daily", error([&] { effectiveAveraging->floorletRate(0.03, true); })},
         {"compounding, swaplet price", error([&] { overnight->swapletPrice(); })},
         {"compounding, caplet price", error([&] { overnight->capletPrice(0.03); })},
         {"compounding, floorlet price", error([&] { overnight->floorletPrice(0.03); })},
         {"averaging, swaplet price", error([&] { averaging->swapletPrice(); })},
         {"averaging, caplet price", error([&] { averaging->capletPrice(0.03); })},
         {"averaging, floorlet price", error([&] { averaging->floorletPrice(0.03); })},
         {"averaging a compounded coupon", error([&] { averaging->initialize(*onCompound); })},
         {"overnight pricer, Ibor coupon", error([&] { overnight->initialize(*good); })},
         {"simple cash flow without date", error([&] { SimpleCashFlow(1.0, Date()); })},
         {"simple cash flow without amount", error([&] { SimpleCashFlow(Null<Real>(), today); })}});
    out.write();
    return 0;
}
