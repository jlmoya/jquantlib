// migration-harness/cpp/probes/pricingengines/asian/discrete_asian_probe.cpp
//
// Discrete-averaging Asian options: the analytic geometric engine and the Monte Carlo engines on both kinds of
// random numbers, with and without past fixings, and the two constructors of the option.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/exercise.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/pricingengines/asian/analytic_discr_geom_av_price.hpp>
#include <ql/pricingengines/asian/mc_discr_arith_av_price.hpp>
#include <ql/pricingengines/asian/mc_discr_arith_av_price_heston.hpp>
#include <ql/pricingengines/asian/mc_discr_arith_av_strike.hpp>
#include <ql/pricingengines/asian/mc_discr_geom_av_price.hpp>
#include <ql/pricingengines/asian/mc_discr_geom_av_price_heston.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("pricingengines/asian/discrete_asian", QL_VERSION, "discrete_asian_probe");

    const Date today(15, May, 2025);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual360();
    Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.03, dc));
    Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.06, dc));
    Handle<BlackVolTermStructure> vol(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.20, dc));
    auto bs = ext::make_shared<BlackScholesMertonProcess>(spot, q, r, vol);
    auto heston = ext::make_shared<HestonProcess>(r, q, spot, 0.09, 1.15, 0.0348, 0.39, -0.64);

    auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Put, 100.0);
    // the exercise comes after the last fixing
    auto exercise = ext::make_shared<EuropeanExercise>(today + 13 * Months);
    const std::vector<Real> fixings = {95.0, 100.0, 104.0};

    const Size samples = 511;
    const BigNatural seed = 42;
    typedef ext::shared_ptr<PricingEngine> Engine;
    struct Case { std::string name; Average::Type average; Engine engine; };
    const std::vector<Case> cases = {
        {"arithmeticPriceSobol", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPEngine<LowDiscrepancy>(bs).withSamples(samples).withSeed(seed)},
        {"arithmeticPriceSobolControlled", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPEngine<LowDiscrepancy>(bs).withSamples(samples).withSeed(seed)
             .withControlVariate()},
        {"arithmeticPriceSobolNoBridge", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPEngine<LowDiscrepancy>(bs).withSamples(samples).withSeed(seed)
             .withBrownianBridge(false)},
        {"arithmeticPricePseudo", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPEngine<PseudoRandom>(bs).withSamples(samples).withSeed(seed)},
        {"geometricPriceSobol", Average::Geometric,
         MakeMCDiscreteGeometricAPEngine<LowDiscrepancy>(bs).withSamples(samples).withSeed(seed)},
        {"geometricPricePseudo", Average::Geometric,
         MakeMCDiscreteGeometricAPEngine<PseudoRandom>(bs).withSamples(samples).withSeed(seed)},
        {"arithmeticStrikeSobol", Average::Arithmetic,
         MakeMCDiscreteArithmeticASEngine<LowDiscrepancy>(bs).withSamples(samples).withSeed(seed)},
        {"arithmeticStrikePseudo", Average::Arithmetic,
         MakeMCDiscreteArithmeticASEngine<PseudoRandom>(bs).withSamples(samples).withSeed(seed)},
        {"hestonArithmeticPriceSobol", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPHestonEngine<LowDiscrepancy>(heston).withSamples(samples).withSeed(seed)},
        {"hestonArithmeticPriceSobolSteps", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPHestonEngine<LowDiscrepancy>(heston).withSamples(samples).withSeed(seed)
             .withSteps(48)},
        {"hestonArithmeticPriceSobolControlled", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPHestonEngine<LowDiscrepancy>(heston).withSamples(samples).withSeed(seed)
             .withSteps(48).withControlVariate(true)},
        {"hestonArithmeticPricePseudo", Average::Arithmetic,
         MakeMCDiscreteArithmeticAPHestonEngine<PseudoRandom>(heston).withSamples(samples).withSeed(seed)},
        {"hestonGeometricPriceSobol", Average::Geometric,
         MakeMCDiscreteGeometricAPHestonEngine<LowDiscrepancy>(heston).withSamples(samples).withSeed(seed)},
        {"hestonGeometricPricePseudo", Average::Geometric,
         MakeMCDiscreteGeometricAPHestonEngine<PseudoRandom>(heston).withSamples(samples).withSeed(seed)}};

    std::vector<Date> futureDates;
    for (Integer i = 1; i <= 12; ++i)
        futureDates.push_back(today + i * Months);

    for (const auto& c : cases) {
        for (Size past : {Size(0), fixings.size()}) {
            Real accumulator = c.average == Average::Geometric ? 1.0 : 0.0;
            for (Size i = 0; i < past; ++i)
                accumulator = c.average == Average::Geometric ? accumulator * fixings[i] : accumulator + fixings[i];
            DiscreteAveragingAsianOption option(c.average, accumulator, past, futureDates, payoff, exercise);
            option.setPricingEngine(c.engine);
            json expected{{"npv", option.NPV()}};
            try {
                expected["errorEstimate"] = option.errorEstimate();
            } catch (Error&) {
                expected["errorEstimate"] = nullptr;
            }
            const auto& grid = ext::any_cast<const TimeGrid&>(option.additionalResults().at("TimeGrid"));
            expected["timeGrid"] = std::vector<Real>(grid.begin(), grid.end());
            out.addCase(c.name + (past == 0 ? "" : "Seasoned"), json{{"pastFixings", past}}, expected);
        }
    }

    auto analytic = ext::make_shared<AnalyticDiscreteGeometricAveragePriceAsianEngine>(bs);
    auto addAnalytic = [&](const std::string& name, DiscreteAveragingAsianOption& option) {
        option.setPricingEngine(analytic);
        out.addCase(name, json::object(),
                    json{{"npv", option.NPV()}, {"delta", option.delta()}, {"gamma", option.gamma()},
                         {"theta", option.theta()}, {"rho", option.rho()}, {"dividendRho", option.dividendRho()},
                         {"vega", option.vega()}, {"strikeSensitivity", option.strikeSensitivity()}});
    };
    DiscreteAveragingAsianOption unseasoned(Average::Geometric, 1.0, 0, futureDates, payoff, exercise);
    addAnalytic("geometricUnseasoned", unseasoned);
    DiscreteAveragingAsianOption seasoned(Average::Geometric, 95.0 * 100.0 * 104.0, 3, futureDates, payoff, exercise);
    addAnalytic("geometricSeasoned", seasoned);
    // the option counts the dates before today; a fixing it does not need is ignored
    std::vector<Date> allDates;
    for (Integer i = -3; i <= 12; ++i)
        if (i != 0)
            allDates.push_back(today + i * Months);
    DiscreteAveragingAsianOption allFixings(Average::Geometric, allDates, payoff, exercise,
                                            {95.0, 100.0, 104.0, 1000.0});
    addAnalytic("geometricAllFixings", allFixings);

    auto hestonAnalytic = ext::make_shared<AnalyticDiscreteGeometricAveragePriceAsianHestonEngine>(heston);
    unseasoned.setPricingEngine(hestonAnalytic);
    seasoned.setPricingEngine(hestonAnalytic);
    out.addCase("hestonGeometricAnalytic", json::object(),
                json{{"unseasoned", unseasoned.NPV()}, {"seasoned", seasoned.NPV()}});

    // without past fixings the option replaces the accumulator it was given
    DiscreteAveragingAsianOption geometric(Average::Geometric, 50.0, 0, futureDates, payoff, exercise);
    geometric.setPricingEngine(
        MakeMCDiscreteGeometricAPEngine<PseudoRandom>(bs).withSamples(samples).withSeed(seed));
    DiscreteAveragingAsianOption arithmetic(Average::Arithmetic, 50.0, 0, futureDates, payoff, exercise);
    arithmetic.setPricingEngine(
        MakeMCDiscreteArithmeticAPEngine<PseudoRandom>(bs).withSamples(samples).withSeed(seed));
    out.addCase("accumulatorWithoutPastFixings", json{{"accumulator", 50.0}},
                json{{"geometric", geometric.NPV()}, {"arithmetic", arithmetic.NPV()}});

    out.write();
    return 0;
}
