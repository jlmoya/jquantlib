// migration-harness/cpp/probes/cashflows/coupon_defaults_probe.cpp
// Coupons without reference dates take the accrual dates for them, which ActualActual(ISMA) and the fixing date of
// an inflation coupon show; and the accrued amount of a floating coupon that trades ex coupon.

#include <ql/version.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/yoyinflationcoupon.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/euhicp.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("cashflows/coupon_defaults", QL_VERSION, "coupon_defaults_probe");
    const Date today(15, June, 2026);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(
        ext::make_shared<FlatForward>(today, 0.03, Actual360(), Continuous, Annual));
    const Date start(1, July, 2026), end(4, January, 2027), payment(6, January, 2027), ex(21, December, 2026);
    const DayCounter isma = ActualActual(ActualActual::ISMA);
    const auto pricer = ext::make_shared<BlackIborCouponPricer>();

    const auto emit = [&](const std::string& name, const Coupon& c, bool amounts) {
        json e = {{"ref_start", c.referencePeriodStart().serialNumber()},
                  {"ref_end", c.referencePeriodEnd().serialNumber()},
                  {"accrual_period", c.accrualPeriod()}};
        if (const auto* y = dynamic_cast<const YoYInflationCoupon*>(&c))
            e["fixing_date"] = y->fixingDate().serialNumber();
        if (amounts) {
            e["amount"] = c.amount();
            for (const Date& d : {start, Date(15, October, 2026), ex - 1, ex, end, payment, payment + 1})
                e["accrued"].push_back({d.serialNumber(), c.accruedPeriod(d), c.accruedAmount(d)});
        }
        out.addCase(name, json::object(), e);
    };

    emit("fixed", FixedRateCoupon(payment, 100.0, 0.04, isma, start, end, Date(), Date(), ex), true);
    IborCoupon ibor(payment, 100.0, start, end, 2, ext::make_shared<Euribor6M>(curve), 1.0, 0.0, Date(), Date(), isma,
                    false, ex);
    ibor.setPricer(pricer);
    emit("ibor", ibor, true);
    emit("overnight", OvernightIndexedCoupon(payment, 100.0, start, end, ext::make_shared<Estr>(curve), 1.0, 0.0,
                                             Date(), Date(), isma), true);
    emit("yoy", YoYInflationCoupon(payment, 100.0, start, end, 0, ext::make_shared<YoYInflationIndex>(
                                       ext::make_shared<EUHICP>()), 3 * Months, CPI::Flat, isma), false);
    out.write();
    return 0;
}
