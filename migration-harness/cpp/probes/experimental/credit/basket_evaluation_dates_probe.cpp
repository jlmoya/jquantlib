// migration-harness/cpp/probes/experimental/credit/basket_evaluation_dates_probe.cpp
// What is left of a basket with two defaults at each of several evaluation dates, one of them before its inception.

#include "../../common.hpp"
#include <ql/currencies/america.hpp>
#include <ql/experimental/credit/basket.hpp>
#include <ql/experimental/credit/pool.hpp>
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

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/basket_evaluation_dates", QL_VERSION,
                                      "experimental/credit/basket_evaluation_dates_probe.cpp");
    Settings::instance().evaluationDate() = Date(1, July, 2024);
    const DefaultProbKey key = NorthAmericaCorpDefaultKey(USDCurrency(), SeniorSec, Period(0, Weeks), 1);
    const auto pool = ext::make_shared<Pool>();
    std::vector<std::string> names;
    for (Size i = 0; i < HAZARDS.size(); ++i) {
        std::vector<Issuer::key_curve_pair> curves;
        curves.emplace_back(key, Handle<DefaultProbabilityTermStructure>(
                                     ext::make_shared<FlatHazardRate>(START, HAZARDS[i], Actual365Fixed())));
        DefaultEventSet events;
        if (i == 1)
            events.insert(ext::make_shared<BankruptcyEvent>(Date(1, March, 2024), USDCurrency(), SeniorSec,
                                                            Date(2, April, 2024), 0.35));
        if (i == 3)
            events.insert(ext::make_shared<BankruptcyEvent>(Date(3, June, 2024), USDCurrency(), SeniorSec, Date(),
                                                            0.5));
        names.push_back("N" + std::to_string(i));
        pool->add(names.back(), Issuer(curves, events), key);
    }
    const Basket basket(START, names, NOTIONALS, pool, 0.05, 0.3, ext::make_shared<FaceValueClaim>());

    Size i = 0;
    for (const Date& d : {Date(1, July, 2024), Date(10, January, 2024), Date(15, January, 2024), Date(1, May, 2024),
                          Date(14, January, 2024), Date(4, June, 2024)}) {
        json expected;
        try {
            Settings::instance().evaluationDate() = d;
            expected = {{"live_list", basket.liveList()},
                        {"names", basket.remainingNames()},
                        {"notionals", basket.remainingNotionals()},
                        {"notional", basket.remainingNotional()},
                        {"settled_loss", basket.settledLoss()},
                        {"cumulated_loss", basket.cumulatedLoss()},
                        {"size", basket.remainingSize()},
                        {"keys", basket.remainingDefaultKeys().size()},
                        {"attachment", basket.remainingAttachmentAmount()},
                        {"detachment", basket.remainingDetachmentAmount()}};
        } catch (const std::exception& e) {
            expected = {{"error", e.what()}};
        }
        out.addCase(std::to_string(i++), {{"date", d.serialNumber()}}, expected);
    }
    out.write();
    return 0;
}
