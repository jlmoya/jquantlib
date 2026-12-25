// migration-harness/cpp/probes/termstructures/volatility/adjusted_smile_section_probe.cpp
// Smile sections with another at-the-money level, over sources with their own density, a fixed and a moving reference
// date, and volatilities converted between types.

#include <ql/version.hpp>
#include <functional>
#include <ql/experimental/volatility/noarbsabrsmilesection.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/atmadjustedsmilesection.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/volatility/sabrsmilesection.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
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
}

int main() {
    ReferenceWriter out("termstructures/volatility/adjusted_smile_section", QL_VERSION,
                        "adjusted_smile_section_probe");
    const Date today(15, May, 2026), reference(1, April, 2026), expiry(15, May, 2028);
    Settings::instance().evaluationDate() = today;
    const std::vector<Real> sabr = {0.026, 0.5, 0.4, -0.1};

    for (const std::string source : {"noArbSabr", "sabrOnTime", "sabrFixed", "sabrMoving", "flat", "normal"})
        for (const std::string kind : {"same", "level", "recentred"}) {
            Settings::instance().evaluationDate() = today;
            ext::shared_ptr<SmileSection> s;
            if (source == "noArbSabr")
                s = ext::make_shared<NoArbSabrSmileSection>(2.0, 0.03, sabr);
            else if (source == "sabrOnTime")
                s = ext::make_shared<SabrSmileSection>(2.0, 0.03, sabr, 0.01);
            else if (source == "sabrFixed")
                s = ext::make_shared<SabrSmileSection>(expiry, 0.03, sabr, reference);
            else if (source == "sabrMoving")
                s = ext::make_shared<SabrSmileSection>(expiry, 0.03, sabr);
            else if (source == "flat")
                s = ext::make_shared<FlatSmileSection>(expiry, 0.2, Actual365Fixed(), today, 0.03);
            else
                s = ext::make_shared<FlatSmileSection>(2.0, 0.01, Actual365Fixed(), 0.03, Normal);
            const auto a = kind == "same"
                               ? ext::make_shared<AtmAdjustedSmileSection>(s)
                               : ext::make_shared<AtmAdjustedSmileSection>(s, 0.035, kind == "recentred");
            json values = json::array();
            for (const Rate k : {0.01, 0.03, 0.035, 0.06})
                values.push_back({{"strike", k},
                                  {"volatility", get([&] { return a->volatility(k); })},
                                  {"variance", get([&] { return a->variance(k); })},
                                  {"optionPrice", get([&] { return a->optionPrice(k, Option::Put, 0.95); })},
                                  {"digitalOptionPrice", get([&] { return a->digitalOptionPrice(k, Option::Put, 0.95); })},
                                  {"vega", get([&] { return a->vega(k, 0.95); })},
                                  {"density", get([&] { return a->density(k); })},
                                  {"densityWithGap", get([&] { return a->density(k, 0.95, 1.0e-3); })},
                                  {"normal", get([&] { return a->volatility(k, Normal); })},
                                  {"shifted", get([&] { return a->volatility(k, ShiftedLognormal, 0.02); })}});
            json e = {{"values", values},
                      {"atmLevel", a->atmLevel()},
                      {"exerciseDate", a->exerciseDate().serialNumber()},
                      {"exerciseTime", a->exerciseTime()},
                      {"referenceDate", get([&] { return a->referenceDate().serialNumber(); })}};
            Settings::instance().evaluationDate() = today + 40;
            e["laterExerciseTime"] = a->exerciseTime();
            e["laterReferenceDate"] = get([&] { return a->referenceDate().serialNumber(); });
            e["laterVariance"] = get([&] { return a->variance(0.05); });
            out.addCase(source + "/" + kind, {{"source", source}, {"kind", kind}}, e);
        }
    out.write();
    return 0;
}
