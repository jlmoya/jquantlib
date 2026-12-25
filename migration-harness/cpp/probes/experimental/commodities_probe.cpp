// migration-harness/cpp/probes/experimental/commodities_probe.cpp
//
// Energy swaps and futures on commodity indexes: values, warnings, errors and notifications.

#include <map>
#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/currencies/america.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/currencies/exchangeratemanager.hpp>
#include <ql/experimental/commodities/commoditysettings.hpp>
#include <ql/experimental/commodities/energybasisswap.hpp>
#include <ql/experimental/commodities/energyfuture.hpp>
#include <ql/experimental/commodities/energyvanillaswap.hpp>
#include <ql/experimental/commodities/petroleumunitsofmeasure.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    struct Flag : public Observer {
        bool up = false;
        void update() override { up = true; }
    };

    template <class F>
    std::string messageOf(F f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    CommodityType wti() { return CommodityType("WTI", "WTI"); }

    ext::shared_ptr<CommodityCurve> forwardCurve(const std::string& name, const std::vector<Real>& prices) {
        return ext::make_shared<CommodityCurve>(
            name, wti(), USDCurrency(), BarrelUnitOfMeasure(), NullCalendar(),
            std::vector<Date>{Date(15, September, 2015), Date(18, September, 2015), Date(1, October, 2015)}, prices,
            Actual365Fixed());
    }

    ext::shared_ptr<CommodityIndex> index(const std::string& name,
                                          const ext::shared_ptr<CommodityCurve>& curve,
                                          const Calendar& calendar = NullCalendar()) {
        return ext::make_shared<CommodityIndex>(name, wti(), USDCurrency(), BarrelUnitOfMeasure(), calendar, 10.0,
                                                curve, ext::shared_ptr<ExchangeContracts>(), 0);
    }

    PricingPeriods periods(const Date& start, const Date& end, Real amount = 200.0) {
        return {ext::make_shared<PricingPeriod>(start, end, end + 5, Quantity(wti(), BarrelUnitOfMeasure(), amount))};
    }

    PricingPeriods twoPeriods() {
        PricingPeriods result = periods(Date(14, September, 2015), Date(18, September, 2015));
        result.push_back(ext::make_shared<PricingPeriod>(Date(19, September, 2015), Date(22, September, 2015),
                                                         Date(28, September, 2015),
                                                         Quantity(wti(), BarrelUnitOfMeasure(), 100.0)));
        return result;
    }

    ext::shared_ptr<SecondaryCosts> costs() {
        auto result = ext::make_shared<SecondaryCosts>();
        (*result)["pipeline"] = CommodityUnitCost(Money(USDCurrency(), 0.1), BarrelUnitOfMeasure());
        (*result)["broker"] = Money(USDCurrency(), 3.7);
        (*result)["agency"] = Money(EURCurrency(), 1.3);
        return result;
    }

    Handle<YieldTermStructure> curve(Rate r) {
        return Handle<YieldTermStructure>(
            ext::make_shared<FlatForward>(Date(16, September, 2015), r, Actual365Fixed()));
    }

    ext::shared_ptr<EnergyVanillaSwap> vanilla(const ext::shared_ptr<CommodityIndex>& i,
                                               const PricingPeriods& p,
                                               const Calendar& calendar = NullCalendar(),
                                               bool payer = true) {
        return ext::make_shared<EnergyVanillaSwap>(payer, calendar, Money(USDCurrency(), 65.0), BarrelUnitOfMeasure(),
                                                   i, EURCurrency(), USDCurrency(), p, CommodityType("other", "other"),
                                                   costs(), curve(0.02), curve(0.03), curve(0.04));
    }

    ext::shared_ptr<EnergyBasisSwap> basis(const ext::shared_ptr<CommodityIndex>& spread,
                                           const ext::shared_ptr<CommodityIndex>& pay,
                                           const ext::shared_ptr<CommodityIndex>& receive,
                                           const PricingPeriods& p) {
        return ext::make_shared<EnergyBasisSwap>(
            NullCalendar(), spread, pay, receive, true, EURCurrency(), USDCurrency(), p,
            CommodityUnitCost(Money(USDCurrency(), 1.5), BarrelUnitOfMeasure()), wti(), costs(), curve(0.02),
            curve(0.03), curve(0.04));
    }

    ext::shared_ptr<EnergyFuture> future(const ext::shared_ptr<CommodityIndex>& i) {
        return ext::make_shared<EnergyFuture>(1, Quantity(wti(), BarrelUnitOfMeasure(), 100.0),
                                              CommodityUnitCost(Money(USDCurrency(), 65.0), BarrelUnitOfMeasure()), i,
                                              wti(), costs());
    }

    json errors(const Commodity& c) {
        json result = json::array();
        for (const auto& e : c.pricingErrors()) {
            std::ostringstream s;
            s << e;
            result.push_back(s.str());
        }
        return result;
    }

    json priced(const Commodity& c) {
        json result;
        result["npv"] = c.NPV();
        result["pricingErrors"] = errors(c);
        std::vector<std::string> names;
        std::vector<Real> amounts;
        for (const auto& s : c.secondaryCostAmounts()) {
            names.push_back(s.first);
            amounts.push_back(s.second.value());
        }
        result["costNames"] = names;
        result["costs"] = amounts;
        return result;
    }

    json priced(const EnergySwap& s) {
        json result = priced(static_cast<const Commodity&>(s));
        std::vector<Real> positions, flows;
        for (const auto& p : s.dailyPositions()) {
            positions.push_back(p.second.payLegPrice);
            positions.push_back(p.second.receiveLegPrice);
            positions.push_back(p.second.quantityAmount);
            positions.push_back(p.second.riskDelta);
        }
        for (const auto& f : s.paymentCashFlows()) {
            flows.push_back(f.second->discountedAmount().value());
            flows.push_back(f.second->undiscountedAmount().value());
            flows.push_back(f.second->discountedPaymentAmount().value());
            flows.push_back(f.second->undiscountedPaymentAmount().value());
        }
        result["dailyPositions"] = positions;
        result["cashFlows"] = flows;
        return result;
    }

    json refused(const Commodity& c) {
        json result;
        result["error"] = messageOf([&] { c.NPV(); });
        result["pricingErrors"] = errors(c);
        return result;
    }
}

int main() {
    ReferenceWriter out("experimental/commodities", QL_VERSION, "commodities_probe");

    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    CommoditySettings::instance().currency() = USDCurrency();
    CommoditySettings::instance().unitOfMeasure() = BarrelUnitOfMeasure();
    ExchangeRateManager::instance().add(ExchangeRate(EURCurrency(), USDCurrency(), 1.25));

    const std::vector<Real> prices = {68.0, 0.0, 71.0};

    // Quotes up to three days ago; one forward price is zero.
    auto old = index("OLD", forwardCurve("OLD-FWD", prices));
    old->addFixing(Date(11, September, 2015), 66.0);
    old->addFixing(Date(13, September, 2015), 67.0);

    // Quotes for every day of the periods.
    auto full = index("FULL", forwardCurve("FULL-FWD", {61.0, 61.5, 62.0}));
    for (Date d(14, September, 2015); d <= Date(22, September, 2015); ++d)
        full->addFixing(d, 60.0 + (d - today) * 0.25);

    // One quote missing between two others.
    auto gap = index("GAP", forwardCurve("GAP-FWD", prices));
    gap->addFixing(Date(14, September, 2015), 66.0);
    gap->addFixing(Date(17, September, 2015), 67.0);

    auto none = index("NONE", forwardCurve("NONE-FWD", prices));
    auto nothing = index("NOTHING", ext::make_shared<CommodityCurve>("NOTHING-FWD", wti(), USDCurrency(),
                                                                     BarrelUnitOfMeasure(), NullCalendar()));

    // Its own calendar is TARGET.
    auto weekdays = index("WEEKDAYS", ext::shared_ptr<CommodityCurve>(), TARGET());
    for (Date d(17, September, 2015); d <= Date(22, September, 2015); ++d)
        if (TARGET().isBusinessDay(d))
            weekdays->addFixing(d, 61.0);

    const Date start(14, September, 2015), end(18, September, 2015);

    out.addCase("no periods", {},
                {{"vanilla", messageOf([&] { vanilla(old, {}); })},
                 {"basis", messageOf([&] { basis(old, old, old, {}); })}});

    out.addCase("vanilla on old quotes", {}, priced(*vanilla(old, twoPeriods())));
    out.addCase("vanilla receiver on old quotes", {}, priced(*vanilla(old, twoPeriods(), NullCalendar(), false)));
    out.addCase("vanilla on quotes", {}, priced(*vanilla(full, twoPeriods())));
    out.addCase("vanilla with a missing quote", {}, refused(*vanilla(gap, twoPeriods())));
    out.addCase("vanilla without quotes", {}, refused(*vanilla(none, twoPeriods())));
    out.addCase("vanilla without quotes and prices", {}, refused(*vanilla(nothing, twoPeriods())));
    out.addCase("vanilla on a holiday of the index", {},
                refused(*vanilla(weekdays, periods(Date(17, September, 2015), Date(22, September, 2015)))));
    // Saturday and Sunday: the first day of the period moves behind the last one.
    out.addCase("vanilla without days", {},
                priced(*vanilla(full, periods(Date(19, September, 2015), Date(20, September, 2015)), TARGET())));
    out.addCase("vanilla without quantity", {}, refused(*vanilla(full, periods(start, end, 0.0))));

    out.addCase("basis on old quotes", {}, priced(*basis(full, full, old, twoPeriods())));
    out.addCase("basis on quotes", {}, priced(*basis(full, full, full, twoPeriods())));
    out.addCase("basis with a missing pay quote", {}, refused(*basis(full, gap, full, twoPeriods())));
    out.addCase("basis with a missing receive quote", {}, refused(*basis(full, full, gap, twoPeriods())));
    out.addCase("basis without pay quotes", {}, refused(*basis(full, none, full, twoPeriods())));
    out.addCase("basis without receive quotes", {}, refused(*basis(full, full, none, twoPeriods())));
    out.addCase("basis without pay quotes and prices", {}, refused(*basis(full, nothing, full, twoPeriods())));

    out.addCase("future on old quotes", {}, priced(*future(old)));
    out.addCase("future on quotes", {}, priced(*future(full)));
    out.addCase("future with a missing quote", {}, refused(*future(gap)));
    out.addCase("future without quotes", {}, refused(*future(none)));

    out.addCase("commodity type of a swap", {}, {{"name", vanilla(full, twoPeriods())->commodityType().name()}});

    {
        auto moving = index("MOVING", forwardCurve("MOVING-FWD", prices));
        moving->addFixing(Date(15, September, 2015), 66.0);
        moving->addFixing(today, 66.0);
        auto v = vanilla(moving, periods(Date(15, September, 2015), end));
        auto b = basis(moving, full, full, periods(Date(15, September, 2015), end));
        auto f = future(moving);
        const std::vector<ext::shared_ptr<Observable>> all = {moving, v, b, f};
        std::vector<Flag> flags(all.size());
        for (Size i = 0; i < all.size(); ++i)
            flags[i].registerWith(all[i]);
        auto raised = [&] {
            std::vector<bool> result;
            for (auto& flag : flags) {
                result.push_back(flag.up);
                flag.up = false;
            }
            return result;
        };
        const Real vBefore = v->NPV(), bBefore = b->NPV(), fBefore = f->NPV();
        raised();
        moving->addFixing(today, 68.0, true);
        const auto byFixing = raised();
        const Real vAfter = v->NPV(), bAfter = b->NPV(), fAfter = f->NPV();
        raised();
        Settings::instance().evaluationDate() = today + 1;
        const auto byDate = raised();
        Settings::instance().evaluationDate() = today;
        out.addCase("notifications", {{"order", {"index", "vanilla", "basis", "future"}}},
                    {{"byFixing", byFixing},
                     {"byDate", byDate},
                     {"before", {vBefore, bBefore, fBefore}},
                     {"after", {vAfter, bAfter, fAfter}}});
    }

    out.write();
    return 0;
}
