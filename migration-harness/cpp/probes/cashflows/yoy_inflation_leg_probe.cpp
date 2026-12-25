// migration-harness/cpp/probes/cashflows/yoy_inflation_leg_probe.cpp
// The options of yoyInflationLeg: gearings with a zero, spreads, caps, floors, fixing days, and what it refuses.

#include <ql/version.hpp>
#include <ql/cashflows/capflooredinflationcoupon.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/yoyinflationcoupon.hpp>
#include <ql/indexes/inflation/euhicp.hpp>
#include <ql/settings.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("cashflows/yoy_inflation_leg", QL_VERSION, "yoy_inflation_leg_probe");
    Settings::instance().evaluationDate() = Date(13, August, 2007);
    const Schedule schedule = MakeSchedule().from(Date(13, August, 2007)).to(Date(13, August, 2010))
                                  .withTenor(1 * Years).withCalendar(TARGET()).withConvention(Unadjusted).backwards();

    using Option = std::function<void(yoyInflationLeg&)>;
    const auto emit = [&](const std::string& name, const Option& set) {
        yoyInflationLeg builder(schedule, TARGET(), ext::make_shared<YYEUHICP>(), 3 * Months, CPI::Flat);
        json expected;
        try {
            set(builder);
            const Leg leg = builder;
            expected = json::array();
            for (const auto& flow : leg) {
                const auto coupon = ext::dynamic_pointer_cast<Coupon>(flow);
                json c = {{"payment", coupon->date().serialNumber()}, {"nominal", coupon->nominal()}};
                if (const auto f = ext::dynamic_pointer_cast<FixedRateCoupon>(flow))
                    c["fixed_rate"] = f->rate();
                if (const auto y = ext::dynamic_pointer_cast<YoYInflationCoupon>(flow)) {
                    c["fixing"] = y->fixingDate().serialNumber();
                    c["gearing"] = y->gearing();
                    c["spread"] = y->spread();
                    c["has_pricer"] = y->pricer() != nullptr;
                }
                if (const auto o = ext::dynamic_pointer_cast<CappedFlooredYoYInflationCoupon>(flow)) {
                    c["capped"] = o->isCapped();
                    c["floored"] = o->isFloored();
                    if (o->isCapped())
                        c["cap"] = o->cap();
                    if (o->isFloored())
                        c["floor"] = o->floor();
                }
                expected.push_back(c);
            }
        } catch (std::exception& e) {
            expected = e.what();
        }
        out.addCase(name, json::object(), expected);
    };
    const DayCounter dc = Thirty360(Thirty360::BondBasis);

    emit("vectors", [&](yoyInflationLeg& l) {
        l.withNotionals(std::vector<Real>{100.0, 90.0}).withPaymentDayCounter(dc).withFixingDays({0, 2})
            .withPaymentAdjustment(Preceding).withGearings({1.5, 0.0, 2.0}).withSpreads({0.01, 0.03, 0.02});
    });
    emit("options", [&](yoyInflationLeg& l) {
        l.withNotionals(100.0).withPaymentDayCounter(dc).withGearings({1.5, -1.0, 0.0}).withSpreads(0.03)
            .withCaps({0.05, 0.04, 0.02}).withFloors(0.01);
    });
    emit("floor", [&](yoyInflationLeg& l) { l.withNotionals(100.0).withPaymentDayCounter(dc).withFloors(0.01); });
    emit("error_day_counter", [&](yoyInflationLeg& l) { l.withNotionals(100.0); });
    emit("error_notional", [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc); });
    const std::vector<Real> four(4, 1.0);
    emit("error_notionals", [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc).withNotionals(four); });
    emit("error_gearings",
         [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc).withNotionals(1.0).withGearings(four); });
    emit("error_spreads",
         [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc).withNotionals(1.0).withSpreads(four); });
    emit("error_caps", [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc).withNotionals(1.0).withCaps(four); });
    emit("error_floors",
         [&](yoyInflationLeg& l) { l.withPaymentDayCounter(dc).withNotionals(1.0).withFloors(four); });
    out.write();
    return 0;
}
