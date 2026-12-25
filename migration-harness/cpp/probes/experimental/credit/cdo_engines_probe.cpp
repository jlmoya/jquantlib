// migration-harness/cpp/probes/experimental/credit/cdo_engines_probe.cpp
// SyntheticCDO with the midpoint and the integral engine: the tranches of testHW in test-suite/cdo.cpp, other terms and
// steps, two contracts on one engine, and the days around the last payment.

#include "../../common.hpp"
#include <ql/currencies/europe.hpp>
#include <ql/experimental/credit/gaussianlhplossmodel.hpp>
#include <ql/experimental/credit/homogeneouspooldef.hpp>
#include <ql/experimental/credit/inhomogeneouspooldef.hpp>
#include <ql/experimental/credit/integralcdoengine.hpp>
#include <ql/experimental/credit/midpointcdoengine.hpp>
#include <ql/experimental/credit/randomdefaultlatentmodel.hpp>
#include <ql/experimental/credit/syntheticcdo.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    template <class F>
    json evaluate(const F& f) {
        try {
            return f();
        } catch (std::exception& e) {
            return "\"" + std::string(e.what()) + "\"";
        }
    }

    json prices(const SyntheticCDO& cdo) {
        return {{"expired", cdo.isExpired()},
                {"npv", evaluate([&]() -> json { return cdo.NPV(); })},
                {"premium", evaluate([&]() -> json { return cdo.premiumValue(); })},
                {"protection", evaluate([&]() -> json { return cdo.protectionValue(); })},
                {"premium_leg", evaluate([&]() -> json { return cdo.premiumLegNPV(); })},
                {"protection_leg", evaluate([&]() -> json { return cdo.protectionLegNPV(); })},
                {"fair_premium", evaluate([&]() -> json { return cdo.fairPremium(); })},
                {"fair_upfront", evaluate([&]() -> json { return cdo.fairUpfrontPremium(); })},
                {"remaining_notional", evaluate([&]() -> json { return cdo.remainingNotional(); })},
                {"error", evaluate([&]() -> json { return cdo.error(); })},
                {"losses", evaluate([&]() -> json { return cdo.expectedTrancheLoss(); })}};
    }

    void hullWhite(jqml_harness::ReferenceWriter& out) {
        const Date asof(31, August, 2006);
        Settings::instance().evaluationDate() = asof;
        const Size poolSize = 100, nBuckets = 200, numSims = 5000;
        const std::vector<Real> recoveries(poolSize, 0.4), nominals(poolSize, 100.0);
        const Schedule schedule = MakeSchedule()
                                      .from(Date(1, September, 2006))
                                      .to(Date(1, September, 2011))
                                      .withTenor(3 * Months)
                                      .withCalendar(TARGET());
        const Handle<YieldTermStructure> curve(
            ext::make_shared<FlatForward>(asof, 0.05, Actual360(), Continuous));
        const Handle<DefaultProbabilityTermStructure> defaults(ext::make_shared<FlatHazardRate>(
            asof, Handle<Quote>(ext::make_shared<SimpleQuote>(0.01)), ActualActual(ActualActual::ISDA)));
        const auto pool = ext::make_shared<Pool>();
        std::vector<std::string> names;
        for (Size i = 0; i < poolSize; ++i) {
            names.push_back("issuer-" + std::to_string(i));
            pool->add(names[i],
                      Issuer({{NorthAmericaCorpDefaultKey(EURCurrency(), SeniorSec, Period(0, Weeks), 10.0),
                               defaults}}),
                      NorthAmericaCorpDefaultKey(EURCurrency(), SeniorSec, Period(), 1.0));
        }
        const auto correlation = ext::make_shared<SimpleQuote>(0.0);
        const Handle<Quote> hCorrelation(correlation);
        const auto quadrature = LatentModelIntegrationType::GaussianQuadrature;
        const ext::shared_ptr<PricingEngine> midPoint = ext::make_shared<MidPointCDOEngine>(curve),
                                             integral = ext::make_shared<IntegralCDOEngine>(curve);

        struct Data {
            Real correlation;
            Integer nm, nz;
        };
        Size number = 0;
        for (const Data& data :
             std::vector<Data>{{0.1, -1, -1}, {0.3, -1, -1}, {0.3, -1, 5}, {0.3, 5, -1}, {0.3, 5, 5}}) {
            correlation->setValue(data.correlation);
            std::vector<std::pair<std::string, ext::shared_ptr<DefaultLossModel> > > models;
            if (data.nm == -1 && data.nz == -1) {
                const auto lm = ext::make_shared<GaussianConstantLossLM>(hCorrelation, recoveries, quadrature, poolSize,
                                                                         GaussianCopulaPolicy::initTraits());
                models.emplace_back("inhomogeneous", ext::make_shared<IHGaussPoolLossModel>(lm, nBuckets, 5., -5, 15));
                models.emplace_back("homogeneous", ext::make_shared<HomogGaussPoolLossModel>(lm, nBuckets, 5., -5, 15));
                models.emplace_back("random_default",
                                    ext::make_shared<RandomDefaultLM<GaussianCopulaPolicy> >(lm, numSims));
                models.emplace_back("lhp", ext::make_shared<GaussianLHPLossModel>(hCorrelation, recoveries));
            } else {
                TCopulaPolicy::initTraits orders;
                orders.tOrders = {data.nm == -1 ? 45 : data.nm, data.nz == -1 ? 45 : data.nz};
                const auto lm =
                    ext::make_shared<TConstantLossLM>(hCorrelation, recoveries, quadrature, poolSize, orders);
                models.emplace_back("inhomogeneous",
                                    ext::make_shared<IHStudentPoolLossModel>(lm, nBuckets, 5., -5., 15));
                models.emplace_back("homogeneous", ext::make_shared<HomogTPoolLossModel>(lm, nBuckets, 5., -5., 15));
                models.emplace_back("random_default", ext::make_shared<RandomDefaultLM<TCopulaPolicy> >(lm, numSims));
            }
            json r = json::array();
            for (const auto& tranche :
                 std::vector<std::pair<Real, Real> >{{0.0, 0.03}, {0.03, 0.06}, {0.06, 0.10}, {0.10, 1.0}}) {
                const auto basket =
                    ext::make_shared<Basket>(asof, names, nominals, pool, tranche.first, tranche.second);
                SyntheticCDO cdo(basket, Protection::Seller, schedule, 0.0, 0.02, Actual360(), Following);
                json byModel;
                for (const auto& model : models) {
                    basket->setLossModel(model.second);
                    cdo.setPricingEngine(midPoint);
                    byModel[model.first]["mid_point"] = prices(cdo);
                    cdo.setPricingEngine(integral);
                    byModel[model.first]["integral"] = prices(cdo);
                }
                r.push_back(byModel);
            }
            out.addCase("hull_white_" + std::to_string(number++), {}, r);
        }
    }

    const Date inception(15, June, 2010);
    const std::vector<Real> notionals{100.0, 150.0, 80.0, 120.0, 50.0};
    const std::vector<Real> hazardRates{0.01, 0.02, 0.015, 0.005, 0.03};
    const std::vector<Real> recoveries{0.4, 0.3, 0.5, 0.4, 0.25};

    const Handle<YieldTermStructure>& discountCurve() {
        static const Handle<YieldTermStructure> curve(
            ext::make_shared<FlatForward>(inception, 0.03, Actual365Fixed()));
        return curve;
    }

    struct Terms {
        Protection::Side side = Protection::Seller;
        Real attachment = 0.03, detachment = 0.12, upfront = 0.0, running = 0.05;
        ext::optional<Real> notional = ext::nullopt;
    };

    ext::shared_ptr<SyntheticCDO> contract(const Terms& t) {
        const auto pool = ext::make_shared<Pool>();
        std::vector<std::string> names;
        for (Size i = 0; i < notionals.size(); ++i) {
            const Handle<DefaultProbabilityTermStructure> defaults(
                ext::make_shared<FlatHazardRate>(inception, hazardRates[i], Actual365Fixed()));
            names.push_back("issuer-" + std::to_string(i));
            pool->add(names[i],
                      Issuer({{NorthAmericaCorpDefaultKey(EURCurrency(), SeniorSec, Period(0, Weeks), 10.0),
                               defaults}}),
                      NorthAmericaCorpDefaultKey(EURCurrency(), SeniorSec, Period(), 1.0));
        }
        const auto basket =
            ext::make_shared<Basket>(inception, names, notionals, pool, t.attachment, t.detachment);
        basket->setLossModel(ext::make_shared<GaussianLHPLossModel>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(0.3)), recoveries));
        const Schedule schedule =
            MakeSchedule().from(inception).to(Date(15, June, 2015)).withTenor(3 * Months).withCalendar(TARGET());
        return ext::make_shared<SyntheticCDO>(basket, t.side, schedule, t.upfront, t.running, Actual360(), Following,
                                              t.notional);
    }

    typedef std::vector<std::pair<std::string, ext::shared_ptr<PricingEngine> > > Engines;

    Engines engines() {
        return {{"mid_point", ext::make_shared<MidPointCDOEngine>(discountCurve())},
                {"integral", ext::make_shared<IntegralCDOEngine>(discountCurve())},
                {"integral_1m", ext::make_shared<IntegralCDOEngine>(discountCurve(), 1 * Months)},
                {"integral_10d", ext::make_shared<IntegralCDOEngine>(discountCurve(), 10 * Days)},
                {"integral_1y", ext::make_shared<IntegralCDOEngine>(discountCurve(), 1 * Years)}};
    }

    void terms(jqml_harness::ReferenceWriter& out) {
        const std::vector<std::pair<std::string, Terms> > all = {
            {"plain", {}},
            {"buyer", {Protection::Buyer}},
            {"equity_upfront", {Protection::Seller, 0.0, 0.03, 0.4, 0.05}},
            {"equity_upfront_buyer", {Protection::Buyer, 0.0, 0.03, 0.4, 0.05}},
            {"levered", {Protection::Buyer, 0.12, 0.22, 0.01, 0.02, Real(20.0)}},
            {"no_premium", {Protection::Seller, 0.0, 1.0, 0.0, 0.0}}};
        for (const auto& t : all)
            for (const Date& d : {inception, Date(1, March, 2012), Date(15, June, 2012), Date(1, June, 2015)}) {
                Settings::instance().evaluationDate() = d;
                const auto cdo = contract(t.second);
                json r;
                for (const auto& engine : engines()) {
                    cdo->setPricingEngine(engine.second);
                    r[engine.first] = prices(*cdo);
                }
                out.addCase("terms_" + t.first + "_" + std::to_string(d.serialNumber()),
                            {{"buyer", t.second.side == Protection::Buyer},
                             {"attachment", t.second.attachment},
                             {"detachment", t.second.detachment},
                             {"upfront", t.second.upfront},
                             {"running", t.second.running},
                             {"notional", t.second.notional ? json(*t.second.notional) : json()},
                             {"date", d.serialNumber()}},
                            r);
            }
    }

    void sharedEngine(jqml_harness::ReferenceWriter& out) {
        Settings::instance().evaluationDate() = inception;
        const Terms second{Protection::Buyer, 0.12, 0.22, 0.01, 0.02};
        json r;
        for (const auto& engine : engines()) {
            const auto a = contract({}), b = contract(second);
            a->setPricingEngine(engine.second);
            b->setPricingEngine(engine.second);
            a->NPV();
            b->NPV();
            r[engine.first] = {{"first", prices(*a)}, {"second", prices(*b)}};
        }
        out.addCase("shared_engine", {}, r);
    }

    // one contract seen on the days around its last payment, and then on an earlier day again
    void lastPayment(jqml_harness::ReferenceWriter& out) {
        const Date last(15, June, 2015);
        for (bool include : {false, true}) {
            Settings::instance().includeReferenceDateEvents() = include;
            json r;
            for (const auto& engine : engines()) {
                const auto cdo = contract({});
                cdo->setPricingEngine(engine.second);
                json days = json::array();
                for (const Date& d : {last - 1, last, last + 1, last - 40}) {
                    Settings::instance().evaluationDate() = d;
                    days.push_back(prices(*cdo));
                }
                r[engine.first] = days;
            }
            out.addCase(include ? "last_payment_included" : "last_payment", {{"last", last.serialNumber()}}, r);
        }
        Settings::instance().includeReferenceDateEvents() = false;
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/cdo_engines", QL_VERSION,
                                      "experimental/credit/cdo_engines_probe.cpp");
    terms(out);
    sharedEngine(out);
    lastPayment(out);
    hullWhite(out);
    out.write();
    return 0;
}
