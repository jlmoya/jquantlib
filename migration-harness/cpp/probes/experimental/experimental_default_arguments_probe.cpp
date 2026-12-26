// What objects of the experimental classes give that are built with the default arguments of their constructors.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/exercise.hpp>
#include <ql/experimental/callablebonds/callablebond.hpp>
#include <ql/experimental/callablebonds/treecallablebondengine.hpp>
#include <ql/experimental/exoticoptions/continuousarithmeticasianvecerengine.hpp>
#include <ql/experimental/finitedifferences/fdornsteinuhlenbeckvanillaengine.hpp>
#include <ql/experimental/forward/analytichestonforwardeuropeanengine.hpp>
#include <ql/experimental/processes/vegastressedblackscholesprocess.hpp>
#include <ql/experimental/volatility/sviinterpolatedsmilesection.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/instruments/dividendschedule.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/vanilla/analytichestonengine.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <ql/time/schedule.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("experimental/experimental_default_arguments", QL_VERSION, "experimental_default_arguments_probe");

    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto curve = ext::make_shared<FlatForward>(today, 0.03, dc);
    const Handle<YieldTermStructure> rates(curve);

    {
        const Schedule schedule = MakeSchedule().from(today).to(today + 5 * Years).withCalendar(TARGET())
                                      .withFrequency(Semiannual).backwards();
        const auto model = ext::make_shared<HullWhite>(rates);
        const auto engine = ext::make_shared<TreeCallableFixedRateBondEngine>(model, 40);
        CallableFixedRateBond fixed(3, 100.0, schedule, {0.05}, Thirty360(Thirty360::BondBasis));
        fixed.setPricingEngine(engine);
        out.addCase("callable fixed-rate bond", json::object(), json(fixed.cleanPrice()));
        CallableZeroCouponBond zero(3, 100.0, TARGET(), today + 5 * Years, Thirty360(Thirty360::BondBasis));
        zero.setPricingEngine(ext::make_shared<TreeCallableZeroCouponBondEngine>(model, 40));
        out.addCase("callable zero-coupon bond", json::object(), json(zero.cleanPrice()));
    }
    {
        VanillaOption option(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0),
                             ext::make_shared<EuropeanExercise>(today + 1 * Years));
        const auto process = ext::make_shared<OrnsteinUhlenbeckProcess>(1.0, 20.0, 100.0, 105.0);
        option.setPricingEngine(ext::make_shared<FdOrnsteinUhlenbeckVanillaEngine>(process, curve));
        out.addCase("Ornstein-Uhlenbeck option", json::object(), json(option.NPV()));
        const DividendSchedule dividends = {ext::make_shared<FixedDividend>(4.0, today + 6 * Months)};
        option.setPricingEngine(ext::make_shared<FdOrnsteinUhlenbeckVanillaEngine>(process, curve, dividends));
        out.addCase("Ornstein-Uhlenbeck option, dividend", json::object(), json(option.NPV()));
        option.setPricingEngine(ext::make_shared<FdOrnsteinUhlenbeckVanillaEngine>(process, curve, dividends, 50, 60));
        out.addCase("Ornstein-Uhlenbeck option, dividend, grid", json::object(), json(option.NPV()));
    }
    {
        Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
        const auto process = ext::make_shared<HestonProcess>(rates, rates, spot, 0.09, 1.2, 0.08, 0.5, -0.5);
        const AnalyticHestonForwardEuropeanEngine engine(process);
        const auto vanillaEngine = engine.forwardChF(spot, 0.07);
        VanillaOption option(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0),
                             ext::make_shared<EuropeanExercise>(today + 1 * Years));
        option.setPricingEngine(vanillaEngine);
        out.addCase("engine of the forward Heston engine", json::object(),
                    json{{"NPV", option.NPV()}, {"evaluations", vanillaEngine->numberOfEvaluations()}});
    }
    {
        const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
        const Handle<BlackVolTermStructure> vol(ext::make_shared<BlackConstantVol>(today, TARGET(), 0.2, dc));
        json diffusions = json::array();
        for (Size n = 0; n < 6; ++n) {
            ext::shared_ptr<VegaStressedBlackScholesProcess> p;
            switch (n) {
              case 0: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol); break;
              case 1: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol, 0.5); break;
              case 2: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol, 0.5, 1.0); break;
              case 3: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol, 0.5, 1.0, 90.0); break;
              case 4: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol, 0.5, 1.0, 90.0, 110.0); break;
              default: p = ext::make_shared<VegaStressedBlackScholesProcess>(spot, rates, rates, vol, 0.5, 1.0, 90.0, 110.0, 0.1);
            }
            diffusions.push_back({p->getLowerTimeBorderForStressTest(), p->getUpperTimeBorderForStressTest(),
                                  p->getLowerAssetBorderForStressTest(), p->getUpperAssetBorderForStressTest(),
                                  p->getStressLevel(), p->diffusion(0.75, 100.0), p->diffusion(0.25, 100.0)});
        }
        out.addCase("vega stressed process", json::object(), diffusions);
    }
    {
        const std::vector<Rate> strikes = {80.0, 90.0, 100.0, 110.0, 120.0};
        const std::vector<Volatility> vols = {0.30, 0.26, 0.235, 0.225, 0.22};
        const SviInterpolatedSmileSection section(today + 1 * Years, 100.0, strikes, false, 0.235, vols, 0.02, 0.1, 0.2,
                                                  -0.3, 0.0, false, false, false, false, false);
        json volatilities = json::array();
        for (Real k = 75.0; k <= 125.0; k += 10.0) volatilities.push_back(section.volatility(k));
        out.addCase("SVI section", json::object(), volatilities);
    }

    out.write();
    return 0;
}
