// migration-harness/cpp/probes/cashflows/rangeaccrual_leg_probe.cpp
// The coupons of legs made with RangeAccrualLeg. The leg of C++ begins with as many null cash flows as it has coupons
// (rangeaccrual.cpp:643): only what comes after them is recorded.

#include <ql/version.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/rangeaccrual.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015);

    // a number, or the reason why there is none
    json number(const std::function<Real()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json coupons(const Leg& leg) {
        const Size n = leg.size() / 2;
        json a = json::array();
        for (Size i = 0; i < n; ++i)
            QL_REQUIRE(leg[i] == nullptr, "the leg does not begin with null cash flows");
        const Leg made(leg.begin() + n, leg.end());
        const ext::shared_ptr<SmileSection> smile = ext::make_shared<FlatSmileSection>(
            Date(16, September, 2016), 0.25, Actual365Fixed(), today, 0.025);
        setCouponPricer(made, ext::make_shared<RangeAccrualPricerByBgm>(0.9, smile, smile, false, false));
        for (const auto& cf : made) {
            const auto c = ext::dynamic_pointer_cast<Coupon>(cf);
            json e = {{"date", c->date().serialNumber()},
                      {"nominal", c->nominal()},
                      {"start", c->accrualStartDate().serialNumber()},
                      {"end", c->accrualEndDate().serialNumber()},
                      {"reference start", c->referencePeriodStart().serialNumber()},
                      {"reference end", c->referencePeriodEnd().serialNumber()},
                      {"period", c->accrualPeriod()},
                      {"rate", number([&] { return c->rate(); })},
                      {"amount", number([&] { return c->amount(); })}};
            if (const auto r = ext::dynamic_pointer_cast<RangeAccrualFloatersCoupon>(cf)) {
                json dates = json::array();
                for (const Date& d : r->observationDates())
                    dates.push_back(d.serialNumber());
                e["range"] = {{"gearing", r->gearing()},
                              {"spread", r->spread()},
                              {"fixing days", r->fixingDays()},
                              {"fixing date", r->fixingDate().serialNumber()},
                              {"lower", r->lowerTrigger()},
                              {"upper", r->upperTrigger() == Null<Rate>() ? json() : json(r->upperTrigger())},
                              {"start time", r->startTime()},
                              {"end time", r->endTime()},
                              {"observation dates", dates},
                              {"observation times", r->observationTimes()}};
            }
            a.push_back(e);
        }
        return a;
    }

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

}

int main() {
    ReferenceWriter out("cashflows/rangeaccrual_leg", QL_VERSION, "rangeaccrual_leg_probe");
    Settings::instance().evaluationDate() = today;
    const auto index = ext::make_shared<Euribor6M>(
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed())));
    // a short first and a short last period
    const Schedule irregular = MakeSchedule()
                                   .from(Date(18, November, 2015))
                                   .to(Date(20, October, 2017))
                                   .withFirstDate(Date(18, March, 2016))
                                   .withNextToLastDate(Date(18, September, 2017))
                                   .withTenor(6 * Months)
                                   .withCalendar(TARGET())
                                   .withConvention(ModifiedFollowing)
                                   .forwards();
    const auto year = [](const BusinessDayConvention convention) -> Schedule {
        return MakeSchedule()
            .from(Date(18, March, 2016))
            .to(Date(18, March, 2017))
            .withTenor(6 * Months)
            .withCalendar(TARGET())
            .withConvention(convention);
    };
    // two dates of the second one are on a weekend
    const Schedule regular = year(ModifiedFollowing), unadjusted = year(Unadjusted);

    out.addCase("vectors", json::object(),
                coupons(RangeAccrualLeg(irregular, index)
                            .withNotionals(std::vector<Real>{100.0, 200.0, 300.0})
                            .withPaymentDayCounter(Actual360())
                            .withPaymentAdjustment(Preceding)
                            .withFixingDays(std::vector<Natural>{2, 3})
                            .withGearings(std::vector<Real>{1.0, 0.0, 0.5})
                            .withSpreads(std::vector<Spread>{0.0, 0.035, 0.001})
                            .withLowerTriggers(std::vector<Rate>{0.01, 0.015, 0.02})
                            .withUpperTriggers(std::vector<Rate>{0.03, 0.035, 0.04, 0.045})
                            .withObservationTenor(1 * Months)
                            .withObservationConvention(Following)));
    out.addCase("scalars", json::object(),
                coupons(RangeAccrualLeg(regular, index)
                            .withNotionals(100.0)
                            .withPaymentDayCounter(Actual360())
                            .withFixingDays(1)
                            .withGearings(0.8)
                            .withSpreads(0.002)
                            .withLowerTriggers(0.02)
                            .withUpperTriggers(0.04)
                            .withObservationTenor(2 * Weeks)));
    out.addCase("fixed coupons", json::object(),
                coupons(RangeAccrualLeg(unadjusted, index)
                            .withNotionals(100.0)
                            .withPaymentDayCounter(Actual360())
                            .withPaymentAdjustment(Preceding)
                            .withGearings(0.0)
                            .withSpreads(0.03)));
    out.addCase("no upper trigger", json::object(),
                coupons(RangeAccrualLeg(regular, index)
                            .withNotionals(100.0)
                            .withPaymentDayCounter(Actual360())
                            .withLowerTriggers(0.02)
                            .withObservationTenor(1 * Months)));

    const auto leg = [&] {
        return RangeAccrualLeg(regular, index)
            .withNotionals(100.0)
            .withPaymentDayCounter(Actual360())
            .withLowerTriggers(0.02)
            .withUpperTriggers(0.04)
            .withObservationTenor(1 * Months);
    };
    const std::vector<Real> three(3, 1.0);
    const auto make = [](const RangeAccrualLeg& l) { return error([&] { const Leg made = l; }); };
    out.addCase("refused", json::object(),
                {{"no notional", make(RangeAccrualLeg(regular, index))},
                 {"notionals", make(leg().withNotionals(three))},
                 {"fixing days", make(leg().withFixingDays(std::vector<Natural>(3, 2)))},
                 {"gearings", make(leg().withGearings(three))},
                 {"spreads", make(leg().withSpreads(three))},
                 {"lower triggers", make(leg().withLowerTriggers(three))},
                 {"upper triggers", make(leg().withUpperTriggers(three))},
                 {"unadjusted", make(RangeAccrualLeg(unadjusted, index)
                                         .withNotionals(100.0)
                                         .withPaymentDayCounter(Actual360())
                                         .withLowerTriggers(0.02)
                                         .withUpperTriggers(0.04)
                                         .withObservationTenor(1 * Months))},
                 {"no lower trigger", make(RangeAccrualLeg(regular, index)
                                               .withNotionals(100.0)
                                               .withPaymentDayCounter(Actual360())
                                               .withUpperTriggers(0.04)
                                               .withObservationTenor(1 * Months))},
                 {"no day counter", make(RangeAccrualLeg(regular, index)
                                             .withNotionals(100.0)
                                             .withLowerTriggers(0.02)
                                             .withUpperTriggers(0.04)
                                             .withObservationTenor(1 * Months))},
                 {"no observation tenor", make(RangeAccrualLeg(regular, index)
                                                   .withNotionals(100.0)
                                                   .withPaymentDayCounter(Actual360())
                                                   .withLowerTriggers(0.02)
                                                   .withUpperTriggers(0.04))}});
    out.write();
    return 0;
}
