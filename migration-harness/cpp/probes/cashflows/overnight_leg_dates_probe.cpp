// migration-harness/cpp/probes/cashflows/overnight_leg_dates_probe.cpp
// The options of OvernightLeg that move dates: fixing in advance, a last recent period with a calendar of its own,
// explicit payment dates, a short last period; a gearing of zero with caps and floors; and what the leg refuses.

#include <ql/version.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("cashflows/overnight_leg_dates", QL_VERSION, "overnight_leg_dates_probe");
    const Date today(3, January, 2022);
    Settings::instance().evaluationDate() = today;
    const auto sofr = ext::make_shared<Sofr>(Handle<YieldTermStructure>(
        ext::make_shared<FlatForward>(today, 0.0200, Actual360(), Continuous, Annual)));
    const Schedule schedule = MakeSchedule().from(Date(14, April, 2022)).to(Date(30, November, 2022))
                                  .withTenor(3 * Months).withCalendar(UnitedStates(UnitedStates::SOFR))
                                  .withConvention(ModifiedFollowing).forwards();
    const Schedule dates({Date(14, April, 2022), Date(14, July, 2022), Date(14, October, 2022)},
                         UnitedStates(UnitedStates::SOFR));

    using Option = std::function<void(OvernightLeg&)>;
    const auto emit = [&](const std::string& name, const Schedule& s, const Option& set) {
        OvernightLeg builder(s, sofr);
        builder.withNotionals(1000000.0);
        json expected;
        try {
            set(builder);
            const Leg leg = builder;
            expected = json::array();
            for (const auto& flow : leg) {
                const auto coupon = ext::dynamic_pointer_cast<Coupon>(flow);
                json c = {{"payment", coupon->date().serialNumber()},
                          {"ref_start", coupon->referencePeriodStart().serialNumber()},
                          {"ref_end", coupon->referencePeriodEnd().serialNumber()},
                          {"rate", coupon->rate()},
                          {"amount", coupon->amount()}};
                if (const auto o = ext::dynamic_pointer_cast<OvernightIndexedCoupon>(flow)) {
                    c["rate_start"] = o->rateComputationStartDate().serialNumber();
                    c["rate_end"] = o->rateComputationEndDate().serialNumber();
                }
                expected.push_back(c);
            }
        } catch (std::exception& e) {
            expected = e.what();
        }
        out.addCase(name, json::object(), expected);
    };

    emit("short_last", schedule, [](OvernightLeg&) {});
    emit("in_advance", schedule, [](OvernightLeg& l) { l.inArrears(false); });
    emit("in_advance_dates_only", dates, [](OvernightLeg& l) { l.inArrears(false); });
    emit("in_advance_last_week", schedule,
         [](OvernightLeg& l) { l.inArrears(false).withLastRecentPeriod(Period(1, Weeks)); });
    // Columbus Day, 10 October, is a holiday of the calendar of the schedule only
    emit("last_days", schedule, [](OvernightLeg& l) { l.withLastRecentPeriod(Period(4, Days)); });
    emit("last_days_calendar", schedule, [](OvernightLeg& l) {
        l.inArrears(false).withLastRecentPeriod(Period(4, Days)).withLastRecentPeriodCalendar(TARGET());
    });
    emit("payment_dates", dates, [](OvernightLeg& l) {
        l.withPaymentLag(2).withPaymentDates({Date(20, July, 2022), Date(23, October, 2022)});
    });
    emit("zero_gearing", dates, [](OvernightLeg& l) {
        l.withGearings(0.0).withSpreads({0.0100, 0.0300}).withCaps(0.0200).withFloors(0.0150)
            .withPaymentDayCounter(Actual360());
    });
    emit("error_payment_dates", dates, [](OvernightLeg& l) { l.withPaymentDates({Date(20, July, 2022)}); });
    emit("error_averaging_pricer", dates, [](OvernightLeg& l) {
        l.withCouponPricer(ext::make_shared<ArithmeticAveragedOvernightIndexedCouponPricer>());
    });
    emit("error_compounding_pricer", dates, [](OvernightLeg& l) {
        l.withAveragingMethod(RateAveraging::Simple)
            .withCouponPricer(ext::make_shared<CompoundingOvernightIndexedCouponPricer>());
    });
    out.write();
    return 0;
}
