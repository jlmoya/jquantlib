// migration-harness/cpp/probes/termstructures/yield/jumps_probe.cpp
// Yield curves with jumps, interpolated and bootstrapped: discount factors, zero and forward rates.

#include <ql/version.hpp>
#include <functional>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/discountcurve.hpp>
#include <ql/termstructures/yield/forwardcurve.hpp>
#include <ql/termstructures/yield/interpolatedsimplezerocurve.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json get(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception&) {
            return "error";
        }
    }

    const Date today(16, September, 2026);

    json values(const YieldTermStructure& c) {
        json r = json::object();
        const auto rate = [](const InterestRate& i) { return i.rate(); };
        const Date reference = c.referenceDate();
        for (const Integer days : {0, 1, 60, 105, 106, 107, 108, 300, 470, 471, 472, 900, 1500}) {
            const Date d = reference + days;
            const std::string s = std::to_string(days);
            r["discount/" + s] = get([&] { return c.discount(d); });
            r["zero/" + s] = get([&] { return rate(c.zeroRate(d, Actual365Fixed(), Continuous)); });
            r["forward/" + s] = get([&] { return rate(c.forwardRate(d, d + 30, Actual360(), Simple)); });
            r["instantaneous/" + s] = get([&] { return rate(c.forwardRate(d, d, Actual360(), Continuous)); });
            const Time t = days / 365.0;
            r["discountTime/" + s] = get([&] { return c.discount(t); });
            r["zeroTime/" + s] = get([&] { return rate(c.zeroRate(t, Compounded, Annual)); });
            r["forwardTime/" + s] = get([&] { return rate(c.forwardRate(t, t + 0.1, Continuous)); });
        }
        r["extrapolated"] = get([&] { return c.discount(6.0, true); });
        return r;
    }
}

int main() {
    ReferenceWriter out("termstructures/yield/jumps", QL_VERSION, "jumps_probe");
    Settings::instance().evaluationDate() = today;

    const auto first = ext::make_shared<SimpleQuote>(0.998), second = ext::make_shared<SimpleQuote>(1.001);
    const std::vector<Handle<Quote>> none, two{Handle<Quote>(first), Handle<Quote>(second)};
    const std::vector<std::pair<std::string, std::vector<Date>>> jumpDates{
        {"turnOfYear", {}},
        {"given", {today + 60, today + 471}},
        {"past", {today - 1, today + 106}},
        {"today", {today, today + 5000}},
        // not in order
        {"disordered", {today + 471, today + 60}}};

    const std::vector<Date> dates{today, today + 90, today + 400, today + 1200};
    const std::vector<Real> discounts{1.0, 0.99, 0.96, 0.88}, rates{0.03, 0.032, 0.035, 0.04};
    const DayCounter dc = Actual365Fixed();
    const Calendar cal = TARGET();
    for (const auto& j : jumpDates) {
        out.addCase("discount/" + j.first, json::object(),
                    values(InterpolatedDiscountCurve<LogLinear>(dates, discounts, dc, cal, two, j.second)));
        out.addCase("zero/" + j.first, json::object(),
                    values(InterpolatedZeroCurve<Linear>(dates, rates, dc, cal, two, j.second)));
        out.addCase("forward/" + j.first, json::object(),
                    values(InterpolatedForwardCurve<BackwardFlat>(dates, rates, dc, cal, two, j.second)));
        out.addCase("simpleZero/" + j.first, json::object(),
                    values(InterpolatedSimpleZeroCurve<Linear>(dates, rates, dc, cal, two, j.second)));
    }
    out.addCase("discount/none", json::object(),
                values(InterpolatedDiscountCurve<LogLinear>(dates, discounts, dc, cal)));
    out.addCase("mismatch", json::object(), get([&] {
                    return InterpolatedDiscountCurve<LogLinear>(dates, discounts, dc, cal, two, {today + 60})
                        .discount(1.0);
                }));

    const auto euribor = ext::make_shared<Euribor6M>();
    std::vector<ext::shared_ptr<RateHelper>> helpers;
    for (const Integer m : {1, 3, 6})
        helpers.push_back(ext::make_shared<DepositRateHelper>(0.03 + 0.0005 * m, m * Months, 2, cal,
                                                              ModifiedFollowing, true, Actual360()));
    for (const Integer y : {1, 2, 3, 5})
        helpers.push_back(ext::make_shared<SwapRateHelper>(0.034 + 0.001 * y, y * Years, cal, Annual, Unadjusted,
                                                           Thirty360(Thirty360::BondBasis), euribor));
    for (const auto& j : jumpDates) {
        const PiecewiseYieldCurve<Discount, LogLinear> d(today, helpers, dc, two, j.second);
        out.addCase("piecewiseDiscount/" + j.first, json::object(), values(d));
        const PiecewiseYieldCurve<ZeroYield, Linear> z(today, helpers, dc, two, j.second);
        out.addCase("piecewiseZero/" + j.first, json::object(), values(z));
        const PiecewiseYieldCurve<ForwardRate, BackwardFlat> f(today, helpers, dc, two, j.second);
        out.addCase("piecewiseForward/" + j.first, json::object(), values(f));
    }

    const PiecewiseYieldCurve<Discount, LogLinear> moving(2, cal, helpers, dc, two);
    const auto jumps = [&] {
        json r = json::array();
        for (const Date& d : moving.jumpDates())
            r.push_back(d.serialNumber());
        for (const Time t : moving.jumpTimes())
            r.push_back(t);
        return r;
    };
    json m = {{"before", values(moving)}, {"jumpsBefore", jumps()}};
    first->setValue(0.97);
    m["changedQuote"] = values(moving);
    Settings::instance().evaluationDate() = today + 40;
    m["movedDate"] = values(moving);
    m["jumpsMoved"] = jumps();
    first->setValue(0.0);
    m["zeroJump"] = values(moving);
    first->reset();
    m["invalidJump"] = values(moving);
    out.addCase("moving", json::object(), m);
    out.write();
}
