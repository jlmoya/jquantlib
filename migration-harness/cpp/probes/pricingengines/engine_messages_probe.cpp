// migration-harness/cpp/probes/pricingengines/engine_messages_probe.cpp
// What the pricing engines, their builders and the Black formulas refuse, and in which words.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/europeanoption.hpp>
#include <ql/instruments/forwardvanillaoption.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/pricingengines/asian/analytic_cont_geom_av_price.hpp>
#include <ql/pricingengines/bacheliercalculator.hpp>
#include <ql/pricingengines/barrier/mcbarrierengine.hpp>
#include <ql/pricingengines/basket/fdndimblackscholesvanillaengine.hpp>
#include <ql/pricingengines/basket/mcamericanbasketengine.hpp>
#include <ql/pricingengines/basket/mceuropeanbasketengine.hpp>
#include <ql/pricingengines/blackcalculator.hpp>
#include <ql/pricingengines/blackformula.hpp>
#include <ql/pricingengines/capfloor/mchullwhiteengine.hpp>
#include <ql/pricingengines/cliquet/mcperformanceengine.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanbsengine.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanhestonengine.hpp>
#include <ql/pricingengines/vanilla/analytichestonengine.hpp>
#include <ql/pricingengines/vanilla/jumpdiffusionengine.hpp>
#include <ql/pricingengines/vanilla/mcamericanengine.hpp>
#include <ql/pricingengines/vanilla/mcdigitalengine.hpp>
#include <ql/pricingengines/vanilla/mceuropeanengine.hpp>
#include <ql/pricingengines/vanilla/mceuropeangjrgarchengine.hpp>
#include <ql/pricingengines/vanilla/mceuropeanhestonengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/processes/merton76process.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/engine_messages", QL_VERSION, "engine_messages_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto add = [&](const std::string& name, const std::function<json()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };

    // Black formulas
    const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 0.04);
    const Real price = blackFormula(call, 0.05, 0.25, 0.9, 0.01);
    add("implied/displaced", [&] { return blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01); });
    add("implied/guess", [&] { return blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1); });
    add("implied/accuracy", [&] { return blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1, 1.0e-12); });
    add("implied/iterations", [&] { return blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1, 1e-12, 2); });
    add("implied/plain", [&] { return blackFormulaImpliedStdDev(call, 0.05, 0.012); });
    add("implied/discounted", [&] { return blackFormulaImpliedStdDev(call, 0.05, 0.012, 0.9); });
    add("black/stdDev", [&] { return blackFormula(Option::Call, 0.04, 0.05, -0.25); });
    add("black/discount", [&] { return blackFormula(Option::Call, 0.04, 0.05, 0.25, 0.0); });
    add("bachelier/stdDev", [&] { return bachelierBlackFormula(Option::Call, 0.04, 0.05, -0.25); });
    add("implied/price", [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, -0.0125); });
    add("implied/discount first", [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, -0.01, -1.0); });
    add("implied/negative guess",
        [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, 0.012, 1.0, 0.0, -0.1); });
    add("approximation/price", [&] { return blackFormulaImpliedStdDevApproximation(Option::Call, 0.04, 0.05, -0.5); });
    add("chambers/atm price",
        [&] { return blackFormulaImpliedStdDevChambers(Option::Call, 0.04, 0.05, 0.012, -0.5); });
    add("rs/price", [&] { return blackFormulaImpliedStdDevApproximationRS(Option::Call, 0.04, 0.05, -0.5); });
    add("rs/strike", [&] { return blackFormulaImpliedStdDevApproximationRS(Option::Call, -0.04, 0.05, 0.5, 1.0, 0.01); });
    add("lirs/price", [&] { return blackFormulaImpliedStdDevLiRS(Option::Call, 0.04, 0.05, -0.5); });
    add("lirs/call price", [&] { return blackFormulaImpliedStdDevLiRS(Option::Put, 0.08, 0.05, 0.01, 1.0, 0.0, 0.2); });
    add("lirs/iterations",
        [&] { return blackFormulaImpliedStdDevLiRS(Option::Call, 0.04, 0.05, 0.012, 1.0, 0.0, 0.2, 1.0, 1e-14, 1); });

    // calculators
    add("calculator/percentage strike", [&] {
        return BlackCalculator(ext::make_shared<PercentageStrikePayoff>(Option::Call, 1.1), 100.0, 0.2).value();
    });
    add("calculator/super share", [&] {
        return BlackCalculator(ext::make_shared<SuperSharePayoff>(90.0, 110.0, 1.0), 100.0, 0.2).value();
    });
    add("bachelier calculator/percentage strike", [&] {
        return BachelierCalculator(ext::make_shared<PercentageStrikePayoff>(Option::Call, 1.1), 100.0, 20.0).value();
    });

    // engines
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<YieldTermStructure> rate(ext::make_shared<FlatForward>(today, 0.03, dc));
    const Handle<YieldTermStructure> dividend(ext::make_shared<FlatForward>(today, 0.01, dc));
    const Handle<BlackVolTermStructure> vol(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.2, dc));
    const auto process = ext::make_shared<BlackScholesMertonProcess>(spot, dividend, rate, vol);
    const auto heston = ext::make_shared<HestonProcess>(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5);
    const auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    const auto exercise = ext::make_shared<EuropeanExercise>(today + 365);
    add("asian/seasoned", [&] {
        ContinuousAveragingAsianOption option(Average::Geometric, today - 30, payoff, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticContinuousGeometricAveragePriceAsianEngine>(process));
        return option.NPV();
    });
    add("basket/five assets", [&] {
        BasketOption option(ext::make_shared<AverageBasketPayoff>(payoff, 5), exercise);
        Matrix correlation(5, 5, 0.0);
        for (Size i = 0; i < 5; ++i)
            correlation[i][i] = 1.0;
        option.setPricingEngine(ext::make_shared<FdndimBlackScholesVanillaEngine>(
            std::vector<ext::shared_ptr<GeneralizedBlackScholesProcess>>(5, process), correlation, 5, 5));
        return option.NPV();
    });
    for (const Size iterations : {1, 3}) {
        add("jump diffusion/" + std::to_string(iterations), [&] {
            EuropeanOption option(payoff, exercise);
            const auto merton = ext::make_shared<Merton76Process>(
                spot, dividend, rate, vol, Handle<Quote>(ext::make_shared<SimpleQuote>(2.0)),
                Handle<Quote>(ext::make_shared<SimpleQuote>(-0.05)), Handle<Quote>(ext::make_shared<SimpleQuote>(0.1)));
            option.setPricingEngine(ext::make_shared<JumpDiffusionEngine>(merton, 1.0e-6, iterations));
            return option.NPV();
        });
    }
    add("heston/integration order", [&] {
        AnalyticHestonEngine::Integration::gaussLaguerre(193);
        return 0.0;
    });

    // builders: [no steps, both kinds of steps, samples after tolerance, tolerance after samples]
    const auto build = [&](const auto& maker) {
        json r = json::array();
        const auto message = [&](const std::function<void()>& f) {
            try {
                f();
                r.push_back("no error");
            } catch (const std::exception& e) {
                r.push_back(e.what());
            }
        };
        message([&] { const ext::shared_ptr<PricingEngine> engine = maker(); });
        message([&] { const ext::shared_ptr<PricingEngine> engine = maker().withSteps(10).withStepsPerYear(10); });
        message([&] { maker().withAbsoluteTolerance(0.1).withSamples(100); });
        message([&] { maker().withSamples(100).withAbsoluteTolerance(0.1); });
        return r;
    };
    const auto processes = ext::make_shared<StochasticProcessArray>(
        std::vector<ext::shared_ptr<StochasticProcess1D>>{process, process}, Matrix{{1.0, 0.5}, {0.5, 1.0}});
    const auto garch = ext::make_shared<GJRGARCHProcess>(rate, dividend, spot, 0.0001, 1e-6, 0.9, 0.05, 0.05, 0.0, 252.0);
    add("builder/european", [&] { return build([&] { return MakeMCEuropeanEngine<PseudoRandom>(process); }); });
    add("builder/american", [&] { return build([&] { return MakeMCAmericanEngine<PseudoRandom>(process); }); });
    add("builder/digital", [&] { return build([&] { return MakeMCDigitalEngine<PseudoRandom>(process); }); });
    add("builder/heston", [&] { return build([&] { return MakeMCEuropeanHestonEngine<PseudoRandom>(heston); }); });
    add("builder/garch", [&] { return build([&] { return MakeMCEuropeanGJRGARCHEngine<PseudoRandom>(garch); }); });
    add("builder/barrier", [&] { return build([&] { return MakeMCBarrierEngine<PseudoRandom>(process); }); });
    add("builder/basket", [&] { return build([&] { return MakeMCEuropeanBasketEngine<PseudoRandom>(processes); }); });
    add("builder/american basket",
        [&] { return build([&] { return MakeMCAmericanBasketEngine<PseudoRandom>(processes); }); });
    add("builder/forward", [&] { return build([&] { return MakeMCForwardEuropeanBSEngine<PseudoRandom>(process); }); });
    add("builder/forward heston",
        [&] { return build([&] { return MakeMCForwardEuropeanHestonEngine<PseudoRandom>(heston); }); });
    add("builder/performance", [&] {
        try {
            MakeMCPerformanceEngine<PseudoRandom>(process).withSamples(100).withAbsoluteTolerance(0.1);
        } catch (const std::exception& e) {
            return json(e.what());
        }
        return json();
    });

    // simulations
    const auto simulate = [&](const ext::shared_ptr<PricingEngine>& engine) {
        EuropeanOption option(payoff, exercise);
        option.setPricingEngine(engine);
        return option.NPV();
    };
    add("simulation/neither", [&] { return simulate(MakeMCEuropeanEngine<PseudoRandom>(process).withSteps(1)); });
    add("simulation/samples", [&] {
        return simulate(MakeMCEuropeanEngine<PseudoRandom>(process)
                            .withSteps(1)
                            .withAbsoluteTolerance(0.001)
                            .withMaxSamples(4000)
                            .withSeed(42));
    });
    out.write();
    return 0;
}
