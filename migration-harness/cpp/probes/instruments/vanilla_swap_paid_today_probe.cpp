// migration-harness/cpp/probes/instruments/vanilla_swap_paid_today_probe.cpp
// A vanilla swap from MakeVanillaSwap with coupons paid on the evaluation date. The engine of the maker leaves them
// out even if the settings include events of that date; an engine given by the caller follows the settings.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("instruments/vanilla_swap_paid_today", QL_VERSION, "vanilla_swap_paid_today_probe");
    const Date today(7, January, 2026);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> forecast(ext::make_shared<FlatForward>(today, 0.031, Actual365Fixed()));
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.027, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(forecast);
    euribor->addFixing(Date(3, January, 2025), 0.021);
    euribor->addFixing(Date(3, July, 2025), 0.022);
    euribor->addFixing(Date(5, January, 2026), 0.023);
    const auto make = [&] {
        return MakeVanillaSwap(5 * Years, euribor, 0.03).withEffectiveDate(Date(7, January, 2025)).withNominal(100.0);
    };
    json all = json::object();
    for (const bool include : {false, true}) {
        Settings::instance().includeReferenceDateEvents() = include;
        const ext::shared_ptr<VanillaSwap> own = make();
        const ext::shared_ptr<VanillaSwap> curve = make().withDiscountingTermStructure(discount);
        const ext::shared_ptr<VanillaSwap> engine =
            make().withPricingEngine(ext::make_shared<DiscountingSwapEngine>(discount));
        const ext::shared_ptr<VanillaSwap> fair = MakeVanillaSwap(5 * Years, euribor)
                                                      .withEffectiveDate(Date(7, January, 2025))
                                                      .withDiscountingTermStructure(discount);
        all[include ? "included" : "left_out"] = json{{"index_curve", own->NPV()},
                                                      {"discount_curve", curve->NPV()},
                                                      {"given_engine", engine->NPV()},
                                                      {"fair_rate", fair->fixedRate()}};
    }
    out.addCase("npv", json::object(), all);
    out.write();
    return 0;
}
