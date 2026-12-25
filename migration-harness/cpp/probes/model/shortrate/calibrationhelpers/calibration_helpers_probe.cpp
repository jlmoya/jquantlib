// migration-harness/cpp/probes/model/shortrate/calibrationhelpers/calibration_helpers_probe.cpp
// Swaption and cap helpers: settlement days, overnight indexes, normal volatilities, errors and times.

#include <ql/version.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/overnightindexedswap.hpp>
#include <ql/models/shortrate/calibrationhelpers/caphelper.hpp>
#include <ql/models/shortrate/calibrationhelpers/swaptionhelper.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/capfloor/analyticcapfloorengine.hpp>
#include <ql/pricingengines/swaption/blackswaptionengine.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    const Date today(16, September, 2015);

    Handle<Quote> quote(Real x) { return Handle<Quote>(ext::make_shared<SimpleQuote>(x)); }

    json times(const BlackCalibrationHelper& h) {
        std::list<Time> l{0.5};
        h.addTimesTo(l);
        return std::vector<Time>(l.begin(), l.end());
    }

    json dates(const Schedule& s) {
        json j = json::array();
        for (const Date& d : s.dates())
            j.push_back(d.serialNumber());
        return j;
    }
}

int main() {
    ReferenceWriter out("model/shortrate/calibrationhelpers/calibration_helpers", QL_VERSION,
                        "calibration_helpers_probe");
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto estr = ext::make_shared<Estr>(curve);
    const DayCounter thirty360 = Thirty360(Thirty360::BondBasis), actual360 = Actual360();
    const auto model = ext::make_shared<HullWhite>(curve, 0.05, 0.008);
    const auto jamshidian = ext::make_shared<JamshidianSwaptionEngine>(model);
    const auto capEngine = ext::make_shared<AnalyticCapFloorEngine>(model);

    const std::vector<std::pair<std::string, BlackCalibrationHelper::CalibrationErrorType>> errors{
        {"relative price", BlackCalibrationHelper::RelativePriceError},
        {"price", BlackCalibrationHelper::PriceError},
        {"implied volatility", BlackCalibrationHelper::ImpliedVolError}};
    struct Volatility_ {
        std::string name;
        VolatilityType type;
        Real value, shift;
    };
    const std::vector<Volatility_> volatilities{{"lognormal", ShiftedLognormal, 0.25, 0.0},
                                                {"shifted lognormal", ShiftedLognormal, 0.15, 0.02},
                                                {"normal", Normal, 0.0075, 0.0},
                                                {"normal, far away", Normal, 0.49, 0.0}};
    for (const auto& v : volatilities) {
        for (const auto& e : errors) {
            SwaptionHelper swaption(2 * Years, 5 * Years, quote(v.value), euribor, 1 * Years, thirty360, actual360,
                                    curve, e.second, Null<Real>(), 1.0, v.type, v.shift);
            swaption.setPricingEngine(jamshidian);
            CapHelper cap(5 * Years, quote(v.value), euribor, Annual, thirty360, false, curve, e.second, v.type,
                          v.shift);
            cap.setPricingEngine(capEngine);
            out.addCase(v.name + ", " + e.first, json::object(),
                        json{{"swaption", swaption.calibrationError()},
                             {"swaptionMarket", swaption.marketValue()},
                             {"swaptionModel", swaption.modelValue()},
                             {"cap", cap.calibrationError()},
                             {"capMarket", cap.marketValue()},
                             {"capModel", cap.modelValue()}});
        }
    }

    // the first exercise is a Good Friday, the second a Saturday
    const std::vector<Date> exercises{{14, April, 2017}, {16, September, 2017}, {18, September, 2017}};
    for (Size i = 0; i < exercises.size(); ++i) {
        for (const Natural days : {Natural(Null<Size>()), Natural(0), Natural(5)}) {
            const std::string name = "exercise " + std::to_string(i) + ", settlement days " +
                                     (days == Natural(Null<Size>()) ? std::string("none") : std::to_string(days));
            const SwaptionHelper toLength(exercises[i], 5 * Years, quote(0.25), euribor, 1 * Years, thirty360,
                                          actual360, curve, BlackCalibrationHelper::RelativePriceError, 0.035, 100.0,
                                          ShiftedLognormal, 0.0, days);
            const SwaptionHelper toDate(exercises[i], Date(20, September, 2021), quote(0.25), euribor, 1 * Years,
                                        thirty360, actual360, curve, BlackCalibrationHelper::RelativePriceError,
                                        0.025, 100.0, ShiftedLognormal, 0.0, days);
            out.addCase(name, json::object(),
                        json{{"length", dates(toLength.underlying()->fixedSchedule())},
                             {"lengthValue", toLength.marketValue()},
                             {"lengthPayer", toLength.underlying()->type() == Swap::Payer},
                             {"date", dates(toDate.underlying()->floatingSchedule())},
                             {"dateValue", toDate.marketValue()},
                             {"datePayer", toDate.underlying()->type() == Swap::Payer}});
        }
    }

    const auto black = ext::make_shared<BlackSwaptionEngine>(curve, 0.20);
    for (const auto averaging : {RateAveraging::Simple, RateAveraging::Compound}) {
        SwaptionHelper h(2 * Years, 5 * Years, quote(0.25), estr, 1 * Years, actual360, actual360, curve,
                         BlackCalibrationHelper::RelativePriceError, Null<Real>(), 1.0, ShiftedLognormal, 0.0,
                         Null<Size>(), averaging);
        h.setPricingEngine(black);
        const auto swap = ext::dynamic_pointer_cast<OvernightIndexedSwap>(h.underlying());
        out.addCase(averaging == RateAveraging::Simple ? "overnight, simple" : "overnight, compound",
                    json::object(),
                    json{{"rate", swap->fixedRate()},
                         {"overnightDates", swap->overnightSchedule().size()},
                         {"lastOvernightDate", swap->overnightSchedule().dates().back().serialNumber()},
                         {"floatingCashFlows", swap->overnightLeg().size()},
                         {"market", h.marketValue()},
                         {"model", h.modelValue()},
                         {"error", h.calibrationError()}});
    }

    const SwaptionHelper swaption(2 * Years, 5 * Years, quote(0.25), euribor, 1 * Years, thirty360, actual360, curve);
    out.addCase("times of a swaption", json::object(), times(swaption));
    out.addCase("times of a cap", json::object(),
                times(CapHelper(3 * Years, quote(0.25), euribor, Annual, thirty360, true, curve)));

    // a price from the volatility does not change the engine
    SwaptionHelper engine(2 * Years, 5 * Years, quote(0.25), euribor, 1 * Years, thirty360, actual360, curve);
    engine.setPricingEngine(jamshidian);
    const Real modelValue = engine.modelValue();
    const Real price = engine.blackPrice(0.30);
    out.addCase("a price in between", json::object(),
                json{{"model", modelValue}, {"black", price}, {"after", engine.swaption()->NPV()}});
    try {
        SwaptionHelper none(2 * Years, 5 * Years, quote(0.25), euribor, 1 * Years, thirty360, actual360, curve);
        none.marketValue();
        none.swaption()->NPV();
        out.addCase("no engine", json::object(), "no error");
    } catch (const std::exception& e) {
        out.addCase("no engine", json::object(), e.what());
    }
    out.write();
    return 0;
}
