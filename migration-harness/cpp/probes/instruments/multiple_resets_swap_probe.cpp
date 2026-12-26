// migration-harness/cpp/probes/instruments/multiple_resets_swap_probe.cpp
// Swaps whose floating coupons compound or average several resets: payment dates of both legs, defaults, the maker and
// the curve bootstrapped from such swaps. The schedules on a calendar without holidays end coupons at weekends.

#include <ql/version.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/makemultipleresetsswap.hpp>
#include <ql/instruments/multipleresetsswap.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/multipleresetsswaphelper.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json attempt(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return std::string(e.what());
        }
    }

    json serials(const std::vector<Date>& dates) {
        json j = json::array();
        for (const Date& d : dates)
            j.push_back(d == Date() ? json(nullptr) : json(d.serialNumber()));
        return j;
    }

    Handle<YieldTermStructure> curve(const Date& today, const std::vector<Rate>& rates) {
        return Handle<YieldTermStructure>(ext::make_shared<ZeroCurve>(
            std::vector<Date>{today, today + 1 * Years, today + 5 * Years, today + 40 * Years}, rates,
            Actual365Fixed()));
    }

    json coupons(const Leg& leg) {
        json all = json::array();
        for (const auto& cf : leg) {
            const auto c = ext::dynamic_pointer_cast<Coupon>(cf);
            json one{{"payment_date", c->date().serialNumber()},
                     {"ex_coupon_date",
                      c->exCouponDate() == Date() ? json(nullptr) : json(c->exCouponDate().serialNumber())},
                     {"nominal", c->nominal()},
                     {"accrual_start", c->accrualStartDate().serialNumber()},
                     {"accrual_end", c->accrualEndDate().serialNumber()},
                     {"reference_start", c->referencePeriodStart().serialNumber()},
                     {"reference_end", c->referencePeriodEnd().serialNumber()},
                     {"accrual_period", c->accrualPeriod()},
                     {"rate", attempt([&] { return c->rate(); })},
                     {"amount", attempt([&] { return c->amount(); })}};
            if (const auto m = ext::dynamic_pointer_cast<MultipleResetsCoupon>(cf)) {
                one["fixing_dates"] = serials(m->fixingDates());
                one["gearing"] = m->gearing();
                one["coupon_spread"] = m->spread();
                one["rate_spread"] = m->rateSpread();
            }
            all.push_back(one);
        }
        return all;
    }

    json results(const MultipleResetsSwap& swap) {
        return json{{"type", swap.type() == Swap::Payer ? "Payer" : "Receiver"},
                    {"nominal", attempt([&] { return swap.nominal(); })},
                    {"fixed_nominals", swap.fixedNominals()},
                    {"floating_nominals", swap.floatingNominals()},
                    {"floating_schedule", serials(swap.floatingSchedule().dates())},
                    {"floating_day_count", swap.floatingDayCount().name()},
                    {"fixed_rate", swap.fixedRate()},
                    {"fixed_day_count", swap.fixedDayCount().name()},
                    {"payment_convention", static_cast<int>(swap.paymentConvention())},
                    {"start_date", swap.startDate().serialNumber()},
                    {"maturity_date", swap.maturityDate().serialNumber()},
                    {"fixed_leg", coupons(swap.fixedLeg())},
                    {"floating_leg", coupons(swap.floatingLeg())},
                    {"npv", attempt([&] { return swap.NPV(); })},
                    {"fixed_leg_npv", attempt([&] { return swap.fixedLegNPV(); })},
                    {"fixed_leg_bps", attempt([&] { return swap.fixedLegBPS(); })},
                    {"floating_leg_npv", attempt([&] { return swap.floatingLegNPV(); })},
                    {"floating_leg_bps", attempt([&] { return swap.floatingLegBPS(); })},
                    {"fair_rate", attempt([&] { return swap.fairRate(); })},
                    {"fair_spread", attempt([&] { return swap.fairSpread(); })}};
    }
}

int main() {
    ReferenceWriter out("instruments/multiple_resets_swap", QL_VERSION, "multiple_resets_swap_probe");
    const json none = json::object();
    const Date today(7, January, 2026);
    Settings::instance().evaluationDate() = today;
    const auto forecast = curve(today, {0.021, 0.024, 0.026, 0.031});
    const auto discount = curve(today, {0.020, 0.022, 0.025, 0.029});
    const auto euribor1m = ext::make_shared<Euribor1M>(forecast);
    const auto euribor3m = ext::make_shared<Euribor3M>(forecast);
    const auto engine = ext::make_shared<DiscountingSwapEngine>(discount);

    {
        // weekends stay in the schedules, so that only the payment calendar and convention move a payment
        const Date start(10, January, 2026), end(10, January, 2028);
        const Schedule fixed(start, end, 6 * Months, TARGET(), ModifiedFollowing, ModifiedFollowing,
                             DateGeneration::Backward, false);
        const Schedule fixedRaw(start, end, 1 * Years, NullCalendar(), Unadjusted, Unadjusted,
                                DateGeneration::Backward, false);
        const Schedule resets(start, end, 1 * Months, TARGET(), Unadjusted, Unadjusted, DateGeneration::Backward,
                              false);
        const Schedule resetsRaw(start, end, 1 * Months, NullCalendar(), Unadjusted, Unadjusted,
                                 DateGeneration::Backward, false);
        json all = json::object();
        const auto add = [&](const std::string& name, MultipleResetsSwap swap) {
            swap.setPricingEngine(engine);
            all[name] = results(swap);
        };
        add("defaults", MultipleResetsSwap(Swap::Payer, 100.0, fixed, 0.03, Thirty360(Thirty360::BondBasis), resets,
                                           euribor1m, 3));
        add("defaults_raw", MultipleResetsSwap(Swap::Receiver, 100.0, fixedRaw, 0.03, DayCounter(), resetsRaw,
                                               euribor1m, 6));
        for (const Integer lag : {0, 2})
            for (const bool calendar : {false, true})
                for (const auto convention : {Following, Preceding, ModifiedFollowing})
                    add("lag_" + std::to_string(lag) + (calendar ? "_us_" : "_none_") +
                            std::to_string(static_cast<int>(convention)),
                        MultipleResetsSwap(calendar ? Swap::Payer : Swap::Receiver, 100.0, fixed, 0.025, Actual360(),
                                           resets, euribor1m, 3, 0.001,
                                           lag == 0 ? RateAveraging::Compound : RateAveraging::Simple, convention, lag,
                                           calendar ? Calendar(UnitedStates(UnitedStates::Settlement)) : Calendar()));
        add("lag_2_raw", MultipleResetsSwap(Swap::Payer, 100.0, fixedRaw, 0.025, Actual360(), resetsRaw, euribor1m, 4,
                                            0.0, RateAveraging::Compound, Following, 2));
        all["not_a_multiple"] = attempt([&] {
            MultipleResetsSwap(Swap::Payer, 100.0, fixed, 0.03, Actual360(), resets, euribor1m, 5);
            return json(nullptr);
        });
        out.addCase("swaps", none, all);

        json legs = json::object();
        legs["vectors"] = coupons(MultipleResetsLeg(resets, euribor1m, 6)
                                      .withNotionals(std::vector<Real>{100.0, 90.0})
                                      .withPaymentDayCounter(Thirty360(Thirty360::BondBasis))
                                      .withPaymentAdjustment(ModifiedFollowing)
                                      .withFixingDays(std::vector<Natural>{3, 1})
                                      .withGearings(std::vector<Real>{0.7, 0.8, 0.9})
                                      .withCouponSpreads(std::vector<Spread>{0.001, 0.002})
                                      .withRateSpreads(std::vector<Spread>{0.0005, 0.0007})
                                      .withExCouponPeriod(5 * Days, Calendar(), Preceding));
        legs["ex_coupon_calendar"] = coupons(MultipleResetsLeg(resets, euribor1m, 6)
                                                 .withNotionals(100.0)
                                                 .withPaymentLag(1)
                                                 .withPaymentCalendar(NullCalendar())
                                                 .withAveragingMethod(RateAveraging::Simple)
                                                 .withExCouponPeriod(1 * Months, NullCalendar(), Unadjusted, true));
        legs["no_notional"] = attempt([&] {
            Leg leg = MultipleResetsLeg(resets, euribor1m, 6);
            return json(nullptr);
        });
        out.addCase("legs", none, legs);
    }

    {
        json all = json::object();
        const auto add = [&](const std::string& name, const MakeMultipleResetsSwap& make) {
            all[name] = attempt([&] {
                const ext::shared_ptr<MultipleResetsSwap> swap = make;
                return results(*swap);
            });
        };
        add("defaults", MakeMultipleResetsSwap(3 * Years, euribor3m, 2));
        // the end of the first year is a Saturday: the schedules have no stub
        add("ends_on_holiday", MakeMultipleResetsSwap(1 * Years, euribor3m, 2));
        add("ends_on_holiday_one_reset", MakeMultipleResetsSwap(1 * Years, euribor3m, 1));
        add("no_curve", MakeMultipleResetsSwap(3 * Years, ext::make_shared<Euribor3M>(), 2));
        add("no_curve_rate", MakeMultipleResetsSwap(3 * Years, ext::make_shared<Euribor3M>(), 2).withFixedRate(0.02));
        add("everything", MakeMultipleResetsSwap(3 * Years, euribor1m, 3)
                              .receiveFixed()
                              .withNominal(1000.0)
                              .withSettlementDays(3)
                              .withForwardStart(2 * Months)
                              .withFixedLegFrequency(Annual)
                              .withFixedLegDayCount(Thirty360(Thirty360::BondBasis))
                              .withFixedLegConvention(Unadjusted)
                              .withFloatingLegSpread(0.002)
                              .withAveragingMethod(RateAveraging::Simple)
                              .withDiscountingTermStructure(discount));
        euribor3m->addFixing(Date(31, December, 2025), 0.0215);
        add("backward_start", MakeMultipleResetsSwap(2 * Years, euribor3m, 2)
                                  .withFixedRate(0.02)
                                  .withSettlementDays(0)
                                  .withForwardStart(-2 * Days)
                                  .withPricingEngine(engine));
        add("dates", MakeMultipleResetsSwap(2 * Years, euribor1m, 6)
                         .withEffectiveDate(Date(14, March, 2026))
                         .withTerminationDate(Date(14, March, 2027)));
        add("both_starts",
            MakeMultipleResetsSwap(2 * Years, euribor1m, 6).withEffectiveDate(today).withSettlementDays(2));

        // a payment on the evaluation date counts for the settings only if the engine leaves it to them
        euribor1m->addFixing(Date(3, October, 2025), 0.02);
        euribor1m->addFixing(Date(5, November, 2025), 0.021);
        euribor1m->addFixing(Date(4, December, 2025), 0.022);
        euribor1m->addFixing(Date(5, January, 2026), 0.023);
        for (const bool include : {false, true}) {
            Settings::instance().includeReferenceDateEvents() = include;
            add(include ? "paid_today_included" : "paid_today", MakeMultipleResetsSwap(1 * Years, euribor1m, 3)
                                                                    .withEffectiveDate(Date(7, October, 2025))
                                                                    .withFixedRate(0.03));
            add(include ? "paid_today_included_fair" : "paid_today_fair",
                MakeMultipleResetsSwap(1 * Years, euribor1m, 3)
                    .withEffectiveDate(Date(7, October, 2025))
                    .withDiscountingTermStructure(discount));
        }
        Settings::instance().includeReferenceDateEvents() = false;
        out.addCase("makers", none, all);
    }

    {
        euribor1m->addFixing(Date(6, January, 2026), 0.0205);
        json all = json::object();
        const std::vector<Integer> years = {3, 4, 5, 10, 15};
        const std::vector<Rate> rates = {0.0228, 0.0236, 0.0242, 0.0271, 0.0288};
        all["years"] = years;
        all["rates"] = rates;
        const auto describe = [&](RateHelper& h, bool quote) {
            json j{{"earliest_date", h.earliestDate().serialNumber()},
                   {"latest_date", h.latestDate().serialNumber()},
                   {"latest_relevant_date", h.latestRelevantDate().serialNumber()},
                   {"maturity_date", h.maturityDate().serialNumber()},
                   {"pillar_date", h.pillarDate().serialNumber()}};
            if (quote)
                j["implied_quote"] = attempt([&] { return h.impliedQuote(); });
            return j;
        };
        for (const bool exogenous : {false, true}) {
            std::vector<ext::shared_ptr<RateHelper>> helpers;
            json given = json::array();
            for (Size i = 0; i < years.size(); ++i) {
                const Handle<Quote> quote(ext::make_shared<SimpleQuote>(rates[i]));
                if (exogenous)
                    helpers.push_back(ext::make_shared<MultipleResetsSwapRateHelper>(
                        1, years[i] * Years, quote, ext::make_shared<Euribor1M>(), 3, discount,
                        RateAveraging::Simple, 0.001, Annual, Thirty360(Thirty360::BondBasis), Following));
                else
                    helpers.push_back(ext::make_shared<MultipleResetsSwapRateHelper>(
                        2, years[i] * Years, quote, ext::make_shared<Euribor3M>(), 2));
                helpers.back()->setTermStructure(forecast.currentLink().get());
                given.push_back(describe(*helpers.back(), true));
            }
            const auto fitted = ext::make_shared<PiecewiseYieldCurve<Discount, LogLinear>>(today, helpers,
                                                                                           Actual360());
            // the last fixing runs a few days past the end of the last swap
            fitted->enableExtrapolation();
            json nodes = json::array();
            for (const auto& [d, value] : fitted->nodes())
                nodes.push_back(json{{"date", d.serialNumber()}, {"discount", value}});
            all[exogenous ? "exogenous" : "own_curve"] = json{{"given_curve", given}, {"fitted", nodes}};
        }

        MultipleResetsSwapRateHelper moved(2, 5 * Years, Handle<Quote>(ext::make_shared<SimpleQuote>(0.02)),
                                           ext::make_shared<Euribor3M>(), 2);
        json days = json::array();
        for (const Date& d : {Date(10, January, 2026), Date(3, April, 2026)}) {
            Settings::instance().evaluationDate() = d;
            json j = describe(moved, false);
            j["today"] = d.serialNumber();
            days.push_back(j);
        }
        all["moved"] = days;
        all["no_curve"] = attempt([&] { return moved.impliedQuote(); });
        out.addCase("helpers", none, all);
    }

    out.write();
    return 0;
}
