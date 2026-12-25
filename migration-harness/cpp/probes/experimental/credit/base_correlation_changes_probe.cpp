// migration-harness/cpp/probes/experimental/credit/base_correlation_changes_probe.cpp
// BaseCorrelationLossModel on each of its base models: expected tranche losses while the correlation surface and the
// evaluation date change, and how often an observer of the basket hears of each change.

#include "../../common.hpp"
#include <ql/currencies/europe.hpp>
#include <ql/experimental/credit/basecorrelationlossmodel.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    const Date asof(15, June, 2010);
    const std::vector<Real> notionals = {100.0, 150.0, 80.0, 120.0, 50.0, 90.0};
    const std::vector<Real> hazardRates = {0.01, 0.02, 0.015, 0.005, 0.03, 0.012};
    const std::vector<Real> recoveries = {0.4, 0.3, 0.5, 0.4, 0.25, 0.35};

    struct Counter : public Observer {
        int notified = 0;
        void update() override { ++notified; }
    };

    template <class BaseModel>
    void changes(jqml_harness::ReferenceWriter& out, const std::string& name,
                 const typename BaseModel::copulaType::initTraits& traits) {
        for (const auto& tranche : std::vector<std::pair<Real, Real> >{{0.0, 0.07}, {0.07, 0.15}, {0.15, 0.4}}) {
            Settings::instance().evaluationDate() = asof;
            std::vector<std::vector<ext::shared_ptr<SimpleQuote> > > quotes;
            std::vector<std::vector<Handle<Quote> > > handles;
            for (const auto& row :
                 std::vector<std::vector<Real> >{{0.20, 0.22, 0.25}, {0.35, 0.37, 0.40}, {0.55, 0.57, 0.60}}) {
                quotes.emplace_back();
                handles.emplace_back();
                for (Real x : row) {
                    quotes.back().push_back(ext::make_shared<SimpleQuote>(x));
                    handles.back().emplace_back(quotes.back().back());
                }
            }
            const Handle<BaseCorrelationTermStructure<BilinearInterpolation> > surface(
                ext::make_shared<BaseCorrelationTermStructure<BilinearInterpolation> >(
                    0, NullCalendar(), ModifiedFollowing, std::vector<Period>{1 * Years, 3 * Years, 7 * Years},
                    std::vector<Real>{0.03, 0.10, 0.40}, handles, Actual360()));
            const auto pool = ext::make_shared<Pool>();
            std::vector<std::string> names;
            for (Size i = 0; i < notionals.size(); ++i) {
                const NorthAmericaCorpDefaultKey key(EURCurrency(), SeniorSec, Period(), 1.0);
                names.push_back("issuer-" + std::to_string(i));
                pool->add(names[i],
                          Issuer({{key, Handle<DefaultProbabilityTermStructure>(ext::make_shared<FlatHazardRate>(
                                            asof, hazardRates[i], Actual365Fixed()))}}),
                          key);
            }
            const auto basket =
                ext::make_shared<Basket>(asof, names, notionals, pool, tranche.first, tranche.second);
            basket->setLossModel(ext::make_shared<BaseCorrelationLossModel<BaseModel, BilinearInterpolation> >(
                surface, recoveries, traits));
            Counter counter;
            counter.registerWith(basket);
            json steps = json::array();
            const auto losses = [&]() {
                for (const Date& d : {Date(15, June, 2012), Date(20, September, 2015)}) {
                    try {
                        steps.push_back({{"loss", basket->expectedTrancheLoss(d)}});
                    } catch (std::exception& e) {
                        steps.push_back({{"message", e.what()}});
                    }
                }
            };
            const auto notified = [&]() {
                steps.push_back({{"notified", counter.notified}});
                counter.notified = 0;
            };
            losses();
            notified();
            quotes[1][1]->setValue(0.45);
            notified();
            losses();
            Settings::instance().evaluationDate() = Date(1, March, 2011);
            notified();
            // the basket did not calculate since the last change
            Settings::instance().evaluationDate() = Date(1, September, 2011);
            notified();
            losses();
            quotes[2][2]->setValue(0.7);
            notified();
            quotes[0][1]->setValue(0.1);
            notified();
            losses();
            counter.unregisterWithAll();
            out.addCase(name + "_" + std::to_string(tranche.first).substr(0, 4),
                        {{"attachment", tranche.first}, {"detachment", tranche.second}}, steps);
        }
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/base_correlation_changes", QL_VERSION,
                                      "experimental/credit/base_correlation_changes_probe.cpp");
    TCopulaPolicy::initTraits orders;
    orders.tOrders = {5, 7};
    changes<GaussianLHPLossModel>(out, "lhp", GaussianCopulaPolicy::initTraits());
    changes<GaussianBinomialLossModel>(out, "gaussian_binomial", GaussianCopulaPolicy::initTraits());
    changes<TBinomialLossModel>(out, "student_binomial", orders);
    changes<IHGaussPoolLossModel>(out, "inhomogeneous_pool", GaussianCopulaPolicy::initTraits());
    out.write();
    return 0;
}
