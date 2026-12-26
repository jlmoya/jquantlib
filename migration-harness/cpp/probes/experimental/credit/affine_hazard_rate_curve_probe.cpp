// migration-harness/cpp/probes/experimental/credit/affine_hazard_rate_curve_probe.cpp
// Survival probabilities, densities and conditional survival probabilities of a hazard rate curve on top of a
// one-factor affine model, up to and after its last date, and what it refuses.

#include <ql/version.hpp>
#include <ql/experimental/credit/interpolatedaffinehazardratecurve.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/models/shortrate/onefactormodels/coxingersollross.hpp>
#include <ql/settings.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/credit/affine_hazard_rate_curve", QL_VERSION, "affine_hazard_rate_curve_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto model = ext::make_shared<CoxIngersollRoss>(0.02, 0.03, 0.4, 0.1);
    const InterpolatedAffineHazardRateCurve<BackwardFlat> curve({today, today + 365, today + 730, today + 1825},
                                                                {0.01, 0.02, 0.03, 0.04}, Actual365Fixed(), model);
    const auto result = [](const std::function<Real()>& f) -> json {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    };
    json survival = json::array(), density = json::array(), hazard = json::array(), conditional = json::array();
    for (const Time t : {0.0, 0.5, 1.0, 1.75, 4.0, 5.0, 7.5}) {
        survival.push_back(curve.survivalProbability(t, true));
        density.push_back(curve.defaultDensity(t, true));
        hazard.push_back(curve.hazardRate(t, true));
        for (const Time u : {0.0, 1.0, 1.75, 6.0})
            conditional.push_back(result([&] { return curve.conditionalSurvivalProbability(t, u, 0.03, true); }));
    }
    out.addCase("curve", json::object(),
                {{"survival", survival}, {"density", density}, {"hazard", hazard}, {"conditional", conditional}});
    out.addCase("calendar is empty", json::object(), curve.calendar().empty());
    out.addCase("dates in the wrong order", json::object(), result([&] {
                    return curve.conditionalSurvivalProbability(today + 730, today + 365, 0.03);
                }));
    out.addCase("after the last date", json::object(),
                result([&] { return curve.conditionalSurvivalProbability(1.0, 5.5, 0.03); }));
    const auto refused = [&](const std::string& name, const std::vector<Date>& dates, const std::vector<Rate>& rates) {
        out.addCase(name, json::object(), result([&] {
                        InterpolatedAffineHazardRateCurve<BackwardFlat>(dates, rates, Actual365Fixed(), model);
                        return 0.0;
                    }));
    };
    refused("more rates than dates", {today, today + 365}, {0.01, 0.02, 0.03});
    refused("nodes in the wrong order", {today, today + 365, today + 300}, {0.01, 0.02, 0.03});
    out.addCase("one date for a linear curve", json::object(), result([&] {
                    InterpolatedAffineHazardRateCurve<Linear>({today}, {0.01, 0.02}, Actual365Fixed(), model);
                    return 0.0;
                }));
    out.addCase("nodes with the same time", json::object(), result([&] {
                    InterpolatedAffineHazardRateCurve<BackwardFlat>(
                        {Date(30, January, 2015), Date(30, January, 2016), Date(31, January, 2016)}, {0.01, 0.02, 0.03},
                        Thirty360(Thirty360::BondBasis), model);
                    return 0.0;
                }));
    out.write();
    return 0;
}
