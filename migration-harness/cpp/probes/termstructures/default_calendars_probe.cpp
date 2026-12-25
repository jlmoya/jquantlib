// migration-harness/cpp/probes/termstructures/default_calendars_probe.cpp
// Calendars and day counters of term structures that were not given any.

#include <ql/version.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/flathazardrate.hpp>
#include <ql/termstructures/credit/interpolateddefaultdensitycurve.hpp>
#include <ql/termstructures/credit/interpolatedhazardratecurve.hpp>
#include <ql/termstructures/credit/interpolatedsurvivalprobabilitycurve.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/forwardstructure.hpp>
#include <ql/termstructures/yield/zeroyieldstructure.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    struct Yield : YieldTermStructure {
        template <class... Args>
        explicit Yield(Args... args) : YieldTermStructure(args...) {}
        Date maxDate() const override { return Date::maxDate(); }
        DiscountFactor discountImpl(Time) const override { return 1.0; }
    };

    struct Zero : ZeroYieldStructure {
        template <class... Args>
        explicit Zero(Args... args) : ZeroYieldStructure(args...) {}
        Date maxDate() const override { return Date::maxDate(); }
        Rate zeroYieldImpl(Time) const override { return 0.01; }
    };

    struct Forward : ForwardRateStructure {
        template <class... Args>
        explicit Forward(Args... args) : ForwardRateStructure(args...) {}
        Date maxDate() const override { return Date::maxDate(); }
        Rate forwardImpl(Time) const override { return 0.01; }
    };

    json of(const TermStructure& ts) {
        return {{"calendar", ts.calendar().empty() ? "none" : ts.calendar().name()},
                {"day counter", ts.dayCounter().empty() ? "none" : ts.dayCounter().name()},
                {"reference date", error([&] { ts.referenceDate(); }) == "no error" ?
                                       json(ts.referenceDate().serialNumber()) :
                                       json(error([&] { ts.referenceDate(); }))},
                {"settlement days", error([&] { ts.settlementDays(); }) == "no error" ?
                                        json(ts.settlementDays()) :
                                        json(error([&] { ts.settlementDays(); }))}};
    }

}

int main() {
    ReferenceWriter out("termstructures/default_calendars", QL_VERSION, "default_calendars_probe");
    // a Friday
    const Date today(18, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET target;
    const Actual365Fixed dc;
    const std::vector<Date> dates = {today, today + 365, today + 730};
    const std::vector<Real> hazard = {0.01, 0.02, 0.03}, survival = {1.0, 0.98, 0.95};
    const Handle<Quote> quote(ext::make_shared<SimpleQuote>(0.2));

    const auto add = [&](const std::string& name, const TermStructure& ts) { out.addCase(name, json::object(), of(ts)); };
    add("yield", Yield());
    add("yield, date", Yield(today));
    add("yield, days", Yield(Natural(2), Calendar(target)));
    add("zero", Zero());
    add("zero, date", Zero(today));
    add("zero, days", Zero(Natural(2), Calendar(target)));
    add("forward", Forward());
    add("forward, date", Forward(today));
    add("forward, days", Forward(Natural(2), Calendar(target)));
    add("flat forward, quote", FlatForward(today, quote, dc));
    add("flat forward, number", FlatForward(today, 0.05, dc));
    add("flat forward, days", FlatForward(2, target, 0.05, dc));
    add("flat hazard, quote", FlatHazardRate(today, quote, dc));
    add("flat hazard, number", FlatHazardRate(today, 0.02, dc));
    add("hazard", InterpolatedHazardRateCurve<BackwardFlat>(dates, hazard, dc));
    add("survival", InterpolatedSurvivalProbabilityCurve<LogLinear>(dates, survival, dc));
    add("density", InterpolatedDefaultDensityCurve<Linear>(dates, hazard, dc));
    add("local, date, number", LocalConstantVol(today, 0.2, dc));
    add("local, date, quote", LocalConstantVol(today, quote, dc));
    add("local, days, number", LocalConstantVol(2, target, 0.2, dc));
    add("local, days, quote", LocalConstantVol(2, target, quote, dc));
    add("local, days without calendar", LocalConstantVol(2, Calendar(), 0.2, dc));
    out.addCase("refused", json::object(),
                {{"flat forward, days without calendar", error([&] { FlatForward(2, Calendar(), 0.05, dc); })}});

    out.write();
    return 0;
}
