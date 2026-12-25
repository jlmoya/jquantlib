// migration-harness/cpp/probes/cashflows/average_bma_probe.cpp
// The BMA index, the coupons and legs that average it, the BMA swap and the curve bootstrapped from such swaps. The
// dates around Thanksgiving, Christmas and New Year 2025 move the weekly fixings.

#include <ql/version.hpp>
#include <ql/cashflows/averagebmacoupon.hpp>
#include <ql/cashflows/cashflows.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/instruments/bmaswap.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/jointcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json serials(const std::vector<Date>& dates) {
        json j = json::array();
        for (const Date& d : dates)
            j.push_back(d == Date() ? json(nullptr) : json(d.serialNumber()));
        return j;
    }

    json attempt(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return std::string(e.what());
        }
    }

    Handle<YieldTermStructure> curve(const Date& today, const std::vector<Rate>& rates) {
        return Handle<YieldTermStructure>(ext::make_shared<ZeroCurve>(
            std::vector<Date>{today, today + 1 * Years, today + 5 * Years, today + 40 * Years}, rates,
            Actual365Fixed()));
    }

    json coupons(const Leg& leg) {
        json all = json::array();
        for (const auto& cf : leg) {
            const auto c = ext::dynamic_pointer_cast<AverageBMACoupon>(cf);
            all.push_back(json{{"payment_date", c->date().serialNumber()},
                               {"nominal", c->nominal()},
                               {"accrual_start", c->accrualStartDate().serialNumber()},
                               {"accrual_end", c->accrualEndDate().serialNumber()},
                               {"reference_start", c->referencePeriodStart().serialNumber()},
                               {"reference_end", c->referencePeriodEnd().serialNumber()},
                               {"accrual_period", c->accrualPeriod()},
                               {"gearing", c->gearing()},
                               {"spread", c->spread()},
                               {"day_counter", c->dayCounter().name()},
                               {"fixing_dates", serials(c->fixingDates())},
                               {"index_fixings", attempt([&]() -> json { return c->indexFixings(); })},
                               {"rate", attempt([&]() -> json { return c->rate(); })},
                               {"amount", attempt([&]() -> json { return c->amount(); })}});
        }
        return all;
    }

    json values(const RateHelper& h) {
        return json{{"earliest_date", h.earliestDate().serialNumber()},
                    {"latest_date", h.latestDate().serialNumber()},
                    {"latest_relevant_date", h.latestRelevantDate().serialNumber()},
                    {"maturity_date", h.maturityDate().serialNumber()},
                    {"pillar_date", h.pillarDate().serialNumber()},
                    {"implied_quote", h.impliedQuote()}};
    }
}

int main() {
    ReferenceWriter out("cashflows/average_bma", QL_VERSION, "average_bma_probe");

    const Date today(6, January, 2026);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> bmaCurve = curve(today, {0.021, 0.024, 0.026, 0.031});
    const Handle<YieldTermStructure> liborCurve = curve(today, {0.036, 0.034, 0.037, 0.041});
    const auto bma = ext::make_shared<BMAIndex>(bmaCurve);

    {
        json valid = json::array(), maturities = json::array(), fixings = json::array(), stored = json::array();
        Real level = 0.0210;
        for (Date d(1, September, 2025); d <= Date(1, March, 2026); ++d) {
            valid.push_back(bma->isValidFixingDate(d));
            maturities.push_back(bma->fixingCalendar().isBusinessDay(d) ? json(bma->maturityDate(d).serialNumber())
                                                                       : json(nullptr));
            if (bma->isValidFixingDate(d) && d < today) {
                level += (stored.size() % 3 == 0 ? 0.0004 : -0.0001);
                bma->addFixing(d, level);
                stored.push_back(json{{"date", d.serialNumber()}, {"fixing", level}});
            } else if (bma->isValidFixingDate(d)) {
                fixings.push_back(json{{"date", d.serialNumber()}, {"fixing", bma->fixing(d)}});
            }
        }
        const std::vector<std::pair<Date, Date>> periods = {{Date(26, November, 2025), Date(26, December, 2025)},
                                                            {Date(24, December, 2025), Date(31, December, 2025)},
                                                            {Date(1, January, 2026), Date(2, April, 2026)}};
        json schedules = json::array();
        for (const auto& p : periods)
            schedules.push_back(json{{"start", p.first.serialNumber()},
                                     {"end", p.second.serialNumber()},
                                     {"dates", serials(bma->fixingSchedule(p.first, p.second).dates())}});
        out.addCase("index", json{{"first", Date(1, September, 2025).serialNumber()}},
                    json{{"valid", valid},
                         {"maturities", maturities},
                         {"stored", stored},
                         {"forecast", fixings},
                         {"schedules", schedules},
                         {"no_curve", attempt([&]() -> json { return BMAIndex().fixing(Date(14, January, 2026)); })}});
    }

    {
        // every start day, so that the first fixing has to go back over holidays or a whole week
        json all = json::array();
        for (Date start(17, November, 2025); start <= Date(12, January, 2026); ++start)
            for (const Date& end : {start + 13, start + 91}) {
                const Leg leg = {ext::make_shared<AverageBMACoupon>(end + 2, 100.0, start, end, bma, 0.8, 0.001)};
                all.push_back(coupons(leg)[0]);
            }
        out.addCase("coupons", json{{"gearing", 0.8}, {"spread", 0.001}, {"payment_lag", 2}}, all);

        const AverageBMACoupon c(Date(1, April, 2026), 100.0, Date(1, January, 2026), Date(1, April, 2026), bma);
        out.addCase("defaults", json::object(),
                    json{{"coupon", coupons({ext::make_shared<AverageBMACoupon>(c)})[0]},
                         {"fixing_date", attempt([&]() -> json { return c.fixingDate().serialNumber(); })},
                         {"index_fixing", attempt([&]() -> json { return c.indexFixing(); })},
                         {"convexity_adjustment", attempt([&]() -> json { return c.convexityAdjustment(); })}});
    }

    const Schedule stubs(Date(10, November, 2025), Date(20, January, 2027), 3 * Months, bma->fixingCalendar(),
                         ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward, false);
    {
        const Schedule dates(std::vector<Date>{Date(10, November, 2025), Date(20, January, 2026),
                                               Date(20, April, 2026)});
        const Leg given = AverageBMALeg(stubs, bma)
                              .withNotionals(std::vector<Real>{100.0, 90.0})
                              .withPaymentDayCounter(Thirty360(Thirty360::BondBasis))
                              .withPaymentAdjustment(Preceding)
                              .withGearings(std::vector<Real>{0.7, 0.75, 0.8})
                              .withSpreads(std::vector<Spread>{0.001, 0.002});
        const Leg single = AverageBMALeg(stubs, bma)
                               .withNotionals(100.0)
                               .withPaymentDayCounter(Actual360())
                               .withGearings(0.7)
                               .withSpreads(0.001);
        const Leg plain = AverageBMALeg(dates, bma).withNotionals(100.0);
        out.addCase("legs", json::object(),
                    json{{"schedule", serials(stubs.dates())},
                         {"vectors", coupons(given)},
                         {"single", coupons(single)},
                         {"dates_only", coupons(plain)},
                         {"no_notional", attempt([&]() -> json {
                              const Leg leg = AverageBMALeg(stubs, bma);
                              return leg.size();
                          })}});
    }

    {
        json swaps;
        const auto libor = ext::make_shared<USDLibor>(3 * Months, liborCurve);
        for (const Swap::Type type : {Swap::Payer, Swap::Receiver})
            for (const Period& tenor : {2 * Years, 7 * Years}) {
                const Date start(8, January, 2026);
                const Schedule bmaSchedule = MakeSchedule()
                                                 .from(start)
                                                 .to(start + tenor)
                                                 .withTenor(3 * Months)
                                                 .withCalendar(bma->fixingCalendar())
                                                 .withConvention(Following)
                                                 .backwards();
                const Schedule liborSchedule = MakeSchedule()
                                                   .from(start)
                                                   .to(start + tenor)
                                                   .withTenor(6 * Months)
                                                   .withCalendar(libor->fixingCalendar())
                                                   .withConvention(ModifiedFollowing)
                                                   .backwards();
                const auto swap = ext::make_shared<BMASwap>(type, 1000.0, liborSchedule, 0.72, 0.0015, libor,
                                                            Actual360(), bmaSchedule, bma,
                                                            ActualActual(ActualActual::ISDA));
                swap->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(liborCurve));
                swaps[(type == Swap::Payer ? "payer " : "receiver ") + std::to_string(tenor.length())] =
                    json{{"npv", swap->NPV()},
                         {"libor_leg_npv", swap->liborLegNPV()},
                         {"libor_leg_bps", swap->liborLegBPS()},
                         {"bma_leg_npv", swap->bmaLegNPV()},
                         {"bma_leg_bps", swap->bmaLegBPS()},
                         {"fair_libor_fraction", swap->fairLiborFraction()},
                         {"fair_libor_spread", swap->fairLiborSpread()},
                         {"libor_payment_dates",
                          [&] {
                              std::vector<Date> d;
                              for (const auto& cf : swap->liborLeg())
                                  d.push_back(cf->date());
                              return serials(d);
                          }()},
                         {"bma_leg", coupons(swap->bmaLeg())}};
            }
        out.addCase("swaps", json::object(), swaps);
    }

    {
        const auto libor = ext::make_shared<USDLibor>(3 * Months, liborCurve);
        const std::vector<Period> tenors = {1 * Years,  2 * Years,  3 * Years,  4 * Years,  5 * Years, 7 * Years,
                                            10 * Years, 15 * Years, 20 * Years, 30 * Years};
        const std::vector<Rate> fractions = {0.6756, 0.68, 0.6825, 0.685, 0.6881, 0.695, 0.7044, 0.7169, 0.7269, 0.7381};
        const Calendar joint = JointCalendar(bma->fixingCalendar(), libor->fixingCalendar(), JoinHolidays);
        std::vector<ext::shared_ptr<RateHelper>> helpers;
        const auto make = [&](Size i, const Calendar& calendar) {
            return ext::make_shared<BMASwapRateHelper>(
                Handle<Quote>(ext::make_shared<SimpleQuote>(fractions[i])), tenors[i], 2, calendar, 3 * Months,
                Following, ActualActual(ActualActual::ISDA), ext::make_shared<BMAIndex>(), libor);
        };
        json given = json::array();
        for (Size i = 0; i < tenors.size(); ++i) {
            helpers.push_back(make(i, joint));
            helpers.back()->setTermStructure(bmaCurve.currentLink().get());
            given.push_back(values(*helpers.back()));
        }
        json e{{"fractions", fractions}, {"given_curve", given}};
        json years = json::array();
        for (const Period& p : tenors)
            years.push_back(p.length());
        e["tenors"] = years;

        // Saturday, New Year's Day (closed in both calendars) and Good Friday (closed for Libor, open for BMA fixings)
        json moved = json::array();
        const auto alone = make(1, UnitedStates(UnitedStates::Settlement));
        alone->setTermStructure(bmaCurve.currentLink().get());
        for (const Date& d : {Date(10, January, 2026), Date(1, January, 2027), Date(3, April, 2026)}) {
            Settings::instance().evaluationDate() = d;
            json j{{"today", d.serialNumber()}, {"earliest_date", alone->earliestDate().serialNumber()},
                   {"latest_date", alone->latestDate().serialNumber()}};
            moved.push_back(j);
        }
        Settings::instance().evaluationDate() = today;
        e["moved"] = moved;
        e["no_curve"] = attempt([&]() -> json { return make(0, joint)->impliedQuote(); });

        const auto fitted = ext::make_shared<PiecewiseYieldCurve<Discount, LogLinear>>(today, helpers, Actual360());
        json discounts = json::array();
        for (const Date& d : fitted->dates())
            discounts.push_back(json{{"date", d.serialNumber()}, {"discount", fitted->discount(d)}});
        e["fitted"] = discounts;
        json implied = json::array();
        for (const auto& h : helpers)
            implied.push_back(h->impliedQuote());
        e["fitted_quotes"] = implied;
        out.addCase("helpers", json::object(), e);
    }

    out.write();
    return 0;
}
