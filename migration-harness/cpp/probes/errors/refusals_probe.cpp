// migration-harness/cpp/probes/errors/refusals_probe.cpp
// The messages of calls that C++ declares and refuses, or refuses for these arguments, from several packages.

#include "../common.hpp"
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/cashflows/rangeaccrual.hpp>
#include <ql/experimental/volatility/noarbsabrinterpolation.hpp>
#include <ql/experimental/volatility/sviinterpolation.hpp>
#include <ql/math/interpolations/zabrinterpolation.hpp>
#include <ql/indexes/ibor/bbsw.hpp>
#include <ql/indexes/ibor/bibor.hpp>
#include <ql/indexes/ibor/bkbm.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/eurlibor.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/math/distributions/bivariatenormaldistribution.hpp>
#include <ql/math/interpolations/sabrinterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancecurve.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/volatility/sabrsmilesection.hpp>
#include <ql/termstructures/volatility/smilesectionutils.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

json refused(const std::function<void()>& f) {
    try {
        f();
        return "accepted";
    } catch (const std::exception& e) {
        return e.what();
    }
}

json optionlets(const FloatingRateCouponPricer& pricer) {
    return {{"swapletPrice", refused([&] { pricer.swapletPrice(); })},
            {"capletPrice", refused([&] { pricer.capletPrice(0.03); })},
            {"capletRate", refused([&] { pricer.capletRate(0.03); })},
            {"floorletPrice", refused([&] { pricer.floorletPrice(0.03); })},
            {"floorletRate", refused([&] { pricer.floorletRate(0.03); })}};
}

json calculus(const Interpolation& i) {
    return {{"primitive", refused([&] { i.primitive(0.03); })},
            {"derivative", refused([&] { i.derivative(0.03); })},
            {"secondDerivative", refused([&] { i.secondDerivative(0.03); })}};
}

}

int main() {
    ReferenceWriter out("errors/refusals", QL_VERSION, "refusals_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;

    out.addCase("averaging multiple resets", json::object(), optionlets(AveragingMultipleResetsPricer()));
    out.addCase("compounding multiple resets", json::object(), optionlets(CompoundingMultipleResetsPricer()));
    const auto smile = ext::make_shared<FlatSmileSection>(1.0, 0.2, Actual365Fixed(), 0.03);
    const RangeAccrualPricerByBgm bgm(0.5, smile, smile, false, false);
    json accrual;
    accrual["capletPrice"] = refused([&] { bgm.capletPrice(0.03); });
    accrual["capletRate"] = refused([&] { bgm.capletRate(0.03); });
    accrual["floorletPrice"] = refused([&] { bgm.floorletPrice(0.03); });
    accrual["floorletRate"] = refused([&] { bgm.floorletRate(0.03); });
    out.addCase("range accrual", json::object(), accrual);

    json daily;
    const Period threeDays(3, Days);
    daily["euribor"] = refused([&] { Euribor{threeDays}; });
    daily["euribor365"] = refused([&] { Euribor365{threeDays}; });
    daily["eurlibor"] = refused([&] { EURLibor{threeDays}; });
    daily["usdlibor"] = refused([&] { USDLibor{threeDays}; });
    daily["bibor"] = refused([&] { Bibor{threeDays}; });
    daily["bkbm"] = refused([&] { Bkbm{threeDays}; });
    daily["bbsw"] = refused([&] { Bbsw{threeDays}; });
    out.addCase("daily tenors", json::object(), daily);

    const std::vector<Real> strikes = {0.01, 0.02, 0.03, 0.04, 0.05};
    const std::vector<Real> vols = {0.30, 0.26, 0.24, 0.23, 0.235};
    const auto x = strikes.begin(), end = strikes.end(), y = vols.begin();
    out.addCase("sabr", json::object(),
                calculus(SABRInterpolation(x, end, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, true, true, true, true)));
    out.addCase("no-arbitrage sabr", json::object(),
                calculus(NoArbSabrInterpolation(x, end, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, true, true, true, true)));
    out.addCase("svi", json::object(),
                calculus(SviInterpolation(x, end, y, 1.0, 0.03, 0.04, 0.1, 0.1, 0.1, 0.0, true, true, true, true, true)));
    out.addCase("zabr", json::object(),
                calculus(ZabrInterpolation<ZabrShortMaturityLognormal>(x, end, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, 1.0,
                                                                       true, true, true, true, true)));

    json arguments;
    arguments["correlation of drezner, low"] = refused([] { BivariateCumulativeNormalDistributionDr78(-1.5); });
    arguments["correlation of drezner, high"] = refused([] { BivariateCumulativeNormalDistributionDr78(1.5); });
    arguments["correlation of west, low"] = refused([] { BivariateCumulativeNormalDistributionWe04DP(-1.5); });
    arguments["correlation of west, high"] = refused([] { BivariateCumulativeNormalDistributionWe04DP(1.5); });
    arguments["variance curve, same date twice"] = refused([&] {
        BlackVarianceCurve(today, {today + 30, today + 30}, {0.2, 0.21}, Actual365Fixed());
    });
    arguments["negative moneyness"] = refused([&] { SmileSectionUtils(*smile, {-0.5, 0.5, 1.0}, 0.03); });
    arguments["moneyness out of order"] = refused([&] { SmileSectionUtils(*smile, {0.0, 1.0, 0.5}, 0.03); });
    arguments["sabr section with five parameters"] =
        refused([] { SabrSmileSection(1.0, 0.03, {0.04, 0.5, 0.4, 0.1, 7.0}); });
    out.addCase("arguments", json::object(), arguments);

    // a section of a date without the later arguments
    const std::vector<Real> sabr = {0.04, 0.5, 0.4, 0.1};
    const Date expiry = today + 400;
    json sections;
    const auto section = [&](const std::string& name, const SabrSmileSection& s) {
        sections[name] = {{"time", s.exerciseTime()}, {"volatility", s.volatility(0.035)}, {"variance", s.variance(0.035)}};
    };
    section("date", SabrSmileSection(expiry, 0.03, sabr));
    section("reference date", SabrSmileSection(expiry, 0.03, sabr, today - 100));
    section("day counter", SabrSmileSection(expiry, 0.03, sabr, today - 100, Actual365Fixed(Actual365Fixed::NoLeap)));
    section("shift", SabrSmileSection(expiry, 0.03, sabr, today - 100, Actual365Fixed(), 0.01));
    section("time and shift", SabrSmileSection(1.5, 0.03, sabr, 0.01));
    out.addCase("sabr sections", json::object(), sections);
    out.write();
    return 0;
}
