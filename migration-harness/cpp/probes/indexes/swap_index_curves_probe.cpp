// migration-harness/cpp/probes/indexes/swap_index_curves_probe.cpp
// Swap indexes with and without a discount curve of their own: fixing, underlying swap, copies with other curves or
// another tenor, and the fixing after the forwarding curve and the evaluation date moved.

#include <ql/version.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/swap/all.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

const Date today(29, January, 2026);

ext::shared_ptr<YieldTermStructure> sloped(Rate first, Rate last) {
    return ext::make_shared<InterpolatedZeroCurve<Linear>>(std::vector<Date>{today, today + 30 * Years},
                                                           std::vector<Rate>{first, last}, Actual365Fixed());
}

json facts(const SwapIndex& index, const Date& date = today + 1 * Weeks) {
    const Date fixing = index.fixingCalendar().adjust(date);
    const auto swap = index.underlyingSwap(fixing);
    return {{"name", index.name()},
            {"exogenous", index.exogenousDiscount()},
            {"has_forwarding", !index.forwardingTermStructure().empty()},
            {"has_discounting", !index.discountingTermStructure().empty()},
            {"fixing_date", fixing.serialNumber()},
            {"fixing", index.fixing(fixing)},
            {"npv", swap->NPV()},
            {"annuity", swap->fixedLegBPS()},
            {"maturity", index.maturityDate(index.valueDate(fixing)).serialNumber()}};
}

template <class Index>
void emit(ReferenceWriter& out, const std::string& name) {
    const Handle<YieldTermStructure> discount(sloped(0.03, 0.01)), other(sloped(0.02, 0.06));
    for (Integer years : {1, 5}) {
        Settings::instance().evaluationDate() = today;
        RelinkableHandle<YieldTermStructure> forward(sloped(0.01, 0.05));
        const Index one(years * Years, forward), two(years * Years, forward, discount);
        json e = {{"one_curve", facts(one)}, {"two_curves", facts(two)},
                  {"one_curve_forward", facts(*one.clone(other))}, {"two_curves_forward", facts(*two.clone(other))},
                  {"one_curve_both", facts(*one.clone(other, discount))},
                  {"one_curve_tenor", facts(*one.clone(10 * Years))},
                  {"two_curves_tenor", facts(*two.clone(10 * Years))}};
        forward.linkTo(sloped(0.04, 0.02));
        e["one_curve_relinked"] = facts(one);
        e["two_curves_relinked"] = facts(two);
        Settings::instance().evaluationDate() = today + 3;
        e["one_curve_moved"] = facts(one);
        e["two_curves_moved"] = facts(two);
        out.addCase(name + " " + std::to_string(years) + "Y", json::object(), e);
    }
}

}

int main() {
    ReferenceWriter out("indexes/swap_index_curves", QL_VERSION, "swap_index_curves_probe");
    emit<ChfLiborSwapIsdaFix>(out, "ChfLiborSwapIsdaFix");
    emit<EuriborSwapIsdaFixA>(out, "EuriborSwapIsdaFixA");
    emit<EuriborSwapIsdaFixB>(out, "EuriborSwapIsdaFixB");
    emit<EuriborSwapIfrFix>(out, "EuriborSwapIfrFix");
    emit<EurLiborSwapIsdaFixA>(out, "EurLiborSwapIsdaFixA");
    emit<EurLiborSwapIsdaFixB>(out, "EurLiborSwapIsdaFixB");
    emit<EurLiborSwapIfrFix>(out, "EurLiborSwapIfrFix");
    emit<GbpLiborSwapIsdaFix>(out, "GbpLiborSwapIsdaFix");
    emit<JpyLiborSwapIsdaFixAm>(out, "JpyLiborSwapIsdaFixAm");
    emit<JpyLiborSwapIsdaFixPm>(out, "JpyLiborSwapIsdaFixPm");
    emit<UsdLiborSwapIsdaFixAm>(out, "UsdLiborSwapIsdaFixAm");
    emit<UsdLiborSwapIsdaFixPm>(out, "UsdLiborSwapIsdaFixPm");

    // an overnight index as a swap index: the vanilla swap below, not the overnight indexed swap, gives the numbers;
    // the value date is the last business day of a month
    Settings::instance().evaluationDate() = today;
    const OvernightIndexedSwapIndex ois("probe", 2 * Years, 2, EURCurrency(), ext::make_shared<Estr>(
        Handle<YieldTermStructure>(sloped(0.01, 0.05))), true, RateAveraging::Simple);
    json e = {{"swap_index", facts(ois, Date(25, February, 2026))}};
    e["ois_maturity"] = ois.underlyingSwap(Date(25, February, 2026))->maturityDate().serialNumber();
    e["clone"] = facts(*ois.clone(Handle<YieldTermStructure>(sloped(0.02, 0.06))), Date(25, February, 2026));
    out.addCase("OvernightIndexedSwapIndex", json::object(), e);
    out.write();
    return 0;
}
