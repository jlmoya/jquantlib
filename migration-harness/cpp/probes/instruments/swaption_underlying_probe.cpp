// migration-harness/cpp/probes/instruments/swaption_underlying_probe.cpp
// A swaption takes any swap of a fixed against a floating leg: what its arguments hold for a vanilla, an overnight and
// a multiple-resets swap, the messages of the checks, and the prices of the engines for each of them.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/eonia.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/multipleresetsswap.hpp>
#include <ql/instruments/nonstandardswaption.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/twofactormodels/g2.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/pricingengines/swaption/blackswaptionengine.hpp>
#include <ql/pricingengines/swaption/fdg2swaptionengine.hpp>
#include <ql/pricingengines/swaption/fdhullwhiteswaptionengine.hpp>
#include <ql/pricingengines/swaption/g2swaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1djamshidianswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dswaptionengine.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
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

namespace {

    json dates(const std::vector<Date>& v) {
        json result = json::array();
        for (const Date& d : v)
            result.push_back(d.serialNumber());
        return result;
    }

    json reals(const std::vector<Real>& v) {
        json result = json::array();
        for (const Real x : v)
            result.push_back(x == Null<Real>() ? json("null") : json(x));
        return result;
    }

    json fields(const Swaption::arguments& a) {
        return json{{"payer", a.type == Swap::Payer},
                    {"nominal", a.nominal == Null<Real>() ? json("null") : json(a.nominal)},
                    {"fixedNominals", reals(a.fixedNominals)},
                    {"fixedResetDates", dates(a.fixedResetDates)},
                    {"fixedPayDates", dates(a.fixedPayDates)},
                    {"fixedCoupons", reals(a.fixedCoupons)},
                    {"floatingNominals", reals(a.floatingNominals)},
                    {"floatingAccrualTimes", reals(a.floatingAccrualTimes)},
                    {"floatingResetDates", dates(a.floatingResetDates)},
                    {"floatingFixingDates", dates(a.floatingFixingDates)},
                    {"floatingPayDates", dates(a.floatingPayDates)},
                    {"floatingSpreads", reals(a.floatingSpreads)},
                    {"floatingCoupons", reals(a.floatingCoupons)},
                    {"legs", a.legs.size()},
                    {"cash", a.settlementType == Settlement::Cash},
                    {"method", (int)a.settlementMethod},
                    {"exercise", a.exercise->date(0).serialNumber()}};
    }
}

int main() {
    ReferenceWriter out("instruments/swaption_underlying", QL_VERSION, "swaption_underlying_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto eonia = ext::make_shared<Eonia>(curve);
    const auto euribor6m = ext::make_shared<Euribor6M>(curve);
    const auto euribor3m = ext::make_shared<Euribor3M>(curve);
    const TARGET calendar;
    const Date expiry = calendar.advance(today, 1 * Years), start = calendar.advance(expiry, 2 * Days);
    const auto schedule = [&](const Period& tenor) {
        return Schedule(start, calendar.advance(start, 3 * Years), tenor, calendar, ModifiedFollowing,
                        ModifiedFollowing, DateGeneration::Forward, false);
    };
    const Schedule annual = schedule(1 * Years), semiannual = schedule(6 * Months), quarterly = schedule(3 * Months);
    const Thirty360 thirty360(Thirty360::BondBasis);
    const ext::shared_ptr<Exercise> european = ext::make_shared<EuropeanExercise>(expiry);

    const auto make = [&](const std::string& kind, Swap::Type type, Spread spread) {
        ext::shared_ptr<FixedVsFloatingSwap> swap;
        if (kind == "vanilla")
            swap = ext::make_shared<VanillaSwap>(type, 1.0e6, annual, 0.031, thirty360, semiannual, euribor6m, spread,
                                                 Actual360());
        else if (kind == "overnight")
            swap = ext::make_shared<OvernightIndexedSwap>(type, 1.0e6, annual, 0.031, thirty360, semiannual, eonia,
                                                          spread, 2);
        else if (kind == "amortizing")
            swap = ext::make_shared<OvernightIndexedSwap>(type, std::vector<Real>{1.0e6, 9.0e5, 8.0e5}, annual, 0.031,
                                                          thirty360, std::vector<Real>{1.0e6, 9.0e5, 8.0e5}, annual,
                                                          eonia, spread, 2);
        else
            swap = ext::make_shared<MultipleResetsSwap>(type, 1.0e6, annual, 0.031, thirty360, quarterly, euribor3m,
                                                        kind == "resets" ? 2 : 4, spread);
        return swap;
    };
    const auto add = [&](const std::string& name, const std::function<json()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };

    const auto hullWhite = ext::make_shared<HullWhite>(curve, 0.05, 0.008);
    const auto gsr = ext::make_shared<Gsr>(curve, std::vector<Date>(), std::vector<Real>{0.008}, 0.05);
    const auto g2 = ext::make_shared<G2>(curve, 0.05, 0.008, 0.1, 0.006, -0.5);

    for (const std::string& kind : {"vanilla", "overnight", "amortizing", "resets", "annual resets"}) {
        for (const Swap::Type type : {Swap::Payer, Swap::Receiver}) {
            const std::string name = kind + (type == Swap::Payer ? "/payer/" : "/receiver/");
            add(name + "arguments", [&] {
                const auto swap = make(kind, type, 0.002);
                const Swaption swaption(swap, european, Settlement::Cash, Settlement::ParYieldCurve);
                Swaption::arguments a;
                swaption.setupArguments(&a);
                a.validate();
                json result = fields(a);
                result["same swap"] = a.swap == swap;
                result["same underlying"] = swaption.underlying() == swap;
                result["swaption payer"] = swaption.type() == Swap::Payer;
                return result;
            });
            add(name + "underlying", [&] {
                const Swaption swaption(make(kind, type, 0.002), european);
                const auto& u = swaption.underlying();
                u->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(curve));
                return json{{"NPV", u->NPV()},
                            {"fairRate", u->fairRate()},
                            {"fairSpread", u->fairSpread()},
                            {"fixedLegBPS", u->fixedLegBPS()},
                            {"floatingLegBPS", u->floatingLegBPS()},
                            {"fixedLegNPV", u->fixedLegNPV()},
                            {"floatingLegNPV", u->floatingLegNPV()},
                            {"fixedRate", u->fixedRate()},
                            {"spread", u->spread()},
                            {"index", u->iborIndex()->name()},
                            {"fixedDayCount", u->fixedDayCount().name()},
                            {"no floating day counter", u->floatingDayCount().empty()},
                            {"paymentConvention", (int)u->paymentConvention()},
                            {"fixedSchedule", dates(u->fixedSchedule().dates())},
                            {"floatingSchedule", dates(u->floatingSchedule().dates())}};
            });
            const std::vector<std::pair<std::string, ext::shared_ptr<PricingEngine>>> engines{
                {"black", ext::make_shared<BlackSwaptionEngine>(curve, 0.25)},
                {"bachelier", ext::make_shared<BachelierSwaptionEngine>(curve, 0.008)},
                {"tree", ext::make_shared<TreeSwaptionEngine>(hullWhite, 40)},
                {"jamshidian", ext::make_shared<JamshidianSwaptionEngine>(hullWhite)},
                {"gaussian jamshidian", ext::make_shared<Gaussian1dJamshidianSwaptionEngine>(gsr)},
                {"gaussian integral", ext::make_shared<Gaussian1dSwaptionEngine>(gsr, 32, 5.0)},
                {"g2", ext::make_shared<G2SwaptionEngine>(g2, 6.0, 64)},
                {"fd hull white", ext::make_shared<FdHullWhiteSwaptionEngine>(hullWhite, 20, 20)},
                {"fd g2", ext::make_shared<FdG2SwaptionEngine>(g2, 10, 10, 10)}};
            for (const auto& engine : engines)
                add(name + engine.first, [&] {
                    const bool noSpread = engine.first.find("jamshidian") != std::string::npos;
                    Swaption swaption(make(kind, type, noSpread ? 0.0 : 0.002), european);
                    swaption.setPricingEngine(engine.second);
                    return json(swaption.NPV());
                });
            add(name + "nonstandard", [&] {
                const NonstandardSwaption swaption(Swaption(make(kind, type, 0.002), european));
                return json{{"floating nominals", reals(swaption.underlyingSwap()->floatingNominal())},
                            {"fixed rates", reals(swaption.underlyingSwap()->fixedRate())}};
            });
        }
    }

    // what is wrong with the arguments
    add("validate/nothing set", [&] {
        Swaption::arguments a;
        a.settlementMethod = Settlement::PhysicalOTC;
        a.validate();
        return json("no error");
    });
    add("validate/no exercise", [&] {
        Swaption::arguments a;
        a.settlementMethod = Settlement::PhysicalOTC;
        a.swap = make("vanilla", Swap::Payer, 0.0);
        a.validate();
        return json("no error");
    });
    const auto broken = [&](const std::string& name, const std::function<void(Swaption::arguments&)>& change) {
        add("validate/" + name, [&] {
            const Swaption swaption(make("overnight", Swap::Payer, 0.0), european);
            Swaption::arguments a;
            swaption.setupArguments(&a);
            change(a);
            a.validate();
            return json("no error");
        });
    };
    broken("complete", [](Swaption::arguments&) {});
    broken("swap removed", [](Swaption::arguments& a) { a.swap.reset(); });
    broken("fixed pay dates", [](Swaption::arguments& a) { a.fixedPayDates.pop_back(); });
    broken("fixed reset dates", [](Swaption::arguments& a) { a.fixedResetDates.pop_back(); });
    broken("fixed coupons", [](Swaption::arguments& a) { a.fixedCoupons.pop_back(); });
    broken("floating fixing dates and no swap", [](Swaption::arguments& a) {
        a.floatingFixingDates.pop_back();
        a.swap.reset();
    });
    broken("floating spreads", [](Swaption::arguments& a) { a.floatingSpreads.pop_back(); });
    broken("cash with a physical method", [](Swaption::arguments& a) { a.settlementType = Settlement::Cash; });
    add("arguments of a swap", [&] {
        const Swaption swaption(make("vanilla", Swap::Payer, 0.0), european);
        FixedVsFloatingSwap::arguments a;
        swaption.setupArguments(&a);
        return json("no error");
    });

    // the implied volatility does not check the arguments
    const auto implied = [&](const std::string& name, Settlement::Type delivery, Settlement::Method method) {
        add("implied/" + name, [&] {
            const Swaption swaption(make("overnight", Swap::Payer, 0.0), european, delivery, method);
            return json(swaption.impliedVolatility(9000.0, curve, 0.2, 1.0e-12));
        });
    };
    implied("physical", Settlement::Physical, Settlement::PhysicalOTC);
    implied("physical with a cash method", Settlement::Physical, Settlement::ParYieldCurve);
    implied("cash with a physical method", Settlement::Cash, Settlement::PhysicalOTC);

    out.write();
    return 0;
}
