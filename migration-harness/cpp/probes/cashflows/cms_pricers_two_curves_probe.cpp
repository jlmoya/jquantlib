// migration-harness/cpp/probes/cashflows/cms_pricers_two_curves_probe.cpp
// CMS and CMS spread coupons whose swap index discounts with a curve of its own, for every pricer and every way to cut
// the replication integral, on a flat volatility and on a cube.

#include <ql/version.hpp>
#include <ql/cashflows/cmscoupon.hpp>
#include <ql/cashflows/conundrumpricer.hpp>
#include <ql/cashflows/lineartsrpricer.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/experimental/coupons/cmsspreadcoupon.hpp>
#include <ql/experimental/coupons/lognormalcmsspreadpricer.hpp>
#include <ql/experimental/coupons/swapspreadindex.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/interpolatedswaptionvolatilitycube.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json attempt(const std::function<Real()>& f) {
        try {
            return f();
        } catch (std::exception& e) {
            return std::string(e.what());
        }
    }

    Handle<SwaptionVolatilityStructure> constant(const Date& today, Volatility v, VolatilityType type, Real shift) {
        return Handle<SwaptionVolatilityStructure>(ext::make_shared<ConstantSwaptionVolatility>(
            today, TARGET(), ModifiedFollowing, v, Actual365Fixed(), type, shift));
    }

    template <class C>
    json results(C& coupon, const ext::shared_ptr<FloatingRateCouponPricer>& pricer, Rate strike) {
        json e = json::object();
        coupon.setPricer(pricer);
        e["rate"] = attempt([&] { return coupon.rate(); });
        e["swaplet_price"] = attempt([&] {
            pricer->initialize(coupon);
            return pricer->swapletPrice();
        });
        for (Rate k : {strike, 1.6 * strike}) {
            const std::string at = " " + std::to_string(static_cast<int>(std::lround(k * 1e5)));
            e["caplet" + at] = attempt([&] {
                pricer->initialize(coupon);
                return pricer->capletRate(k);
            });
            e["floorlet" + at] = attempt([&] {
                pricer->initialize(coupon);
                return pricer->floorletPrice(k);
            });
        }
        return e;
    }
}

int main() {
    ReferenceWriter out("cashflows/cms_pricers_two_curves", QL_VERSION, "cms_pricers_two_curves_probe");
    const Date today(18, March, 2024);
    Settings::instance().evaluationDate() = today;
    const Actual365Fixed dc;
    const Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.030, dc)),
        discount(ext::make_shared<FlatForward>(today, 0.055, dc)), coupon(ext::make_shared<FlatForward>(today, 0.040, dc)),
        none;
    const Handle<Quote> reversion(ext::make_shared<SimpleQuote>(0.03));

    const auto one = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, forward);
    const auto two = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, forward, discount);
    const auto oneShort = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, forward);
    const auto twoShort = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, forward, discount);
    const auto overnight = ext::make_shared<OvernightIndexedSwapIndex>("EstrSwap", 10 * Years, 2, EURCurrency(),
                                                                       ext::make_shared<Estr>(forward));

    const Handle<SwaptionVolatilityStructure> lognormal = constant(today, 0.25, ShiftedLognormal, 0.0),
                                              shifted = constant(today, 0.18, ShiftedLognormal, 0.01),
                                              normal = constant(today, 0.008, Normal, 0.0);
    std::vector<std::vector<Handle<Quote>>> spreads;
    for (Size i = 0; i < 4; ++i) {
        std::vector<Handle<Quote>> row;
        for (Size j = 0; j < 5; ++j)
            row.emplace_back(ext::make_shared<SimpleQuote>(0.02 * (2.0 - j) * (2.0 - j) - 0.01 * j + 0.004 * i));
        spreads.push_back(row);
    }
    const auto cube = [&](const ext::shared_ptr<SwapIndex>& index, const ext::shared_ptr<SwapIndex>& shorter) {
        const auto c = ext::make_shared<InterpolatedSwaptionVolatilityCube>(
            shifted, std::vector<Period>{1 * Years, 10 * Years}, std::vector<Period>{2 * Years, 10 * Years},
            std::vector<Spread>{-0.02, -0.01, 0.0, 0.01, 0.03}, spreads, index, shorter, false);
        c->enableExtrapolation();
        return Handle<SwaptionVolatilityStructure>(c);
    };

    typedef LinearTsrPricer::Settings Cut;
    const auto pricers = [&](const Handle<SwaptionVolatilityStructure>& vol) {
        std::vector<std::pair<std::string, ext::shared_ptr<CmsCouponPricer>>> r;
        const std::vector<std::pair<std::string, GFunctionFactory::YieldCurveModel>> models = {
            {"standard", GFunctionFactory::Standard},
            {"exact_yield", GFunctionFactory::ExactYield},
            {"parallel_shifts", GFunctionFactory::ParallelShifts},
            {"non_parallel_shifts", GFunctionFactory::NonParallelShifts}};
        if (vol->volatilityType() == ShiftedLognormal && vol->shift(1 * Years, 10 * Years) == 0.0)
            for (const auto& [name, model] : models) {
                r.emplace_back("analytic " + name, ext::make_shared<AnalyticHaganPricer>(vol, model, reversion));
                r.emplace_back("numeric " + name, ext::make_shared<NumericHaganPricer>(vol, model, reversion));
            }
        r.emplace_back("linear default", ext::make_shared<LinearTsrPricer>(vol, reversion));
        r.emplace_back("linear bound",
                       ext::make_shared<LinearTsrPricer>(vol, reversion, coupon, Cut().withRateBound(0.001, 0.30)));
        r.emplace_back("linear vega", ext::make_shared<LinearTsrPricer>(vol, reversion, coupon, Cut().withVegaRatio(0.01)));
        // no strike has so much vega
        r.emplace_back("linear vega none",
                       ext::make_shared<LinearTsrPricer>(vol, reversion, coupon, Cut().withVegaRatio(3.0, 0.001, 0.25)));
        r.emplace_back("linear price",
                       ext::make_shared<LinearTsrPricer>(vol, reversion, coupon, Cut().withPriceThreshold(1e-7)));
        r.emplace_back("linear deviations",
                       ext::make_shared<LinearTsrPricer>(vol, reversion, none, Cut().withBSStdDevs(2.5)));
        return r;
    };

    const Date start(18, June, 2029), end(18, December, 2029), payment(20, December, 2029);
    for (const auto& [curves, index] : std::vector<std::pair<std::string, ext::shared_ptr<SwapIndex>>>{
             {"one_curve", one}, {"two_curves", two}, {"overnight", overnight}})
        for (const auto& [volName, vol] : std::vector<std::pair<std::string, Handle<SwaptionVolatilityStructure>>>{
                 {"lognormal", lognormal}, {"shifted", shifted}, {"normal", normal}, {"cube", cube(one, oneShort)}}) {
            json e = json::object();
            for (const auto& [name, pricer] : pricers(vol)) {
                if (curves == "overnight" && name.substr(0, 6) != "linear")
                    continue;
                CmsCoupon c(payment, 100.0, start, end, 2, index, 1.1, 0.002, Date(), Date(), Actual360());
                e[name] = results(c, pricer, 0.03);
            }
            out.addCase("cms " + curves + " " + volName, json::object(), e);
        }

    const Handle<Quote> correlation(ext::make_shared<SimpleQuote>(0.65));
    const ext::optional<VolatilityType> inherit = ext::nullopt;
    for (bool own : {false, true}) {
        const auto index = ext::make_shared<SwapSpreadIndex>("spread", own ? two : one, own ? twoShort : oneShort);
        for (const auto& [volName, vol] : std::vector<std::pair<std::string, Handle<SwaptionVolatilityStructure>>>{
                 {"lognormal", lognormal},
                 {"shifted", shifted},
                 {"normal", normal},
                 {"cube", own ? cube(two, twoShort) : cube(one, oneShort)}}) {
            json e = json::object();
            const auto cms = ext::make_shared<LinearTsrPricer>(vol, reversion);
            const auto add = [&](const std::string& name, const Handle<YieldTermStructure>& curve,
                                 const ext::optional<VolatilityType>& type, Real s1, Real s2) {
                CmsSpreadCoupon c(payment, 100.0, start, end, 2, index, 1.1, 0.002, Date(), Date(), Actual360());
                e[name] = results(c, ext::make_shared<LognormalCmsSpreadPricer>(cms, correlation, curve, 16, type, s1, s2),
                                  0.0025);
            };
            const Real no = Null<Real>();
            add("inherited", none, inherit, no, no);
            add("inherited, coupon curve", coupon, inherit, no, no);
            add("lognormal", none, ShiftedLognormal, no, no);
            add("shifted", none, ShiftedLognormal, 0.015, 0.02);
            add("normal", none, Normal, no, no);
            out.addCase(std::string("spread ") + (own ? "two_curves " : "one_curve ") + volName, json::object(), e);
        }
    }
    out.write();
    return 0;
}
