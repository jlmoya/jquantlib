// migration-harness/cpp/probes/termstructures/volatility/abcd_atm_vol_curve_probe.cpp
// Abcd at-the-money volatility curve while its quotes, their handles and the evaluation date change. The option dates
// after a move of the evaluation date come from the reference date before it.

#include <ql/version.hpp>
#include <functional>
#include <ql/experimental/volatility/abcdatmvolcurve.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/time/calendars/target.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json get(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception&) {
            return "error";
        }
    }

    struct Counter : Observer {
        int count = 0;
        void update() override { ++count; }
    };

    json state(const AbcdAtmVolCurve& c, Counter& counter) {
        json e = {{"notifications", counter.count}};
        json dates = json::array(), vols = json::array(), variances = json::array();
        for (const Time t : {0.0, 0.4, 1.0, 2.5, 6.0, 12.0}) {
            vols.push_back(get([&] { return c.atmVol(t, true); }));
            variances.push_back(get([&] { return c.atmVariance(t, true); }));
        }
        for (const Date& d : c.optionDates())
            dates.push_back(d.serialNumber());
        e["atmVol"] = vols;
        e["atmVariance"] = variances;
        e["optionDates"] = dates;
        e["optionTimes"] = c.optionTimes();
        e["tenorsInInterpolation"] = c.optionTenorsInInterpolation().size();
        e["k"] = c.k();
        e["kAt3"] = c.k(3.0);
        e["kAt20"] = get([&] { return c.k(20.0); });
        e["abcd"] = {c.a(), c.b(), c.c(), c.d()};
        e["rmsError"] = c.rmsError();
        e["maxError"] = c.maxError();
        e["endCriteria"] = (int)c.endCriteria();
        e["maxDate"] = c.maxDate().serialNumber();
        e["referenceDate"] = c.referenceDate().serialNumber();
        return e;
    }
}

int main() {
    ReferenceWriter out("termstructures/volatility/abcd_atm_vol_curve", QL_VERSION, "abcd_atm_vol_curve_probe");
    const Date today(15, January, 2026);
    const std::vector<Period> tenors = {1 * Years, 2 * Years, 3 * Years, 5 * Years, 7 * Years, 10 * Years};
    for (const bool all : {true, false}) {
        Settings::instance().evaluationDate() = today;
        std::vector<ext::shared_ptr<SimpleQuote>> quotes;
        std::vector<Handle<Quote>> handles;
        for (const Real v : {0.160, 0.170, 0.165, 0.155, 0.145, 0.135}) {
            quotes.push_back(ext::make_shared<SimpleQuote>(v));
            handles.emplace_back(quotes.back());
        }
        RelinkableHandle<Quote> relinkable(quotes[3]);
        handles[3] = relinkable;
        const auto curve = ext::make_shared<AbcdAtmVolCurve>(
            2, TARGET(), tenors, handles,
            all ? std::vector<bool>(1, true) : std::vector<bool>{true, true, false, true, true, true});
        Counter counter;
        counter.registerWith(curve);
        json steps = json::array();
        steps.push_back(state(*curve, counter));
        quotes[1]->setValue(0.172);
        steps.push_back(state(*curve, counter));
        relinkable.linkTo(ext::make_shared<SimpleQuote>(0.153));
        steps.push_back(state(*curve, counter));
        quotes[3]->setValue(0.5);
        steps.push_back(state(*curve, counter));
        for (const Integer days : {40, 70, 100}) {
            Settings::instance().evaluationDate() = today + days;
            steps.push_back(state(*curve, counter));
        }
        out.addCase(all ? "all tenors" : "without the third", {{"settlementDays", 2}}, steps);
    }
    out.write();
    return 0;
}
