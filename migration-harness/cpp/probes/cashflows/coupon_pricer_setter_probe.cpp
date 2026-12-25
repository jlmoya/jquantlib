// migration-harness/cpp/probes/cashflows/coupon_pricer_setter_probe.cpp
// Which coupon pricer setCouponPricer accepts for which kind of coupon, and the error for the others.

#include <ql/version.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/digitalcmscoupon.hpp>
#include <ql/cashflows/digitaliborcoupon.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/cashflows/rangeaccrual.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/experimental/coupons/digitalcmsspreadcoupon.hpp>
#include <ql/experimental/coupons/lognormalcmsspreadpricer.hpp>
#include <ql/indexes/ibor/eonia.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <map>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("cashflows/coupon_pricer_setter", QL_VERSION, "coupon_pricer_setter_probe");
    const Date today(15, January, 2024), start(15, July, 2024), end(15, January, 2025);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual360();
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, dc));
    const auto ibor = ext::make_shared<Euribor6M>(curve);
    const auto ibor3m = ext::make_shared<Euribor3M>(curve);
    const auto cms = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    const auto spread = ext::make_shared<SwapSpreadIndex>(
        "spread", cms, ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve));
    const Schedule resets(start, end, 3 * Months, TARGET(), Following, Following, DateGeneration::Forward, false);

    const auto iborCoupon = [&] { return ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, ibor); };
    const auto cmsCoupon = [&] { return ext::make_shared<CmsCoupon>(end, 100.0, start, end, 2, cms); };
    const auto spreadCoupon = [&] { return ext::make_shared<CmsSpreadCoupon>(end, 100.0, start, end, 2, spread); };
    const auto overnight = [&](RateAveraging::Type averaging) {
        return ext::make_shared<OvernightIndexedCoupon>(end, 100.0, start, end, ext::make_shared<Eonia>(curve), 1.0,
                                                        0.0, Date(), Date(), DayCounter(), false, averaging);
    };
    const std::map<std::string, ext::shared_ptr<CashFlow>> coupons{
        {"cashflow", ext::make_shared<SimpleCashFlow>(1.0, end)},
        {"fixed", ext::make_shared<FixedRateCoupon>(end, 100.0, 0.02, dc, start, end)},
        {"ibor", iborCoupon()},
        {"ibor_capped", ext::make_shared<CappedFlooredIborCoupon>(end, 100.0, start, end, 2, ibor, 1.0, 0.0, 0.04)},
        {"ibor_capped_direct", ext::make_shared<CappedFlooredCoupon>(iborCoupon(), 0.04)},
        {"ibor_digital", ext::make_shared<DigitalIborCoupon>(iborCoupon(), 0.04)},
        {"cms", cmsCoupon()},
        {"cms_capped", ext::make_shared<CappedFlooredCmsCoupon>(end, 100.0, start, end, 2, cms, 1.0, 0.0, 0.04)},
        {"cms_capped_direct", ext::make_shared<CappedFlooredCoupon>(cmsCoupon(), 0.04)},
        {"cms_digital", ext::make_shared<DigitalCmsCoupon>(cmsCoupon(), 0.04)},
        {"spread", spreadCoupon()},
        {"spread_capped",
         ext::make_shared<CappedFlooredCmsSpreadCoupon>(end, 100.0, start, end, 2, spread, 1.0, 0.0, 0.04)},
        {"spread_capped_direct", ext::make_shared<CappedFlooredCoupon>(spreadCoupon(), 0.04)},
        {"spread_digital", ext::make_shared<DigitalCmsSpreadCoupon>(spreadCoupon(), 0.04)},
        {"range_accrual",
         ext::make_shared<RangeAccrualFloatersCoupon>(end, 100.0, ibor, start, end, 2, dc, 1.0, 0.0, start, end, resets,
                                                      0.01, 0.05)},
        {"multiple_resets", ext::make_shared<MultipleResetsCoupon>(end, 100.0, resets, 2, ibor3m)},
        {"overnight", overnight(RateAveraging::Compound)},
        {"overnight_averaged", overnight(RateAveraging::Simple)}};

    const Handle<SwaptionVolatilityStructure> swaptionVol(ext::make_shared<ConstantSwaptionVolatility>(
        today, TARGET(), Following, 0.20, dc));
    const auto cmsPricer = ext::make_shared<AnalyticHaganPricer>(
        swaptionVol, GFunctionFactory::Standard, Handle<Quote>(ext::make_shared<SimpleQuote>(0.01)));
    const auto smile = ext::make_shared<FlatSmileSection>(end, 0.20, dc, today);
    const std::map<std::string, ext::shared_ptr<FloatingRateCouponPricer>> pricers{
        {"ibor", ext::make_shared<BlackIborCouponPricer>()},
        {"cms", cmsPricer},
        {"spread", ext::make_shared<LognormalCmsSpreadPricer>(
                       cmsPricer, Handle<Quote>(ext::make_shared<SimpleQuote>(0.5)), curve, 16)},
        {"range_accrual", ext::make_shared<RangeAccrualPricerByBgm>(0.5, smile, smile, false, false)},
        {"multiple_resets", ext::make_shared<CompoundingMultipleResetsPricer>()},
        {"overnight", ext::make_shared<CompoundingOvernightIndexedCouponPricer>()},
        {"overnight_averaged", ext::make_shared<ArithmeticAveragedOvernightIndexedCouponPricer>()}};

    for (const auto& [couponName, coupon] : coupons) {
        json accepted = json::object();
        for (const auto& [pricerName, pricer] : pricers) {
            std::string error;
            try {
                setCouponPricer({coupon}, pricer);
            } catch (std::exception& e) {
                error = e.what();
            }
            accepted[pricerName] = error;
        }
        out.addCase(couponName, json::object(), accepted);
    }

    // The first pricer that fits: the cash flow and the CMS coupon take none and stay as they are.
    const Leg leg{coupons.at("cashflow"), iborCoupon(), overnight(RateAveraging::Simple), cmsCoupon()};
    setCouponPricers(leg, pricers.at("overnight"), pricers.at("overnight_averaged"), pricers.at("ibor"));
    json taken = json::array();
    for (Size i = 1; i < leg.size(); ++i) {
        const auto c = ext::dynamic_pointer_cast<FloatingRateCoupon>(leg[i]);
        std::string name;
        for (const auto& [pricerName, pricer] : pricers)
            if (c->pricer() == pricer)
                name = pricerName;
        taken.push_back(name);
    }
    out.addCase("first_matching", json::object(), taken);

    out.write();
    return 0;
}
