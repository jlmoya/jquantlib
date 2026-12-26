// migration-harness/cpp/probes/experimental/credit/random_loss_models_probe.cpp
// Basket statistics of the Monte Carlo loss models: fixed and random recoveries, Gaussian and Student copulas, the
// state after changes of the market and of the evaluation date, and two baskets on one model.

#include "../../common.hpp"
#include <ql/currencies/europe.hpp>
#include <ql/experimental/credit/randomdefaultlatentmodel.hpp>
#include <ql/experimental/credit/randomlosslatentmodel.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <cmath>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    const Date today(15, June, 2010);
    const std::vector<Real> notionals = {100.0, 150.0, 80.0, 120.0, 50.0};
    const std::vector<Real> recoveries = {0.4, 0.3, 0.5, 0.4, 0.25};
    const std::vector<Real> hazardRates = {0.03, 0.08, 0.05, 0.02, 0.12};

    struct Market {
        std::vector<ext::shared_ptr<SimpleQuote> > hazards;
        std::vector<std::string> names;
        ext::shared_ptr<Pool> pool = ext::make_shared<Pool>();

        Market() {
            for (Size i = 0; i < notionals.size(); ++i) {
                hazards.push_back(ext::make_shared<SimpleQuote>(hazardRates[i]));
                const NorthAmericaCorpDefaultKey key(EURCurrency(), SeniorSec, Period(), 1.0);
                const Handle<DefaultProbabilityTermStructure> curve(
                    ext::make_shared<FlatHazardRate>(today, Handle<Quote>(hazards[i]), Actual365Fixed()));
                names.push_back("issuer-" + std::to_string(i));
                pool->add(names[i], Issuer({{key, curve}}), key);
            }
        }

        ext::shared_ptr<Basket> basket(Real attachment, Real detachment) const {
            return ext::make_shared<Basket>(today, names, notionals, pool, attachment, detachment);
        }
    };

    json evaluate(const std::function<json()>& f) {
        try {
            return f();
        } catch (std::exception& e) {
            return json{{"message", e.what()}};
        }
    }

    json number(Real x) {
        if (std::isnan(x)) return "nan";
        if (std::isinf(x)) return x > 0.0 ? "inf" : "-inf";
        return x;
    }

    json numbers(const std::vector<Real>& v) {
        json r = json::array();
        for (Real x : v) r.push_back(number(x));
        return r;
    }

    // the statistics that a basket does not offer
    template <class M>
    struct Open : public M {
        using M::M;
        using M::expectedTrancheLossInterval;
        using M::percentileAndInterval;
        using M::splitVaRAndError;
        using M::computeHistogram;
    };

    template <class M>
    json statistics(const ext::shared_ptr<Basket>& basket, const Open<M>& model, const Date& d, bool all) {
        json r;
        r["tranche_loss"] = evaluate([&]() { return number(basket->expectedTrancheLoss(d)); });
        r["events"] = json::array();
        for (Size n = 0; n <= 3; ++n)
            r["events"].push_back(evaluate([&]() { return number(basket->probAtLeastNEvents(n, d)); }));
        r["percentile"] = evaluate([&]() { return number(basket->percentile(d, 0.9)); });
        if (!all) return r;
        r["nth_event"] = json::array();
        for (Size n = 0; n <= 2; ++n)
            r["nth_event"].push_back(evaluate([&]() { return numbers(basket->probsBeingNthEvent(n, d)); }));
        r["correlation"] = {evaluate([&]() { return number(basket->defaultCorrelation(d, 0, 1)); }),
                            evaluate([&]() { return number(basket->defaultCorrelation(d, 4, 4)); })};
        for (Real p : {0.5, 0.8, 0.95, 0.99}) {
            r["percentiles"].push_back(evaluate([&]() {
                const std::tuple<Real, Real, Real> t = model.percentileAndInterval(d, p);
                return numbers({std::get<0>(t), std::get<1>(t), std::get<2>(t)});
            }));
            r["shortfall"].push_back(evaluate([&]() { return number(basket->expectedShortfall(d, p)); }));
        }
        r["wrong_percentile"] = evaluate([&]() { return number(basket->percentile(d, 1.1)); });
        for (Real loss : {0.0, 20.0, 60.0, 1000.0}) {
            r["split"].push_back(evaluate([&]() { return numbers(basket->splitVaRLevel(d, loss)); }));
            r["split_interval"].push_back(evaluate([&]() {
                json rows = json::array();
                for (const auto& row : model.splitVaRAndError(d, loss, 0.9)) rows.push_back(numbers(row));
                return rows;
            }));
        }
        r["interval"] = evaluate([&]() {
            const std::pair<Real, Real> t = model.expectedTrancheLossInterval(d, 0.9);
            return numbers({t.first, t.second});
        });
        r["distribution"] = evaluate([&]() {
            json points = json::array();
            for (const auto& point : basket->lossDistribution(d)) points.push_back({point.first, point.second});
            return points;
        });
        r["histogram_bins"] = evaluate([&]() { return json(model.computeHistogram(d).bins()); });
        r["recovery"] = evaluate([&]() { return number(basket->recoveryRate(d, 1)); });
        r["over_loss"] = evaluate([&]() { return number(basket->probOverLoss(d, 0.1)); });
        return r;
    }

    template <class M>
    void addModel(jqml_harness::ReferenceWriter& out, const std::string& name, const Market& market, Real attachment,
                  Real detachment, const ext::shared_ptr<Open<M> >& model, const json& in) {
        Settings::instance().evaluationDate() = today;
        const ext::shared_ptr<Basket> basket = market.basket(attachment, detachment);
        basket->setLossModel(model);
        json r;
        for (const Date& d : {today, today + 1, Date(15, June, 2011), Date(15, June, 2015)})
            r.push_back(statistics<M>(basket, *model, d, true));
        json inputs = in;
        inputs["attachment"] = attachment;
        inputs["detachment"] = detachment;
        out.addCase(name, inputs, r);
    }

    // The ten issuers of the BasketLosses example, with mutable hazard rates.
    struct ResetMarket {
        std::vector<ext::shared_ptr<SimpleQuote>> hazards;
        std::vector<std::string> names;
        ext::shared_ptr<Pool> pool = ext::make_shared<Pool>();

        explicit ResetMarket(Real scale) {
            const NorthAmericaCorpDefaultKey key(EURCurrency(), SeniorSec, Period(), 1.0);
            for (Size i = 0; i < 10; ++i) {
                hazards.push_back(ext::make_shared<SimpleQuote>(scale * (i == 0 ? 0.001 : 0.01 * i)));
                Handle<DefaultProbabilityTermStructure> curve(
                    ext::make_shared<FlatHazardRate>(0, TARGET(), Handle<Quote>(hazards.back()), Actual365Fixed()));
                curve->enableExtrapolation();
                names.push_back("Acme" + std::to_string(i));
                pool->add(names.back(), Issuer({{key, curve}}), key);
            }
        }

        ext::shared_ptr<Basket> basket(Real attachment = 0.03, Real detachment = 0.06) const {
            return ext::make_shared<Basket>(Settings::instance().evaluationDate(), names,
                                            std::vector<Real>(names.size(), 100.0), pool, attachment, detachment);
        }
    };

    json prices(const ext::shared_ptr<Basket>& basket) {
        const Date d = TARGET().advance(Settings::instance().evaluationDate(), 5, Years);
        return {{"loss", basket->expectedTrancheLoss(d)}, {"two_events", basket->probAtLeastNEvents(2, d)}};
    }

    template <class Factory>
    void resets(jqml_harness::ReferenceWriter& out, const std::string& name, Factory make) {
        const ResetMarket original(1.0), changed(4.0);
        const auto first = original.basket(), second = changed.basket();
        const auto model = make();
        first->setLossModel(model);
        json states;
        states["initial"] = prices(first);
        first->setLossModel(model);
        states["same"] = prices(first);
        second->setLossModel(model);
        states["reset"] = prices(second);
        static_cast<Observer&>(*model).update();
        states["updated"] = prices(second);
        states["repeat"] = prices(second);
        const auto tranche = changed.basket(0.15, 0.4);
        tranche->setLossModel(model);
        states["tranche"] = prices(tranche);
        states["back"] = prices(second);
        second->setLossModel(make());
        states["fresh"] = prices(second);
        out.addCase("reset_" + name, {{"simulations", 500}, {"hazard_scale", 4.0}}, states);
    }

    template <class Factory>
    void fallingHazards(jqml_harness::ReferenceWriter& out, const std::string& name, Factory make) {
        // Falling hazards can put the new event dates beyond the stored day field.
        // Leave room for Brent to bracket the roots before Date::maxDate().
        const ResetMarket market(1.0);
        const auto basket = market.basket();
        const auto model = make();
        basket->setLossModel(model);
        json falling;
        falling["initial"] = prices(basket);
        for (const auto& hazard : market.hazards)
            hazard->setValue(hazard->value() / 17.0);
        falling["changed"] = prices(basket);
        static_cast<Observer&>(*model).update();
        falling["updated"] = prices(basket);
        falling["repeat"] = prices(basket);
        out.addCase("falling_" + name, {{"simulations", 500}, {"divisor", 17.0}}, falling);
    }

    std::vector<std::vector<Real> > spotWeights() {
        std::vector<std::vector<Real> > w;
        for (Real x : {0.3, 0.5, 0.4, 0.6, 0.2, 0.5, 0.35, 0.45, 0.25, 0.4}) w.push_back({x});
        return w;
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/random_loss_models", QL_VERSION,
                                      "experimental/credit/random_loss_models_probe.cpp");
    typedef RandomDefaultLM<GaussianCopulaPolicy> GaussDefault;
    typedef RandomDefaultLM<TCopulaPolicy> StudentDefault;
    typedef RandomDefaultLM<GaussianCopulaPolicy, RandomSequenceGenerator<MersenneTwisterUniformRng> > Pseudo;
    typedef RandomLossLM<GaussianCopulaPolicy> GaussLoss;
    typedef RandomLossLM<TCopulaPolicy> StudentLoss;
    const auto quadrature = LatentModelIntegrationType::GaussianQuadrature;
    const std::vector<Real> rr(10, 0.4);
    const auto defaults = [&] {
        const std::vector<std::vector<Real>> weights(10, {std::sqrt(0.05)});
        const auto lm = ext::make_shared<GaussianConstantLossLM>(weights, rr, quadrature);
        return ext::make_shared<GaussDefault>(lm, rr, 500);
    };
    const auto losses = [&] {
        using BoxMuller = RandomSequenceGenerator<BoxMullerGaussianRng<MersenneTwisterUniformRng>>;
        const std::vector<std::vector<Real>> weights(20, {std::sqrt(0.05)});
        const auto lm = ext::make_shared<GaussianSpotLossLM>(weights, rr, 2.2, quadrature);
        return ext::make_shared<RandomLossLM<GaussianCopulaPolicy, BoxMuller>>(lm, 500);
    };
    Settings::instance().evaluationDate() = Date(19, March, 1910);
    fallingHazards(out, "defaults", defaults);
    fallingHazards(out, "losses", losses);

    Settings::instance().evaluationDate() = today;
    const Market market;
    TCopulaPolicy::initTraits student;
    student.tOrders = {5, 7};

    const auto gauss = [&](const Handle<Quote>& correlation) {
        return ext::make_shared<ConstantLossLatentmodel<GaussianCopulaPolicy> >(
            correlation, recoveries, quadrature, recoveries.size(), GaussianCopulaPolicy::initTraits());
    };
    const Handle<Quote> fixed(ext::make_shared<SimpleQuote>(0.3));
    addModel<GaussDefault>(out, "gaussian_equity", market, 0.0, 0.2,
                           ext::make_shared<Open<GaussDefault> >(gauss(fixed), 300), {{"model", "gaussian"}});
    addModel<GaussDefault>(out, "gaussian_whole_basket", market, 0.0, 1.0,
                           ext::make_shared<Open<GaussDefault> >(gauss(fixed), 700, 1.0e-4, 42),
                           {{"model", "gaussian_seed"}});
    addModel<Pseudo>(out, "gaussian_pseudo_random", market, 0.05, 0.4,
                     ext::make_shared<Open<Pseudo> >(gauss(fixed), 300, 1.0e-6, 42), {{"model", "gaussian_pseudo"}});
    {
        const std::vector<std::vector<Real> > weights = {{0.3, 0.2}, {0.5, 0.1}, {0.4, 0.4}, {0.6, 0.3}, {0.2, 0.7}};
        const auto twoFactors =
            ext::make_shared<DefaultLatentModel<GaussianCopulaPolicy> >(weights, quadrature);
        addModel<GaussDefault>(out, "two_factors_no_recovery", market, 0.1, 0.5,
                               ext::make_shared<Open<GaussDefault> >(twoFactors, std::vector<Real>(), 300),
                               {{"model", "two_factors"}});
        addModel<GaussDefault>(out, "two_factors_recovery", market, 0.1, 0.5,
                               ext::make_shared<Open<GaussDefault> >(twoFactors, recoveries, 300),
                               {{"model", "two_factors_recovery"}});
        // without paths a quantile would read an empty vector
        const ext::shared_ptr<Basket> basket = market.basket(0.1, 0.5);
        basket->setLossModel(ext::make_shared<Open<GaussDefault> >(twoFactors));
        const Date d(15, June, 2012);
        out.addCase("no_paths", json::object(),
                    {{"tranche_loss", evaluate([&]() { return number(basket->expectedTrancheLoss(d)); })},
                     {"two_events", evaluate([&]() { return number(basket->probAtLeastNEvents(2, d)); })},
                     {"nth_event", evaluate([&]() { return numbers(basket->probsBeingNthEvent(1, d)); })}});
    }
    {
        const auto lm = ext::make_shared<ConstantLossLatentmodel<TCopulaPolicy> >(fixed, recoveries, quadrature,
                                                                                recoveries.size(), student);
        addModel<StudentDefault>(out, "student", market, 0.03, 0.5, ext::make_shared<Open<StudentDefault> >(lm, 200),
                                 {{"model", "student"}});
    }
    {
        const auto lm = ext::make_shared<SpotRecoveryLatentModel<GaussianCopulaPolicy> >(spotWeights(), recoveries,
                                                                                        2.2, quadrature);
        addModel<GaussLoss>(out, "random_recovery_gaussian", market, 0.0, 1.0,
                            ext::make_shared<Open<GaussLoss> >(lm, 300), {{"model", "random_recovery"}});
        addModel<GaussLoss>(out, "random_recovery_gaussian_tranche", market, 0.1, 0.4,
                            ext::make_shared<Open<GaussLoss> >(lm, 300, 1.0e-4, 42),
                            {{"model", "random_recovery_seed"}});
    }
    {
        const auto lm = ext::make_shared<SpotRecoveryLatentModel<TCopulaPolicy> >(spotWeights(), recoveries, 1.5,
                                                                                 quadrature, student);
        addModel<StudentLoss>(out, "random_recovery_student", market, 0.0, 0.6,
                              ext::make_shared<Open<StudentLoss> >(lm, 200), {{"model", "random_recovery_student"}});
    }

    // changes of the market, of the evaluation date and of the basket of one model
    {
        const Market changing;
        const auto correlation = ext::make_shared<SimpleQuote>(0.3);
        const auto model = ext::make_shared<Open<GaussDefault> >(gauss(Handle<Quote>(correlation)), 300);
        const ext::shared_ptr<Basket> first = changing.basket(0.0, 0.3), second = changing.basket(0.3, 1.0);
        first->setLossModel(model);
        const Date d(15, June, 2014);
        const auto add = [&](const std::string& name, const ext::shared_ptr<Basket>& b) {
            out.addCase("changes_" + name, json::object(), statistics<GaussDefault>(b, *model, d, false));
        };
        add("0_first", first);
        correlation->setValue(0.6);
        add("1_correlation", first);
        second->setLossModel(model);
        add("2_second_basket", second);
        add("3_first_basket_again", first);
        changing.hazards[1]->setValue(0.3);
        add("4_hazard_rate", first);
        correlation->setValue(0.61);
        add("5_correlation_after_hazard_rate", first);
        Settings::instance().evaluationDate() = Date(15, December, 2010);
        add("6_evaluation_date", first);
        add("7_second_basket", second);
    }
    // messages
    {
        Settings::instance().evaluationDate() = today;
        const auto three = ext::make_shared<ConstantLossLatentmodel<GaussianCopulaPolicy> >(
            fixed, std::vector<Real>(3, 0.4), quadrature, 3, GaussianCopulaPolicy::initTraits());
        const auto model = ext::make_shared<Open<GaussDefault> >(three, 10);
        const ext::shared_ptr<Basket> basket = market.basket(0.0, 1.0);
        basket->setLossModel(model);
        out.addCase("wrong_size", json::object(),
                    evaluate([&]() { return number(basket->expectedTrancheLoss(today + 100)); }));
        const std::vector<std::vector<Real> > weights(5, std::vector<Real>(1, 0.5));
        basket->setLossModel(ext::make_shared<Open<GaussDefault> >(
            ext::make_shared<DefaultLatentModel<GaussianCopulaPolicy> >(weights, quadrature),
            std::vector<Real>(3, 0.4), 10));
        out.addCase("wrong_recoveries", json::object(),
                    evaluate([&]() { return number(basket->expectedTrancheLoss(today + 100)); }));
    }
    Settings::instance().evaluationDate() = Date(19, March, 2014);
    resets(out, "defaults", defaults);
    resets(out, "losses", losses);
    out.write();
    return 0;
}
