// migration-harness/cpp/probes/termstructures/settlement_days_probe.cpp
// The settlement days of term structures built on a date, which have none, and on a number of days; and those of the
// structures that add a spread to them or shift them.

#include <ql/version.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/optionlet/constantoptionletvol.hpp>
#include <ql/termstructures/volatility/optionlet/spreadedoptionletvol.hpp>
#include <ql/termstructures/volatility/swaption/spreadedswaptionvol.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/forwardspreadedtermstructure.hpp>
#include <ql/termstructures/yield/impliedtermstructure.hpp>
#include <ql/termstructures/yield/zerospreadedtermstructure.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json days(const TermStructure& ts) {
        json e;
        try {
            e["settlement_days"] = ts.settlementDays();
        } catch (std::exception& error) {
            e["settlement_days"] = std::string(error.what());
        }
        e["reference_date"] = ts.referenceDate().serialNumber();
        return e;
    }
}

int main() {
    ReferenceWriter out("termstructures/settlement_days", QL_VERSION, "settlement_days_probe");
    const Date today(12, January, 2024);
    Settings::instance().evaluationDate() = today;
    const Date later(15, July, 2025);
    const Calendar cal = TARGET();
    const DayCounter dc = Actual365Fixed();
    Handle<Quote> spread(ext::make_shared<SimpleQuote>(0.01));
    const auto yield = [&](const ext::shared_ptr<YieldTermStructure>& ts) {
        json e = days(*ts);
        e["value"] = ts->discount(later);
        return e;
    };
    const auto optionlet = [&](const ext::shared_ptr<OptionletVolatilityStructure>& ts) {
        json e = days(*ts);
        e["value"] = ts->volatility(later, 0.03);
        return e;
    };
    const auto swaption = [&](const ext::shared_ptr<SwaptionVolatilityStructure>& ts) {
        json e = days(*ts);
        e["value"] = ts->volatility(later, 5 * Years, 0.03);
        return e;
    };

    // -1 stands for the constructors that take a reference date
    for (Integer n : {-1, 0, 2}) {
        json e;
        Handle<YieldTermStructure> curve(
            n < 0 ? ext::make_shared<FlatForward>(today, 0.03, dc) :
                    ext::make_shared<FlatForward>(Natural(n), cal, 0.03, dc));
        e["flat_forward"] = yield(*curve);
        e["zero_spreaded"] = yield(ext::make_shared<ZeroSpreadedTermStructure>(curve, spread));
        e["forward_spreaded"] = yield(ext::make_shared<ForwardSpreadedTermStructure>(curve, spread));
        e["implied"] = yield(ext::make_shared<ImpliedTermStructure>(curve, Date(15, March, 2024)));

        Handle<OptionletVolatilityStructure> caplets(
            n < 0 ? ext::make_shared<ConstantOptionletVolatility>(today, cal, Following, 0.2, dc) :
                    ext::make_shared<ConstantOptionletVolatility>(Natural(n), cal, Following, 0.2, dc));
        e["constant_optionlet"] = optionlet(*caplets);
        e["spreaded_optionlet"] = optionlet(ext::make_shared<SpreadedOptionletVolatility>(caplets, spread));

        Handle<SwaptionVolatilityStructure> swaptions(
            n < 0 ? ext::make_shared<ConstantSwaptionVolatility>(today, cal, Following, 0.2, dc) :
                    ext::make_shared<ConstantSwaptionVolatility>(Natural(n), cal, Following, 0.2, dc));
        e["constant_swaption"] = swaption(*swaptions);
        e["spreaded_swaption"] = swaption(ext::make_shared<SpreadedSwaptionVolatility>(swaptions, spread));
        out.addCase(n < 0 ? "reference_date" : "settlement_days_" + std::to_string(n), json::object(), e);
    }
    out.write();
    return 0;
}
