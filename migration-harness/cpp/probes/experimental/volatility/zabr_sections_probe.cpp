// migration-harness/cpp/probes/experimental/volatility/zabr_sections_probe.cpp
// ZabrModel for several strikes at once, which share one grid and one integration, and the four evaluations of
// ZabrSmileSection with their errors.

#include "../../common.hpp"
#include <ql/termstructures/volatility/zabr.hpp>
#include <ql/termstructures/volatility/zabrsmilesection.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    const std::vector<Real> strikes{-0.01, 0.0, 1e-7, 0.005, 0.02, 0.03, 0.035, 0.06, 0.3, 0.65};

    json result(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json section(const SmileSection& s) {
        json call = json::array(), put = json::array(), vol = json::array();
        for (Real k : strikes) {
            call.push_back(result([&] { return s.optionPrice(k); }));
            put.push_back(result([&] { return s.optionPrice(k, Option::Put, 0.9); }));
            vol.push_back(result([&] { return s.volatility(k); }));
        }
        return {{"call", call}, {"put", put}, {"volatility", vol}, {"atmLevel", s.atmLevel()},
                {"minStrike", s.minStrike()}, {"maxStrike", s.maxStrike()}};
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/volatility/zabr_sections", QL_VERSION, "zabr_sections_probe");
    for (Real gamma : {0.6, 1.0, 1.4}) {
        const ZabrModel m(5.0, 0.03, 0.08, 0.70, 0.20, -0.30, gamma);
        const std::vector<Real> k{0.0005, 0.01, 0.02, 0.03, 0.04, 0.08, 0.35};
        out.addCase("model, gamma " + std::to_string(gamma), {{"gamma", gamma}, {"strikes", k}},
                    {{"lognormal", m.lognormalVolatility(k)},
                     {"normal", m.normalVolatility(k)},
                     {"local", m.localVolatility(k)},
                     {"fd", m.fdPrice(k)},
                     {"fdOne", m.fdPrice(0.02)}});
        const std::vector<Real> p{0.08, 0.70, 0.20, -0.30, gamma};
        const std::string g = ", gamma " + std::to_string(gamma);
        out.addCase("lognormal" + g, {{"gamma", gamma}},
                    section(ZabrSmileSection<ZabrShortMaturityLognormal>(5.0, 0.03, p)));
        out.addCase("normal" + g, {{"gamma", gamma}},
                    section(ZabrSmileSection<ZabrShortMaturityNormal>(5.0, 0.03, p)));
        out.addCase("local" + g, {{"gamma", gamma}}, section(ZabrSmileSection<ZabrLocalVolatility>(5.0, 0.03, p)));
    }
    for (Real gamma : {0.9, 1.0, 1.4}) {
        const ZabrSmileSection<ZabrFullFd> full(5.0, 0.03, {0.08, 0.70, 0.20, -0.30, gamma}, {0.5, 1.0, 2.0, 5.0}, 1);
        json call = json::array();
        for (Real k : strikes)
            call.push_back(full.optionPrice(k));
        out.addCase("full, gamma " + std::to_string(gamma), {{"gamma", gamma}}, {{"call", call}});
    }
    const ZabrModel m(5.0, 0.03, 0.08, 0.70, 0.20, -0.30, 1.0);
    const ZabrModel one(5.0, 0.03, 0.08, 1.0, 0.20, -0.30, 1.0);
    out.addCase("errors", json::object(),
                {{"not ascending", result([&] { return m.normalVolatility(std::vector<Real>{0.02, 0.02}); })},
                 {"strike of zero with beta one", result([&] { return one.normalVolatility(0.0); })},
                 {"price of a negative strike", result([&] { return m.fdPrice(-0.01); })},
                 {"four parameters", result([&]() -> json {
                      return ZabrSmileSection<ZabrLocalVolatility>(5.0, 0.03, {0.08, 0.70, 0.20, -0.30}).atmLevel();
                  })}});
    out.write();
    return 0;
}
