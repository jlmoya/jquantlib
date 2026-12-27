// migration-harness/cpp/probes/experimental/coupons/cms_spread_legs_probe.cpp
// The index of a CMS spread, its name, fixings and refusals; the coupons and legs on it; and the three kinds of digital
// legs, which are built by the same function.

#include <ql/version.hpp>
#include <ql/cashflows/digitalcmscoupon.hpp>
#include <ql/cashflows/digitaliborcoupon.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/currencies/america.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/experimental/coupons/cmsspreadcoupon.hpp>
#include <ql/experimental/coupons/digitalcmsspreadcoupon.hpp>
#include <ql/experimental/coupons/swapspreadindex.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include <map>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    json value(const std::function<Real()>& f) {
        try {
            const Real x = f();
            return x == Null<Real>() ? json("null") : json(x);
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json number(Real x) { return x == Null<Real>() ? json("null") : json(x); }

    json describe(const CashFlow& flow) {
        json row = {{"date", flow.date().serialNumber()}};
        if (const auto* c = dynamic_cast<const Coupon*>(&flow)) {
            row["nominal"] = c->nominal();
            row["day_counter"] = c->dayCounter().name();
            row["dates"] = {c->accrualStartDate().serialNumber(), c->accrualEndDate().serialNumber(),
                            c->referencePeriodStart().serialNumber(), c->referencePeriodEnd().serialNumber(),
                            c->exCouponDate().serialNumber()};
        }
        if (const auto* c = dynamic_cast<const FixedRateCoupon*>(&flow)) {
            row["kind"] = "fixed";
            row["rate"] = c->rate();
        }
        if (const auto* c = dynamic_cast<const FloatingRateCoupon*>(&flow)) {
            row["kind"] = "floating";
            row["fixing_date"] = c->fixingDate().serialNumber();
            row["index"] = c->index()->name();
            row["terms"] = {c->gearing(), c->spread(), (Real)c->fixingDays(), c->isInArrears() ? 1.0 : 0.0};
        }
        if (const auto* c = dynamic_cast<const CappedFlooredCoupon*>(&flow)) {
            row["kind"] = "capped or floored";
            row["cap"] = number(c->cap());
            row["floor"] = number(c->floor());
        }
        if (const auto* c = dynamic_cast<const DigitalCoupon*>(&flow)) {
            row["kind"] = "digital";
            row["call_strike"] = number(c->callStrike());
            row["put_strike"] = number(c->putStrike());
            row["call_payoff"] = number(c->callDigitalPayoff());
            row["put_payoff"] = number(c->putDigitalPayoff());
            row["options"] = {c->hasCall(), c->hasPut(), c->isLongCall(), c->isLongPut()};
        }
        return row;
    }

    json describe(const Leg& leg) {
        json rows = json::array();
        for (const auto& flow : leg)
            rows.push_back(describe(*flow));
        return rows;
    }

    template <class LegType, class Index>
    LegType digital(const Schedule& schedule, const ext::shared_ptr<Index>& index) {
        return LegType(schedule, index).withNotionals({100.0, 200.0}).withNakedOption(false);
    }
}

int main() {
    ReferenceWriter out("experimental/coupons/cms_spread_legs", QL_VERSION, "cms_spread_legs_probe");
    const Date today(16, September, 2015), yesterday(15, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(curve);

    // the index
    const auto cms10 = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    const auto cms2 = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve);
    const auto spread = ext::make_shared<SwapSpreadIndex>("spread", cms10, cms2);
    out.addCase("names", json::object(),
                {{"default gearings", spread->name()},
                 {"own gearings", SwapSpreadIndex("spread", cms10, cms2, 1.23456789, -20.0).name()},
                 {"rounded gearings", SwapSpreadIndex("spread", cms10, cms2, 0.00015, -0.00001).name()},
                 {"family", spread->familyName()}});
    json fixings;
    fixings["yesterday, none known"] = value([&] { return spread->fixing(yesterday); });
    fixings["today, none known"] = value([&] { return spread->fixing(today); });
    fixings["past, none known"] = value([&] { return spread->pastFixing(yesterday); });
    cms10->addFixing(yesterday, 0.021);
    cms10->addFixing(today, 0.022);
    fixings["yesterday, one known"] = value([&] { return spread->fixing(yesterday); });
    fixings["today, one known"] = value([&] { return spread->fixing(today); });
    fixings["today, one known, forecast"] = value([&] { return spread->fixing(today, true); });
    Settings::instance().enforcesTodaysHistoricFixings() = true;
    fixings["today, one known, enforced"] = value([&] { return spread->fixing(today); });
    Settings::instance().enforcesTodaysHistoricFixings() = false;
    cms2->addFixing(yesterday, 0.011);
    cms2->addFixing(today, 0.012);
    fixings["yesterday"] = value([&] { return spread->fixing(yesterday); });
    fixings["today"] = value([&] { return spread->fixing(today); });
    fixings["today, forecast"] = value([&] { return spread->fixing(today, true); });
    fixings["past"] = value([&] { return spread->pastFixing(yesterday); });
    fixings["on a holiday"] = value([&] { return spread->fixing(Date(19, September, 2015)); });
    fixings["past, on a holiday"] = value([&] { return spread->pastFixing(Date(12, September, 2015)); });
    fixings["later"] = value([&] { return spread->fixing(Date(16, March, 2016)); });
    out.addCase("fixings", json::object(), fixings);

    const auto swapIndex = [&](Natural days, const Currency& currency, const Calendar& calendar, const Period& tenor,
                               BusinessDayConvention convention, const DayCounter& dayCounter) {
        return ext::make_shared<SwapIndex>("other", 5 * Years, days, currency, calendar, tenor, convention, dayCounter,
                                           euribor);
    };
    const DayCounter thirty = Thirty360(Thirty360::BondBasis);
    const auto pair = [&](const ext::shared_ptr<SwapIndex>& other) {
        return error([&] { SwapSpreadIndex("spread", cms10, other); });
    };
    out.addCase(
        "refused", json::object(),
        {{"fixing days", pair(swapIndex(1, EURCurrency(), TARGET(), 1 * Years, ModifiedFollowing, thirty))},
         {"calendar", pair(swapIndex(2, EURCurrency(), UnitedKingdom(), 1 * Years, ModifiedFollowing, thirty))},
         {"currency", pair(swapIndex(2, USDCurrency(), TARGET(), 1 * Years, ModifiedFollowing, thirty))},
         {"day counter", pair(swapIndex(2, EURCurrency(), TARGET(), 1 * Years, ModifiedFollowing, Actual360()))},
         {"tenor", pair(swapIndex(2, EURCurrency(), TARGET(), 6 * Months, ModifiedFollowing, thirty))},
         {"convention", error([&] {
              SwapSpreadIndex("spread", swapIndex(2, EURCurrency(), TARGET(), 1 * Years, Following, thirty),
                              swapIndex(2, EURCurrency(), TARGET(), 1 * Years, Unadjusted, thirty));
          })},
         {"maturity", error([&] { spread->maturityDate(today); })},
         {"native fixing", error([&] { spread->addFixing(yesterday, 0.01); })}});

    // coupons
    const Date start(18, September, 2016), end(18, March, 2017), ex(10, March, 2017);
    json coupons;
    for (const bool inArrears : {false, true}) {
        const std::string name = inArrears ? " in arrears" : "";
        coupons["coupon" + name] = describe(CmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, Date(),
                                                            Date(), Actual360(), inArrears));
        coupons["coupon with all arguments" + name] =
            describe(CmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, Date(), Date(), Actual360(),
                                     inArrears, ex, Following));
        coupons["capped coupon" + name] =
            describe(CappedFlooredCmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, 0.05, Null<Rate>(),
                                                  Date(), Date(), Actual360(), inArrears));
        coupons["capped coupon with all arguments" + name] =
            describe(CappedFlooredCmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, 0.05, 0.01, Date(),
                                                  Date(), Actual360(), inArrears, ex, Following));
    }
    coupons["shortest"] = describe(CmsSpreadCoupon(end, 100.0, start, end, 2, spread));
    out.addCase("coupons", json::object(), coupons);

    // short first and long last period, regular periods, and only dates
    const Schedule stubs = MakeSchedule()
                               .from(Date(17, November, 2015))
                               .to(Date(28, June, 2018))
                               .withFirstDate(Date(28, February, 2016))
                               .withNextToLastDate(Date(31, August, 2017))
                               .withTenor(6 * Months)
                               .withCalendar(TARGET())
                               .withConvention(ModifiedFollowing)
                               .endOfMonth();
    const Schedule regular = MakeSchedule()
                                 .from(Date(18, September, 2015))
                                 .to(Date(18, September, 2018))
                                 .withTenor(6 * Months)
                                 .withCalendar(TARGET())
                                 .withConvention(ModifiedFollowing);
    const Schedule bare(std::vector<Date>{Date(18, September, 2015), Date(7, January, 2016), Date(2, November, 2016),
                                          Date(1, May, 2017)},
                        TARGET());
    const std::map<std::string, Schedule> schedules = {{"stubs", stubs}, {"regular", regular}, {"bare", bare}};
    for (const auto& [name, schedule] : schedules) {
        out.addCase("cms spread leg, " + name, json::object(),
                    describe(Leg(CmsSpreadLeg(schedule, spread)
                                     .withNotionals({100.0, 200.0})
                                     .withPaymentDayCounter(Actual360())
                                     .withPaymentAdjustment(Preceding)
                                     .withFixingDays({5, 3})
                                     .withGearings({1.0, 0.0, 1.5})
                                     .withSpreads({0.001, 0.002})
                                     .withCaps({0.05, 0.001, Null<Rate>()})
                                     .withFloors({0.01, Null<Rate>()}))));
        out.addCase("cms spread leg paid at the end, " + name, json::object(),
                    describe(Leg(CmsSpreadLeg(schedule, spread).withNotionals(100.0).withZeroPayments())));
        out.addCase("cms spread leg in arrears, " + name, json::object(),
                    describe(Leg(CmsSpreadLeg(schedule, spread).withNotionals(100.0).inArrears().withFloors(0.01))));
        const auto digitals = [&](auto leg) {
            return describe(Leg(leg.withPaymentDayCounter(Actual360())
                                    .withPaymentAdjustment(ModifiedFollowing)
                                    .withFixingDays({5, 3})
                                    .withGearings({1.0, 0.0, 1.5})
                                    .withSpreads({0.001, 0.002})
                                    .withCallStrikes({0.05, 0.06})
                                    .withLongCallOption(Position::Short)
                                    .withCallATM()
                                    .withCallPayoffs(0.07)
                                    .withPutStrikes(0.01)
                                    .withPutPayoffs({0.03, 0.02})));
        };
        // without spreads the rate of a fixed coupon is one
        const auto plain = [&](auto leg) {
            return describe(Leg(leg.withPaymentDayCounter(Actual365Fixed()).withGearings({1.0, 0.0}).inArrears()));
        };
        out.addCase("digital cms spread leg, " + name, json::object(),
                    digitals(digital<DigitalCmsSpreadLeg>(schedule, spread)));
        out.addCase("digital cms leg, " + name, json::object(), digitals(digital<DigitalCmsLeg, SwapIndex>(schedule, cms10)));
        out.addCase("digital ibor leg, " + name, json::object(),
                    digitals(digital<DigitalIborLeg, IborIndex>(schedule, euribor)));
        out.addCase("digital cms spread leg without strikes, " + name, json::object(),
                    plain(digital<DigitalCmsSpreadLeg>(schedule, spread)));
        out.addCase("digital cms leg without strikes, " + name, json::object(),
                    plain(digital<DigitalCmsLeg, SwapIndex>(schedule, cms10)));
        out.addCase("digital ibor leg without strikes, " + name, json::object(),
                    plain(digital<DigitalIborLeg, IborIndex>(schedule, euribor)));
    }

    const std::vector<Real> many(20, 0.1);
    const auto leg = [&] { return CmsSpreadLeg(regular, spread).withNotionals(1.0); };
    out.addCase("refused by a cms spread leg", json::object(),
                {{"no index", error([&] { CmsSpreadLeg(regular, ext::shared_ptr<SwapSpreadIndex>()); })},
                 {"no notionals", error([&] { (void)Leg(CmsSpreadLeg(regular, spread)); })},
                 {"nominals", error([&] { (void)Leg(leg().withNotionals(many)); })},
                 {"gearings", error([&] { (void)Leg(leg().withGearings(many)); })},
                 {"spreads", error([&] { (void)Leg(leg().withSpreads(many)); })},
                 {"caps", error([&] { (void)Leg(leg().withCaps(many)); })},
                 {"floors", error([&] { (void)Leg(leg().withFloors(many)); })},
                 {"zero in arrears", error([&] { (void)Leg(leg().inArrears().withZeroPayments()); })},
                 {"cap below floor", error([&] { (void)Leg(leg().withCaps(0.01).withFloors(0.025)); })}});
    const auto refusedDigitals = [&](auto digitalLeg, auto empty) {
        // v1.44.1 leaves nakedOption_ uninitialized even on the rejection paths.
        digitalLeg.withNakedOption(false);
        empty.withNakedOption(false);
        const auto with = [&] { return digitalLeg.withNotionals(1.0); };
        return json{{"no notionals", error([&] { (void)Leg(empty); })},
                    {"nominals", error([&] { (void)Leg(with().withNotionals(many)); })},
                    {"gearings", error([&] { (void)Leg(with().withGearings(many)); })},
                    {"spreads", error([&] { (void)Leg(with().withGearings(1.0).withSpreads(many)); })},
                    {"call strikes", error([&] { (void)Leg(with().withSpreads(0.0).withCallStrikes(many)); })},
                    {"put strikes", error([&] { (void)Leg(with().withCallStrikes(0.1).withPutStrikes(many)); })}};
    };
    out.addCase("refused by a digital cms spread leg", json::object(),
                refusedDigitals(DigitalCmsSpreadLeg(regular, spread), DigitalCmsSpreadLeg(regular, spread)));
    out.addCase("refused by a digital cms leg", json::object(),
                refusedDigitals(DigitalCmsLeg(regular, cms10), DigitalCmsLeg(regular, cms10)));
    out.addCase("refused by a digital ibor leg", json::object(),
                refusedDigitals(DigitalIborLeg(regular, euribor), DigitalIborLeg(regular, euribor)));
    out.write();
    return 0;
}
