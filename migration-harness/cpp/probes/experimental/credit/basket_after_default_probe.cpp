// migration-harness/cpp/probes/experimental/credit/basket_after_default_probe.cpp
// A basket of which no name, one or two have defaulted, and what the loss models make of it. C++ takes the first
// names of the pool for the live ones when it asks for notionals and probabilities, whichever names have defaulted.

#include "../../common.hpp"
#include <ql/currencies/america.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/experimental/credit/binomiallossmodel.hpp>
#include <ql/experimental/credit/constantlosslatentmodel.hpp>
#include <ql/experimental/credit/pool.hpp>
#include <ql/experimental/credit/recursivelossmodel.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

typedef std::vector<Real> Row;

const Date START(15, January, 2024);
const Row HAZARDS = {0.008, 0.015, 0.025, 0.035, 0.06};
const Row NOTIONALS = {100.0, 150.0, 80.0, 200.0, 120.0};
const Row RECOVERIES = {0.4, 0.45, 0.35, 0.5, 0.2};

ext::shared_ptr<Basket> makeBasket(Size defaults) {
    const DefaultProbKey key = NorthAmericaCorpDefaultKey(USDCurrency(), SeniorSec, Period(0, Weeks), 1);
    auto pool = ext::make_shared<Pool>();
    std::vector<std::string> names;
    for (Size i = 0; i < HAZARDS.size(); ++i) {
        std::vector<Issuer::key_curve_pair> curves;
        curves.emplace_back(key, Handle<DefaultProbabilityTermStructure>(
                                     ext::make_shared<FlatHazardRate>(START, HAZARDS[i], Actual365Fixed())));
        DefaultEventSet events;
        if (i == 1 && defaults > 0) // settled
            events.insert(ext::make_shared<BankruptcyEvent>(Date(1, March, 2024), USDCurrency(), SeniorSec,
                                                            Date(2, April, 2024), 0.35));
        if (i == 3 && defaults > 1) // not settled
            events.insert(ext::make_shared<BankruptcyEvent>(Date(3, June, 2024), USDCurrency(), SeniorSec, Date(),
                                                            0.5));
        names.push_back("N" + std::to_string(i));
        pool->add(names.back(), Issuer(curves, events), key);
    }
    return ext::make_shared<Basket>(START, names, NOTIONALS, pool, 0.05, 0.3, ext::make_shared<FaceValueClaim>());
}

ext::shared_ptr<GaussianConstantLossLM> latentModel() {
    return ext::make_shared<GaussianConstantLossLM>(std::vector<Row>{{0.5}, {0.6}, {0.4}, {0.55}, {0.3}}, RECOVERIES,
                                                    LatentModelIntegrationType::GaussianQuadrature,
                                                    GaussianCopulaPolicy::initTraits());
}

ext::shared_ptr<DefaultLossModel> lossModel(const std::string& name) {
    if (name == "binomial") return ext::make_shared<GaussianBinomialLossModel>(latentModel());
    return ext::make_shared<RecursiveGaussLossModel>(latentModel());
}

json statistics(const Basket& basket, const Date& horizon) {
    Row losses, probabilities;
    for (const auto& point : basket.lossDistribution(horizon)) {
        losses.push_back(point.first);
        probabilities.push_back(point.second);
    }
    return {{"expected_tranche_loss", basket.expectedTrancheLoss(horizon)},
            {"losses", losses},
            {"probabilities", probabilities},
            {"percentile_95", basket.percentile(horizon, 0.95)}};
}

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/basket_after_default", QL_VERSION,
                                      "experimental/credit/basket_after_default_probe.cpp");
    Settings::instance().evaluationDate() = Date(1, July, 2024);
    const Date horizon = START + Period(5, Years);
    for (Size defaults : {0, 1, 2}) {
        const auto basket = makeBasket(defaults);
        basket->setLossModel(lossModel("binomial"));
        json expected = {{"live_list", basket->liveList()},
                         {"names", basket->remainingNames()},
                         {"notionals", basket->remainingNotionals()},
                         {"notionals_at_horizon", basket->remainingNotionals(horizon)},
                         {"probabilities", basket->remainingProbabilities(horizon)},
                         {"notional", basket->remainingNotional()},
                         {"settled_loss", basket->settledLoss()},
                         {"tranche_notional", basket->remainingTrancheNotional()},
                         {"attachment", basket->remainingAttachmentAmount()},
                         {"detachment", basket->remainingDetachmentAmount()},
                         {"binomial", statistics(*basket, horizon)}};
        basket->setLossModel(lossModel("recursive"));
        expected["recursive"] = statistics(*basket, horizon);
        out.addCase("defaults_" + std::to_string(defaults), {{"defaults", defaults}}, expected);
    }
    out.write();
    return 0;
}
