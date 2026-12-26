// migration-harness/cpp/probes/pricingengines/wrong_payoffs_probe.cpp
// Every engine that looks at the class of its payoff or of its exercise, with payoffs and exercises of other classes:
// the words with which it refuses them, or the price if it takes them.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/asian/analytic_cont_geom_av_price_heston.hpp>
#include <ql/experimental/asian/analytic_discr_geom_av_price_heston.hpp>
#include <ql/experimental/barrieroption/binomialdoublebarrierengine.hpp>
#include <ql/experimental/barrieroption/discretizeddoublebarrieroption.hpp>
#include <ql/experimental/barrieroption/mcdoublebarrierengine.hpp>
#include <ql/experimental/barrieroption/perturbativebarrieroptionengine.hpp>
#include <ql/experimental/barrieroption/suowangdoublebarrierengine.hpp>
#include <ql/experimental/barrieroption/vannavolgabarrierengine.hpp>
#include <ql/experimental/barrieroption/vannavolgadoublebarrierengine.hpp>
#include <ql/experimental/exoticoptions/continuousarithmeticasianvecerengine.hpp>
#include <ql/experimental/finitedifferences/fdextoujumpvanillaengine.hpp>
#include <ql/experimental/finitedifferences/fdklugeextouspreadengine.hpp>
#include <ql/experimental/finitedifferences/fdornsteinuhlenbeckvanillaengine.hpp>
#include <ql/experimental/finitedifferences/fdsimpleklugeextouvppengine.hpp>
#include <ql/experimental/finitedifferences/vanillavppoption.hpp>
#include <ql/experimental/forward/analytichestonforwardeuropeanengine.hpp>
#include <ql/experimental/processes/extouwithjumpsprocess.hpp>
#include <ql/experimental/processes/extendedornsteinuhlenbeckprocess.hpp>
#include <ql/experimental/processes/klugeextouprocess.hpp>
#include <ql/experimental/variancegamma/analyticvariancegammaengine.hpp>
#include <ql/experimental/variancegamma/fftvanillaengine.hpp>
#include <ql/experimental/variancegamma/fftvariancegammaengine.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/cliquetoption.hpp>
#include <ql/instruments/compoundoption.hpp>
#include <ql/instruments/doublebarrieroption.hpp>
#include <ql/instruments/forwardvanillaoption.hpp>
#include <ql/instruments/holderextensibleoption.hpp>
#include <ql/instruments/lookbackoption.hpp>
#include <ql/instruments/margrabeoption.hpp>
#include <ql/instruments/partialtimebarrieroption.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/instruments/simplechooseroption.hpp>
#include <ql/instruments/softbarrieroption.hpp>
#include <ql/instruments/twoassetbarrieroption.hpp>
#include <ql/instruments/twoassetcorrelationoption.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/instruments/vanillaswingoption.hpp>
#include <ql/instruments/writerextensibleoption.hpp>
#include <ql/models/equity/batesmodel.hpp>
#include <ql/models/equity/gjrgarchmodel.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/models/equity/piecewisetimedependenthestonmodel.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/pricingengines/all.hpp>
#include <ql/processes/all.hpp>
#include <ql/quotes/deltavolquote.hpp>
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
    ReferenceWriter out("pricingengines/wrong_payoffs", QL_VERSION, "wrong_payoffs_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Date expiry = today + 365;

    const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    const auto cash = ext::make_shared<CashOrNothingPayoff>(Option::Call, 100.0, 10.0);
    const auto spread = ext::make_shared<SpreadBasketPayoff>(ext::make_shared<PlainVanillaPayoff>(Option::Call, 5.0));
    typedef std::vector<std::pair<std::string, ext::shared_ptr<Payoff>>> Payoffs;
    const Payoffs strikes = {{"plain", call},
                             {"cash", cash},
                             {"percentage", ext::make_shared<PercentageStrikePayoff>(Option::Call, 1.1)}};
    Payoffs all = strikes;
    all.emplace_back("null", ext::make_shared<NullPayoff>());
    all.emplace_back("floating", ext::make_shared<FloatingTypePayoff>(Option::Call));
    const Payoffs baskets = {{"plain", call},
                             {"null", ext::make_shared<NullPayoff>()},
                             {"min", ext::make_shared<MinBasketPayoff>(call)},
                             {"max", ext::make_shared<MaxBasketPayoff>(call)},
                             {"average", ext::make_shared<AverageBasketPayoff>(call, 2)},
                             {"spread", spread},
                             {"min of cash", ext::make_shared<MinBasketPayoff>(cash)},
                             {"average of cash", ext::make_shared<AverageBasketPayoff>(cash, 2)},
                             {"spread of cash", ext::make_shared<SpreadBasketPayoff>(cash)}};
    const auto european = ext::make_shared<EuropeanExercise>(expiry);
    typedef std::vector<std::pair<std::string, ext::shared_ptr<Exercise>>> Exercises;
    const Exercises anyExercise = {
        {"European", european},
        {"American", ext::make_shared<AmericanExercise>(today, expiry)},
        {"Bermudan", ext::make_shared<BermudanExercise>(std::vector<Date>{today + 180, expiry})}};

    // The instrument fills the arguments of the engine; then payoff and exercise are replaced.
    const auto test = [&](const std::string& name, const Instrument& instrument,
                          const std::function<PricingEngine*()>& create, const Payoffs& payoffs,
                          const Exercises& exercises) {
        json r = json::object();
        for (const auto& p : payoffs)
            for (const auto& e : exercises) {
                const auto run = [&]() -> json {
                    try {
                        const ext::shared_ptr<PricingEngine> engine(create());
                        instrument.setupArguments(engine->getArguments());
                        auto* arguments = dynamic_cast<Option::arguments*>(engine->getArguments());
                        arguments->payoff = p.second;
                        arguments->exercise = e.second;
                        engine->reset();
                        // americanpayoffathit.cpp only sets K_ for cash and asset payoffs.
                        // Calling value() for the other two striked payoffs would read an indeterminate Real.
                        if ((name == "AnalyticDigitalAmericanEngine" || name == "AnalyticDigitalAmericanKOEngine") &&
                            e.first == "American" && (p.first == "percentage" || p.first == "plain"))
                            return "undefined K_ in AmericanPayoffAtHit";
                        engine->calculate();
                        return dynamic_cast<const Instrument::results*>(engine->getResults())->value;
                    } catch (const std::exception& error) {
                        return error.what();
                    }
                };
                r[p.first + "/" + e.first] = run();
            }
        out.addCase(name, json::object(), r);
    };

    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<Quote> half(ext::make_shared<SimpleQuote>(0.5));
    const auto rateCurve = ext::make_shared<FlatForward>(today, 0.03, dc);
    const Handle<YieldTermStructure> rate(rateCurve);
    const Handle<YieldTermStructure> dividend(ext::make_shared<FlatForward>(today, 0.01, dc));
    const Handle<BlackVolTermStructure> vol(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc));
    const auto process = ext::make_shared<BlackScholesMertonProcess>(spot, dividend, rate, vol);
    const auto hestonProcess = ext::make_shared<HestonProcess>(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5);
    const auto heston = ext::make_shared<HestonModel>(hestonProcess);
    const auto batesProcess =
        ext::make_shared<BatesProcess>(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5, 0.5, -0.05, 0.1);
    const auto bates = ext::make_shared<BatesModel>(batesProcess);
    const auto garchProcess =
        ext::make_shared<GJRGARCHProcess>(rate, dividend, spot, 0.0001, 2e-6, 0.024, 0.93, 0.059, 0.1, 365.0);
    const auto hullWhite = ext::make_shared<HullWhite>(rate, 0.1, 0.01);
    const auto merton = ext::make_shared<Merton76Process>(
        spot, dividend, rate, vol, half, Handle<Quote>(ext::make_shared<SimpleQuote>(-0.05)),
        Handle<Quote>(ext::make_shared<SimpleQuote>(0.1)));
    const auto gammaProcess = ext::make_shared<VarianceGammaProcess>(spot, dividend, rate, 0.2, 0.5, -0.1);
    const DividendSchedule dividends = {ext::make_shared<FixedDividend>(2.0, today + 100)};
    const Size none = Null<Size>();
    const Real noTolerance = Null<Real>();

    // options on one asset
    const VanillaOption vanilla(call, european);
    const auto onOneAsset = [&](const std::string& name, const std::function<PricingEngine*()>& create,
                                const Payoffs& payoffs) { test(name, vanilla, create, payoffs, anyExercise); };
    onOneAsset("AnalyticEuropeanEngine", [&] { return new AnalyticEuropeanEngine(process); }, all);
    onOneAsset("BaroneAdesiWhaley", [&] { return new BaroneAdesiWhaleyApproximationEngine(process); }, all);
    onOneAsset("BjerksundStensland", [&] { return new BjerksundStenslandApproximationEngine(process); }, all);
    onOneAsset("JuQuadratic", [&] { return new JuQuadraticApproximationEngine(process); }, all);
    onOneAsset("IntegralEngine", [&] { return new IntegralEngine(process); }, all);
    Payoffs digital = all;
    digital.emplace_back("asset", ext::make_shared<AssetOrNothingPayoff>(Option::Call, 100.0));
    onOneAsset("AnalyticDigitalAmericanEngine", [&] { return new AnalyticDigitalAmericanEngine(process); }, digital);
    onOneAsset("AnalyticDigitalAmericanKOEngine", [&] { return new AnalyticDigitalAmericanKOEngine(process); }, digital);
    onOneAsset("AnalyticDividendEuropeanEngine",
               [&] { return new AnalyticDividendEuropeanEngine(process, dividends); }, all);
    onOneAsset("CashDividendEuropeanEngine", [&] { return new CashDividendEuropeanEngine(process, dividends); }, all);
    onOneAsset("FdBlackScholesShoutEngine", [&] { return new FdBlackScholesShoutEngine(process, 10, 20); }, all);
    onOneAsset("FdBlackScholesVanillaEngine", [&] { return new FdBlackScholesVanillaEngine(process, 10, 20); }, all);
    onOneAsset("AnalyticBSMHullWhiteEngine",
               [&] { return new AnalyticBSMHullWhiteEngine(0.3, process, hullWhite); }, all);
    onOneAsset("AnalyticBlackVasicekEngine",
               [&] { return new AnalyticBlackVasicekEngine(process, ext::make_shared<Vasicek>(0.03, 0.1, 0.03, 0.01),
                                                           0.3); },
               all);
    onOneAsset("AnalyticCEVEngine", [&] { return new AnalyticCEVEngine(100.0, 2.0, 0.5, rate); }, all);
    onOneAsset("FdCEVVanillaEngine", [&] { return new FdCEVVanillaEngine(100.0, 2.0, 0.5, rate, 10, 30); }, all);
    onOneAsset("FdSabrVanillaEngine",
               [&] { return new FdSabrVanillaEngine(100.0, 0.2, 1.0, 0.3, -0.2, rate, 5, 20, 7); }, all);
    onOneAsset("AnalyticHestonEngine", [&] { return new AnalyticHestonEngine(heston); }, all);
    onOneAsset("COSHestonEngine", [&] { return new COSHestonEngine(heston); }, all);
    onOneAsset("ExponentialFittingHestonEngine", [&] { return new ExponentialFittingHestonEngine(heston); }, all);
    onOneAsset("HestonExpansionEngine",
               [&] { return new HestonExpansionEngine(heston, HestonExpansionEngine::LPP3); }, all);
    onOneAsset("AnalyticPTDHestonEngine",
               [&] {
                   const TimeGrid grid(1.0, 2);
                   const std::vector<Time> times = {0.5, 1.0};
                   return new AnalyticPTDHestonEngine(ext::make_shared<PiecewiseTimeDependentHestonModel>(
                       rate, dividend, spot, 0.04, ConstantParameter(0.04, PositiveConstraint()),
                       ConstantParameter(1.0, PositiveConstraint()), ConstantParameter(0.3, PositiveConstraint()),
                       ConstantParameter(-0.5, BoundaryConstraint(-1.0, 1.0)), grid));
               },
               all);
    onOneAsset("AnalyticHestonHullWhiteEngine",
               [&] { return new AnalyticHestonHullWhiteEngine(heston, hullWhite, 64); }, all);
    onOneAsset("AnalyticH1HWEngine", [&] { return new AnalyticH1HWEngine(heston, hullWhite, 0.2, 64); }, all);
    onOneAsset("AnalyticPDFHestonEngine", [&] { return new AnalyticPDFHestonEngine(heston); }, all);
    onOneAsset("BatesEngine", [&] { return new BatesEngine(bates, 64); }, all);
    onOneAsset("FdHestonVanillaEngine", [&] { return new FdHestonVanillaEngine(heston, 5, 20, 7); }, all);
    onOneAsset("FdBatesVanillaEngine", [&] { return new FdBatesVanillaEngine(bates, 5, 20, 7); }, all);
    onOneAsset("FdHestonHullWhiteVanillaEngine",
               [&] {
                   return new FdHestonHullWhiteVanillaEngine(
                       heston, ext::make_shared<HullWhiteProcess>(rate, 0.1, 0.01), 0.2, 5, 15, 6, 5, 0, false);
               },
               all);
    onOneAsset("FdCIRVanillaEngine",
               [&] {
                   return new FdCIRVanillaEngine(ext::make_shared<CoxIngersollRossProcess>(0.5, 0.05, 0.03, 0.03),
                                                 process, 5, 15, 7, 0, 0.2);
               },
               all);
    onOneAsset("JumpDiffusionEngine", [&] { return new JumpDiffusionEngine(merton); }, all);
    onOneAsset("BinomialVanillaEngine",
               [&] { return new BinomialVanillaEngine<CoxRossRubinstein>(process, 20); }, all);
    onOneAsset("AnalyticGJRGARCHEngine",
               [&] { return new AnalyticGJRGARCHEngine(ext::make_shared<GJRGARCHModel>(garchProcess)); }, all);
    onOneAsset("MCEuropeanEngine",
               [&] { return new MCEuropeanEngine<>(process, 5, none, false, false, 63, noTolerance, none, 42); }, all);
    onOneAsset("MCEuropeanHestonEngine",
               [&] { return new MCEuropeanHestonEngine<>(hestonProcess, 5, none, false, 63, noTolerance, none, 42); },
               all);
    onOneAsset("MCEuropeanGJRGARCHEngine",
               [&] { return new MCEuropeanGJRGARCHEngine<>(garchProcess, 5, none, false, 63, noTolerance, none, 42); },
               all);
    onOneAsset("MCDigitalEngine",
               [&] { return new MCDigitalEngine<>(process, 5, none, false, false, 63, noTolerance, none, 42); }, all);
    for (const bool control : {false, true})
        onOneAsset(control ? "MCAmericanEngine, control variate" : "MCAmericanEngine",
                   [&] {
                       return new MCAmericanEngine<>(process, 5, none, false, control, 63, noTolerance, none, 42, 2,
                                                     LsmBasisSystem::Monomial, 63);
                   },
                   all);
    onOneAsset("MCHestonHullWhiteEngine",
               [&] {
                   const auto hwProcess = ext::make_shared<HullWhiteForwardProcess>(rate, 0.1, 0.01);
                   hwProcess->setForwardMeasureTime(dc.yearFraction(today, expiry));
                   return new MCHestonHullWhiteEngine<>(
                       ext::make_shared<HybridHestonHullWhiteProcess>(hestonProcess, hwProcess, 0.2),
                       5, none, false, false, 63, noTolerance, none, 42);
               },
               all);
    onOneAsset("QdFpAmericanEngine", [&] { return new QdFpAmericanEngine(process); }, all);
    onOneAsset("QdPlusAmericanEngine", [&] { return new QdPlusAmericanEngine(process); }, all);
    onOneAsset("VarianceGammaEngine", [&] { return new VarianceGammaEngine(gammaProcess); }, all);
    onOneAsset("FFTVanillaEngine", [&] { return new FFTVanillaEngine(process); }, all);
    onOneAsset("FFTVarianceGammaEngine", [&] { return new FFTVarianceGammaEngine(gammaProcess); }, all);
    onOneAsset("FdOrnsteinUhlenbeckVanillaEngine",
               [&] {
                   return new FdOrnsteinUhlenbeckVanillaEngine(
                       ext::make_shared<OrnsteinUhlenbeckProcess>(1.0, 20.0, 100.0, 100.0), rateCurve, 10, 20);
               },
               all);

    // barriers
    const auto barrier = [&](const std::string& name, const Instrument& option,
                             const std::function<PricingEngine*()>& create, const Payoffs& payoffs) {
        test(name, option, create, payoffs, anyExercise);
    };
    const BarrierOption downOut(Barrier::DownOut, 80.0, 0.0, call, european);
    const BarrierOption upIn(Barrier::UpIn, 120.0, 0.0, call, european);
    barrier("AnalyticBarrierEngine", downOut, [&] { return new AnalyticBarrierEngine(process); }, all);
    barrier("BinomialBarrierEngine", downOut,
            [&] {
                return new BinomialBarrierEngine<CoxRossRubinstein, DiscretizedBarrierOption>(process, 20);
            },
            all);
    barrier("MCBarrierEngine", downOut,
            [&] { return new MCBarrierEngine<>(process, 5, none, false, false, 63, noTolerance, none, true, 42); }, all);
    barrier("FdBlackScholesBarrierEngine", downOut,
            [&] { return new FdBlackScholesBarrierEngine(process, 10, 20); }, all);
    barrier("FdBlackScholesRebateEngine", downOut,
            [&] { return new FdBlackScholesRebateEngine(process, 10, 20); }, all);
    barrier("FdHestonBarrierEngine", downOut, [&] { return new FdHestonBarrierEngine(heston, 5, 20, 7); }, all);
    barrier("FdHestonRebateEngine", downOut, [&] { return new FdHestonRebateEngine(heston, 5, 20, 7); }, all);
    barrier("AnalyticBinaryBarrierEngine", upIn, [&] { return new AnalyticBinaryBarrierEngine(process); }, all);
    barrier("PerturbativeBarrierOptionEngine", BarrierOption(Barrier::UpOut, 120.0, 0.0, call, european),
            [&] { return new PerturbativeBarrierOptionEngine(process); }, all);
    barrier("AnalyticPartialTimeBarrierOptionEngine",
            PartialTimeBarrierOption(Barrier::DownOut, PartialBarrier::Start, 80.0, 0.0, today + 100, call, european),
            [&] { return new AnalyticPartialTimeBarrierOptionEngine(process); }, all);
    barrier("AnalyticSoftBarrierEngine", SoftBarrierOption(Barrier::DownOut, 80.0, 90.0, call, european),
            [&] { return new AnalyticSoftBarrierEngine(process); }, all);
    barrier("AnalyticTwoAssetBarrierEngine", TwoAssetBarrierOption(Barrier::DownOut, 80.0, call, european),
            [&] { return new AnalyticTwoAssetBarrierEngine(process, process, half); }, all);
    const DoubleBarrierOption knockOut(DoubleBarrier::KnockOut, 80.0, 130.0, 0.0, call, european);
    const DoubleBarrierOption knockInOut(DoubleBarrier::KIKO, 80.0, 130.0, 0.0, call, european);
    barrier("AnalyticDoubleBarrierEngine", knockOut, [&] { return new AnalyticDoubleBarrierEngine(process); }, all);
    barrier("AnalyticDoubleBarrierBinaryEngine", knockOut,
            [&] { return new AnalyticDoubleBarrierBinaryEngine(process); }, all);
    barrier("AnalyticDoubleBarrierBinaryEngine, KIKO", knockInOut,
            [&] { return new AnalyticDoubleBarrierBinaryEngine(process); }, all);
    barrier("SuoWangDoubleBarrierEngine", knockOut, [&] { return new SuoWangDoubleBarrierEngine(process); }, all);
    barrier("BinomialDoubleBarrierEngine", knockOut,
            [&] { return new BinomialDoubleBarrierEngine<CoxRossRubinstein>(process, 20); }, all);
    barrier("MCDoubleBarrierEngine", knockOut,
            [&] { return new MCDoubleBarrierEngine<>(process, 5, none, false, false, 63, noTolerance, none, 42); }, all);
    barrier("FdHestonDoubleBarrierEngine", knockOut,
            [&] { return new FdHestonDoubleBarrierEngine(heston, 5, 20, 7); }, all);

    const auto smile = [&](Real delta, Volatility v) {
        return Handle<DeltaVolQuote>(ext::make_shared<DeltaVolQuote>(
            delta, Handle<Quote>(ext::make_shared<SimpleQuote>(v)), 1.0, DeltaVolQuote::Spot));
    };
    const Handle<DeltaVolQuote> atTheMoney(
        ext::make_shared<DeltaVolQuote>(Handle<Quote>(ext::make_shared<SimpleQuote>(0.1)), DeltaVolQuote::Spot, 1.0,
                                        DeltaVolQuote::AtmDeltaNeutral));
    barrier("VannaVolgaBarrierEngine", downOut,
            [&] {
                return new VannaVolgaBarrierEngine(atTheMoney, smile(-0.25, 0.11), smile(0.25, 0.105), spot, rate,
                                                   dividend);
            },
            all);
    barrier("VannaVolgaDoubleBarrierEngine", knockOut,
            [&] {
                return new VannaVolgaDoubleBarrierEngine<AnalyticDoubleBarrierEngine>(
                    atTheMoney, smile(-0.25, 0.11), smile(0.25, 0.105), spot, rate, dividend);
            },
            all);

    // baskets
    const std::vector<ext::shared_ptr<GeneralizedBlackScholesProcess>> two(2, process);
    const Matrix correlation = {{1.0, 0.5}, {0.5, 1.0}};
    const auto processes = ext::make_shared<StochasticProcessArray>(
        std::vector<ext::shared_ptr<StochasticProcess1D>>{process, process}, correlation);
    const BasketOption basket(ext::make_shared<MinBasketPayoff>(call), european);
    const auto onBasket = [&](const std::string& name, const std::function<PricingEngine*()>& create,
                              const Payoffs& payoffs) { test(name, basket, create, payoffs, anyExercise); };
    onBasket("StulzEngine", [&] { return new StulzEngine(process, process, 0.5); }, baskets);
    onBasket("KirkEngine", [&] { return new KirkEngine(process, process, 0.5); }, baskets);
    onBasket("BjerksundStenslandSpreadEngine",
             [&] { return new BjerksundStenslandSpreadEngine(process, process, 0.5); }, baskets);
    onBasket("OperatorSplittingSpreadEngine",
             [&] { return new OperatorSplittingSpreadEngine(process, process, 0.5); }, baskets);
    onBasket("GaussianCopulaSpreadEngine",
             [&] { return new GaussianCopulaSpreadEngine(process, process, 0.5); }, baskets);
    onBasket("ChoiBasketEngine", [&] { return new ChoiBasketEngine(two, correlation); }, baskets);
    onBasket("DengLiZhouBasketEngine", [&] { return new DengLiZhouBasketEngine(two, correlation); }, baskets);
    onBasket("SingleFactorBsmBasketEngine", [&] { return new SingleFactorBsmBasketEngine(two); }, baskets);
    onBasket("Fd2dBlackScholesVanillaEngine",
             [&] { return new Fd2dBlackScholesVanillaEngine(process, process, 0.5, 12, 12, 5); }, baskets);
    onBasket("FdndimBlackScholesVanillaEngine",
             [&] { return new FdndimBlackScholesVanillaEngine(two, correlation, {12, 12}, 5); }, baskets);
    onBasket("MCEuropeanBasketEngine",
             [&] { return new MCEuropeanBasketEngine<>(processes, 5, none, false, false, 63, noTolerance, none, 42); },
             baskets);
    onBasket("MCAmericanBasketEngine",
             [&] {
                 return new MCAmericanBasketEngine<>(processes, 5, none, false, false, 63, noTolerance, none, 42, 63);
             },
             baskets);

    // exchange, cliquet
    test("AnalyticEuropeanMargrabeEngine", MargrabeOption(1, 1, european),
         [&] { return new AnalyticEuropeanMargrabeEngine(process, process, 0.5); }, all, anyExercise);
    test("AnalyticAmericanMargrabeEngine", MargrabeOption(1, 1, european),
         [&] { return new AnalyticAmericanMargrabeEngine(process, process, 0.5); }, all, anyExercise);
    const CliquetOption cliquet(ext::make_shared<PercentageStrikePayoff>(Option::Call, 1.1), european,
                                {today + 90, today + 180});
    test("AnalyticCliquetEngine", cliquet, [&] { return new AnalyticCliquetEngine(process); }, all, anyExercise);
    test("AnalyticPerformanceEngine", cliquet, [&] { return new AnalyticPerformanceEngine(process); }, all,
         anyExercise);
    test("MCPerformanceEngine", cliquet,
         [&] { return new MCPerformanceEngine<>(process, false, false, 63, noTolerance, none, 42); }, all, anyExercise);

    // lookbacks
    const auto floating = ext::make_shared<FloatingTypePayoff>(Option::Call);
    const ContinuousFixedLookbackOption fixedLookback(100.0, call, european);
    const ContinuousPartialFixedLookbackOption partialFixedLookback(today + 100, call, european);
    const ContinuousFloatingLookbackOption floatingLookback(100.0, floating, european);
    const ContinuousPartialFloatingLookbackOption partialFloatingLookback(100.0, 1.0, today + 100, floating, european);
    test("AnalyticContinuousFixedLookbackEngine", fixedLookback,
         [&] { return new AnalyticContinuousFixedLookbackEngine(process); }, all, anyExercise);
    test("AnalyticContinuousPartialFixedLookbackEngine", partialFixedLookback,
         [&] { return new AnalyticContinuousPartialFixedLookbackEngine(process); }, all, anyExercise);
    test("AnalyticContinuousFloatingLookbackEngine", floatingLookback,
         [&] { return new AnalyticContinuousFloatingLookbackEngine(process); }, all, anyExercise);
    test("AnalyticContinuousPartialFloatingLookbackEngine", partialFloatingLookback,
         [&] { return new AnalyticContinuousPartialFloatingLookbackEngine(process); }, all, anyExercise);
    test("MCContinuousFixedLookbackEngine", fixedLookback,
         [&] {
             return new MCLookbackEngine<ContinuousFixedLookbackOption>(process, 5, none, false, false, 63, noTolerance,
                                                                        none, 42);
         },
         all, anyExercise);
    test("MCContinuousPartialFixedLookbackEngine", partialFixedLookback,
         [&] {
             return new MCLookbackEngine<ContinuousPartialFixedLookbackOption>(process, 5, none, false, false, 63,
                                                                               noTolerance, none, 42);
         },
         all, anyExercise);
    test("MCContinuousFloatingLookbackEngine", floatingLookback,
         [&] {
             return new MCLookbackEngine<ContinuousFloatingLookbackOption>(process, 5, none, false, false, 63,
                                                                           noTolerance, none, 42);
         },
         all, anyExercise);
    test("MCContinuousPartialFloatingLookbackEngine", partialFloatingLookback,
         [&] {
             return new MCLookbackEngine<ContinuousPartialFloatingLookbackOption>(process, 5, none, false, false, 63,
                                                                                  noTolerance, none, 42);
         },
         all, anyExercise);

    // Asian options
    const ContinuousAveragingAsianOption continuousAsian(Average::Geometric, today, call, european);
    const ContinuousAveragingAsianOption arithmeticAsian(Average::Arithmetic, today, call, european);
    const std::vector<Date> fixings = {today + 90, today + 180, expiry};
    const DiscreteAveragingAsianOption geometric(Average::Geometric, 1.0, 0, fixings, call, european);
    const DiscreteAveragingAsianOption arithmetic(Average::Arithmetic, 0.0, 0, fixings, call, european);
    test("AnalyticContinuousGeometricAveragePriceAsianEngine", continuousAsian,
         [&] { return new AnalyticContinuousGeometricAveragePriceAsianEngine(process); }, all, anyExercise);
    test("AnalyticContinuousGeometricAveragePriceAsianHestonEngine", continuousAsian,
         [&] { return new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(hestonProcess); }, all, anyExercise);
    test("ContinuousArithmeticAsianLevyEngine", arithmeticAsian,
         [&] { return new ContinuousArithmeticAsianLevyEngine(process, spot); }, all, anyExercise);
    test("ContinuousArithmeticAsianVecerEngine", arithmeticAsian,
         [&] { return new ContinuousArithmeticAsianVecerEngine(process, spot, today, 10, 20); }, all, anyExercise);
    test("AnalyticDiscreteGeometricAveragePriceAsianEngine", geometric,
         [&] { return new AnalyticDiscreteGeometricAveragePriceAsianEngine(process); }, all, anyExercise);
    test("AnalyticDiscreteGeometricAverageStrikeAsianEngine", geometric,
         [&] { return new AnalyticDiscreteGeometricAverageStrikeAsianEngine(process); }, all, anyExercise);
    test("AnalyticDiscreteGeometricAveragePriceAsianHestonEngine", geometric,
         [&] { return new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(hestonProcess); }, all, anyExercise);
    test("ChoiAsianEngine", arithmetic, [&] { return new ChoiAsianEngine(process); }, all, anyExercise);
    test("TurnbullWakemanAsianEngine", arithmetic, [&] { return new TurnbullWakemanAsianEngine(process); }, all,
         anyExercise);
    test("FdBlackScholesAsianEngine", arithmetic, [&] { return new FdBlackScholesAsianEngine(process, 10, 20, 8); },
         all, anyExercise);
    test("MCDiscreteArithmeticAPEngine", arithmetic,
         [&] { return new MCDiscreteArithmeticAPEngine<>(process, false, false, true, 63, noTolerance, none, 42); },
         all, anyExercise);
    test("MCDiscreteArithmeticASEngine", arithmetic,
         [&] { return new MCDiscreteArithmeticASEngine<>(process, false, false, 63, noTolerance, none, 42); }, all,
         anyExercise);
    test("MCDiscreteGeometricAPEngine", geometric,
         [&] { return new MCDiscreteGeometricAPEngine<>(process, false, false, 63, noTolerance, none, 42); }, all,
         anyExercise);
    test("MCDiscreteArithmeticAPHestonEngine", arithmetic,
         [&] {
             return new MCDiscreteArithmeticAPHestonEngine<>(hestonProcess, false, 63, noTolerance, none, 42, 5, none,
                                                             true);
         },
         all, anyExercise);
    test("MCDiscreteGeometricAPHestonEngine", geometric,
         [&] { return new MCDiscreteGeometricAPHestonEngine<>(hestonProcess, false, 63, noTolerance, none, 42, 5); },
         all, anyExercise);

    // forward start
    const ForwardVanillaOption forward(1.1, today + 100, call, european);
    test("ForwardVanillaEngine", forward,
         [&] { return new ForwardVanillaEngine<AnalyticEuropeanEngine>(process); }, all, anyExercise);
    test("ForwardPerformanceVanillaEngine", forward,
         [&] { return new ForwardPerformanceVanillaEngine<AnalyticEuropeanEngine>(process); }, all, anyExercise);
    test("MCForwardEuropeanBSEngine", forward,
         [&] { return new MCForwardEuropeanBSEngine<>(process, 5, none, false, false, 63, noTolerance, none, 42); },
         all, anyExercise);
    for (const bool control : {false, true})
        test(control ? "MCForwardEuropeanHestonEngine, control variate" : "MCForwardEuropeanHestonEngine", forward,
             [&] {
                 return new MCForwardEuropeanHestonEngine<>(hestonProcess, 5, none, false, 63, noTolerance, none, 42,
                                                            control);
             },
             all, anyExercise);
    test("AnalyticHestonForwardEuropeanEngine", forward,
         [&] { return new AnalyticHestonForwardEuropeanEngine(hestonProcess, 32); }, all, anyExercise);

    // exotic
    test("AnalyticHolderExtensibleOptionEngine",
         HolderExtensibleOption(Option::Call, 1.0, today + 500, 105.0, call, european),
         [&] { return new AnalyticHolderExtensibleOptionEngine(process); }, all, anyExercise);
    test("AnalyticWriterExtensibleOptionEngine",
         WriterExtensibleOption(call, european, call, ext::make_shared<EuropeanExercise>(today + 500)),
         [&] { return new AnalyticWriterExtensibleOptionEngine(process); }, all, anyExercise);
    test("AnalyticSimpleChooserEngine", SimpleChooserOption(today + 100, 100.0, european),
         [&] { return new AnalyticSimpleChooserEngine(process); }, all, anyExercise);
    test("AnalyticTwoAssetCorrelationEngine", TwoAssetCorrelationOption(Option::Call, 100.0, 90.0, european),
         [&] { return new AnalyticTwoAssetCorrelationEngine(process, process, half); }, all, anyExercise);
    test("AnalyticCompoundOptionEngine",
         CompoundOption(ext::make_shared<PlainVanillaPayoff>(Option::Call, 5.0), european, call,
                        ext::make_shared<EuropeanExercise>(today + 500)),
         [&] { return new AnalyticCompoundOptionEngine(process); }, all, anyExercise);

    // power, gas and storage
    const auto logPrice =
        ext::make_shared<ExtendedOrnsteinUhlenbeckProcess>(1.0, 0.2, 3.0, [](Time) { return 3.0; });
    const auto power = ext::make_shared<ExtOUWithJumpsProcess>(logPrice, 0.0, 5.0, 4.0, 5.0);
    const auto powerAndGas = ext::make_shared<KlugeExtOUProcess>(0.3, power, logPrice);
    const auto swing = ext::make_shared<SwingExercise>(std::vector<Date>{today + 100, today + 200, expiry});
    Exercises withSwing = anyExercise;
    withSwing.emplace_back("swing", swing);
    test("FdKlugeExtOUSpreadEngine", basket,
         [&] { return new FdKlugeExtOUSpreadEngine(powerAndGas, rateCurve, 3, 8, 4, 6); }, baskets, anyExercise);
    test("FdExtOUJumpVanillaEngine", vanilla,
         [&] { return new FdExtOUJumpVanillaEngine(power, rateCurve, 3, 10, 5); }, all, anyExercise);
    test("FdSimpleKlugeExtOUVPPEngine", VanillaVPPOption(2.0, 1.0, 2.0, 2, 2, 0.5, 1.0, swing),
         [&] {
             return new FdSimpleKlugeExtOUVPPEngine(powerAndGas, rateCurve,
                                                    ext::shared_ptr<FdSimpleKlugeExtOUVPPEngine::Shape>(),
                                                    ext::shared_ptr<FdSimpleKlugeExtOUVPPEngine::Shape>(), 0.0, 2, 8, 4,
                                                    6);
         },
         {{"plain", call}, {"spread", spread}}, withSwing);

    out.write();
    return 0;
}
