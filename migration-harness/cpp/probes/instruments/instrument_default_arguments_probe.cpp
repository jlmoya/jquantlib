// migration-harness/cpp/probes/instruments/instrument_default_arguments_probe.cpp
// What C++ takes for the arguments that a caller leaves out, for swaps with vectors and for callable bonds. The names of the
// results end with the number of arguments given.

#include <ql/version.hpp>
#include <ql/experimental/callablebonds/callablebond.hpp>
#include <ql/experimental/callablebonds/callablebondvolstructure.hpp>
#include <ql/experimental/callablebonds/treecallablebondengine.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/floatfloatswap.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class NoVolatility : public CallableBondVolatilityStructure {
      public:
        using CallableBondVolatilityStructure::CallableBondVolatilityStructure;
        Date maxDate() const override { return Date::maxDate(); }
        const Period& maxBondTenor() const override { return tenor_; }
        Rate minStrike() const override { return 0.0; }
        Rate maxStrike() const override { return 1.0; }
      protected:
        ext::shared_ptr<SmileSection> smileSectionImpl(Time, Time) const override { return {}; }
        Volatility volatilityImpl(Time, Time, Rate) const override { return 0.0; }
        Period tenor_ = 1 * Years;
    };
    json state(const NoVolatility& v) {
        return {v.calendar().empty(), v.dayCounter().empty(), v.businessDayConvention() == Following};
    }
}

int main() {
    ReferenceWriter out("instruments/instrument_default_arguments", QL_VERSION, "instrument_default_arguments_probe");
    const Date today(15, September, 2025);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto euribor3 = ext::make_shared<Euribor3M>(curve);
    const auto estr = ext::make_shared<Estr>(curve);
    const Date start(17, October, 2025), end(17, October, 2027);
    const Schedule yearly(start, end, 1 * Years, TARGET(), ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward, false);
    const Schedule half(start, end, 6 * Months, TARGET(), ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward, false);
    const Schedule quarterly(start, end, 3 * Months, TARGET(), ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward, false);
    const DayCounter a360 = Actual360(), t360 = Thirty360(Thirty360::BondBasis);
    const auto engine = ext::make_shared<DiscountingSwapEngine>(curve);
    const auto value = [&](Swap&& swap) {
        swap.setPricingEngine(engine);
        return json{swap.legNPV(0), swap.legNPV(1), swap.leg(0).size(), swap.leg(1).size(), swap.maturityDate().serialNumber()};
    };
    {
        json j;
        const auto payer = Swap::Payer;
        const std::vector<Real> n1(4, 100.0), n2(8, 100.0), g1(4, 1.1), s1(4, 0.001), g2(8, 0.9), s2(8, 0.002), none;
        const DayCounter dc = a360;
        j["9"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc));
        j["10"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true));
        j["11"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true));
        j["12"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1));
        j["13"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1));
        j["14"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none));
        j["15"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none, none));
        j["16"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none, none, g2));
        j["17"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none, none, g2, s2));
        j["18"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none, none, g2, s2, none));
        j["20"] = value(FloatFloatSwap(payer, n1, n2, half, euribor, dc, quarterly, euribor3, dc, true, true, g1, s1, none, none, g2, s2, none, none,
                                       Preceding));
        out.addCase("FloatFloatSwap", json::object(), j);
    }
    {
        json j;
        const std::vector<Real> fixed(2, 100.0), floating(4, 100.0), rates(2, 0.03), g(4, 1.1), s(4, 0.001);
        j["12"] = value(NonstandardSwap(Swap::Payer, fixed, floating, yearly, rates, t360, half, euribor, g, s, a360, true));
        j["13"] = value(NonstandardSwap(Swap::Payer, fixed, floating, yearly, rates, t360, half, euribor, g, s, a360, true, true));
        out.addCase("NonstandardSwap", json::object(), j);
    }
    {
        json j;
        const std::vector<Real> n{100.0, 80.0};
        const auto type = Swap::Payer;
        const auto simple = RateAveraging::Simple, compound = RateAveraging::Compound;
        j["7"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001));
        j["8"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2));
        j["9"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding));
        j["10"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding, NullCalendar()));
        j["11"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding, NullCalendar(), true));
        j["12"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding, NullCalendar(), true, simple));
        j["13"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding, NullCalendar(), false, compound, 5));
        j["14"] = value(OvernightIndexedSwap(type, n, yearly, 0.03, t360, estr, 0.001, 2, Preceding, NullCalendar(), false, compound, 5, 2));
        out.addCase("OvernightIndexedSwap", json::object(), j);
    }
    {
        json j;
        const Schedule s(Date(17, March, 2025), Date(17, March, 2030), 6 * Months, TARGET(), Unadjusted, Unadjusted,
                         DateGeneration::Backward, false);
        CallabilitySchedule calls;
        calls.push_back(ext::make_shared<Callability>(Bond::Price(100.0, Bond::Price::Clean), Callability::Call, Date(17, September, 2027)));
        CallableFixedRateBond bond(2, 100.0, s, {0.05}, t360, Following, 100.0, Date(17, March, 2025), calls);
        bond.setPricingEngine(ext::make_shared<TreeCallableFixedRateBondEngine>(ext::make_shared<HullWhite>(curve, 0.03, 0.01), 40));
        const Date settlement(1, October, 2025);
        const auto c = Compounded;
        const auto f = Semiannual;
        j["OAS/6"] = bond.OAS(97.0, curve, a360, c, f, settlement);
        j["OAS/7"] = bond.OAS(97.0, curve, a360, c, f, settlement, 1.0e-4);
        j["OAS/8"] = bond.OAS(97.0, curve, a360, c, f, settlement, 1.0e-4, 50);
        j["effectiveDuration/5"] = bond.effectiveDuration(0.01, curve, a360, c, f);
        j["effectiveConvexity/5"] = bond.effectiveConvexity(0.01, curve, a360, c, f);
        j["volatility, day counter/0"] = state(NoVolatility());
        j["volatility, day counter/1"] = state(NoVolatility(a360));
        j["volatility, date/1"] = state(NoVolatility(today));
        j["volatility, date/2"] = state(NoVolatility(today, TARGET()));
        j["volatility, date/3"] = state(NoVolatility(today, TARGET(), a360));
        j["volatility, days/2"] = state(NoVolatility(2, TARGET()));
        j["volatility, days/3"] = state(NoVolatility(2, TARGET(), a360));
        out.addCase("callable bonds", json::object(), j);
    }
    out.write();
    return 0;
}
