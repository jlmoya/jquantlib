// migration-harness/cpp/probes/termstructures/volatility/zabr_strikes_probe.cpp
// The ZABR model on several strikes at once, where one integration goes on from the strike before, and the smile
// sections with their less usual strikes.

#include <ql/version.hpp>
#include <ql/termstructures/volatility/zabr.hpp>
#include <ql/termstructures/volatility/zabrsmilesection.hpp>
#include <functional>
#include "../../common.hpp"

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

    template <class Evaluation>
    json section(const std::vector<Real>& params) {
        const ZabrSmileSection<Evaluation> s(2.5, 0.03, params);
        json prices = json::array(), puts = json::array(), vols = json::array();
        for (Rate k : {-0.01, 0.0, 1e-8, 0.001, 0.02, 0.03, 0.07, 0.5, 0.7}) {
            prices.push_back(s.optionPrice(k, Option::Call, 0.9));
            puts.push_back(s.optionPrice(k, Option::Put));
            vols.push_back(s.volatility(k));
        }
        return {{"calls", prices}, {"puts", puts}, {"volatilities", vols}};
    }
}

int main() {
    ReferenceWriter out("termstructures/volatility/zabr_strikes", QL_VERSION, "zabr_strikes_probe");
    const std::vector<Real> strikes = {-0.01, 0.0, 0.004, 0.02, 0.03, 0.031, 0.05, 0.2};
    int number = 0;
    for (Real gamma : {0.6, 1.0, 1.4}) {
        const ZabrModel model(2.5, 0.03, 0.05, 0.6, 0.4, -0.3, gamma);
        out.addCase("model " + std::to_string(++number), {{"gamma", gamma}, {"strikes", strikes}},
                    {{"normal", model.normalVolatility(strikes)},
                     {"lognormal", model.lognormalVolatility(std::vector<Real>(strikes.begin() + 2, strikes.end()))},
                     {"local", model.localVolatility(strikes)},
                     {"price", model.fdPrice(std::vector<Real>(strikes.begin() + 2, strikes.end()))},
                     {"one price", model.fdPrice(0.031)}});
    }
    const std::vector<Real> params = {0.05, 0.6, 0.4, -0.3, 1.2};
    out.addCase("section, short maturity normal", json::object(), section<ZabrShortMaturityNormal>(params));
    out.addCase("section, local volatility", json::object(), section<ZabrLocalVolatility>(params));

    const ZabrModel lognormal(2.5, 0.03, 0.05, 1.0, 0.4, -0.3, 1.2);
    out.addCase("refused", json::object(),
                {{"zero strike", error([&] { lognormal.normalVolatility(0.0); })},
                 {"order", error([&] { lognormal.normalVolatility({0.02, 0.03, 0.03}); })},
                 {"four parameters", error([&] {
                      ZabrSmileSection<ZabrLocalVolatility>(2.5, 0.03, {0.05, 0.6, 0.4, -0.3});
                  })}});
    out.write();
    return 0;
}
