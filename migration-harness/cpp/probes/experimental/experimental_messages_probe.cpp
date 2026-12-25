// migration-harness/cpp/probes/experimental/experimental_messages_probe.cpp
//
// What the classes of ql/experimental say when they refuse something.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/currencies/europe.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/basismodels/swaptioncfs.hpp>
#include <ql/experimental/callablebonds/callablebond.hpp>
#include <ql/experimental/callablebonds/callablebondvolstructure.hpp>
#include <ql/experimental/catbonds/catbond.hpp>
#include <ql/experimental/catbonds/catrisk.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/experimental/credit/cdsoption.hpp>
#include <ql/experimental/credit/gaussianlhplossmodel.hpp>
#include <ql/experimental/credit/nthtodefault.hpp>
#include <ql/experimental/credit/syntheticcdo.hpp>
#include <ql/experimental/exoticoptions/everestoption.hpp>
#include <ql/experimental/exoticoptions/himalayaoption.hpp>
#include <ql/experimental/exoticoptions/pagodaoption.hpp>
#include <ql/experimental/finitedifferences/fdklugeextouspreadengine.hpp>
#include <ql/experimental/finitedifferences/fdmvppstepconditionfactory.hpp>
#include <ql/experimental/finitedifferences/glued1dmesher.hpp>
#include <ql/experimental/finitedifferences/vanillavppoption.hpp>
#include <ql/experimental/math/gaussiannoncentralchisquaredpolynomial.hpp>
#include <ql/experimental/math/laplaceinterpolation.hpp>
#include <ql/experimental/mcbasket/pathmultiassetoption.hpp>
#include <ql/experimental/processes/extendedornsteinuhlenbeckprocess.hpp>
#include <ql/experimental/processes/extouwithjumpsprocess.hpp>
#include <ql/experimental/processes/klugeextouprocess.hpp>
#include <ql/experimental/varianceoption/varianceoption.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/doublebarrieroption.hpp>
#include <ql/instruments/partialtimebarrieroption.hpp>
#include <ql/instruments/perpetualfutures.hpp>
#include <ql/instruments/softbarrieroption.hpp>
#include <ql/instruments/twoassetcorrelationoption.hpp>
#include <ql/instruments/vanillaswingoption.hpp>
#include <ql/methods/finitedifferences/meshers/uniform1dmesher.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    template <class F>
    std::string messageOf(F f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    std::string argumentsOf(const Instrument& i, PricingEngine::arguments& foreign) {
        return messageOf([&] { i.setupArguments(&foreign); });
    }

    std::string resultsOf(const Instrument& i, const PricingEngine::results& foreign) {
        return messageOf([&] { i.fetchResults(&foreign); });
    }

    struct OtherArguments : public PricingEngine::arguments {
        void validate() const override {}
    };

    //! Ten years, bonds up to five years, strikes from 1% to 10%.
    class LimitedVolatility : public CallableBondVolatilityStructure {
      public:
        explicit LimitedVolatility(const Date& d)
        : CallableBondVolatilityStructure(d, NullCalendar(), Actual365Fixed()) {}
        Date maxDate() const override { return referenceDate() + 10 * Years; }
        const Period& maxBondTenor() const override { return maxBondTenor_; }
        Real minStrike() const override { return 0.01; }
        Real maxStrike() const override { return 0.1; }

      protected:
        Volatility volatilityImpl(Time, Time, Rate) const override { return 0.2; }
        ext::shared_ptr<SmileSection> smileSectionImpl(Time t, Time) const override {
            return ext::make_shared<FlatSmileSection>(t, 0.2, Actual365Fixed());
        }

      private:
        Period maxBondTenor_ = 5 * Years;
    };
}

int main() {
    ReferenceWriter out("experimental/experimental_messages", QL_VERSION, "experimental_messages_probe");

    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto exercise = ext::make_shared<EuropeanExercise>(today + 1 * Years);
    const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    const std::vector<Date> fixings = {today + 6 * Months, today + 1 * Years};

    const Schedule schedule = MakeSchedule().from(today + 5).to(today + 5 + 5 * Years).withTenor(3 * Months)
                                  .withCalendar(TARGET());

    // Three names in one pool.
    const Handle<DefaultProbabilityTermStructure> hazard(
        ext::make_shared<FlatHazardRate>(today, 0.02, Actual365Fixed()));
    const NorthAmericaCorpDefaultKey key(EURCurrency(), SeniorSec, Period(), 1.0);
    auto pool = ext::make_shared<Pool>();
    const std::vector<std::string> names = {"a", "b", "c"};
    for (const auto& name : names)
        pool->add(name, Issuer(std::vector<Issuer::key_curve_pair>(1, {key, hazard})), key);
    auto basket = ext::make_shared<Basket>(today, names, std::vector<Real>(3, 100.0), pool, 0.0, 1.0);

    auto cds = ext::make_shared<CreditDefaultSwap>(Protection::Seller, 100.0, 0.01, schedule, Following, Actual360());

    {
        const NthToDefault ntd(basket, 1, Protection::Seller, schedule, 0.0, 0.02, Actual360(), 300.0, true);
        const SyntheticCDO cdo(basket, Protection::Seller, schedule, 0.0, 0.02, Actual360(), Following);
        const CdsOption cdsOption(cds, exercise);
        const DoubleBarrierOption doubleBarrier(DoubleBarrier::KnockIn, 90.0, 110.0, 0.0, call, exercise);
        const PerpetualFutures futures(PerpetualFutures::Linear);
        const SoftBarrierOption softBarrier(Barrier::DownIn, 90.0, 95.0, call, exercise);
        const PagodaOption pagoda(fixings, 0.2, 0.6);
        const TwoAssetCorrelationOption correlation(Option::Call, 100.0, 110.0, exercise);
        const PartialTimeBarrierOption partial(Barrier::DownOut, PartialBarrier::Start, 90.0, 0.0, fixings[0], call,
                                               exercise);
        const EverestOption everest(100.0, 0.1, exercise);
        const HimalayaOption himalaya(fixings, 100.0);
        const VarianceOption variance(call, 100.0, today, today + 1 * Years);
        const VanillaVPPOption vpp(2.0, 8.0, 40.0, 2, 2, 20.0, 1000.0,
                                   ext::make_shared<SwingExercise>(today, today + 1, 3600));
        const FloatingCatBond catBond(0, 100.0, schedule, ext::make_shared<Euribor3M>(curve), Actual360(),
                                      ext::shared_ptr<NotionalRisk>());

        OtherArguments other;
        OneAssetOption::arguments oneAsset;
        MultiAssetOption::arguments multiAsset;
        CreditDefaultSwap::arguments swap;
        Bond::arguments bond;
        out.addCase("arguments", {},
                    {{"NthToDefault", argumentsOf(ntd, other)},
                     {"SyntheticCDO", argumentsOf(cdo, other)},
                     {"CdsOption", argumentsOf(cdsOption, swap)},
                     {"DoubleBarrierOption", argumentsOf(doubleBarrier, oneAsset)},
                     {"PerpetualFutures", argumentsOf(futures, other)},
                     {"SoftBarrierOption", argumentsOf(softBarrier, oneAsset)},
                     {"PagodaOption", argumentsOf(pagoda, multiAsset)},
                     {"TwoAssetCorrelationOption", argumentsOf(correlation, multiAsset)},
                     {"PartialTimeBarrierOption", argumentsOf(partial, oneAsset)},
                     {"EverestOption", argumentsOf(everest, multiAsset)},
                     {"HimalayaOption", argumentsOf(himalaya, multiAsset)},
                     {"VarianceOption", argumentsOf(variance, other)},
                     {"VanillaVPPOption", argumentsOf(vpp, multiAsset)},
                     {"CatBond", argumentsOf(catBond, bond)}});

        Instrument::results instrument;
        MultiAssetOption::results multiAssetResults;
        Bond::results bondResults;
        out.addCase("results", {},
                    {{"NthToDefault", resultsOf(ntd, instrument)},
                     {"SyntheticCDO", resultsOf(cdo, instrument)},
                     {"CdsOption", resultsOf(cdsOption, instrument)},
                     {"EverestOption", resultsOf(everest, multiAssetResults)},
                     {"CatBond", resultsOf(catBond, bondResults)}});
    }

    {
        const LimitedVolatility vol(today);
        const Date expiry = today + 1 * Years;
        CallableBond::arguments arguments;
        arguments.settlementDate = today;
        arguments.redemption = -5.5;
        out.addCase("callable bonds", {},
                    {{"redemption", messageOf([&] { arguments.validate(); })},
                     {"negative tenor", messageOf([&] { vol.volatility(expiry, -1 * Years, 0.05); })},
                     {"long tenor", messageOf([&] { vol.volatility(expiry, 6 * Years, 0.05); })},
                     {"strike", messageOf([&] { vol.volatility(expiry, 5 * Years, 0.12345678); })},
                     {"negative length", messageOf([&] { vol.volatility(1.0, -0.25, 0.05); })},
                     {"long length", messageOf([&] { vol.volatility(1.0, 5.25, 0.05); })},
                     {"strike by times", messageOf([&] { vol.volatility(1.0, 5.0, 0.005); })},
                     {"late option", messageOf([&] { vol.volatility(10.5, 5.0, 0.05); })},
                     {"smile of a negative tenor", messageOf([&] { vol.smileSection(expiry, -3 * Months); })},
                     {"extrapolated", vol.volatility(expiry, 6 * Years, 0.5, true)}});
    }

    {
        auto bond = [&](DateGeneration::Rule rule) {
            return messageOf([&] {
                FloatingCatBond(0, 100.0, today, today + 5 * Years, Quarterly, TARGET(),
                                ext::make_shared<Euribor3M>(curve), Actual360(), ext::shared_ptr<NotionalRisk>(),
                                Following, Following, 2, {1.0}, {0.0}, {}, {}, false, 100.0, today,
                                today + 1 * Months, rule);
            });
        };
        out.addCase("cat bonds", {},
                    {{"Backward", bond(DateGeneration::Backward)},
                     {"Forward", bond(DateGeneration::Forward)},
                     {"Zero", bond(DateGeneration::Zero)},
                     {"ThirdWednesday", bond(DateGeneration::ThirdWednesday)},
                     {"ThirdWednesdayInclusive", bond(DateGeneration::ThirdWednesdayInclusive)},
                     {"Twentieth", bond(DateGeneration::Twentieth)},
                     {"TwentiethIMM", bond(DateGeneration::TwentiethIMM)},
                     {"OldCDS", bond(DateGeneration::OldCDS)},
                     {"CDS", bond(DateGeneration::CDS)},
                     {"CDS2015", bond(DateGeneration::CDS2015)},
                     {"mean", messageOf([] { BetaRisk(100.0, 50.0, 100.5, 10.0); })},
                     {"standard deviation", messageOf([] { BetaRisk(100.0, 50.0, 50.0, 60.25); })}});
    }

    {
        VanillaVPPOption::arguments both;
        both.tMinUp = both.tMinDown = 2;
        both.nStarts = 3;
        both.nRunningHours = 4;
        VanillaVPPOption::arguments hours = both;
        hours.nStarts = Null<Size>();
        const FdmVPPStepConditionFactory factory(hours);

        auto ou = ext::make_shared<ExtendedOrnsteinUhlenbeckProcess>(1.0, 0.2, 3.0, [](Real) { return 3.0; });
        auto kluge = ext::make_shared<ExtOUWithJumpsProcess>(ou, 0.0, 5.0, 4.0, 4.0);
        FdKlugeExtOUSpreadEngine engine(ext::make_shared<KlugeExtOUProcess>(0.5, kluge, ou), *curve, 5, 10, 5, 10);
        auto* arguments = dynamic_cast<BasketOption::arguments*>(engine.getArguments());
        arguments->payoff = call;
        arguments->exercise = exercise;

        out.addCase("finite differences", {},
                    {{"starts and hours", messageOf([&] { FdmVPPStepConditionFactory f(both); })},
                     {"mesher for hours", messageOf([&] { factory.stateMesher(); })},
                     {"condition for hours",
                      messageOf([&] {
                          factory.build(FdmVPPStepConditionMesher{0, ext::shared_ptr<FdmMesher>()}, 0.0,
                                        ext::shared_ptr<FdmInnerValueCalculator>(),
                                        ext::shared_ptr<FdmInnerValueCalculator>());
                      })},
                     {"glued", messageOf([] {
                          Glued1dMesher(Uniform1dMesher(0.0, 1.5, 5), Uniform1dMesher(1.25, 2.0, 5));
                      })},
                     {"spread payoff", messageOf([&] { engine.calculate(); })}});
    }

    {
        const LaplaceInterpolation interpolation(
            [](const std::vector<Size>& i) { return i[0] == 1 ? Null<Real>() : Real(i[0] + i[1]); },
            {{0.0, 1.0, 2.0}, {0.0, 1.0}});
        out.addCase("math", {},
                    {{"moment", messageOf([] { GaussNonCentralChiSquaredPolynomial(4.0, 1.0).moment(28); })},
                     {"coordinates", messageOf([&] { interpolation({1, 0, 0}); })},
                     {"interpolated", interpolation({1, 0})}});
    }

    {
        basket->setLossModel(ext::make_shared<GaussianLHPLossModel>(0.3, std::vector<Real>(3, 0.4)));
        out.addCase("large homogeneous pool", {},
                    {{"percentile", messageOf([&] { basket->percentile(today + 1 * Years, 1.5); })},
                     {"expected shortfall", messageOf([&] { basket->expectedShortfall(today + 1 * Years, -0.5); })}});
    }

    {
        Leg leg = FixedRateLeg(schedule).withNotionals(100.0).withCouponRates(0.02, Actual360());
        leg.insert(leg.begin() + 2, ext::make_shared<SimpleCashFlow>(1.0, leg[1]->date()));
        out.addCase("swaption cash flows", {},
                    {{"no coupon", messageOf([&] { IborLegCashFlows(leg, curve, true); })}});
    }

    out.write();
    return 0;
}
