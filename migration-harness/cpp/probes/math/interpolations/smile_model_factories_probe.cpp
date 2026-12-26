// migration-harness/cpp/probes/math/interpolations/smile_model_factories_probe.cpp
// The interpolations that the factories SABR, NoArbSabr and VannaVolga make, with their default arguments and with all
// of them, before and after a calibration.

#include "../../common.hpp"
#include <functional>
#include <ql/experimental/barrieroption/vannavolgainterpolation.hpp>
#include <ql/experimental/volatility/noarbsabrinterpolation.hpp>
#include <ql/math/interpolations/sabrinterpolation.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/version.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

const std::vector<Real> strikes = {0.02, 0.025, 0.03, 0.035, 0.045};
const std::vector<Real> vols = {0.24, 0.215, 0.20, 0.195, 0.20};

std::vector<Real> smile(Interpolation i) {
    i.update();
    std::vector<Real> result;
    for (const Real k : {0.015, 0.02, 0.0225, 0.03, 0.04, 0.045, 0.055})
        result.push_back(i(k, true));
    return result;
}

template <class Factory>
std::vector<Real> smile(const Factory& factory, std::vector<Real> quotes = vols) {
    return smile(factory.interpolate(strikes.begin(), strikes.end(), quotes.begin()));
}

}

int main() {
    ReferenceWriter out("math/interpolations/smile_model_factories", QL_VERSION, "smile_model_factories_probe");
    const auto criteria = ext::make_shared<EndCriteria>(1000, 50, 1e-8, 1e-8, 1e-8);
    const auto method = ext::make_shared<LevenbergMarquardt>(1e-8, 1e-8, 1e-8);
    json expected;
    expected["SABR, fixed"] = smile(SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true));
    expected["SABR, calibrated"] = smile(SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, false, false));
    expected["SABR, all arguments"] = smile(SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, false, false, true,
                                                 criteria, method, 0.0001, true, 5, 0.01));
    expected["NoArbSabr, fixed"] = smile(NoArbSabr(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true));
    expected["NoArbSabr, all arguments"] = smile(NoArbSabr(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, true, false,
                                                           true, criteria, method, 0.01, true, 2));
    // how far these calibrations move, relatively, if a starting value, the forward (which enters every new
    // guess) or a quote changes by a few units in the last place
    const auto movement = [&](const std::string& name, bool withForward,
                              const std::function<std::vector<Real>(Real, Real, Real, std::vector<Real>)>& f) {
        const std::vector<Real> base = expected[name];
        Real largest = 0.0;
        for (int i = -4; i <= 4; ++i)
            for (Size changed = 0; changed < 3 + vols.size(); ++changed) {
                std::vector<Real> factors(3 + vols.size(), 1.0);
                if (changed == 2 && !withForward)
                    continue;
                factors[changed] = 1.0 + i * QL_EPSILON;
                std::vector<Real> quotes = vols;
                for (Size j = 0; j < vols.size(); ++j)
                    quotes[j] *= factors[3 + j];
                const std::vector<Real> moved = f(factors[0], factors[1], factors[2], quotes);
                for (Size j = 0; j < base.size(); ++j)
                    largest = std::max(largest, std::fabs(moved[j] / base[j] - 1.0));
            }
        expected["movement of " + name] = largest;
    };
    movement("SABR, calibrated", true, [&](Real a, Real r, Real f, const std::vector<Real>& quotes) {
        return smile(SABR(2.0, 0.03 * f, 0.035 * a, 0.5, 0.5, -0.1 * r, false, true, false, false), quotes);
    });
    movement("SABR, all arguments", true, [&](Real a, Real r, Real f, const std::vector<Real>& quotes) {
        return smile(SABR(2.0, 0.03 * f, 0.035 * a, 0.5, 0.5, -0.1 * r, false, true, false, false, true, criteria,
                          method, 0.0001, true, 5, 0.01), quotes);
    });
    // with the forward this one jumps by 0.3%, which says nothing about rounding
    movement("NoArbSabr, all arguments", false, [&](Real a, Real r, Real, const std::vector<Real>& quotes) {
        return smile(NoArbSabr(2.0, 0.03, 0.035 * a, 0.5, 0.5, -0.1 * r, false, true, true, false, true, criteria,
                               method, 0.01, true, 2), quotes);
    });
    const std::vector<Real> three = {1.2, 1.3, 1.45}, quoted = {0.11, 0.10, 0.12};
    const Interpolation vannaVolga =
        VannaVolga(1.3, 0.98, 0.97, 0.75).interpolate(three.begin(), three.end(), quoted.begin());
    for (const Real k : {1.1, 1.25, 1.4})
        expected["VannaVolga"].push_back(vannaVolga(k, true));
    expected["global"] = {bool(SABR::global), bool(NoArbSabr::global)};
    expected["points of VannaVolga"] = Size(VannaVolga::requiredPoints);
    const std::vector<Real> one = {0.03}, oneVol = {0.2};
    // the interpolation keeps a reference to the forward of its factory, which must not be a temporary
    const SABR factory(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, true, true);
    Interpolation single = factory.interpolate(one.begin(), one.end(), oneVol.begin());
    single.update();
    expected["SABR, one point"] = {single(0.03), single(0.04, true)};
    out.addCase("smiles", json::object(), expected);
    out.write();
    return 0;
}
