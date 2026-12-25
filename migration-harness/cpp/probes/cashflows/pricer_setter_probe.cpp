// migration-harness/cpp/probes/cashflows/pricer_setter_probe.cpp
//
// Which coupon pricers setCouponPricer accepts for each kind of coupon, and what setCouponPricers gives to a leg
// with pricers of several kinds.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/cashflows/averagebmacoupon.hpp>
#include <ql/cashflows/blackovernightindexedcouponpricer.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/cmscoupon.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/digitalcmscoupon.hpp>
#include <ql/cashflows/digitaliborcoupon.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/cashflows/rangeaccrual.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/experimental/coupons/cmsspreadcoupon.hpp>
#include <ql/experimental/coupons/digitalcmsspreadcoupon.hpp>
#include <ql/experimental/coupons/lognormalcmsspreadpricer.hpp>
#include <ql/experimental/coupons/swapspreadindex.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

typedef std::pair<std::string, ext::shared_ptr<CashFlow>> NamedFlow;
typedef std::pair<std::string, ext::shared_ptr<FloatingRateCouponPricer>> NamedPricer;

}

int main() {
    ReferenceWriter out("cashflows/pricer_setter", QL_VERSION, "pricer_setter_probe");

    const Date today(24, April, 2007);
    Settings::instance().evaluationDate() = today;
    Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.05, Actual365Fixed()));

    const Date start(24, April, 2008), end(24, April, 2009);
    const Real nominal = 100.0, cap = 0.06, floor = 0.02;
    auto euribor = ext::make_shared<Euribor6M>(curve);
    auto estr = ext::make_shared<Estr>(curve);
    auto bma = ext::make_shared<BMAIndex>(curve);
    auto swap10 = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    auto swap2 = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve);
    auto spreadIndex = ext::make_shared<SwapSpreadIndex>("CMS10Y-2Y", swap10, swap2);
    Schedule monthly(start, end, 1 * Months, TARGET(), Unadjusted, Unadjusted, DateGeneration::Forward, false);
    Schedule halfYears(start, end, 6 * Months, TARGET(), Unadjusted, Unadjusted, DateGeneration::Forward, false);

    auto ibor = [&]() { return ext::make_shared<IborCoupon>(end, nominal, start, end, 2, euribor); };
    auto cms = [&]() { return ext::make_shared<CmsCoupon>(end, nominal, start, end, 2, swap10); };
    auto cmsSpread = [&]() { return ext::make_shared<CmsSpreadCoupon>(end, nominal, start, end, 2, spreadIndex); };
    auto overnight = [&](RateAveraging::Type averaging) {
        return ext::make_shared<OvernightIndexedCoupon>(end, nominal, start, end, estr, 1.0, 0.0, Date(), Date(),
                                                        DayCounter(), false, averaging);
    };

    const std::vector<NamedFlow> flows = {
        {"redemption", ext::make_shared<Redemption>(100.0, end)},
        {"fixed", ext::make_shared<FixedRateCoupon>(end, nominal, 0.04, Actual360(), start, end)},
        {"bma", ext::make_shared<AverageBMACoupon>(end, nominal, start, end, bma)},
        {"ibor", ibor()},
        {"cappedFlooredIbor",
         ext::make_shared<CappedFlooredIborCoupon>(end, nominal, start, end, 2, euribor, 1.0, 0.0, cap, floor)},
        {"cappedFlooredOverIbor", ext::make_shared<CappedFlooredCoupon>(ibor(), cap, floor)},
        {"digitalIbor", ext::make_shared<DigitalIborCoupon>(ibor(), cap)},
        {"cms", cms()},
        {"cappedFlooredCms",
         ext::make_shared<CappedFlooredCmsCoupon>(end, nominal, start, end, 2, swap10, 1.0, 0.0, cap, floor)},
        {"cappedFlooredOverCms", ext::make_shared<CappedFlooredCoupon>(cms(), cap, floor)},
        {"digitalCms", ext::make_shared<DigitalCmsCoupon>(cms(), cap)},
        {"cmsSpread", cmsSpread()},
        {"cappedFlooredCmsSpread",
         ext::make_shared<CappedFlooredCmsSpreadCoupon>(end, nominal, start, end, 2, spreadIndex, 1.0, 0.0, cap,
                                                        floor)},
        {"cappedFlooredOverCmsSpread", ext::make_shared<CappedFlooredCoupon>(cmsSpread(), cap, floor)},
        {"digitalCmsSpread", ext::make_shared<DigitalCmsSpreadCoupon>(cmsSpread(), cap)},
        {"overnightCompound", overnight(RateAveraging::Compound)},
        {"overnightSimple", overnight(RateAveraging::Simple)},
        {"cappedFlooredOvernightCompound",
         ext::make_shared<CappedFlooredOvernightIndexedCoupon>(overnight(RateAveraging::Compound), cap, floor)},
        {"cappedFlooredOvernightSimple",
         ext::make_shared<CappedFlooredOvernightIndexedCoupon>(overnight(RateAveraging::Simple), cap, floor)},
        {"rangeAccrual",
         ext::make_shared<RangeAccrualFloatersCoupon>(end, nominal, euribor, start, end, 2, Actual360(), 1.0, 0.0,
                                                      Date(), Date(), monthly, 0.0, 0.1)},
        {"multipleResets", ext::make_shared<MultipleResetsCoupon>(end, nominal, halfYears, 2, euribor)}};

    Handle<SwaptionVolatilityStructure> swaptionVol(
        ext::make_shared<ConstantSwaptionVolatility>(today, NullCalendar(), Following, 0.2, Actual365Fixed()));
    auto cmsPricer = ext::make_shared<AnalyticHaganPricer>(swaptionVol, GFunctionFactory::Standard,
                                                           Handle<Quote>(ext::make_shared<SimpleQuote>(0.01)));
    auto smile = ext::make_shared<FlatSmileSection>(start, 0.2, Actual365Fixed());
    const std::vector<NamedPricer> pricers = {
        {"blackIbor", ext::make_shared<BlackIborCouponPricer>()},
        {"analyticHagan", cmsPricer},
        {"lognormalCmsSpread",
         ext::make_shared<LognormalCmsSpreadPricer>(cmsPricer, Handle<Quote>(ext::make_shared<SimpleQuote>(0.6)),
                                                    curve)},
        {"compoundingOvernight", ext::make_shared<CompoundingOvernightIndexedCouponPricer>()},
        {"averagingOvernight", ext::make_shared<ArithmeticAveragedOvernightIndexedCouponPricer>()},
        {"blackCompoundingOvernight", ext::make_shared<BlackCompoundingOvernightIndexedCouponPricer>()},
        {"blackAveragingOvernight", ext::make_shared<BlackAveragingOvernightIndexedCouponPricer>()},
        {"rangeAccrualByBgm", ext::make_shared<RangeAccrualPricerByBgm>(0.5, smile, smile, false, false)},
        {"compoundingResets", ext::make_shared<CompoundingMultipleResetsPricer>()}};

    for (const auto& flow : flows) {
        json accepted = json::array();
        for (const auto& pricer : pricers) {
            auto coupon = ext::dynamic_pointer_cast<FloatingRateCoupon>(flow.second);
            try {
                setCouponPricer(Leg(1, flow.second), pricer.second);
                accepted.push_back(coupon != nullptr && coupon->pricer() != pricer.second ? "not set" : "yes");
            } catch (std::exception&) {
                accepted.push_back("no");
            }
        }
        out.addCase(flow.first, json{{"cashflow", flow.first}}, json{{"accepted", accepted}});
    }

    // each coupon takes the first pricer that fits; one that fits none keeps what it had
    Leg leg = {ibor(), cms(), cmsSpread(), overnight(RateAveraging::Compound)};
    auto ownPricer = ext::dynamic_pointer_cast<FloatingRateCoupon>(leg[3])->pricer();
    setCouponPricers(leg, pricers[0].second, pricers[1].second, pricers[2].second);
    json used = json::array();
    for (const auto& flow : leg) {
        auto pricer = ext::dynamic_pointer_cast<FloatingRateCoupon>(flow)->pricer();
        std::string name = pricer == ownPricer ? "own" : "other";
        for (const auto& p : pricers)
            if (p.second == pricer)
                name = p.first;
        used.push_back(name);
    }
    out.addCase("firstMatching", json{{"leg", "ibor, cms, cmsSpread, overnightCompound"}}, json{{"used", used}});

    out.write();
    return 0;
}
