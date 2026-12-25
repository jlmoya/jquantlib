// migration-harness/cpp/probes/credit/synthetic_cdo_probe.cpp
// SyntheticCDO with the midpoint engine and the Gaussian LHP loss model: prices and basket statistics while the
// quotes of the model change.

#include <ql/version.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/experimental/credit/gaussianlhplossmodel.hpp>
#include <ql/experimental/credit/midpointcdoengine.hpp>
#include <ql/experimental/credit/syntheticcdo.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/schedule.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

const Date inception(15, June, 2010);
const std::vector<Real> notionals{100.0, 150.0, 80.0, 120.0, 50.0};
const std::vector<Real> hazardRates{0.01, 0.02, 0.015, 0.005, 0.03};
const std::vector<Real> recoveries{0.4, 0.3, 0.5, 0.4, 0.25};

struct Setup {
    Handle<YieldTermStructure> curve;
    ext::shared_ptr<Basket> basket;
    ext::shared_ptr<SyntheticCDO> cdo;

    Setup(Protection::Side side, Real attachment, Real detachment, Real upfront, Real running,
          const ext::optional<Real>& notional)
    : curve(ext::make_shared<FlatForward>(inception, 0.03, Actual365Fixed())) {
        const auto pool = ext::make_shared<Pool>();
        std::vector<std::string> names;
        for (Size i = 0; i < notionals.size(); ++i) {
            const Handle<DefaultProbabilityTermStructure> defaults(
                ext::make_shared<FlatHazardRate>(inception, hazardRates[i], Actual365Fixed()));
            names.push_back("issuer-" + std::to_string(i));
            const NorthAmericaCorpDefaultKey curveKey(EURCurrency(), SeniorSec, Period(0, Weeks), 10.0);
            pool->add(names.back(), Issuer({{curveKey, defaults}}),
                      NorthAmericaCorpDefaultKey(EURCurrency(), SeniorSec, Period(), 1.0));
        }
        basket = ext::make_shared<Basket>(inception, names, notionals, pool, attachment, detachment);
        const Schedule schedule =
            MakeSchedule().from(inception).to(Date(15, June, 2015)).withTenor(3 * Months).withCalendar(TARGET());
        cdo = ext::make_shared<SyntheticCDO>(basket, side, schedule, upfront, running, Actual360(), Following,
                                             notional);
        cdo->setPricingEngine(ext::make_shared<MidPointCDOEngine>(curve));
    }
};

json prices(const Setup& s) {
    return json{{"npv", s.cdo->NPV()},
                {"premium", s.cdo->premiumValue()},
                {"protection", s.cdo->protectionValue()},
                {"fair_premium", s.cdo->fairPremium()},
                {"fair_upfront", s.cdo->fairUpfrontPremium()},
                {"leverage", s.cdo->leverageFactor()},
                {"tranche_losses", s.cdo->expectedTrancheLoss()}};
}

void quotes(ReferenceWriter& out) {
    const auto first = ext::make_shared<SimpleQuote>(0.2);
    const auto second = ext::make_shared<SimpleQuote>(0.35);
    RelinkableHandle<Quote> correlation(first);
    std::vector<ext::shared_ptr<RecoveryRateQuote>> recoveryQuotes;
    std::vector<Handle<RecoveryRateQuote>> recoveryHandles;
    for (Real r : recoveries) {
        recoveryQuotes.push_back(ext::make_shared<RecoveryRateQuote>(r));
        recoveryHandles.emplace_back(recoveryQuotes.back());
    }
    const Setup s(Protection::Seller, 0.03, 0.12, 0.0, 0.05, ext::nullopt);
    s.basket->setLossModel(ext::make_shared<GaussianLHPLossModel>(correlation, recoveryHandles));

    const Date date(15, June, 2013);
    const auto add = [&](const std::string& name) {
        json expected = prices(s);
        expected["over_loss"] = s.basket->probOverLoss(date, 0.3);
        expected["percentile"] = s.basket->percentile(date, 0.97);
        expected["shortfall"] = s.basket->expectedShortfall(date, 0.9);
        expected["recovery"] = s.basket->recoveryRate(date, 1);
        out.addCase("quotes/" + name, json::object(), expected);
    };
    add("0_start");
    first->setValue(0.5);
    add("1_correlation_changed");
    correlation.linkTo(second);
    add("2_correlation_relinked");
    second->setValue(0.05);
    add("3_new_correlation_changed");
    recoveryQuotes[1]->setValue(0.6);
    add("4_recovery_changed");
}

int main() {
    ReferenceWriter out("credit/synthetic_cdo", QL_VERSION, "synthetic_cdo_probe");
    Settings::instance().evaluationDate() = inception;
    quotes(out);
    out.write();
    return 0;
}
