// migration-harness/cpp/probes/instruments/make_swap_overnight_index_probe.cpp
// What MakeVanillaSwap, MakeCapFloor and OptionletStripper1 build when they are given an overnight index: the kind of
// the floating coupons, their dates and rates, and the results of the instruments.

#include <ql/version.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/instruments/makecapfloor.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/pricingengines/capfloor/bacheliercapfloorengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/capfloor/capfloortermvolsurface.hpp>
#include <ql/termstructures/volatility/optionlet/optionletstripper1.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <string>
#include <vector>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

json legJson(const Leg& leg) {
    json kinds = json::array(), starts = json::array(), ends = json::array(), pays = json::array();
    json fixings = json::array(), rates = json::array(), amounts = json::array();
    for (const auto& cf : leg) {
        const auto c = ext::dynamic_pointer_cast<FloatingRateCoupon>(cf);
        kinds.push_back(ext::dynamic_pointer_cast<OvernightIndexedCoupon>(cf) ? "OvernightIndexedCoupon"
                        : ext::dynamic_pointer_cast<IborCoupon>(cf)           ? "IborCoupon"
                                                                              : "other");
        starts.push_back(c->accrualStartDate().serialNumber());
        ends.push_back(c->accrualEndDate().serialNumber());
        pays.push_back(c->date().serialNumber());
        fixings.push_back(c->fixingDate().serialNumber());
        rates.push_back(c->rate());
        amounts.push_back(c->amount());
    }
    return json{{"kinds", kinds},     {"starts", starts}, {"ends", ends},      {"payments", pays},
                {"fixings", fixings}, {"rates", rates},   {"amounts", amounts}};
}

json matrixJson(const Matrix& m) {
    json rows = json::array();
    for (Size i = 0; i < m.rows(); ++i)
        rows.push_back(std::vector<Real>(m.row_begin(i), m.row_end(i)));
    return rows;
}

} // namespace

int main() {
    ReferenceWriter out("instruments/make_swap_overnight_index", QL_VERSION, "make_swap_overnight_index_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<ZeroCurve>(
        std::vector<Date>{today, today + 2 * Years, today + 10 * Years}, std::vector<Rate>{0.02, 0.035, 0.03},
        Actual365Fixed()));
    const auto sofr = ext::make_shared<Sofr>(curve);

    // tenor of the floating leg: that of the index (one day), or quarterly
    for (const std::string& tenor : {"index", "3M"}) {
        MakeVanillaSwap makeSwap(3 * Months, sofr, 0.03);
        MakeCapFloor makeCap(CapFloor::Cap, 3 * Months, sofr, 0.021);
        if (tenor == "3M") {
            makeSwap = MakeVanillaSwap(1 * Years, sofr, 0.03);
            makeSwap.withFloatingLegTenor(3 * Months);
            makeCap = MakeCapFloor(CapFloor::Cap, 1 * Years, sofr, 0.021);
            makeCap.withTenor(3 * Months);
        }
        makeSwap.withNominal(1.0e6).withFloatingLegSpread(0.001);
        const ext::shared_ptr<VanillaSwap> swap = makeSwap;
        out.addCase("swap/" + tenor, json{{"floating_tenor", tenor}},
                    json{{"leg", legJson(swap->floatingLeg())}, {"npv", swap->NPV()}, {"fair_rate", swap->fairRate()}});

        makeCap.withNominal(1.0e6).withPricingEngine(
            ext::make_shared<BachelierCapFloorEngine>(curve, 0.01, Actual365Fixed()));
        const ext::shared_ptr<CapFloor> cap = makeCap;
        out.addCase("cap/" + tenor, json{{"floating_tenor", tenor}},
                    json{{"leg", legJson(cap->floatingLeg())}, {"npv", cap->NPV()}});
    }

    const std::vector<Period> tenors{6 * Months, 1 * Years, 2 * Years};
    const std::vector<Rate> strikes{0.01, 0.025, 0.04};
    Matrix vols(3, 3);
    for (Size i = 0; i < 3; ++i)
        for (Size j = 0; j < 3; ++j)
            vols[i][j] = 0.006 + 0.001 * Real(i) + 0.0005 * Real(j);
    const auto surface = ext::make_shared<CapFloorTermVolSurface>(
        0, UnitedStates(UnitedStates::GovernmentBond), ModifiedFollowing, tenors, strikes, vols, Actual365Fixed());
    const auto stripper = ext::make_shared<OptionletStripper1>(surface, sofr, Null<Rate>(), 1.0e-6, 100, curve, Normal,
                                                               0.0, true, Period(3, Months));
    json fixings = json::array(), payments = json::array();
    for (const Date& d : stripper->optionletFixingDates())
        fixings.push_back(d.serialNumber());
    for (const Date& d : stripper->optionletPaymentDates())
        payments.push_back(d.serialNumber());
    json stripped = json::array();
    for (Size i = 0; i < stripper->optionletMaturities(); ++i)
        stripped.push_back(stripper->optionletVolatilities(i));
    out.addCase("stripper", json{{"optionlet_frequency", "3M"}},
                json{{"fixings", fixings},
                     {"payments", payments},
                     {"accruals", stripper->optionletAccrualPeriods()},
                     {"atm", stripper->atmOptionletRates()},
                     {"switch_strike", stripper->switchStrike()},
                     {"cap_floor_prices", matrixJson(stripper->capFloorPrices())},
                     {"optionlet_prices", matrixJson(stripper->optionletPrices())},
                     {"volatilities", stripped}});
    out.write();
    return 0;
}
