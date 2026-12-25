// migration-harness/cpp/probes/math/interpolations/xabr_model_instance_probe.cpp
// What the interpolations of the XABR family read: the parameters of the best start next to the values of the model
// that was built last, data that changed since the last update, a negative forward with a shift, and parameters or
// strikes that a model refuses. Then the functions that map the parameters of each model to those of the optimizer.

#include "../../common.hpp"
#include <ql/experimental/volatility/noarbsabrinterpolation.hpp>
#include <ql/experimental/volatility/sviinterpolation.hpp>
#include <ql/math/interpolations/sabrinterpolation.hpp>
#include <ql/math/interpolations/zabrinterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/zabrinterpolatedsmilesection.hpp>
#include <ql/version.hpp>
#include <cmath>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    const Real null = Null<Real>();
    const std::vector<Real> strikes = {0.020, 0.025, 0.030, 0.035, 0.040};
    const std::vector<Real> smile = {0.225, 0.190, 0.178, 0.163, 0.166};
    const std::vector<Real> moved = {0.235, 0.205, 0.185, 0.180, 0.190};
    const Time t = 1.5;
    const Real forward = 0.03;

    std::vector<Real> parameters(const SABRInterpolation& f) { return {f.alpha(), f.beta(), f.nu(), f.rho()}; }
    std::vector<Real> parameters(const NoArbSabrInterpolation& f) { return {f.alpha(), f.beta(), f.nu(), f.rho()}; }
    std::vector<Real> parameters(const SviInterpolation& f) { return {f.a(), f.b(), f.sigma(), f.rho(), f.m()}; }
    template <class E>
    std::vector<Real> parameters(const ZabrInterpolation<E>& f) {
        return {f.alpha(), f.beta(), f.nu(), f.rho(), f.gamma()};
    }

    template <class F>
    json state(F& f, const std::vector<Real>& at) {
        std::vector<Real> curve;
        for (Real k : at) curve.push_back(f(k, true));
        const auto number = [](Real x) { return x == null ? json(nullptr) : json(x); };
        return {{"parameters", parameters(f)}, {"weights", f.interpolationWeights()},
                {"rms_error", number(f.rmsError())}, {"max_error", number(f.maxError())},
                {"end_criteria", int(f.endCriteria())}, {"curve", curve}};
    }

    // before the first update, after it, and after an update with other volatilities
    template <class F>
    void states(jqml_harness::ReferenceWriter& out, const std::string& name, const json& inputs,
                const std::vector<Real>& x, const std::function<F(const std::vector<Real>&)>& make) {
        std::vector<Real> y = smile;
        F f = make(y);
        json expected;
        expected["constructed"] = state(f, x);
        f.update();
        expected["updated"] = state(f, x);
        std::copy(moved.begin(), moved.end(), y.begin());
        f.update();
        expected["moved"] = state(f, x);
        out.addCase(name, inputs, expected);
    }

    template <class Specs>
    void maps(jqml_harness::ReferenceWriter& out, const std::string& name, const std::vector<Real>& start,
              const std::vector<Real>& free, const std::vector<Real>& addParams) {
        const Size n = Specs().dimension();
        const std::vector<Real> r = {0.13, 0.86, 0.42, 0.67, 0.31};
        for (Real f : {0.0002, 0.03, 4.0}) {
            for (Size mask = 0; mask < (Size(1) << n); ++mask) {
                // a parameter that is not fixed starts from its default
                std::vector<bool> fixed(n);
                std::vector<Real> params = start;
                for (Size i = 0; i < n; ++i) {
                    fixed[i] = (mask >> i) % 2 == 1;
                    if (!fixed[i]) params[i] = null;
                }
                Specs().defaultValues(params, fixed, f, t, addParams);
                Array guess(n), x(n);
                for (Size i = 0; i < n; ++i) {
                    guess[i] = params[i];
                    x[i] = free[i];
                }
                Specs().guess(guess, fixed, f, t, r, addParams);
                const Array inverse = Specs().inverse(guess, fixed, params, f);
                const Array direct = Specs().direct(x, fixed, params, f);
                const auto list = [](const Array& a) {
                    json v = json::array();
                    for (Real y : a) v.push_back(std::isfinite(y) ? json(y) : json("nan"));
                    return v;
                };
                out.addCase(name + "_" + std::to_string(f) + "_" + std::to_string(mask),
                            {{"specs", name}, {"start", start}, {"free", free}, {"fixed", fixed}, {"forward", f},
                             {"t", t}, {"add_params", addParams}, {"sample", r}},
                            {{"defaults", params}, {"guess", list(guess)}, {"inverse", list(inverse)},
                             {"direct", list(direct)}, {"weight", Specs().weight(0.9 * f, f, 0.3, addParams)}});
            }
        }
    }

    // the free fit does not reach the accepted error, and its last start leaves a bad model behind
    template <class Evaluation>
    json section(bool free, bool fixed) {
        const Real a = free ? null : 0.04, b = free ? null : 0.6, nu = free ? null : 0.4, rho = free ? null : -0.1,
                   gamma = free ? null : 1.2;
        const ZabrInterpolatedSmileSection<Evaluation> s(
            Date(15, January, 2030), 0.05, {0.030, 0.040, 0.050, 0.060, 0.070}, false, 0.20,
            {0.245, 0.215, 0.200, 0.215, 0.245}, a, b, nu, rho, gamma, fixed, fixed, fixed, fixed, fixed, true);
        const auto number = [](Real x) { return std::isnan(x) ? json("nan") : json(x); };
        return {{"min_strike", s.minStrike()}, {"max_strike", s.maxStrike()}, {"atm_level", s.atmLevel()},
                {"rms_error", number(s.rmsError())}, {"max_error", number(s.maxError())},
                {"end_criteria", int(s.endCriteria())},
                {"volatility", {s.volatility(0.035), s.volatility(0.05), s.volatility(0.08)}}};
    }

    json message(const std::function<void()>& f) {
        try {
            f();
        } catch (std::exception& e) {
            return e.what();
        }
        return nullptr;
    }
}

int main() {
    jqml_harness::ReferenceWriter out("math/interpolations/xabr_model_instance", QL_VERSION,
                                      "math/interpolations/xabr_model_instance_probe.cpp");
    const ext::shared_ptr<EndCriteria> ec;
    const ext::shared_ptr<OptimizationMethod> om;

    for (bool vega : {false, true}) {
        const std::string suffix = vega ? "_vega" : "";
        const json in = {{"strikes", strikes}, {"smile", smile}, {"moved", moved}, {"t", t}, {"forward", forward},
                         {"vega", vega}, {"shift", 0.0}};
        states<SABRInterpolation>(out, "sabr" + suffix, in, strikes, [&](const std::vector<Real>& y) {
            return SABRInterpolation(strikes.begin(), strikes.end(), y.begin(), t, forward, null, 0.6, null, null,
                                     false, true, false, false, vega, ec, om, 1e-6, false, 5);
        });
        states<SviInterpolation>(out, "svi" + suffix, in, strikes, [&](const std::vector<Real>& y) {
            return SviInterpolation(strikes.begin(), strikes.end(), y.begin(), t, forward, null, null, 0.2, null,
                                    0.05, false, false, true, false, true, vega, ec, om, 1e-6, false, 5);
        });
        states<ZabrInterpolation<ZabrShortMaturityLognormal> >(
            out, "zabr_lognormal" + suffix, in, strikes, [&](const std::vector<Real>& y) {
                return ZabrInterpolation<ZabrShortMaturityLognormal>(
                    strikes.begin(), strikes.end(), y.begin(), t, forward, null, 0.6, null, null, 1.2, false, true,
                    false, false, true, vega, ec, om, 1e-6, false, 3);
            });
        states<ZabrInterpolation<ZabrShortMaturityNormal> >(
            out, "zabr_normal" + suffix, in, strikes, [&](const std::vector<Real>& y) {
                // nothing to fit, as below
                return ZabrInterpolation<ZabrShortMaturityNormal>(
                    strikes.begin(), strikes.end(), y.begin(), t, forward, 0.04, 0.6, 0.4, -0.1, 1.2, true, true,
                    true, true, true, vega, ec, om, 1e-6, false, 3);
            });
        states<NoArbSabrInterpolation>(out, "no_arb_sabr" + suffix, in, strikes, [&](const std::vector<Real>& y) {
            // nothing to fit: a fit of this model follows the last bits of its implied volatilities
            return NoArbSabrInterpolation(strikes.begin(), strikes.end(), y.begin(), t, forward, 0.028, 0.55, 0.30,
                                          -0.10, true, true, true, true, vega, ec, om, 1e-6, false, 2);
        });
    }

    const std::vector<Real> low = {-0.012, -0.007, -0.002, 0.003, 0.008};
    const Real negative = -0.002, shift = 0.032;
    states<SABRInterpolation>(
        out, "sabr_shifted",
        {{"strikes", low}, {"smile", smile}, {"moved", moved}, {"t", t}, {"forward", negative}, {"vega", true},
         {"shift", shift}},
        low, [&](const std::vector<Real>& y) {
            return SABRInterpolation(low.begin(), low.end(), y.begin(), t, negative, null, 0.6, null, null, false, true,
                                     false, false, true, ec, om, 0.002, false, 50, shift);
        });

    const auto sabr = [&](Real f, Real alpha, Real beta, Real nu, Real rho, Real s, Real at) {
        return message([&] {
            SABRInterpolation i(strikes.begin(), strikes.end(), smile.begin(), t, f, alpha, beta, nu, rho, true, true,
                                true, true, false, ec, om, 0.002, false, 50, s);
            i(at, true);
        });
    };
    for (const auto& c : std::vector<std::vector<Real> >{{0.03, 0.03, 0.6, 0.4, -0.1, 0.0, 0.03},
                                                         {-0.01, 0.03, 0.6, 0.4, -0.1, 0.005, 0.03},
                                                         {0.03, 0.0, 0.6, 0.4, -0.1, 0.0, 0.03},
                                                         {0.03, 0.03, 1.2, 0.4, -0.1, 0.0, 0.03},
                                                         {0.03, 0.03, 0.6, -0.4, -0.1, 0.0, 0.03},
                                                         {0.03, 0.03, 0.6, 0.4, 1.0, 0.0, 0.03},
                                                         {0.03, 0.03, 0.6, 0.4, -0.1, 0.0, -0.01},
                                                         {0.03, 0.03, 0.6, 0.4, -0.1, 0.02, -0.01}})
        out.addCase("sabr_message_" + json(c).dump(), {{"arguments", c}},
                    sabr(c[0], c[1], c[2], c[3], c[4], c[5], c[6]));

    Settings::instance().evaluationDate() = Date(24, December, 2026);
    out.addCase("section_free", {}, section<ZabrShortMaturityLognormal>(true, false));
    out.addCase("section_fixed", {}, section<ZabrShortMaturityLognormal>(false, true));
    out.addCase("section_normal", {}, section<ZabrShortMaturityNormal>(false, true));

    maps<detail::SABRSpecs>(out, "maps_sabr", {0.03, 0.6, 0.4, -0.1}, {0.2, 0.7, 5.5, 8.0}, {0.01});
    maps<detail::NoArbSabrSpecs>(out, "maps_no_arb_sabr", {0.03, 0.6, 0.4, -0.1}, {0.2, 0.7, -0.5, 8.0}, {});
    maps<detail::SviSpecs>(out, "maps_svi", {0.004, 0.35, 0.1, -0.25, 0.01}, {0.2, 0.7, -0.5, 8.0, 0.3}, {});
    maps<detail::ZabrSpecs<ZabrShortMaturityLognormal> >(out, "maps_zabr", {0.03, 0.6, 0.4, -0.1, 1.2},
                                                         {-6.0, 4.5, 0.7, -8.0, 0.3}, {});
    out.write();
    return 0;
}
