// Every method of ql/experimental/credit/saddlepointlossmodel.hpp on a basket
// of names with different notionals, hazard rates and recoveries.

#include <ql/version.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/experimental/credit/constantlosslatentmodel.hpp>
#include <ql/experimental/credit/pool.hpp>
#include <ql/experimental/credit/saddlepointlossmodel.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include "../../common.hpp"

#include <cmath>
#include <string>
#include <vector>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    // JSON has no infinity and no NaN: they are written as null
    json number(Real x) { return std::isfinite(x) ? json(x) : json(nullptr); }

    struct OpenModel : SaddlePointLossModel<GaussianCopulaPolicy> {
        using Base = SaddlePointLossModel<GaussianCopulaPolicy>;
        using Base::Base;
        using Base::CumGen1stDerivative;
        using Base::CumGen2ndDerivative;
        using Base::CumGen3rdDerivative;
        using Base::CumGen4thDerivative;
        using Base::CumulantGenerating;
        using Base::conditionalExpectedLoss;
        using Base::conditionalExpectedTrancheLoss;
        using Base::expectedShortfallFullPortfolioCond;
        using Base::expectedShortfallSplitCond;
        using Base::expectedShortfallTrancheCond;
        using Base::findSaddle;
        using Base::probDensityCond;
        using Base::probOverLossCond;
        using Base::probOverLossPortfCond;
        using Base::probOverLossPortfCond1stOrder;
        using Base::splitLossCond;
    };

}

int main() {
    ReferenceWriter out("experimental/credit/saddlepoint_basket", QL_VERSION,
                        "saddlepoint_basket_probe.cpp");

    const Date asof(15, June, 2010);
    Settings::instance().evaluationDate() = asof;

    const std::vector<Real> notionals = {100.0, 150.0, 80.0, 120.0, 50.0};
    const std::vector<Real> hazards = {0.01, 0.03, 0.05, 0.02, 0.08};
    const std::vector<Real> recoveries = {0.4, 0.4, 0.35, 0.5, 0.2};
    const std::vector<Real> loadings = {0.4, 0.5, 0.3, 0.6, 0.45};

    std::vector<std::string> names;
    auto pool = ext::make_shared<Pool>();
    const NorthAmericaCorpDefaultKey key(EURCurrency(), SeniorSec, Period(), 1.);
    for (Size i = 0; i < notionals.size(); ++i) {
        names.push_back("issuer-" + std::to_string(i));
        std::vector<std::pair<DefaultProbKey, Handle<DefaultProbabilityTermStructure>>> curves;
        curves.emplace_back(key, Handle<DefaultProbabilityTermStructure>(
            ext::make_shared<FlatHazardRate>(asof, hazards[i], Actual360())));
        pool->add(names.back(), Issuer(curves), key);
    }
    std::vector<std::vector<Real>> weights;
    for (Real w : loadings)
        weights.push_back({w});

    const Date horizon = asof + 3 * Years;
    out.addCase("inputs", json::object(),
                {{"notionals", notionals}, {"hazards", hazards}, {"recoveries", recoveries},
                 {"loadings", loadings}, {"horizon", horizon.serialNumber()}});

    struct Tranche { std::string name; Real attach, detach; };
    for (const Tranche& tranche : {Tranche{"whole", 0.0, 1.0}, Tranche{"equity", 0.0, 0.1},
                                   Tranche{"mezzanine", 0.05, 0.3}}) {
        auto copula = ext::make_shared<ConstantLossLatentmodel<GaussianCopulaPolicy>>(
            weights, recoveries, LatentModelIntegrationType::GaussianQuadrature);
        auto model = ext::make_shared<OpenModel>(copula);
        auto basket = ext::make_shared<Basket>(asof, names, notionals, pool,
                                               tranche.attach, tranche.detach);
        basket->setLossModel(model);

        // the first call gives the model the values of the basket
        json r;
        r["expectedTrancheLoss"] = number(basket->expectedTrancheLoss(horizon));
        for (Real x : {0.0, 0.1, 0.4, 0.8, 1.0})
            r["probOverLoss"].push_back(number(model->probOverLoss(horizon, x)));
        for (Real loss : {0.0, 20.0, 60.0, 150.0, 290.0, 310.0, 500.0}) {
            r["probOverPortfLoss"].push_back(number(model->probOverPortfLoss(horizon, loss)));
            if (loss < 300.0)
                r["probDensity"].push_back(number(model->probDensity(horizon, loss)));
        }
        for (Real loss : {0.0, 30.0, 120.0})
            r["splitVaRLevel"].push_back(model->splitVaRLevel(horizon, loss));
        for (Real p : {0.5, 0.9, 0.95, 0.99}) {
            r["percentile"].push_back(number(model->percentile(horizon, p)));
            r["expectedShortfall"].push_back(number(model->expectedShortfall(horizon, p)));
        }
        r["percentileToday"] = number(model->percentile(asof, 0.9));
        for (Real s : {-3.0, 0.0, 0.5, 4.0})
            r["cumulants"].push_back({number(model->CumulantGenerating(horizon, s)),
                                      number(model->CumGen1stDerivative(horizon, s)),
                                      number(model->CumGen2ndDerivative(horizon, s)),
                                      number(model->CumGen3rdDerivative(horizon, s)),
                                      number(model->CumGen4thDerivative(horizon, s))});

        std::vector<Real> inv = basket->remainingProbabilities(horizon);
        for (Size i = 0; i < inv.size(); ++i)
            inv[i] = copula->inverseCumulativeY(inv[i], i);
        r["conditional"] = json::array();
        for (Real m : {-2.0, 0.0, 1.0}) {
            const std::vector<Real> factor = {m};
            json c;
            c["factor"] = m;
            c["conditionalExpectedLoss"] = number(model->conditionalExpectedLoss(inv, factor));
            c["conditionalExpectedTrancheLoss"] =
                number(model->conditionalExpectedTrancheLoss(inv, factor));
            c["losses"] = json::array();
            for (Real loss : {0.0, 10.0, 60.0, 200.0, 299.0}) {
                json l;
                l["loss"] = loss;
                l["findSaddle"] = number(model->findSaddle(inv, loss / 500.0, factor));
                l["probOverLossPortfCond"] = number(model->probOverLossPortfCond(inv, loss, factor));
                l["probOverLossPortfCond1stOrder"] =
                    number(model->probOverLossPortfCond1stOrder(inv, loss, factor));
                l["probOverLossCond"] = number(model->probOverLossCond(inv, loss / 500.0, factor));
                l["probDensityCond"] = number(model->probDensityCond(inv, loss, factor));
                l["splitLossCond"] = model->splitLossCond(inv, loss, factor);
                l["expectedShortfallFullPortfolioCond"] =
                    number(model->expectedShortfallFullPortfolioCond(inv, loss, factor));
                l["expectedShortfallTrancheCond"] =
                    number(model->expectedShortfallTrancheCond(inv, loss, 0.9, factor));
                l["expectedShortfallSplitCond"] =
                    model->expectedShortfallSplitCond(inv, loss, factor);
                c["losses"].push_back(l);
            }
            r["conditional"].push_back(c);
        }
        json distribution = json::array();
        Size k = 0;
        for (const auto& point : model->lossDistribution(horizon))
            if (k++ % 25 == 0)
                distribution.push_back({number(point.first), number(point.second)});
        r["lossDistributionSize"] = k;
        r["lossDistribution"] = distribution;
        out.addCase(tranche.name, {{"attach", tranche.attach}, {"detach", tranche.detach}}, r);
    }

    out.write();
    return 0;
}
