// migration-harness/cpp/probes/cashflows/legs_probe.cpp
// Fixed, Ibor, CMS and CPI legs with all dates of their coupons: payment, accrual, reference period, ex-coupon and
// fixing. Then amounts, caps and floors, and what the legs and coupons refuse.

#include <ql/version.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/cmscoupon.hpp>
#include <ql/cashflows/cpicoupon.hpp>
#include <ql/cashflows/digitaliborcoupon.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include <map>
#include <sstream>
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

    // payment, accrual start and end, reference start and end, ex-coupon and fixing date
    json dates(const Leg& leg) {
        json rows = json::array();
        for (const auto& flow : leg) {
            std::ostringstream row;
            row << flow->date().serialNumber();
            if (auto c = ext::dynamic_pointer_cast<Coupon>(flow))
                row << ' ' << c->accrualStartDate().serialNumber() << ' ' << c->accrualEndDate().serialNumber() << ' '
                    << c->referencePeriodStart().serialNumber() << ' ' << c->referencePeriodEnd().serialNumber() << ' '
                    << c->exCouponDate().serialNumber() << ' ' << c->dayCounter().name();
            if (auto c = ext::dynamic_pointer_cast<FloatingRateCoupon>(flow))
                row << ' ' << c->fixingDate().serialNumber();
            rows.push_back(row.str());
        }
        return rows;
    }

    json amounts(const Leg& leg) {
        json values = json::array();
        for (const auto& flow : leg)
            values.push_back(flow->amount());
        return values;
    }

    json accrued(const Leg& leg, const Date& d) {
        json values = json::array();
        for (const auto& flow : leg)
            if (auto c = ext::dynamic_pointer_cast<Coupon>(flow))
                values.push_back(c->accruedAmount(d));
        return values;
    }

}

int main() {
    ReferenceWriter out("cashflows/legs", QL_VERSION, "legs_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const Calendar target = TARGET(), uk = UnitedKingdom();
    Euribor6M(curve).addFixing(Date(15, September, 2015), 0.025);

    // short first and long last period
    const Schedule stubs = MakeSchedule()
                               .from(Date(17, November, 2015))
                               .to(Date(28, June, 2018))
                               .withFirstDate(Date(28, February, 2016))
                               .withNextToLastDate(Date(31, August, 2017))
                               .withTenor(6 * Months)
                               .withCalendar(target)
                               .withConvention(ModifiedFollowing)
                               .endOfMonth();
    const Schedule regular = MakeSchedule()
                                 .from(Date(18, September, 2015))
                                 .to(Date(18, September, 2018))
                                 .withTenor(6 * Months)
                                 .withCalendar(target)
                                 .withConvention(ModifiedFollowing);
    const Schedule bare(std::vector<Date>{Date(18, September, 2015), Date(7, January, 2016), Date(2, November, 2016),
                                           Date(1, May, 2017)}, target);
    const std::map<std::string, Schedule> schedules = {{"stubs", stubs}, {"regular", regular}, {"bare", bare}};

    for (const auto& [name, schedule] : schedules) {
        const Leg fixed = FixedRateLeg(schedule)
                              .withNotionals({100.0, 200.0})
                              .withCouponRates({InterestRate(0.04, Thirty360(Thirty360::BondBasis), Compounded, Semiannual),
                                                InterestRate(0.05, Actual365Fixed(), Compounded, Quarterly)})
                              .withFirstPeriodDayCounter(ActualActual(ActualActual::ISMA))
                              .withLastPeriodDayCounter(Actual360())
                              .withPaymentLag(2)
                              .withPaymentCalendar(uk)
                              .withPaymentAdjustment(Preceding)
                              .withExCouponPeriod(7 * Days, target, Preceding, false);
        out.addCase("fixed, " + name, json::object(),
                    {{"dates", dates(fixed)},
                     {"amounts", amounts(fixed)},
                     {"accrued", accrued(fixed, Date(16, February, 2016))}});
        const Leg simple = FixedRateLeg(schedule).withNotionals(100.0).withCouponRates({0.04, 0.05}, Actual360());
        const Leg annual = FixedRateLeg(schedule).withNotionals(100.0).withCouponRates(0.04, Actual360(), Compounded, Annual);
        out.addCase("fixed from rates, " + name, json::object(),
                    {{"simple", amounts(simple)}, {"annual", amounts(annual)}, {"dates", dates(simple)}});

        const Leg ibor = IborLeg(schedule, ext::make_shared<Euribor6M>(curve))
                             .withNotionals({100.0, 200.0})
                             .withPaymentDayCounter(Actual365Fixed())
                             .withFixingDays(3)
                             .withGearings({1.0, 0.0, 1.5})
                             .withSpreads({0.001, 0.02})
                             .withPaymentLag(2)
                             .withPaymentCalendar(uk)
                             .withPaymentAdjustment(ModifiedFollowing)
                             .withExCouponPeriod(1 * Months, Calendar(), Unadjusted, true)
                             .withFixingConvention(Following);
        out.addCase("ibor, " + name, json::object(), {{"dates", dates(ibor)}, {"amounts", amounts(ibor)}});
        const Leg zero = IborLeg(schedule, ext::make_shared<Euribor6M>(curve))
                             .withNotionals(100.0)
                             .withPaymentDayCounter(Thirty360(Thirty360::BondBasis))
                             .withZeroPayments()
                             .withExCouponPeriod(5 * Days, target, Preceding);
        out.addCase("ibor paid at the end, " + name, json::object(), {{"dates", dates(zero)}, {"amounts", amounts(zero)}});
        const Leg arrears = IborLeg(schedule, ext::make_shared<Euribor6M>(curve))
                                .withNotionals(100.0)
                                .withFixingDays(200)
                                .withCaps(0.05)
                                .withFloors({0.01, Null<Rate>()})
                                .inArrears()
                                .withExCouponPeriod(10 * Days, uk, Following)
                                .withFixingConvention(ModifiedFollowing);
        out.addCase("ibor in arrears, " + name, json::object(), {{"dates", dates(arrears)}});

        const Leg cms = CmsLeg(schedule, ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve))
                            .withNotionals(100.0)
                            .withFixingDays(20)
                            .withCaps({0.05, Null<Rate>()})
                            .withFixingConvention(Following)
                            .withExCouponPeriod(3 * Days, Calendar(), Preceding, false);
        out.addCase("cms, " + name, json::object(), {{"dates", dates(cms)}});

        const Leg cpi = CPILeg(schedule, ext::make_shared<UKRPI>(), 250.0, 3 * Months)
                            .withNotionals(100.0)
                            .withFixedRates({0.01, 0.0, 0.02})
                            .withFloors(std::vector<Rate>(1, Null<Rate>()))
                            .withPaymentCalendar(uk)
                            .withPaymentAdjustment(Following)
                            .withObservationInterpolation(CPI::Flat)
                            .withExCouponPeriod(6 * Days, uk, Preceding, false);
        out.addCase("cpi, " + name, json::object(), {{"dates", dates(cpi)}});
    }

    // a CPI leg with the interpolation that it has by default
    json interpolations = json::array();
    for (const auto& flow : Leg(CPILeg(regular, ext::make_shared<UKRPI>(), 250.0, 3 * Months)
                                    .withNotionals(100.0)
                                    .withFixedRates(0.01))) {
        if (auto c = ext::dynamic_pointer_cast<CPICoupon>(flow))
            interpolations.push_back((int)c->observationInterpolation());
        else
            interpolations.push_back((int)ext::dynamic_pointer_cast<CPICashFlow>(flow)->interpolation());
    }
    out.addCase("cpi, default interpolation", json::object(), interpolations);

    // capped and floored coupons
    auto e6 = ext::make_shared<Euribor6M>(curve);
    const Date start(18, September, 2016), end(18, March, 2017), ex(10, March, 2017);
    json capped;
    auto describe = [](const CappedFlooredCoupon& c) {
        return json{{"capped", c.isCapped()},
                    {"floored", c.isFloored()},
                    {"cap missing", c.cap() == Null<Rate>()},
                    {"floor missing", c.floor() == Null<Rate>()},
                    {"effective cap missing", c.effectiveCap() == Null<Rate>()},
                    {"effective floor missing", c.effectiveFloor() == Null<Rate>()},
                    {"levels", {c.isCapped() ? c.effectiveCap() : 0.0, c.isFloored() ? c.effectiveFloor() : 0.0}},
                    {"dates", {c.exCouponDate().serialNumber(), c.fixingDate().serialNumber()}}};
    };
    int number = 0;
    for (Real gearing : {1.5, -2.0})
        for (const auto& [cap, floor] : std::vector<std::pair<Rate, Rate>>{
                 {0.05, 0.01}, {0.05, Null<Rate>()}, {Null<Rate>(), 0.01}, {Null<Rate>(), Null<Rate>()}})
            capped[std::to_string(++number)] =
                describe(CappedFlooredIborCoupon(end, 100.0, start, end, 2, e6, gearing, 0.001, cap, floor, Date(), Date(),
                                                 Actual360(), false, ex, Following));
    out.addCase("capped", json::object(), capped);

    auto underlying = ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, e6, 1.0, 0.0, Date(), Date(), Actual360(),
                                                   false, ex, Following);
    const DigitalIborCoupon digital(underlying, 0.03, Position::Long);
    out.addCase("digital", json::object(),
                {{"dates",
                  {digital.exCouponDate().serialNumber(), digital.fixingDate().serialNumber(),
                   underlying->fixingDate().serialNumber()}}});

    const std::vector<Real> many(20, 0.1);
    auto swap = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    auto rpi = ext::make_shared<UKRPI>();
    auto leg = [&] { return IborLeg(regular, e6).withNotionals(1.0); };
    out.addCase(
        "refused", json::object(),
        {{"fixed without rates", error([&] { (void)Leg(FixedRateLeg(regular).withNotionals(1.0)); })},
         {"fixed without notionals", error([&] { (void)Leg(FixedRateLeg(regular).withCouponRates(0.1, Actual360())); })},
         {"no notionals", error([&] { (void)Leg(IborLeg(regular, e6)); })},
         {"nominals", error([&] { (void)Leg(leg().withNotionals(many)); })},
         {"gearings", error([&] { (void)Leg(leg().withGearings(many)); })},
         {"spreads", error([&] { (void)Leg(leg().withSpreads(many)); })},
         {"caps", error([&] { (void)Leg(leg().withCaps(many)); })},
         {"floors", error([&] { (void)Leg(leg().withFloors(many)); })},
         {"zero in arrears", error([&] { (void)Leg(leg().inArrears().withZeroPayments()); })},
         {"cap below floor", error([&] { (void)Leg(leg().withCaps(0.01).withFloors(0.025)); })},
         {"cms cap below floor", error([&] {
              (void)Leg(CmsLeg(regular, swap).withNotionals(1.0).withCaps(0.01).withFloors(0.02));
          })},
         {"ibor without index", error([&] { IborLeg(regular, ext::shared_ptr<IborIndex>()); })},
         {"cms without index", error([&] { CmsLeg(regular, ext::shared_ptr<SwapIndex>()); })},
         {"coupon without index", error([&] {
              IborCoupon(end, 100.0, start, end, 2, ext::shared_ptr<IborIndex>());
          })},
         {"no gearing", error([&] { IborCoupon(end, 100.0, start, end, 2, e6, 0.0); })},
         {"cpi without notionals", error([&] { (void)Leg(CPILeg(regular, rpi, 250.0, 3 * Months)); })},
         {"cpi without rates", error([&] { (void)Leg(CPILeg(regular, rpi, 250.0, 3 * Months).withNotionals(1.0)); })},
         {"cpi with caps", error([&] {
              (void)Leg(CPILeg(regular, rpi, 250.0, 3 * Months).withNotionals(1.0).withFixedRates(0.01).withCaps(0.1));
          })},
         {"cpi, base zero", error([&] {
              (void)Leg(CPILeg(regular, rpi, 0.0, 3 * Months).withNotionals(1.0).withFixedRates(0.01));
          })}});
    out.write();
    return 0;
}
