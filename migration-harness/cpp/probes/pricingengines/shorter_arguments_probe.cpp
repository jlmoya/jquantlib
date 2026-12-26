// migration-harness/cpp/probes/pricingengines/shorter_arguments_probe.cpp
// Engines, instruments and formulas that are called with fewer arguments than they have.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/eonia.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/assetswap.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/instruments/bonds/floatingratebond.hpp>
#include <ql/instruments/creditdefaultswap.hpp>
#include <ql/instruments/doublebarrieroption.hpp>
#include <ql/instruments/floatfloatswap.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/instruments/nonstandardswap.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/zerocouponswap.hpp>
#include <ql/models/equity/batesmodel.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/twofactormodels/g2.hpp>
#include <ql/pricingengines/asian/choiasianengine.hpp>
#include <ql/pricingengines/asian/fdblackscholesasianengine.hpp>
#include <ql/pricingengines/barrier/fdblackscholesbarrierengine.hpp>
#include <ql/pricingengines/barrier/fdblackscholesrebateengine.hpp>
#include <ql/pricingengines/barrier/fdhestonbarrierengine.hpp>
#include <ql/pricingengines/barrier/fdhestondoublebarrierengine.hpp>
#include <ql/pricingengines/barrier/fdhestonrebateengine.hpp>
#include <ql/pricingengines/basket/choibasketengine.hpp>
#include <ql/pricingengines/basket/fd2dblackscholesvanillaengine.hpp>
#include <ql/pricingengines/basket/fdndimblackscholesvanillaengine.hpp>
#include <ql/pricingengines/blackformula.hpp>
#include <ql/pricingengines/bond/bondfunctions.hpp>
#include <ql/pricingengines/bond/discountingbondengine.hpp>
#include <ql/pricingengines/credit/isdacdsengine.hpp>
#include <ql/pricingengines/credit/midpointcdsengine.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/pricingengines/swaption/blackswaptionengine.hpp>
#include <ql/pricingengines/swaption/fdg2swaptionengine.hpp>
#include <ql/pricingengines/swaption/fdhullwhiteswaptionengine.hpp>
#include <ql/pricingengines/vanilla/coshestonengine.hpp>
#include <ql/pricingengines/vanilla/fdbatesvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdblackscholesshoutengine.hpp>
#include <ql/pricingengines/vanilla/fdblackscholesvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdcevvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdcirvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdhestonhullwhitevanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdhestonvanillaengine.hpp>
#include <ql/pricingengines/vanilla/fdsabrvanillaengine.hpp>
#include <ql/processes/hullwhiteprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/weekendsonly.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/shorter_arguments", QL_VERSION, "shorter_arguments_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.05, dc));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.02, dc));
    const auto add = [&](const std::string& name, const json& value) { out.addCase(name, json::object(), value); };

    // --- options
    const auto process = [&](Real spot, Volatility vol) {
        return ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(spot)), q, r,
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), vol, dc)));
    };
    const auto bs = process(100.0, 0.25), other = process(95.0, 0.3);
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const auto heston = ext::make_shared<HestonModel>(
        ext::make_shared<HestonProcess>(r, q, spot, 0.06, 1.5, 0.05, 0.4, -0.6));
    const auto bates = ext::make_shared<BatesModel>(
        ext::make_shared<BatesProcess>(r, q, spot, 0.06, 1.5, 0.05, 0.4, -0.6, 0.2, -0.1, 0.1));
    const auto hullWhite = ext::make_shared<HullWhiteProcess>(r, 0.05, 0.01);
    const auto cir = ext::make_shared<CoxIngersollRossProcess>(0.3, 0.1, 0.05, 0.05);
    const auto payoff = ext::make_shared<PlainVanillaPayoff>(Option::Put, 105.0);
    const auto european = ext::make_shared<EuropeanExercise>(today + 365);
    const auto american = ext::make_shared<AmericanExercise>(today, today + 365);
    const DividendSchedule dividends = DividendVector({today + 100}, {3.0});
    const auto price = [&](const std::string& name, const ext::shared_ptr<Instrument>& i,
                           const ext::shared_ptr<PricingEngine>& engine) {
        i->setPricingEngine(engine);
        add(name, i->NPV());
    };
    const auto vanilla = ext::make_shared<VanillaOption>(payoff, european);
    const auto early = ext::make_shared<VanillaOption>(payoff, american);
    price("fd bs 2", early, ext::make_shared<FdBlackScholesVanillaEngine>(bs, 40));
    price("fd bs 4", early, ext::make_shared<FdBlackScholesVanillaEngine>(bs, 40, 60, 1));
    price("fd bs dividends 3", early, ext::make_shared<FdBlackScholesVanillaEngine>(bs, dividends, 40));
    price("fd heston 3", early, ext::make_shared<FdHestonVanillaEngine>(heston, 20, 40));
    price("fd heston dividends 4", early, ext::make_shared<FdHestonVanillaEngine>(heston, dividends, 20, 40));
    price("fd bates 3", vanilla, ext::make_shared<FdBatesVanillaEngine>(bates, 20, 40));
    price("fd heston hw 6", vanilla,
          ext::make_shared<FdHestonHullWhiteVanillaEngine>(heston, hullWhite, 0.2, 10, 20, 10));
    price("fd cir 7", vanilla, ext::make_shared<FdCIRVanillaEngine>(cir, bs, 10, 30, 10, 0, 0.2));
    price("fd shout 2", early, ext::make_shared<FdBlackScholesShoutEngine>(bs, 40));
    price("cos 2", vanilla, ext::make_shared<COSHestonEngine>(heston, 12.0));
    const auto forward = ext::make_shared<VanillaOption>(ext::make_shared<PlainVanillaPayoff>(Option::Call, 1.05),
                                                         european);
    price("fd cev 5", forward, ext::make_shared<FdCEVVanillaEngine>(1.0, 0.3, 0.7, r, 30));
    price("fd sabr 7", forward, ext::make_shared<FdSabrVanillaEngine>(1.0, 0.3, 0.7, 0.4, -0.3, r, 5));

    const auto barrier = ext::make_shared<BarrierOption>(Barrier::DownOut, 80.0, 2.0, payoff, european);
    price("fd barrier 2", barrier, ext::make_shared<FdBlackScholesBarrierEngine>(bs, 40));
    price("fd barrier dividends 3", barrier, ext::make_shared<FdBlackScholesBarrierEngine>(bs, dividends, 40));
    price("fd rebate 3", barrier, ext::make_shared<FdBlackScholesRebateEngine>(bs, 40, 60));
    price("fd heston barrier 3", barrier, ext::make_shared<FdHestonBarrierEngine>(heston, 20, 40));
    price("fd heston rebate 3", barrier, ext::make_shared<FdHestonRebateEngine>(heston, 20, 40));
    price("fd heston double barrier 3",
          ext::make_shared<DoubleBarrierOption>(DoubleBarrier::KnockOut, 70.0, 140.0, 0.0, payoff, european),
          ext::make_shared<FdHestonDoubleBarrierEngine>(heston, 20, 40));

    const std::vector<Date> dates = {today + 90, today + 180, today + 270, today + 365};
    const auto asian = ext::make_shared<DiscreteAveragingAsianOption>(Average::Arithmetic, 0.0, 0, dates, payoff,
                                                                      european);
    price("choi asian 2", asian, ext::make_shared<ChoiAsianEngine>(bs, 10.0));
    price("fd asian 3", asian, ext::make_shared<FdBlackScholesAsianEngine>(bs, 20, 40));
    const auto basket = ext::make_shared<BasketOption>(
        ext::make_shared<AverageBasketPayoff>(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0), 2),
        european);
    Matrix rho(2, 2, 1.0);
    rho[0][1] = rho[1][0] = 0.4;
    const std::vector<ext::shared_ptr<GeneralizedBlackScholesProcess>> both = {bs, other};
    price("choi basket 2", basket, ext::make_shared<ChoiBasketEngine>(both, rho));
    price("fd 2d 5", basket, ext::make_shared<Fd2dBlackScholesVanillaEngine>(bs, other, 0.4, 20, 20));
    price("fd n-dim 3", basket, ext::make_shared<FdndimBlackScholesVanillaEngine>(both, rho, 20));

    // --- swaps and swaptions
    const auto euribor = ext::make_shared<Euribor6M>(r);
    const auto eonia = ext::make_shared<Eonia>(r);
    const DayCounter thirty = Thirty360(Thirty360::BondBasis);
    const Date start(20, October, 2015), end(20, October, 2019);
    const Schedule annual(start, end, 1 * Years, TARGET(), ModifiedFollowing, ModifiedFollowing,
                          DateGeneration::Backward, false);
    const Schedule semi(start, end, 6 * Months, TARGET(), ModifiedFollowing, ModifiedFollowing,
                        DateGeneration::Backward, false);
    const auto discounting = ext::make_shared<DiscountingSwapEngine>(q);
    const ext::shared_ptr<VanillaSwap> underlying = MakeVanillaSwap(4 * Years, euribor, 0.05).withEffectiveDate(start);
    const auto swaption = ext::make_shared<Swaption>(underlying, ext::make_shared<EuropeanExercise>(today + 30));
    price("fd g2 2", swaption, ext::make_shared<FdG2SwaptionEngine>(ext::make_shared<G2>(r), 10));
    price("fd hull-white 2", swaption, ext::make_shared<FdHullWhiteSwaptionEngine>(ext::make_shared<HullWhite>(r), 20));
    price("black swaption 3", swaption, ext::make_shared<BlackSwaptionEngine>(r, 0.2, Actual360()));
    price("discounting swap 3", underlying,
          ext::make_shared<DiscountingSwapEngine>(q, ext::nullopt, Date(18, September, 2015)));

    price("ois 8", ext::make_shared<OvernightIndexedSwap>(Swap::Payer, 100.0, annual, 0.04, Actual360(), eonia, 0.001, 2),
          discounting);
    price("ois 11", ext::make_shared<OvernightIndexedSwap>(Swap::Payer, 100.0, annual, 0.04, Actual360(), eonia, 0.001,
                                                           2, Following, TARGET(), true),
          discounting);
    price("float-float 9", ext::make_shared<FloatFloatSwap>(Swap::Payer, 100.0, 90.0, semi, euribor, Actual360(),
                                                            semi, euribor, thirty),
          discounting);
    const std::vector<Real> notional4(4, 100.0), notional8(8, 90.0);
    price("nonstandard 12",
          ext::make_shared<NonstandardSwap>(Swap::Payer, notional4, notional8, annual, std::vector<Real>(4, 0.04),
                                            thirty, semi, euribor, 1.0, 0.002, Actual360(), true),
          discounting);
    price("zero-coupon 7", ext::make_shared<ZeroCouponSwap>(Swap::Payer, 100.0, start, end, 20.0, euribor, TARGET()),
          discounting);
    price("zero-coupon 8",
          ext::make_shared<ZeroCouponSwap>(Swap::Payer, 100.0, start, end, 0.05, thirty, euribor, TARGET()),
          discounting);

    // --- credit
    const Handle<DefaultProbabilityTermStructure> credit(ext::make_shared<FlatHazardRate>(today, 0.02, dc));
    const Schedule quarterly(Date(20, September, 2015), Date(20, December, 2020), 3 * Months, WeekendsOnly(),
                             Following, Unadjusted, DateGeneration::CDS, false);
    price("cds 7", ext::make_shared<CreditDefaultSwap>(Protection::Buyer, 100.0, 0.01, quarterly, Following,
                                                       Actual360(), false),
          ext::make_shared<MidPointCdsEngine>(credit, 0.4, r));
    const auto upfront = ext::make_shared<CreditDefaultSwap>(Protection::Buyer, 100.0, 0.03, 0.01, quarterly, Following,
                                                             Actual360());
    price("cds upfront 7", upfront, ext::make_shared<MidPointCdsEngine>(credit, 0.4, r));
    price("isda 4", upfront, ext::make_shared<IsdaCdsEngine>(credit, 0.4, r, false));
    add("implied hazard rate 4", upfront->impliedHazardRate(1.0, r, dc, 0.3));

    // --- bonds
    const auto bond = ext::make_shared<FixedRateBond>(3, 100.0, semi, std::vector<Rate>{0.04}, thirty,
                                                      ModifiedFollowing, 101.0, start, TARGET());
    price("fixed-rate bond 9", bond, ext::make_shared<DiscountingBondEngine>(r));
    const auto floater = ext::make_shared<FloatingRateBond>(3, 100.0, semi, euribor, Actual360(), Following, 3,
                                                            std::vector<Real>{1.1}, std::vector<Spread>{0.002});
    price("floater 9", floater, ext::make_shared<DiscountingBondEngine>(r));
    Settings::instance().evaluationDate() = Date(14, March, 2016);
    const Bond::Price clean(98.0, Bond::Price::Clean);
    const Compounding comp = Compounded;
    const Frequency freq = Semiannual;
    add("bond functions",
        json::array({BondFunctions::previousCashFlow(*bond) == bond->cashflows().rend() ? 0.0 : 1.0,
                     Real(BondFunctions::nextCashFlow(*bond) - bond->cashflows().begin()),
                     BondFunctions::nextCashFlowAmount(*bond), BondFunctions::accrualPeriod(*bond),
                     Real(BondFunctions::accrualDays(*bond)), BondFunctions::accruedPeriod(*bond),
                     Real(BondFunctions::accruedDays(*bond)),
                     BondFunctions::dirtyPrice(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::cleanPrice(*bond, *r, 0.01, comp, freq),
                     BondFunctions::dirtyPrice(*bond, *r, 0.01, comp, freq),
                     BondFunctions::bps(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::yield(*bond, clean, thirty, comp, freq, Date(), 1e-12),
                     BondFunctions::duration(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::duration(*bond, 0.045, thirty, comp, freq, Duration::Macaulay),
                     BondFunctions::convexity(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::basisPointValue(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::yieldValueBasisPoint(*bond, 0.045, thirty, comp, freq),
                     BondFunctions::zSpread(*bond, clean, *r, comp, freq),
                     bond->yield(clean, thirty, comp, freq), bond->yield(clean, thirty, comp, freq, Date(), 1e-12)}));
    add("bond dates",
        json::array({BondFunctions::nextCashFlowDate(*bond).serialNumber(),
                     BondFunctions::accrualStartDate(*bond).serialNumber(),
                     BondFunctions::accrualEndDate(*bond).serialNumber(),
                     BondFunctions::referencePeriodStart(*bond).serialNumber(),
                     BondFunctions::referencePeriodEnd(*bond).serialNumber()}));
    Settings::instance().evaluationDate() = today;

    // --- formulas
    const Real k = 0.045, f = 0.05, sd = 0.3, df = 0.9;
    const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, k);
    const Real value = blackFormula(Option::Call, k, f, sd), atm = blackFormula(Option::Call, f, f, sd);
    add("black formulas",
        json::array({blackFormulaForwardDerivative(Option::Call, k, f, sd),
                     blackFormulaForwardDerivative(Option::Call, k, f, sd, df),
                     blackFormulaForwardDerivative(call, f, sd), blackFormulaForwardDerivative(call, f, sd, df),
                     blackFormulaImpliedStdDevChambers(Option::Call, k, f, value, atm),
                     blackFormulaImpliedStdDevChambers(Option::Call, k, f, df * value, df * atm, df),
                     blackFormulaImpliedStdDevChambers(call, f, value, atm),
                     blackFormulaImpliedStdDevChambers(call, f, df * value, df * atm, df),
                     blackFormulaImpliedStdDevApproximationRS(Option::Call, k, f, value),
                     blackFormulaImpliedStdDevApproximationRS(Option::Call, k, f, df * value, df),
                     blackFormulaImpliedStdDevApproximationRS(call, f, value),
                     blackFormulaImpliedStdDevApproximationRS(call, f, df * value, df),
                     blackFormulaImpliedStdDevLiRS(Option::Call, k, f, value, 1.0, 0.0, 0.25),
                     blackFormulaImpliedStdDevLiRS(call, f, value), blackFormulaImpliedStdDevLiRS(call, f, df * value, df),
                     blackFormulaImpliedStdDevLiRS(call, f, value, 1.0, 0.0, 0.25),
                     blackFormulaCashItmProbability(call, f, sd), blackFormulaAssetItmProbability(call, f, sd),
                     blackFormulaVolDerivative(k, f, sd, 2.0, df), blackFormulaStdDevSecondDerivative(call, f, sd),
                     blackFormulaStdDevSecondDerivative(call, f, sd, df),
                     bachelierBlackFormulaForwardDerivative(Option::Call, k, f, 0.01),
                     bachelierBlackFormulaForwardDerivative(call, f, 0.01),
                     bachelierBlackFormulaStdDevDerivative(k, f, 0.01),
                     bachelierBlackFormulaStdDevDerivative(call, f, 0.01)}));
    out.write();
    return 0;
}
