// migration-harness/cpp/probes/pricingengines/short_rate_tree_engines_probe.cpp
// The tree engines for swaptions, caps, floors and callable bonds when the model is changed: another one in the handle,
// other parameters, another curve.

#include <ql/version.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/callablebonds/callablebond.hpp>
#include <ql/experimental/callablebonds/treecallablebondengine.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/blackkarasinski.hpp>
#include <ql/models/shortrate/onefactormodels/coxingersollross.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/capfloor/treecapfloorengine.hpp>
#include <ql/pricingengines/swaption/treeswaptionengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/short_rate_tree_engines", QL_VERSION, "short_rate_tree_engines_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto flat = [&](Rate r) { return ext::make_shared<FlatForward>(today, r, dc); };
    RelinkableHandle<YieldTermStructure> curve(flat(0.03));
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const TARGET calendar;
    const Date expiry = calendar.advance(today, 1 * Years), start = calendar.advance(expiry, 2 * Days);
    const auto schedule = [&](const Period& tenor) {
        return Schedule(start, calendar.advance(start, 5 * Years), tenor, calendar, ModifiedFollowing,
                        ModifiedFollowing, DateGeneration::Forward, false);
    };
    const Schedule annual = schedule(1 * Years), semiannual = schedule(6 * Months);
    const auto add = [&](const std::string& name, const std::function<Real()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };
    const auto hullWhite = [&](Real a, Real sigma) { return ext::make_shared<HullWhite>(curve, a, sigma); };
    const auto parameters = [](Real a, Real sigma) { return Array{a, sigma}; };
    const auto cir = ext::make_shared<CoxIngersollRoss>(0.03, 0.04, 0.3, 0.05);
    const ext::shared_ptr<ShortRateModel> none;
    std::vector<Time> times = {dc.yearFraction(today, expiry)};
    for (const Date& d : semiannual.dates())
        times.push_back(dc.yearFraction(today, d));
    const TimeGrid grid(times.begin(), times.end(), 40);

    const auto swap = ext::make_shared<VanillaSwap>(Swap::Payer, 1.0e6, annual, 0.031, Thirty360(Thirty360::BondBasis),
                                                    semiannual, euribor, 0.0, Actual360());
    Swaption european(swap, ext::make_shared<EuropeanExercise>(expiry)),
        bermudan(swap, ext::make_shared<BermudanExercise>(std::vector<Date>{expiry, annual.date(1), annual.date(3)}));
    for (const bool several : {false, true}) {
        Swaption& swaption = several ? bermudan : european;
        const std::string name = several ? "bermudan swaption/" : "european swaption/";
        const auto npv = [&] { return swaption.NPV(); };
        RelinkableHandle<ShortRateModel> model;
        swaption.setPricingEngine(ext::make_shared<TreeSwaptionEngine>(model, 40));
        add(name + "empty handle", npv);
        model.linkTo(hullWhite(0.05, 0.008));
        add(name + "first model", npv);
        const auto second = hullWhite(0.1, 0.012);
        model.linkTo(second);
        add(name + "second model", npv);
        second->setParams(parameters(0.02, 0.01));
        add(name + "other parameters", npv);
        model.linkTo(ext::make_shared<BlackKarasinski>(curve, 0.1, 0.2));
        add(name + "black-karasinski", npv);
        model.linkTo(cir);
        add(name + "cir without a curve", npv);
        swaption.setPricingEngine(ext::make_shared<TreeSwaptionEngine>(model, 40, curve));
        add(name + "cir", npv);
        const auto third = hullWhite(0.05, 0.008);
        swaption.setPricingEngine(ext::make_shared<TreeSwaptionEngine>(third, grid));
        add(name + "grid", npv);
        third->setParams(parameters(0.02, 0.01));
        add(name + "grid, other parameters", npv);
    }
    add("swaption/no steps", [&] {
        TreeSwaptionEngine(RelinkableHandle<ShortRateModel>(cir), 0);
        return 0.0;
    });
    add("swaption/grid without a model", [&] {
        TreeSwaptionEngine(none, grid);
        return 0.0;
    });

    const Leg leg = IborLeg(semiannual, euribor).withNotionals(1.0e6).withPaymentDayCounter(Actual360());
    Cap cap(leg, {0.032});
    Floor floor(leg, {0.028});
    Collar collar(leg, {0.035}, {0.025});
    const std::vector<std::pair<std::string, CapFloor*> > all = {{"cap/", &cap}, {"floor/", &floor},
                                                                 {"collar/", &collar}};
    for (const auto& i : all) {
        const auto npv = [&] { return i.second->NPV(); };
        for (const bool withGrid : {false, true}) {
            const std::string name = i.first + (withGrid ? "grid, " : "");
            const auto model = hullWhite(0.05, 0.008);
            i.second->setPricingEngine(withGrid ? ext::make_shared<TreeCapFloorEngine>(model, grid)
                                                : ext::make_shared<TreeCapFloorEngine>(model, 40));
            add(name + "model", npv);
            model->setParams(parameters(0.02, 0.01));
            add(name + "other parameters", npv);
            curve.linkTo(flat(0.035));
            add(name + "other curve", npv);
            curve.linkTo(flat(0.03));
            add(name + "first curve again", npv);
        }
        i.second->setPricingEngine(ext::make_shared<TreeCapFloorEngine>(cir, 40, curve));
        add(i.first + "cir", npv);
        i.second->setPricingEngine(ext::make_shared<TreeCapFloorEngine>(cir, 40));
        add(i.first + "cir without a curve", npv);
        i.second->setPricingEngine(ext::make_shared<TreeCapFloorEngine>(none, 40));
        add(i.first + "without a model", npv);
    }
    add("cap/no steps", [&] {
        TreeCapFloorEngine(cir, 0);
        return 0.0;
    });
    add("cap/grid without a model", [&] {
        TreeCapFloorEngine(none, grid);
        return 0.0;
    });

    // callable bonds
    CallabilitySchedule calls;
    for (const Size i : {2, 3, 4})
        calls.push_back(ext::make_shared<Callability>(Bond::Price(101.0, Bond::Price::Clean), Callability::Call,
                                                      annual.date(i)));
    CallableFixedRateBond fixedRate(3, 100.0, annual, {0.045}, Thirty360(Thirty360::BondBasis), Following, 100.0, today,
                                    calls);
    CallableZeroCouponBond zeroCoupon(3, 100.0, calendar, annual.dates().back(), dc, Following, 100.0, today, calls);
    const std::vector<std::pair<std::string, CallableBond*>> bonds = {{"callable bond/", &fixedRate},
                                                                      {"callable zero/", &zeroCoupon}};
    for (const auto& i : bonds) {
        CallableBond& bond = *i.second;
        const auto npv = [&] { return bond.NPV(); };
        const auto engine = [&](const auto& model, const auto& steps, const auto&... termStructure) {
            if (&bond == &fixedRate)
                bond.setPricingEngine(
                    ext::make_shared<TreeCallableFixedRateBondEngine>(model, steps, termStructure...));
            else
                bond.setPricingEngine(
                    ext::make_shared<TreeCallableZeroCouponBondEngine>(model, steps, termStructure...));
        };
        for (const bool withGrid : {false, true}) {
            const std::string name = i.first + (withGrid ? "grid, " : "");
            const auto model = hullWhite(0.05, 0.008);
            if (withGrid)
                engine(model, grid);
            else
                engine(model, Size(40));
            add(name + "model", npv);
            model->setParams(parameters(0.02, 0.01));
            add(name + "other parameters", npv);
            add(name + "settlement value", [&] { return bond.settlementValue(); });
            curve.linkTo(flat(0.035));
            add(name + "other curve", npv);
            curve.linkTo(flat(0.03));
            add(name + "first curve again", npv);
            add(name + "clean price with a spread",
                [&] { return bond.cleanPriceOAS(0.01, curve, dc, Compounded, Annual); });
            bond.recalculate();
            add(name + "after the spread", npv);
            model->setParams(parameters(0.05, 0.008));
            add(name + "first parameters again", npv);
        }
        engine(cir, Size(40), curve);
        add(i.first + "cir", npv);
        engine(cir, grid, curve);
        add(i.first + "grid, cir", npv);
        engine(cir, Size(40));
        add(i.first + "cir without a curve", npv);
        engine(none, Size(40));
        add(i.first + "without a model", npv);
        add(i.first + "no steps", [&] {
            engine(cir, Size(0));
            return 0.0;
        });
        add(i.first + "grid without a model", [&] {
            engine(none, grid);
            return 0.0;
        });
    }
    out.write();
    return 0;
}
