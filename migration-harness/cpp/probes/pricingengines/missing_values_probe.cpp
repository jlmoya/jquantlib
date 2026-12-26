// migration-harness/cpp/probes/pricingengines/missing_values_probe.cpp
// A missing number is Null<Real>(); a number that went wrong is something else. Meshers, engines and options with one
// and with the other.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/varianceoption/integralhestonvarianceoptionengine.hpp>
#include <ql/instruments/doublebarrieroption.hpp>
#include <ql/instruments/partialtimebarrieroption.hpp>
#include <ql/instruments/softbarrieroption.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/math/optimization/endcriteria.hpp>
#include <ql/math/randomnumbers/stochasticcollocationinvcdf.hpp>
#include <ql/math/richardsonextrapolation.hpp>
#include <ql/methods/finitedifferences/meshers/concentrating1dmesher.hpp>
#include <ql/methods/finitedifferences/meshers/fdmblackscholesmesher.hpp>
#include <ql/methods/finitedifferences/meshers/fdmblackscholesmultistrikemesher.hpp>
#include <ql/methods/finitedifferences/meshers/fdmcev1dmesher.hpp>
#include <ql/methods/finitedifferences/meshers/fdmsimpleprocess1dmesher.hpp>
#include <ql/methods/finitedifferences/meshers/predefined1dmesher.hpp>
#include <ql/methods/finitedifferences/meshers/uniform1dmesher.hpp>
#include <ql/pricingengines/barrier/analyticdoublebarrierengine.hpp>
#include <ql/pricingengines/barrier/analyticpartialtimebarrieroptionengine.hpp>
#include <ql/pricingengines/barrier/analyticsoftbarrierengine.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/pricingengines/vanilla/mceuropeanengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include <limits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/missing_values", QL_VERSION, "missing_values_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Real missing = Null<Real>(), nan = std::numeric_limits<Real>::quiet_NaN();
    const auto add = [&](const std::string& name, const std::function<json()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };
    // locations and steps; the first step backwards and the last one forwards are missing
    const auto grid = [](const Fdm1dMesher& m) -> json {
        json r = json::array();
        for (Size i = 0; i < m.size(); ++i) {
            r.push_back(m.location(i));
            r.push_back(m.dplus(i));
            r.push_back(m.dminus(i));
        }
        return r;
    };
    const DayCounter dc = Actual365Fixed();
    const auto process = ext::make_shared<GeneralizedBlackScholesProcess>(
        Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.02, dc)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.05, dc)),
        Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc)));
    const auto mesh = [&](Real xMin, Real xMax, Real point, Real density) {
        return grid(FdmBlackScholesMesher(5, process, 1.0, 100.0, xMin, xMax, 0.0001, 1.5, {point, density}));
    };
    add("Black-Scholes, all missing", [&] { return mesh(missing, missing, missing, missing); });
    add("Black-Scholes, lower bound", [&] { return mesh(4.0, missing, 100.0, 0.1); });
    add("Black-Scholes, upper bound", [&] { return mesh(missing, 5.0, 90.0, 0.1); });
    add("Black-Scholes, lower bound is not a number", [&] { return mesh(nan, missing, missing, missing); });
    add("Black-Scholes, point is not a number", [&] { return mesh(missing, missing, nan, nan); });
    add("Black-Scholes, no density", [&] { return mesh(missing, missing, 100.0, missing); });
    const auto strikes = [&](Real point, Real density) {
        return grid(FdmBlackScholesMultiStrikeMesher(5, process, 1.0, {90.0, 100.0, 120.0}, 0.0001, 1.5,
                                                     {point, density}));
    };
    add("several strikes, no point", [&] { return strikes(missing, missing); });
    add("several strikes, point", [&] { return strikes(100.0, 0.1); });
    add("CEV, no point", [&] { return grid(FdmCEV1dMesher(5, 1.0, 0.3, 0.6, 1.0, 1.0e-4, 1.5, {missing, missing})); });
    const auto ou = ext::make_shared<OrnsteinUhlenbeckProcess>(1.0, 0.2, 0.1, 0.0);
    add("simple process, no point", [&] { return grid(FdmSimpleProcess1dMesher(5, ou, 1.0, 10, 0.0001, missing)); });
    add("simple process, point", [&] { return grid(FdmSimpleProcess1dMesher(5, ou, 1.0, 10, 0.0001, 0.6)); });
    add("simple process, point is not a number",
        [&] { return grid(FdmSimpleProcess1dMesher(5, ou, 1.0, 1, 0.0001, nan)); });
    add("uniform", [&] { return grid(Uniform1dMesher(0.0, 1.0, 3)); });
    add("predefined", [&] { return grid(Predefined1dMesher({0.0, 0.25, 1.0})); });
    const auto concentrating = [&](Real point, Real density) {
        return grid(Concentrating1dMesher(0.0, 1.0, 4, {point, density}));
    };
    add("concentrating, nothing", [&] { return concentrating(missing, missing); });
    add("concentrating, point is not a number", [&] { return concentrating(nan, 0.1); });
    add("concentrating, density is not a number", [&] { return concentrating(0.5, nan); });
    add("concentrating, no density", [&] { return concentrating(0.5, missing); });

    const auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    const auto exercise = ext::make_shared<EuropeanExercise>(today + 365);
    const auto doubleBarrier = [&](Real low, Real high, Real rebate) -> json {
        DoubleBarrierOption option(DoubleBarrier::KnockOut, low, high, rebate, payoff, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticDoubleBarrierEngine>(process));
        return option.NPV();
    };
    add("double barrier", [&] { return doubleBarrier(80.0, 130.0, 0.0); });
    add("double barrier, no low barrier", [&] { return doubleBarrier(missing, 130.0, 0.0); });
    add("double barrier, no high barrier", [&] { return doubleBarrier(80.0, missing, 0.0); });
    add("double barrier, no rebate", [&] { return doubleBarrier(80.0, 130.0, missing); });
    const auto partialTime = [&](Real barrier, Real rebate) -> json {
        PartialTimeBarrierOption option(Barrier::DownOut, PartialBarrier::Start, barrier, rebate, today + 100, payoff,
                                        exercise);
        option.setPricingEngine(ext::make_shared<AnalyticPartialTimeBarrierOptionEngine>(process));
        return option.NPV();
    };
    add("partial-time barrier", [&] { return partialTime(80.0, 0.0); });
    add("partial-time barrier, no barrier", [&] { return partialTime(missing, 0.0); });
    add("partial-time barrier, no rebate", [&] { return partialTime(80.0, missing); });
    const auto soft = [&](Real low, Real high) -> json {
        SoftBarrierOption option(Barrier::DownOut, low, high, payoff, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticSoftBarrierEngine>(process));
        return option.NPV();
    };
    add("soft barrier", [&] { return soft(80.0, 90.0); });
    add("soft barrier, no low barrier", [&] { return soft(missing, 90.0); });
    add("soft barrier, no high barrier", [&] { return soft(80.0, missing); });
    const auto variance = [&](Real notional) -> json {
        VarianceOption option(payoff, notional, today, today + 365);
        VarianceOption::arguments arguments;
        option.setupArguments(&arguments);
        arguments.validate();
        return "valid";
    };
    add("variance option", [&] { return variance(1.0); });
    add("variance option, no notional", [&] { return variance(missing); });

    const auto monteCarlo = [&](Real tolerance) -> json {
        ext::shared_ptr<PricingEngine> engine = MakeMCEuropeanEngine<PseudoRandom>(process)
                                                    .withSteps(1)
                                                    .withAbsoluteTolerance(tolerance)
                                                    .withSamples(100)
                                                    .withSeed(42);
        VanillaOption option(payoff, exercise);
        option.setPricingEngine(engine);
        return option.NPV();
    };
    add("Monte Carlo, no tolerance", [&] { return monteCarlo(missing); });
    add("Monte Carlo, tolerance", [&] { return monteCarlo(0.1); });
    add("Monte Carlo, tolerance is not a number", [&] { return monteCarlo(nan); });

    const auto step = [](Real h) { return std::exp(h); };
    add("extrapolation", [&]() -> json { return RichardsonExtrapolation(step, 0.1, 1.0)(2.0); });
    add("extrapolation, no order", [&]() -> json { return RichardsonExtrapolation(step, 0.1, missing)(2.0); });
    add("extrapolation, order is not a number", [&]() -> json { return RichardsonExtrapolation(step, 0.1, nan)(2.0); });
    const auto collocation = [&](Real pMax, Real pMin) -> json {
        const StochasticCollocationInvCDF f([](Real u) { return u * u; }, 5, pMax, pMin);
        return {f(0.2), f(0.9)};
    };
    add("collocation, no limits", [&] { return collocation(missing, missing); });
    add("collocation, upper limit", [&] { return collocation(0.99, missing); });
    add("collocation, lower limit", [&] { return collocation(missing, 0.02); });
    add("collocation, both limits", [&] { return collocation(0.99, 0.02); });
    add("end criteria, gradient",
        [&]() -> json { return EndCriteria(100, 10, 1.0e-8, 1.0e-9, 1.0e-7).gradientNormEpsilon(); });
    add("end criteria, no gradient",
        [&]() -> json { return EndCriteria(100, 10, 1.0e-8, 1.0e-9, missing).gradientNormEpsilon(); });
    add("end criteria, gradient is not a number",
        [&]() -> json { return EndCriteria(100, 10, 1.0e-8, 1.0e-9, nan).gradientNormEpsilon(); });
    out.write();
    return 0;
}
