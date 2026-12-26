// migration-harness/cpp/probes/instruments/asset_swap_deal_maturity_probe.cpp
// Asset swaps that end before the bond: the schedule is cut, the skipped coupon accrues to the end of the deal.

#include <ql/version.hpp>
#include <ql/cashflows/coupon.hpp>
#include <ql/indexes/ibor/eonia.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/assetswap.hpp>
#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/pricingengines/bond/discountingbondengine.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("instruments/asset_swap_deal_maturity", QL_VERSION, "asset_swap_deal_maturity_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto eonia = ext::make_shared<Eonia>(curve);
    const Schedule bondSchedule(Date(10, March, 2014), Date(10, March, 2020), 1 * Years, TARGET(), Unadjusted,
                                Unadjusted, DateGeneration::Backward, false);
    const auto bond = ext::make_shared<FixedRateBond>(2, 100.0, bondSchedule, std::vector<Rate>(1, 0.045),
                                                      Thirty360(Thirty360::BondBasis), Following, 100.0,
                                                      Date(10, March, 2014));
    bond->setPricingEngine(ext::make_shared<DiscountingBondEngine>(curve));
    const auto engine = ext::make_shared<DiscountingSwapEngine>(curve, ext::nullopt, bond->settlementDate(), today);
    const Schedule overnightSchedule(Date(18, September, 2015), Date(10, March, 2020), 1 * Years, TARGET(), Following,
                                     Following, DateGeneration::Backward, false);

    const auto dates = [](const Leg& leg) {
        json result = json::array();
        for (const auto& c : leg)
            result.push_back(c->date().serialNumber());
        return result;
    };
    const auto amounts = [](const Leg& leg) {
        json result = json::array();
        for (const auto& c : leg)
            result.push_back(c->amount());
        return result;
    };

    // none, the end, a coupon date, inside a coupon, a Saturday, the first months, too late, too early
    const std::vector<Date> maturities = {Date(),
                                          Date(10, March, 2020),
                                          Date(10, March, 2018),
                                          Date(5, July, 2018),
                                          Date(16, December, 2017),
                                          Date(20, November, 2015),
                                          Date(11, March, 2021),
                                          Date(18, September, 2015)};
    for (Size m = 0; m < maturities.size(); ++m) {
        for (int k = 0; k < 6; ++k) {
            const bool par = k % 2 == 0, overnight = k > 3;
            const Real repayment = k == 2 || k == 3 ? 97.5 : Null<Real>();
            const std::string name = "deal/" + std::to_string(m) + "/" + std::to_string(k);
            const json inputs = {{"maturity", maturities[m].serialNumber()},
                                 {"par", par},
                                 {"overnight", overnight},
                                 {"repayment", repayment != Null<Real>()}};
            try {
                AssetSwap swap(k != 1, bond, 103.0,
                               overnight ? ext::shared_ptr<IborIndex>(eonia) : ext::shared_ptr<IborIndex>(euribor),
                               0.001, overnight ? overnightSchedule : Schedule(), Actual365Fixed(), par,
                               k == 3 ? 0.8 : 1.0, repayment, maturities[m]);
                swap.setPricingEngine(engine);
                out.addCase(name, inputs,
                            {{"bond dates", dates(swap.bondLeg())},
                             {"bond amounts", amounts(swap.bondLeg())},
                             {"floating dates", dates(swap.floatingLeg())},
                             {"floating amounts", amounts(swap.floatingLeg())},
                             {"NPV", swap.NPV()},
                             {"fair spread", swap.fairSpread()},
                             {"fair clean price", swap.fairCleanPrice()},
                             {"fair repayment", swap.fairNonParRepayment()}});
            } catch (const std::exception& e) {
                out.addCase(name, inputs, e.what());
            }
        }
    }
    out.write();
    return 0;
}
