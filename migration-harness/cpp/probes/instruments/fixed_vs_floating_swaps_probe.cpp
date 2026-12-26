// migration-harness/cpp/probes/instruments/fixed_vs_floating_swaps_probe.cpp
// What FixedVsFloatingSwap does for itself and for the swaps that extend it: the fixed leg, the inspectors, what an
// engine is given, and the results. Also the non-standard swap that is made from any of them.

#include <ql/version.hpp>
#include <ql/cashflows/coupon.hpp>
#include <ql/cashflows/floatingratecoupon.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/instruments/multipleresetsswap.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/nonstandardswaption.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    // a swap without floating coupons: everything that it has comes from the base class
    class FixedLegOnly : public FixedVsFloatingSwap {
      public:
        using FixedVsFloatingSwap::FixedVsFloatingSwap;

      private:
        void setupFloatingArguments(arguments*) const override {}
    };

    json number(Real x) { return x == Null<Real>() ? json("null") : json(x); }

    template <class T>
    json numbers(const std::vector<T>& v) {
        json out = json::array();
        for (const auto x : v)
            out.push_back(number(x));
        return out;
    }

    json serials(const std::vector<Date>& v) {
        json out = json::array();
        for (const auto& d : v)
            out.push_back(d.serialNumber());
        return out;
    }

    json text(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json coupons(const Leg& leg) {
        json out = json::array();
        for (const auto& cf : leg) {
            const auto c = ext::dynamic_pointer_cast<Coupon>(cf);
            out.push_back({{"date", c->date().serialNumber()},
                           {"start", c->accrualStartDate().serialNumber()},
                           {"end", c->accrualEndDate().serialNumber()},
                           {"reference_start", c->referencePeriodStart().serialNumber()},
                           {"reference_end", c->referencePeriodEnd().serialNumber()},
                           {"day_counter", c->dayCounter().name()},
                           {"nominal", c->nominal()},
                           {"amount", text([&] { return json(c->amount()); })}});
        }
        return out;
    }

    json describe(const FixedVsFloatingSwap& s) {
        json out = {{"type", s.type() == Swap::Payer ? "Payer" : "Receiver"},
                    {"payer0", s.payer(0)},
                    {"payer1", s.payer(1)},
                    {"legs", s.numberOfLegs()},
                    {"nominal", text([&] { return json(s.nominal()); })},
                    {"nominals", text([&] { return numbers(s.nominals()); })},
                    {"fixed_nominals", numbers(s.fixedNominals())},
                    {"floating_nominals", numbers(s.floatingNominals())},
                    {"fixed_schedule", serials(s.fixedSchedule().dates())},
                    {"floating_schedule", serials(s.floatingSchedule().dates())},
                    {"fixed_rate", s.fixedRate()},
                    {"spread", s.spread()},
                    {"fixed_day_counter", s.fixedDayCount().name()},
                    {"floating_day_counter", s.floatingDayCount().empty() ? "" : s.floatingDayCount().name()},
                    {"index", s.iborIndex()->name()},
                    {"payment_convention", (int)s.paymentConvention()},
                    {"payment_lag", s.paymentLag()},
                    {"payment_calendar", s.paymentCalendar().empty() ? "" : s.paymentCalendar().name()},
                    {"fixed_leg", coupons(s.fixedLeg())},
                    {"floating_leg", coupons(s.floatingLeg())}};
        FixedVsFloatingSwap::arguments a;
        s.setupArguments(&a);
        out["arguments"] = {{"type", a.type == Swap::Payer ? "Payer" : "Receiver"},
                            {"nominal", number(a.nominal)},
                            {"fixed_nominals", numbers(a.fixedNominals)},
                            {"fixed_reset_dates", serials(a.fixedResetDates)},
                            {"fixed_pay_dates", serials(a.fixedPayDates)},
                            {"fixed_coupons", numbers(a.fixedCoupons)},
                            {"floating_nominals", numbers(a.floatingNominals)},
                            {"floating_accrual_times", numbers(a.floatingAccrualTimes)},
                            {"floating_reset_dates", serials(a.floatingResetDates)},
                            {"floating_fixing_dates", serials(a.floatingFixingDates)},
                            {"floating_pay_dates", serials(a.floatingPayDates)},
                            {"floating_spreads", numbers(a.floatingSpreads)},
                            {"floating_coupons", numbers(a.floatingCoupons)}};
        out["validate"] = text([&] {
            a.validate();
            return json("valid");
        });
        return out;
    }

    json results(FixedVsFloatingSwap& s) {
        return {{"npv", s.NPV()},
                {"fair_rate", s.fairRate()},
                {"fair_spread", s.fairSpread()},
                {"fixed_leg_npv", s.fixedLegNPV()},
                {"fixed_leg_bps", s.fixedLegBPS()},
                {"floating_leg_npv", s.floatingLegNPV()},
                {"floating_leg_bps", s.floatingLegBPS()}};
    }

    json describe(const NonstandardSwap& s) {
        return {{"type", s.type() == Swap::Payer ? "Payer" : "Receiver"},
                {"fixed_nominals", numbers(s.fixedNominal())},
                {"floating_nominals", numbers(s.floatingNominal())},
                {"fixed_rates", numbers(s.fixedRate())},
                {"spread", s.spread()},
                {"payment_convention", (int)s.paymentConvention()},
                {"fixed_leg", coupons(s.fixedLeg())},
                {"floating_leg", coupons(s.floatingLeg())}};
    }
}

int main() {
    ReferenceWriter out("instruments/fixed_vs_floating_swaps", QL_VERSION, "fixed_vs_floating_swaps_probe");
    const Date today(16, September, 2015), start(18, September, 2015), end(18, September, 2018);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
    const auto engine = ext::make_shared<DiscountingSwapEngine>(discount);
    const auto euribor = ext::make_shared<Euribor6M>(forward);
    const auto euribor1m = ext::make_shared<Euribor1M>(forward);
    const auto sofr = ext::make_shared<Sofr>(forward);
    const Thirty360 thirty360(Thirty360::BondBasis);

    const auto schedule = [&](const Period& tenor, BusinessDayConvention convention = ModifiedFollowing) {
        return Schedule(start, end, tenor, TARGET(), convention, convention, DateGeneration::Backward, false);
    };
    const Schedule annual = schedule(1 * Years), semiannual = schedule(6 * Months, Following);
    const Schedule monthly = schedule(1 * Months);
    // the first period is short
    const Schedule stub(start, Date(18, March, 2018), 1 * Years, TARGET(), ModifiedFollowing, ModifiedFollowing,
                        DateGeneration::Backward, false);

    const auto add = [&](const std::string& name, const ext::shared_ptr<FixedVsFloatingSwap>& swap) {
        out.addCase(name, json::object(), describe(*swap));
        if (!swap->floatingLeg().empty()) {
            swap->setPricingEngine(engine);
            out.addCase(name + "/results", json::object(), results(*swap));
        }
        out.addCase(name + "/nonstandard", json::object(), text([&] { return describe(NonstandardSwap(*swap)); }));
    };
    const auto refused = [&](const std::string& name, const std::function<void()>& f) {
        out.addCase(name, json::object(), text([&] {
            f();
            return json("no error");
        }));
    };

    // the base class
    add("base", ext::make_shared<FixedLegOnly>(Swap::Payer, std::vector<Real>{100.0}, annual, 0.04, thirty360,
                                               std::vector<Real>{100.0}, semiannual, euribor, 0.001, Actual360()));
    add("base/amortizing", ext::make_shared<FixedLegOnly>(
                               Swap::Receiver, std::vector<Real>{100.0, 80.0}, stub, 0.04, DayCounter(),
                               std::vector<Real>{100.0, 80.0}, semiannual, euribor, 0.0, Actual360(),
                               ext::optional<BusinessDayConvention>(Preceding), 3, UnitedKingdom()));
    add("base/different nominals",
        ext::make_shared<FixedLegOnly>(Swap::Payer, std::vector<Real>{100.0, 100.0}, annual, 0.04, thirty360,
                                       std::vector<Real>{100.0}, semiannual, euribor, 0.0, Actual360(),
                                       ext::optional<BusinessDayConvention>(), 1));
    refused("base/no index", [&] {
        FixedLegOnly(Swap::Payer, {100.0}, annual, 0.04, thirty360, {100.0}, semiannual, nullptr, 0.0, Actual360());
    });
    refused("base/no fixed nominal", [&] {
        FixedLegOnly(Swap::Payer, {}, annual, 0.04, thirty360, {100.0}, semiannual, euribor, 0.0, Actual360());
    });

    // the classes that extend it
    add("vanilla", ext::make_shared<VanillaSwap>(Swap::Payer, 100.0, annual, 0.025, thirty360, semiannual, euribor,
                                                 0.001, Actual360()));
    add("vanilla/no day counter", ext::make_shared<VanillaSwap>(Swap::Receiver, 100.0, stub, 0.025, DayCounter(),
                                                                semiannual, euribor, 0.0, Actual365Fixed(),
                                                                ext::optional<BusinessDayConvention>(Preceding)));
    out.addCase("vanilla/no forecast curve", json::object(),
                describe(VanillaSwap(Swap::Payer, 100.0, annual, 0.025, thirty360, semiannual,
                                     ext::make_shared<Euribor6M>(), 0.0, Actual360())));
    add("overnight", ext::make_shared<OvernightIndexedSwap>(Swap::Payer, 100.0, annual, 0.025, thirty360, sofr));
    add("overnight/two schedules",
        ext::make_shared<OvernightIndexedSwap>(Swap::Receiver, 100.0, annual, 0.025, DayCounter(), semiannual, sofr,
                                               0.002, 2, ModifiedFollowing, UnitedKingdom()));
    add("overnight/amortizing",
        ext::make_shared<OvernightIndexedSwap>(Swap::Payer, std::vector<Real>{100.0, 80.0, 60.0}, annual, 0.025,
                                               Actual360(), sofr));
    add("overnight/different nominals",
        ext::make_shared<OvernightIndexedSwap>(Swap::Payer, std::vector<Real>{100.0}, annual, 0.025, Actual360(),
                                               std::vector<Real>{100.0, 90.0}, semiannual, sofr));
    refused("overnight/no fixed nominal", [&] {
        OvernightIndexedSwap(Swap::Payer, std::vector<Real>(), annual, 0.025, Actual360(), {100.0}, annual, sofr);
    });
    refused("overnight/no overnight nominal", [&] {
        OvernightIndexedSwap(Swap::Payer, {100.0}, annual, 0.025, Actual360(), std::vector<Real>(), annual, sofr);
    });
    refused("overnight/no index", [&] {
        OvernightIndexedSwap(Swap::Payer, 100.0, annual, 0.025, Actual360(), ext::shared_ptr<OvernightIndex>());
    });
    add("multiple resets", ext::make_shared<MultipleResetsSwap>(Swap::Payer, 100.0, annual, 0.025, thirty360, monthly,
                                                                euribor1m, 6));
    add("multiple resets/as many coupons",
        ext::make_shared<MultipleResetsSwap>(Swap::Receiver, 100.0, annual, 0.025, DayCounter(), monthly, euribor1m,
                                             12, 0.001, RateAveraging::Simple,
                                             ext::optional<BusinessDayConvention>(Following), 2, UnitedKingdom()));
    refused("multiple resets/not a multiple", [&] {
        MultipleResetsSwap(Swap::Payer, 100.0, annual, 0.025, thirty360, monthly, euribor1m, 7);
    });

    // a swaption can have any of them, and so can the non-standard swaption that is made from it
    {
        const auto swap =
            ext::make_shared<OvernightIndexedSwap>(Swap::Payer, 100.0, annual, 0.025, thirty360, semiannual, sofr);
        const NonstandardSwaption swaption(Swaption(swap, ext::make_shared<EuropeanExercise>(start)));
        out.addCase("non-standard swaption on an overnight swap", json::object(), describe(*swaption.underlyingSwap()));
    }
    out.write();
    return 0;
}
