// migration-harness/cpp/probes/instruments/make_swaption_index_probe.cpp
// What MakeSwaption takes from the swap index: its curves, the overnight swap of an overnight index, and the kind of
// ibor coupon asked for.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/makeswaption.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/pricingengines/swaption/blackswaptionengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("instruments/make_swaption_index", QL_VERSION, "make_swaption_index_probe");
    const Date today(16, March, 2024); // a Saturday
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.030, Actual365Fixed())),
        discount(ext::make_shared<FlatForward>(today, 0.055, Actual365Fixed())),
        third(ext::make_shared<FlatForward>(today, 0.040, Actual365Fixed())), none;

    const auto one = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward);
    const auto two = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, forward, discount);
    const auto empty = ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, none);
    const auto overnight = ext::make_shared<OvernightIndexedSwapIndex>("SofrSwap", 5 * Years, 2, USDCurrency(),
                                                                       ext::make_shared<Sofr>(forward));

    typedef std::function<MakeSwaption&(MakeSwaption&)> Set;
    const auto emit = [&](const std::string& name, const ext::shared_ptr<SwapIndex>& index, Rate strike,
                          const Set& set, bool byDate = false) {
        json e = json::object();
        try {
            MakeSwaption maker = byDate ? MakeSwaption(index, Date(17, June, 2026), strike)
                                        : MakeSwaption(index, 2 * Years, strike);
            maker.withNominal(100.0).withPricingEngine(
                ext::make_shared<BlackSwaptionEngine>(discount, 0.20));
            const ext::shared_ptr<Swaption> swaption = set(maker);
            const auto swap = swaption->underlying();
            swap->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(third)); // neither ATM swap is worth zero on it
            const Real swapNpv = swap->NPV(); // before the swaption's engine gives the swap its own curve
            json fixedDates = json::array(), floatDates = json::array(), floats = json::array();
            for (const auto& cf : swap->fixedLeg())
                fixedDates.push_back(cf->date().serialNumber());
            for (const auto& cf : swap->floatingLeg()) {
                floatDates.push_back(cf->date().serialNumber());
                floats.push_back(cf->amount());
            }
            e = {{"npv", swaption->NPV()},
                 {"exercise", swaption->exercise()->date(0).serialNumber()},
                 {"fixed_rate", swap->fixedRate()},
                 {"type", static_cast<int>(swap->type())},
                 {"swap_npv", swapNpv},
                 {"start", swap->startDate().serialNumber()},
                 {"fixed_dates", fixedDates},
                 {"floating_dates", floatDates},
                 {"floating_amounts", floats}};
        } catch (std::exception& x) {
            e = {{"error", x.what()}};
        }
        out.addCase(name, json::object(), e);
    };
    const Set same = [](MakeSwaption& m) -> MakeSwaption& { return m; };
    const Real atm = Null<Real>();
    emit("atm", one, atm, same);
    emit("atm_two_curves", two, atm, same);
    emit("atm_no_curve", empty, atm, same);
    emit("strike_two_curves", two, 0.028, same);
    emit("indexed_coupons", two, atm, [](MakeSwaption& m) -> MakeSwaption& { return m.withIndexedCoupons(); });
    emit("par_coupons", two, atm, [](MakeSwaption& m) -> MakeSwaption& { return m.withAtParCoupons(); });
    emit("receiver_by_date", two, atm,
         [](MakeSwaption& m) -> MakeSwaption& { return m.withUnderlyingType(Swap::Receiver); }, true);
    emit("exercise_date", two, 0.03,
         [](MakeSwaption& m) -> MakeSwaption& { return m.withExerciseDate(Date(1, June, 2026)); }, true);
    emit("exercise_date_too_late", two, 0.03,
         [](MakeSwaption& m) -> MakeSwaption& { return m.withExerciseDate(Date(18, June, 2026)); }, true);
    emit("exercise_calendar", two, atm, [](MakeSwaption& m) -> MakeSwaption& {
        return m.withExerciseCalendar(UnitedStates(UnitedStates::GovernmentBond)).withOptionConvention(Preceding);
    });
    emit("overnight_atm", overnight, atm, same);
    emit("overnight_receiver", overnight, 0.031,
         [](MakeSwaption& m) -> MakeSwaption& { return m.withUnderlyingType(Swap::Receiver); }, true);
    out.write();
    return 0;
}
