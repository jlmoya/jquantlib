// migration-harness/cpp/probes/cashflows/cash_flow_default_arguments_probe.cpp
// What C++ takes for the arguments that a caller leaves out. The names of the results end with the number of arguments given.

#include <ql/version.hpp>
#include <ql/cashflows/averagebmacoupon.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/capflooredinflationcoupon.hpp>
#include <ql/cashflows/cashflows.hpp>
#include <ql/cashflows/cashflowvectors.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/cpicoupon.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/inflationcouponpricer.hpp>
#include <ql/cashflows/lineartsrpricer.hpp>
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/callabilityschedule.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <iterator>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json number(Real x) {
        return x == Null<Real>() || std::isnan(x) || std::isinf(x) ? json() : json(x);
    }
    json date(const Date& d) { return d.serialNumber(); }

    json floating(const FloatingRateCoupon& c) {
        return {c.gearing(), c.spread(), c.fixingDays(), date(c.referencePeriodStart()), date(c.referencePeriodEnd()),
                c.dayCounter().name(), c.isInArrears(), date(c.exCouponDate())};
    }
    json capped(const CappedFlooredCoupon& c) {
        json j = floating(c);
        j.push_back(number(c.cap()));
        j.push_back(number(c.floor()));
        return j;
    }
    json overnight(const OvernightIndexedCoupon& c) {
        json j = floating(c);
        j.push_back(c.fixingDates().size());
        j.push_back(c.averagingMethod() == RateAveraging::Compound);
        j.push_back(c.lockoutDays());
        j.push_back(c.applyObservationShift());
        j.push_back(c.compoundSpreadDaily());
        j.push_back(date(c.rateComputationStartDate()));
        j.push_back(date(c.rateComputationEndDate()));
        j.push_back(c.rate());
        return j;
    }
    json yoy(const CappedFlooredYoYInflationCoupon& c) {
        return {c.gearing(), c.spread(), date(c.referencePeriodStart()), date(c.referencePeriodEnd()),
                number(c.cap()), number(c.floor())};
    }
    json cpi(const CPICoupon& c) {
        return {number(c.baseCPI()), date(c.baseDate()), date(c.referencePeriodStart()), date(c.referencePeriodEnd()),
                date(c.exCouponDate())};
    }
}

int main() {
    ReferenceWriter out("cashflows/cash_flow_default_arguments", QL_VERSION, "cash_flow_default_arguments_probe");
    const Date today(15, September, 2025);
    Settings::instance().evaluationDate() = today;
    const auto flat = ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed());
    const Handle<YieldTermStructure> curve(flat);
    const Date nullDate;
    const Date later = today + 40, npvDate = today + 60;

    // ---- the leg of these functions pays a coupon on the evaluation date
    Leg leg = FixedRateLeg(Schedule(Date(15, March, 2024), Date(15, March, 2028), 6 * Months, TARGET(), Unadjusted,
                                    Unadjusted, DateGeneration::Backward, false))
                  .withNotionals(100.0)
                  .withCouponRates(0.04, Actual365Fixed());
    leg.push_back(ext::make_shared<Redemption>(100.0, Date(15, March, 2028)));
    const InterestRate y(0.05, Thirty360(Thirty360::BondBasis), Compounded, Semiannual);
    const Rate r = 0.05;
    const DayCounter dc = Thirty360(Thirty360::BondBasis);
    const Compounding comp = Compounded;
    const Frequency freq = Semiannual;
    const Real price = 101.0;
    {
        json j;
        j["isExpired/1"] = CashFlows::isExpired(leg);
        j["previousCashFlow/1"] = std::distance(CashFlows::previousCashFlow(leg), leg.crend()) - 1;
        j["previousCashFlow/2"] = std::distance(CashFlows::previousCashFlow(leg, false), leg.crend()) - 1;
        j["nextCashFlow/1"] = std::distance(leg.cbegin(), CashFlows::nextCashFlow(leg));
        j["nextCashFlow/2"] = std::distance(leg.cbegin(), CashFlows::nextCashFlow(leg, true));
        j["previousCashFlowDate/1"] = date(CashFlows::previousCashFlowDate(leg));
        j["nextCashFlowDate/1"] = date(CashFlows::nextCashFlowDate(leg));
        j["previousCashFlowAmount/1"] = CashFlows::previousCashFlowAmount(leg);
        j["nextCashFlowAmount/1"] = CashFlows::nextCashFlowAmount(leg);
        j["previousCouponRate/1"] = CashFlows::previousCouponRate(leg);
        j["nextCouponRate/1"] = CashFlows::nextCouponRate(leg);
        j["nominal/1"] = CashFlows::nominal(leg);
        j["accrualStartDate/1"] = date(CashFlows::accrualStartDate(leg));
        j["accrualEndDate/1"] = date(CashFlows::accrualEndDate(leg));
        j["referencePeriodStart/1"] = date(CashFlows::referencePeriodStart(leg));
        j["referencePeriodEnd/1"] = date(CashFlows::referencePeriodEnd(leg));
        j["accrualPeriod/1"] = CashFlows::accrualPeriod(leg);
        j["accrualDays/1"] = CashFlows::accrualDays(leg);
        j["accruedPeriod/1"] = CashFlows::accruedPeriod(leg);
        j["accruedDays/1"] = CashFlows::accruedDays(leg);
        j["accruedAmount/1"] = CashFlows::accruedAmount(leg);
        out.addCase("CashFlows, dates", json::object(), j);
    }
    {
        json j;
        const auto pair = [](const std::pair<Real, Real>& p) { return json{p.first, p.second}; };
        j["npv/3"] = CashFlows::npv(leg, *flat, true);
        j["bps/3"] = CashFlows::bps(leg, *flat, true);
        j["npv/4"] = CashFlows::npv(leg, *flat, true, later);
        j["bps/4"] = CashFlows::bps(leg, *flat, true, later);
        j["npvbps/2"] = pair(CashFlows::npvbps(leg, *flat));
        j["npvbps/3"] = pair(CashFlows::npvbps(leg, *flat, true));
        j["npvbps/4"] = pair(CashFlows::npvbps(leg, *flat, true, later));
        j["atmRate/4"] = CashFlows::atmRate(leg, *flat, true, later);
        j["atmRate/5"] = CashFlows::atmRate(leg, *flat, true, later, npvDate);
        j["npv, spread/5"] = CashFlows::npv(leg, flat, 0.01, comp, freq);
        j["npv, spread/6"] = CashFlows::npv(leg, flat, 0.01, comp, freq, true);
        j["npv, spread/7"] = CashFlows::npv(leg, flat, 0.01, comp, freq, true, later);
        j["zSpread/5"] = CashFlows::zSpread(leg, price, flat, comp, freq);
        j["zSpread/6"] = CashFlows::zSpread(leg, price, flat, comp, freq, true);
        j["zSpread/7"] = CashFlows::zSpread(leg, price, flat, comp, freq, true, later);
        j["zSpread/9"] = CashFlows::zSpread(leg, price, flat, comp, freq, true, later, npvDate, 1.0e-4);
        j["zSpread/10"] = CashFlows::zSpread(leg, price, flat, comp, freq, true, later, npvDate, 1.0e-4, 50);
        out.addCase("CashFlows, curve", json::object(), j);
    }
    {
        json j;
#define YIELD_FUNCTION(f)                                              \
        j[#f "/2"] = CashFlows::f(leg, y);                             \
        j[#f "/3"] = CashFlows::f(leg, y, true);                       \
        j[#f "/4"] = CashFlows::f(leg, y, true, later);                \
        j[#f "/5"] = CashFlows::f(leg, r, dc, comp, freq);             \
        j[#f "/6"] = CashFlows::f(leg, r, dc, comp, freq, true);       \
        j[#f "/7"] = CashFlows::f(leg, r, dc, comp, freq, true, later);
        YIELD_FUNCTION(npv)
        YIELD_FUNCTION(bps)
        YIELD_FUNCTION(convexity)
        YIELD_FUNCTION(basisPointValue)
        YIELD_FUNCTION(yieldValueBasisPoint)
        j["duration/3"] = CashFlows::duration(leg, y, Duration::Simple);
        j["duration/4"] = CashFlows::duration(leg, y, Duration::Simple, true);
        j["duration/5"] = CashFlows::duration(leg, y, Duration::Simple, true, later);
        j["duration/6"] = CashFlows::duration(leg, r, dc, comp, freq, Duration::Macaulay);
        j["duration/7"] = CashFlows::duration(leg, r, dc, comp, freq, Duration::Macaulay, true);
        j["duration/8"] = CashFlows::duration(leg, r, dc, comp, freq, Duration::Macaulay, true, later);
        j["yield/5"] = CashFlows::yield(leg, price, dc, comp, freq);
        j["yield/6"] = CashFlows::yield(leg, price, dc, comp, freq, true);
        j["yield/7"] = CashFlows::yield(leg, price, dc, comp, freq, true, later);
        j["yield/9"] = CashFlows::yield(leg, price, dc, comp, freq, true, later, npvDate, 1.0e-4);
        j["yield/10"] = CashFlows::yield(leg, price, dc, comp, freq, true, later, npvDate, 1.0e-4, 50);
        out.addCase("CashFlows, yield", json::object(), j);
    }

    // ---- coupons
    const Date pay(20, March, 2026), start(16, September, 2025), end(16, March, 2026);
    const Date refStart(1, September, 2025), refEnd(1, April, 2026), ex(10, March, 2026);
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto swapIndex = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    const auto estr = ext::make_shared<Estr>(curve);
    {
        json j;
        j["6"] = floating(FloatingRateCoupon(pay, 100.0, start, end, 3, euribor));
        j["7"] = floating(FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0));
        j["8"] = floating(FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01));
        j["10"] = floating(FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, refStart, refEnd));
        j["11"] = floating(FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, refStart, refEnd, dc));
        out.addCase("FloatingRateCoupon", json::object(), j);
    }
    {
        json j;
        const auto bma = ext::make_shared<BMAIndex>(curve);
        j["6"] = floating(AverageBMACoupon(pay, 100.0, start, end, bma, 2.0));
        j["9"] = floating(AverageBMACoupon(pay, 100.0, start, end, bma, 2.0, 0.01, refStart, refEnd));
        out.addCase("AverageBMACoupon", json::object(), j);
    }
    {
        json j;
        const auto ibor = ext::make_shared<IborCoupon>(pay, 100.0, start, end, 3, euribor);
        j["CappedFlooredCoupon/2"] = capped(CappedFlooredCoupon(ibor, 0.05));
        j["CappedFlooredIborCoupon/9"] = capped(CappedFlooredIborCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, 0.05));
        j["CappedFlooredCmsCoupon/9"] = capped(CappedFlooredCmsCoupon(pay, 100.0, start, end, 3, swapIndex, 2.0, 0.01, 0.05));
        out.addCase("capped coupons", json::object(), j);
    }
    {
        json j;
        const auto rpi = ext::make_shared<UKRPI>();
        const auto yy = ext::make_shared<YoYInflationIndex>(rpi);
        const auto flatCPI = CPI::Flat;
        const Period lag(3, Months);
        const auto underlying = ext::make_shared<YoYInflationCoupon>(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0);
        j["YoYInflationCoupon/10"] = json{underlying->gearing(), underlying->spread()};
        j["2"] = yoy(CappedFlooredYoYInflationCoupon(underlying, 0.05));
        j["9"] = yoy(CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc));
        j["10"] = yoy(CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0));
        j["11"] = yoy(CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01));
        j["12"] = yoy(CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01, 0.05));
        j["13"] = yoy(CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01, 0.05, 0.02));
        const Date base(1, June, 2025);
        j["CPICoupon with base CPI/12"] = cpi(CPICoupon(250.0, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd));
        j["CPICoupon with base date/10"] = cpi(CPICoupon(base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01));
        j["CPICoupon with base date/12"] = cpi(CPICoupon(base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd));
        j["CPICoupon with both/11"] = cpi(CPICoupon(250.0, base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01));
        j["CPICoupon with both/13"] = cpi(CPICoupon(250.0, base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd));
        out.addCase("inflation coupons", json::object(), j);
    }
    {
        json j;
        const Schedule resets(std::vector<Date>{start, Date(16, December, 2025), end}, TARGET());
        const auto multiple = [](const MultipleResetsCoupon& c) {
            json k = floating(c);
            k.push_back(c.rateSpread());
            return k;
        };
        j["6"] = multiple(MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0));
        j["7"] = multiple(MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01));
        j["8"] = multiple(MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01, 0.02));
        j["10"] = multiple(MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01, 0.02, refStart, refEnd));
        out.addCase("MultipleResetsCoupon", json::object(), j);
    }
    {
        json j;
        const auto simple = RateAveraging::Simple, compound = RateAveraging::Compound;
        // late enough for a lookback to need no past fixing
        const Date from(16, October, 2025), to(16, April, 2026), paid(20, April, 2026);
        const Date rateStart(17, October, 2025), rateEnd(14, April, 2026);
        j["6"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0));
        j["7"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01));
        j["9"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd));
        j["10"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc));
        j["11"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, true));
        j["12"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, true, simple));
        j["13"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false, compound, 5));
        j["14"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false, compound, 5, 2));
        j["15"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false, compound, 5, 2, true));
        j["19"] = overnight(OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false, compound, 5, 2, true, true,
                                                   rateStart, rateEnd, ex));
        const auto naked = [&](const CappedFlooredOvernightIndexedCoupon& c) {
            return json{number(c.cap()), number(c.floor()), c.nakedOption(), c.dailyCapFloor()};
        };
        const auto u = ext::make_shared<OvernightIndexedCoupon>(paid, 100.0, from, to, estr);
        j["capped/1"] = naked(CappedFlooredOvernightIndexedCoupon(u));
        j["capped/2"] = naked(CappedFlooredOvernightIndexedCoupon(u, 0.05));
        j["capped/4"] = naked(CappedFlooredOvernightIndexedCoupon(u, 0.05, 0.01, true));
        out.addCase("overnight coupons", json::object(), j);
    }

    // ---- pricers
    {
        json j;
        const Handle<SwaptionVolatilityStructure> vol(
            ext::make_shared<ConstantSwaptionVolatility>(0, TARGET(), Following, 0.2, Actual365Fixed()));
        const Handle<Quote> reversion(ext::make_shared<SimpleQuote>(0.02));
        const auto rate = [&](const ext::shared_ptr<FloatingRateCouponPricer>& p) {
            CmsCoupon c(Date(16, September, 2030), 100.0, Date(16, September, 2029), Date(16, September, 2030), 2, swapIndex);
            c.setPricer(p);
            return c.rate();
        };
        const auto model = GFunctionFactory::Standard;
        j["NumericHaganPricer/4"] = rate(ext::make_shared<NumericHaganPricer>(vol, model, reversion, 0.005));
        j["NumericHaganPricer/5"] = rate(ext::make_shared<NumericHaganPricer>(vol, model, reversion, 0.005, 0.5));
        j["NumericHaganPricer/6"] = rate(ext::make_shared<NumericHaganPricer>(vol, model, reversion, 0.005, 0.5, 1.0e-4));
        const Handle<YieldTermStructure> other(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
        j["LinearTsrPricer/3"] = rate(ext::make_shared<LinearTsrPricer>(vol, reversion, other));
        const LinearTsrPricer::Settings defaults;
        const auto with = [&](const LinearTsrPricer::Settings& s) {
            return rate(ext::make_shared<LinearTsrPricer>(vol, reversion, other, s));
        };
        j["LinearTsrPricer/4"] = with(LinearTsrPricer::Settings().withRateBound(0.01, 0.10));
        j["withRateBound/1"] = with(LinearTsrPricer::Settings().withRateBound(0.01));
        j["withVegaRatio/0"] = with(LinearTsrPricer::Settings().withVegaRatio());
        j["withPriceThreshold/0"] = with(LinearTsrPricer::Settings().withPriceThreshold());
        j["withBSStdDevs/0"] = with(LinearTsrPricer::Settings().withBSStdDevs());

        const auto averaged = [&](const ext::shared_ptr<FloatingRateCouponPricer>& p) {
            OvernightIndexedCoupon c(pay, 100.0, start, end, estr);
            c.setPricer(p);
            return c.rate();
        };
        using Averaging = ArithmeticAveragedOvernightIndexedCouponPricer;
        const Handle<OptionletVolatilityStructure> none;
        j["ArithmeticAveraged/1"] = averaged(ext::make_shared<Averaging>(0.05));
        j["ArithmeticAveraged/2"] = averaged(ext::make_shared<Averaging>(0.05, 0.01));
        j["ArithmeticAveraged/4"] = averaged(ext::make_shared<Averaging>(0.05, 0.01, true, none));
        j["Compounding/1"] = averaged(ext::make_shared<CompoundingOvernightIndexedCouponPricer>(none));
        out.addCase("pricers", json::object(), j);
    }

    // ---- legs
    {
        json j;
        const Schedule s(Date(16, October, 2025), Date(16, October, 2027), 1 * Years, TARGET(), Following, Following,
                         DateGeneration::Backward, false);
        const auto amounts = [](const Leg& l) {
            json k = json::array();
            for (const auto& c : l) k.push_back(c->amount());
            return k;
        };
        const Schedule stub(Date(16, March, 2025), Date(16, September, 2027), 1 * Years, TARGET(), Following, Following,
                            DateGeneration::Backward, false);
        j["FixedRateLeg::withCouponRates/3"] = amounts(FixedRateLeg(stub).withNotionals(100.0).withCouponRates(0.05, Actual360(), Compounded));
        j["FixedRateLeg::withCouponRates, several/3"] = amounts(
            FixedRateLeg(stub).withNotionals(100.0).withCouponRates(std::vector<Rate>{0.05, 0.06}, Actual360(), Compounded));
        const Schedule half(Date(16, October, 2025), Date(16, October, 2027), 6 * Months, TARGET(), Following, Following,
                            DateGeneration::Backward, false);
        j["IborLeg::withIndexedCoupons/0"] = amounts(IborLeg(s, euribor).withNotionals(100.0).withIndexedCoupons());
        j["IborLeg::withAtParCoupons/0"] = amounts(IborLeg(s, euribor).withNotionals(100.0).withAtParCoupons());
        const auto flags = [](const Leg& l) {
            const auto c = ext::dynamic_pointer_cast<OvernightIndexedCoupon>(l.front());
            return json{c->applyObservationShift(), c->compoundSpreadDaily()};
        };
        j["OvernightLeg::withObservationShift/0"] = flags(OvernightLeg(half, estr).withNotionals(100.0).withLookbackDays(5).withObservationShift());
        j["OvernightLeg::compoundingSpreadDaily/0"] = flags(OvernightLeg(half, estr).withNotionals(100.0).compoundingSpreadDaily());
        const Leg daily = OvernightLeg(half, estr).withNotionals(100.0).withCaps(0.05).withDailyCapFloor();
        j["OvernightLeg::withDailyCapFloor/0"] = ext::dynamic_pointer_cast<CappedFlooredOvernightIndexedCoupon>(daily.front())->dailyCapFloor();
        out.addCase("legs", json::object(), j);
    }
    out.write();
    return 0;
}
