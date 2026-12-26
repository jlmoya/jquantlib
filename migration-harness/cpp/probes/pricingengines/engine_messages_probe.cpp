// migration-harness/cpp/probes/pricingengines/engine_messages_probe.cpp
// What the pricing engines, their builders and the Black formulas refuse, and in which words.

#include <ql/version.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/currencies/america.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/instruments/complexchooseroption.hpp>
#include <ql/instruments/constnotionalcrosscurrencyswap.hpp>
#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/instruments/europeanoption.hpp>
#include <ql/instruments/forwardvanillaoption.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/makecms.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/instruments/simplechooseroption.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/varianceswap.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/pricingengines/americanpayoffathit.hpp>
#include <ql/pricingengines/asian/analytic_cont_geom_av_price.hpp>
#include <ql/pricingengines/asian/analytic_discr_geom_av_price.hpp>
#include <ql/pricingengines/barrier/analyticbarrierengine.hpp>
#include <ql/pricingengines/bacheliercalculator.hpp>
#include <ql/pricingengines/barrier/binomialbarrierengine.hpp>
#include <ql/pricingengines/barrier/discretizedbarrieroption.hpp>
#include <ql/pricingengines/barrier/mcbarrierengine.hpp>
#include <ql/pricingengines/basket/fdndimblackscholesvanillaengine.hpp>
#include <ql/pricingengines/basket/mcamericanbasketengine.hpp>
#include <ql/pricingengines/basket/mceuropeanbasketengine.hpp>
#include <ql/pricingengines/basket/stulzengine.hpp>
#include <ql/pricingengines/blackcalculator.hpp>
#include <ql/pricingengines/blackformula.hpp>
#include <ql/pricingengines/blackscholescalculator.hpp>
#include <ql/pricingengines/bond/bondfunctions.hpp>
#include <ql/pricingengines/capfloor/analyticcapfloorengine.hpp>
#include <ql/pricingengines/capfloor/bacheliercapfloorengine.hpp>
#include <ql/pricingengines/capfloor/blackcapfloorengine.hpp>
#include <ql/pricingengines/capfloor/mchullwhiteengine.hpp>
#include <ql/pricingengines/capfloor/treecapfloorengine.hpp>
#include <ql/pricingengines/cliquet/mcperformanceengine.hpp>
#include <ql/pricingengines/exotic/analyticcomplexchooserengine.hpp>
#include <ql/pricingengines/exotic/analyticsimplechooserengine.hpp>
#include <ql/pricingengines/futures/discountingperpetualfuturesengine.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanbsengine.hpp>
#include <ql/pricingengines/forward/mcforwardeuropeanhestonengine.hpp>
#include <ql/pricingengines/forward/replicatingvarianceswapengine.hpp>
#include <ql/pricingengines/swap/discountingconstnotionalcrosscurrencyswapengine.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/pricingengines/vanilla/analytichestonengine.hpp>
#include <ql/pricingengines/vanilla/binomialengine.hpp>
#include <ql/pricingengines/vanilla/integralengine.hpp>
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
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include <limits>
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
    add("bachelier/less than the exercise value",
        [&] { return bachelierBlackFormulaImpliedVol(Option::Put, 0.05, 0.03, 2.0, 0.014, 0.8); });
    add("implied/price", [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, -0.0125); });
    add("implied/discount first", [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, -0.01, -1.0); });
    add("implied/negative guess",
        [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, 0.012, 1.0, 0.0, -0.1); });
    const Real nan = std::numeric_limits<Real>::quiet_NaN();
    add("implied/guess is not a number",
        [&] { return blackFormulaImpliedStdDev(Option::Call, 0.04, 0.05, 0.012, 1.0, 0.0, nan); });
    const Real itm = blackFormula(Option::Put, 0.04, 0.05, 0.25, 0.9, 0.01);
    add("implied/type, displaced", [&] { return blackFormulaImpliedStdDev(Option::Put, 0.04, 0.05, itm, 0.9, 0.01); });
    add("implied/type, guess",
        [&] { return blackFormulaImpliedStdDev(Option::Put, 0.04, 0.05, itm, 0.9, 0.01, 0.1); });
    add("implied/type, accuracy",
        [&] { return blackFormulaImpliedStdDev(Option::Put, 0.04, 0.05, itm, 0.9, 0.01, 0.1, 1.0e-3); });
    add("implied/type, iterations",
        [&] { return blackFormulaImpliedStdDev(Option::Put, 0.04, 0.05, itm, 0.9, 0.01, 0.1, 1.0e-3, 2); });
    add("implied/type, no guess", [&] {
        return blackFormulaImpliedStdDev(Option::Put, 0.04, 0.05, itm, 0.9, 0.01, Null<Real>(), 1.0e-3);
    });
    add("approximation/price", [&] { return blackFormulaImpliedStdDevApproximation(Option::Call, 0.04, 0.05, -0.5); });
    add("chambers/atm price",
        [&] { return blackFormulaImpliedStdDevChambers(Option::Call, 0.04, 0.05, 0.012, -0.5); });
    add("rs/price", [&] { return blackFormulaImpliedStdDevApproximationRS(Option::Call, 0.04, 0.05, -0.5); });
    add("rs/strike", [&] { return blackFormulaImpliedStdDevApproximationRS(Option::Call, -0.04, 0.05, 0.5, 1.0, 0.01); });
    add("lirs/guess is not a number",
        [&] { return blackFormulaImpliedStdDevLiRS(Option::Call, 0.04, 0.05, 0.012, 1.0, 0.0, nan); });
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

    add("black scholes calculator/spot", [&] {
        return BlackScholesCalculator(Option::Call, 100.0, -5.5, 0.9, 0.2, 0.95).value();
    });
    add("black scholes calculator/no spot", [&] {
        return BlackScholesCalculator(Option::Call, 100.0, 0.0, 0.9, 0.2, 0.95).value();
    });
    add("black scholes calculator/growth", [&] {
        return BlackScholesCalculator(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0), 100.0, 0.0, 0.2, 0.95)
            .value();
    });

    const auto calculator = [](Real forward, Real stdDev, Real discount) {
        return BlackCalculator(Option::Call, 100.0, forward, stdDev, discount);
    };
    add("black calculator/forward", [&] { return calculator(-5.5, 0.2, 0.9).value(); });
    add("black calculator/stdDev", [&] { return calculator(100.0, -0.25, 0.9).value(); });
    add("black calculator/discount", [&] { return calculator(100.0, 0.2, 0.0).value(); });
    add("black calculator/delta", [&] { return calculator(100.0, 0.2, 0.9).delta(-1.5); });
    add("black calculator/gamma", [&] { return calculator(100.0, 0.2, 0.9).gamma(0.0); });
    add("black calculator/vega", [&] { return calculator(100.0, 0.2, 0.9).vega(-1.5); });
    add("black calculator/rho", [&] { return calculator(100.0, 0.2, 0.9).rho(-1.5); });
    add("black calculator/theta", [&] { return calculator(100.0, 0.2, 0.9).theta(-1.0, 1.0); });
    add("american payoff/variance", [&] {
        return AmericanPayoffAtHit(100.0, 0.9, 0.95, -0.1,
                                   ext::make_shared<CashOrNothingPayoff>(Option::Call, 110.0, 1.0))
            .value();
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
    const auto running = [&](Average::Type type, Real accumulator) {
        DiscreteAveragingAsianOption option(type, accumulator, 1, {today + 100, today + 200}, payoff, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticDiscreteGeometricAveragePriceAsianEngine>(process));
        return option.NPV();
    };
    add("asian/running sum", [&] { return running(Average::Arithmetic, -2.5); });
    add("asian/running product", [&] { return running(Average::Geometric, 0.0); });
    add("asian/no running product", [&] { return running(Average::Geometric, Null<Real>()); });
    add("option/no payoff", [&] {
        EuropeanOption option({}, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticEuropeanEngine>(process));
        return option.NPV();
    });
    add("chooser/no date", [&] {
        SimpleChooserOption option(Date(), 100.0, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticSimpleChooserEngine>(process));
        return option.NPV();
    });
    const auto chooser = [&](const DayCounter& ofDividend, const DayCounter& ofVolatility) {
        SimpleChooserOption option(today + 100, 100.0, exercise);
        option.setPricingEngine(
            ext::make_shared<AnalyticSimpleChooserEngine>(ext::make_shared<BlackScholesMertonProcess>(
                spot, Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.01, ofDividend)), rate,
                Handle<BlackVolTermStructure>(
                    ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.2, ofVolatility)))));
        return option.NPV();
    };
    add("chooser/day counter of the dividend", [&] { return chooser(Actual360(), dc); });
    add("chooser/day counter of the volatility", [&] { return chooser(dc, Actual360()); });
    const Handle<YieldTermStructure> noCurve;
    const auto perpetual = [&](PerpetualFutures::PayoffType type, const Handle<YieldTermStructure>& domestic,
                               const Handle<YieldTermStructure>& foreign, const Handle<Quote>& asset, Real fundingRate,
                               DiscountingPerpetualFuturesEngine::InterpolationType interpolation) {
        PerpetualFutures futures(type);
        futures.setPricingEngine(ext::make_shared<DiscountingPerpetualFuturesEngine>(
            domestic, foreign, asset, std::vector<Time>{0.0, 1.0}, std::vector<Rate>{0.001, fundingRate},
            std::vector<Spread>{0.0, 0.0}, interpolation, 1.0));
        return futures.NPV();
    };
    const auto flat = DiscountingPerpetualFuturesEngine::PiecewiseConstant;
    const auto linear = PerpetualFutures::Linear;
    add("perpetual/quanto", [&] { return perpetual(PerpetualFutures::Quanto, rate, dividend, spot, 0.001, flat); });
    add("perpetual/no domestic curve", [&] { return perpetual(linear, noCurve, dividend, spot, 0.001, flat); });
    add("perpetual/no foreign curve", [&] { return perpetual(linear, rate, noCurve, spot, 0.001, flat); });
    add("perpetual/no asset", [&] { return perpetual(linear, rate, dividend, Handle<Quote>(), 0.001, flat); });
    add("perpetual/negative funding rate", [&] { return perpetual(linear, rate, dividend, spot, -0.001, flat); });
    add("perpetual/no interpolation", [&] {
        return perpetual(linear, rate, dividend, spot, 0.001,
                         DiscountingPerpetualFuturesEngine::InterpolationType(-1));
    });
    add("perpetual/no payoff type", [&] {
        PerpetualFutures::arguments().validate();
        return 0.0;
    });
    add("perpetual/no funding type", [&] {
        PerpetualFutures::arguments arguments;
        arguments.payoffType = linear;
        arguments.validate();
        return 0.0;
    });
    const auto nodes = [&](Size times, Size rates, Size differences) {
        DiscountingPerpetualFuturesEngine(rate, dividend, spot, std::vector<Time>(times), std::vector<Rate>(rates),
                                          std::vector<Spread>(differences));
        return 0.0;
    };
    add("perpetual/no times", [&] { return nodes(0, 1, 1); });
    add("perpetual/no rates", [&] { return nodes(1, 0, 1); });
    add("perpetual/no differences", [&] { return nodes(1, 1, 0); });
    add("perpetual/more rates", [&] { return nodes(1, 2, 1); });
    add("perpetual/more differences", [&] { return nodes(1, 1, 2); });
    add("complex chooser/no date", [&] {
        ComplexChooserOption option(Date(), 100.0, 90.0, exercise, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticComplexChooserEngine>(process));
        return option.NPV();
    });
    add("basket/spread of three", [&] { return SpreadBasketPayoff(payoff)(Array(3, 110.0)); });
    add("basket/more assets than weights", [&] {
        return AverageBasketPayoff(payoff, Array(2, 0.5))(Array{90.0, 130.0, 500.0});
    });

    // a cap on a model, with a payment on the reference date
    const auto index = ext::make_shared<Euribor6M>(rate);
    index->addFixing(Date(12, March, 2015), 0.05);
    index->addFixing(Date(14, September, 2015), 0.04);
    const Schedule schedule({Date(16, March, 2015), today, Date(16, March, 2016), Date(16, September, 2016)});
    const Leg leg = IborLeg(schedule, index).withNotionals(1000.0).withPaymentAdjustment(Unadjusted);
    const auto modelCap = [&](const ext::shared_ptr<PricingEngine>& engine) {
        Cap cap(leg, {0.02});
        cap.setPricingEngine(engine);
        return cap.NPV();
    };
    const auto analytic = ext::make_shared<AnalyticCapFloorEngine>(ext::make_shared<HullWhite>(rate));
    for (int k = 0; k < 6; ++k) {
        Settings::instance().includeReferenceDateEvents() = k % 2 == 1;
        Settings::instance().includeTodaysCashFlows() =
            k < 2 ? ext::optional<bool>() : ext::optional<bool>(k < 4);
        add("cap/payment today " + std::to_string(k), [&] { return modelCap(analytic); });
    }
    Settings::instance().includeReferenceDateEvents() = false;
    Settings::instance().includeTodaysCashFlows() = ext::nullopt;
    const auto vasicek = ext::make_shared<Vasicek>(0.03);
    add("cap/analytic without curve",
        [&] { return modelCap(ext::make_shared<AnalyticCapFloorEngine>(vasicek)); });
    add("cap/tree without curve", [&] { return modelCap(ext::make_shared<TreeCapFloorEngine>(vasicek, 10)); });
    add("cap/analytic with curve",
        [&] { return modelCap(ext::make_shared<AnalyticCapFloorEngine>(vasicek, rate)); });
    add("cap/no volatility", [&] {
        return modelCap(ext::make_shared<BlackCapFloorEngine>(rate, std::numeric_limits<Real>::quiet_NaN()));
    });
    add("cap/no normal volatility", [&] {
        return modelCap(ext::make_shared<BachelierCapFloorEngine>(rate, std::numeric_limits<Real>::quiet_NaN()));
    });
    add("swaption/jamshidian without curve", [&] {
        const ext::shared_ptr<VanillaSwap> swap =
            MakeVanillaSwap(5 * Years, index, 0.03).withEffectiveDate(today + 367);
        Swaption swaption(swap, ext::make_shared<EuropeanExercise>(today + 365));
        swaption.setPricingEngine(ext::make_shared<JamshidianSwaptionEngine>(vasicek));
        return swaption.NPV();
    });

    const auto twoCurrencies = [&](const Handle<YieldTermStructure>& usd, const Handle<YieldTermStructure>& eur,
                                   const Handle<Quote>& fx, const Date& settlement, const Date& npv,
                                   const Date& fxSettlement, const Currency& second) {
        const Leg first(1, ext::make_shared<SimpleCashFlow>(100.0, today + 300));
        const Leg other(1, ext::make_shared<SimpleCashFlow>(90.0, today + 300));
        ConstNotionalCrossCurrencySwap swap(first, USDCurrency(), other, second);
        swap.setPricingEngine(ext::make_shared<DiscountingConstNotionalCrossCurrencySwapEngine>(
            USDCurrency(), usd, EURCurrency(), eur, fx, false, settlement, npv, fxSettlement));
        return swap.NPV();
    };
    const Handle<YieldTermStructure> later(ext::make_shared<FlatForward>(today + 1, 0.01, dc));
    const Handle<YieldTermStructure> none;
    const Date open;
    add("currencies/value", [&] { return twoCurrencies(rate, dividend, spot, open, open, today + 5, EURCurrency()); });
    add("currencies/no curve", [&] { return twoCurrencies(rate, none, spot, open, open, open, EURCurrency()); });
    add("currencies/no quote",
        [&] { return twoCurrencies(rate, dividend, Handle<Quote>(), open, open, open, EURCurrency()); });
    add("currencies/reference dates",
        [&] { return twoCurrencies(rate, later, spot, open, open, open, EURCurrency()); });
    add("currencies/settlement",
        [&] { return twoCurrencies(rate, dividend, spot, today - 1, open, open, EURCurrency()); });
    add("currencies/npv date",
        [&] { return twoCurrencies(rate, dividend, spot, open, today - 2, open, EURCurrency()); });
    add("currencies/fx settlement",
        [&] { return twoCurrencies(rate, dividend, spot, open, open, today - 3, EURCurrency()); });
    add("currencies/other currency",
        [&] { return twoCurrencies(rate, dividend, spot, open, open, open, GBPCurrency()); });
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

    // trees with a volatility that is too low for the drift
    const auto still = ext::make_shared<BlackScholesMertonProcess>(
        spot, dividend, rate,
        Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.001, dc)));
    add("tree/vanilla",
        [&] { return simulate(ext::make_shared<BinomialVanillaEngine<CoxRossRubinstein> >(still, 5)); });
    add("tree/barrier", [&] {
        BarrierOption option(Barrier::DownOut, 80.0, 0.0, payoff, exercise);
        option.setPricingEngine(
            ext::make_shared<BinomialBarrierEngine<CoxRossRubinstein, DiscretizedBarrierOption> >(still, 5));
        return option.NPV();
    });

    // wrong exercises and values that are not given
    const auto early = ext::make_shared<AmericanExercise>(today, today + 365);
    const auto american = [&](const ext::shared_ptr<PricingEngine>& engine) {
        VanillaOption option(payoff, early);
        option.setPricingEngine(engine);
        return option.NPV();
    };
    add("not given/exercise, analytic", [&] { return american(ext::make_shared<AnalyticEuropeanEngine>(process)); });
    add("not given/exercise, integral", [&] { return american(ext::make_shared<IntegralEngine>(process)); });
    const auto basket = [&](const ext::shared_ptr<BasketPayoff>& basketPayoff,
                            const ext::shared_ptr<Exercise>& basketExercise) {
        BasketOption option(basketPayoff, basketExercise);
        option.setPricingEngine(ext::make_shared<StulzEngine>(process, process, 0.5));
        return option.NPV();
    };
    add("not given/exercise, stulz", [&] { return basket(ext::make_shared<MinBasketPayoff>(payoff), early); });
    add("not given/basket, stulz", [&] { return basket(ext::make_shared<SpreadBasketPayoff>(payoff), exercise); });
    const auto barrier = [&](Real level, Real rebate) {
        BarrierOption option(Barrier::DownOut, level, rebate, payoff, exercise);
        option.setPricingEngine(ext::make_shared<AnalyticBarrierEngine>(process));
        return option.NPV();
    };
    add("not given/barrier", [&] { return barrier(Null<Real>(), 0.0); });
    add("not given/rebate", [&] { return barrier(80.0, Null<Real>()); });
    const auto variance = [&](Real strike, Real notional, const Date& start, const Date& maturity) {
        VarianceSwap swap(Position::Long, strike, notional, start, maturity);
        swap.setPricingEngine(ext::make_shared<ReplicatingVarianceSwapEngine>(
            process, 5.0, std::vector<Real>{100.0, 105.0}, std::vector<Real>{95.0, 100.0}));
        return swap.NPV();
    };
    const Date nextYear = today + 365;
    add("not given/variance strike", [&] { return variance(Null<Real>(), 100.0, today, nextYear); });
    add("not given/variance strike zero", [&] { return variance(0.0, 100.0, today, nextYear); });
    add("not given/variance notional", [&] { return variance(0.04, Null<Real>(), today, nextYear); });
    add("not given/variance notional zero", [&] { return variance(0.04, 0.0, today, nextYear); });
    add("not given/variance start", [&] { return variance(0.04, 100.0, Date(), nextYear); });
    add("not given/heston strike", [&] {
        EuropeanOption option(ext::make_shared<PlainVanillaPayoff>(Option::Call, -1.0), exercise);
        option.setPricingEngine(MakeMCEuropeanHestonEngine<PseudoRandom>(
                                    ext::make_shared<HestonProcess>(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5))
                                    .withSteps(2)
                                    .withSamples(3));
        return option.NPV();
    });
    FixedRateBond bond(2, 100.0, Schedule(today, nextYear, 6 * Months, NullCalendar(), Unadjusted, Unadjusted,
                                          DateGeneration::Backward, false),
                       std::vector<Rate>(1, 0.04), dc);
    add("not given/bond price", [&] { return BondFunctions::dirtyPrice(bond, **rate, nextYear + 1); });
    add("not given/bond bps", [&] { return BondFunctions::bps(bond, **rate, nextYear + 1); });
    add("not given/bond amount", [&] { return Bond::Price().amount(); });
    add("not given/bond amount null", [&] { return Bond::Price(Null<Real>(), Bond::Price::Clean).amount(); });
    add("not given/cms spread", [&] {
        const ext::shared_ptr<Swap> swap =
            MakeCms(2 * Years, ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, rate, rate), Null<Spread>());
        return Real(swap->leg(0).size());
    });
    out.write();
    return 0;
}
