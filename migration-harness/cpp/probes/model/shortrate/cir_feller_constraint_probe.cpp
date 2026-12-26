// migration-harness/cpp/probes/model/shortrate/cir_feller_constraint_probe.cpp
// The Feller constraint sigma^2 < 2 k theta of the Cox-Ingersoll-Ross models: which parameters the constructors accept,
// which ones the model's constraint accepts, and calibrations to swaptions with and without it.

#include <algorithm>
#include <cmath>
#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/models/shortrate/calibrationhelpers/swaptionhelper.hpp>
#include <ql/models/shortrate/onefactormodels/coxingersollross.hpp>
#include <ql/models/shortrate/onefactormodels/extendedcoxingersollross.hpp>
#include <ql/pricingengines/swaption/jamshidianswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json toJson(const Array& a) { return json(std::vector<Real>(a.begin(), a.end())); }

    struct Calibration {
        Array startValues, params, values;
        Real error;
        Integer endCriteria;
    };

    Array modelValues(const std::vector<ext::shared_ptr<BlackCalibrationHelper>>& swaptions) {
        Array values(swaptions.size());
        for (Size i = 0; i < values.size(); ++i)
            values[i] = swaptions[i]->modelValue();
        return values;
    }

    Calibration calibrate(Real vol, Real slope, bool feller, Rate rate, Rate r0) {
        const Handle<YieldTermStructure> curve(
            ext::make_shared<FlatForward>(Date(19, February, 2027), rate, Actual365Fixed()));
        const auto index = ext::make_shared<Euribor6M>(curve);
        const auto model = ext::make_shared<CoxIngersollRoss>(r0, 0.05, 0.1, 0.05, feller);
        const auto engine = ext::make_shared<JamshidianSwaptionEngine>(model, curve);
        std::vector<ext::shared_ptr<CalibrationHelper>> helpers;
        std::vector<ext::shared_ptr<BlackCalibrationHelper>> swaptions;
        for (Integer start = 1; start <= 5; ++start) {
            const auto h = ext::make_shared<SwaptionHelper>(
                start * Years, (6 - start) * Years,
                Handle<Quote>(ext::make_shared<SimpleQuote>(vol * (1.0 - slope * start))), index, 1 * Years,
                Thirty360(Thirty360::BondBasis), Actual360(), curve);
            h->setPricingEngine(engine);
            swaptions.push_back(h);
            helpers.push_back(h);
        }
        Calibration c;
        c.startValues = modelValues(swaptions);
        // a wide finite-difference step, so that the last digits of the prices hardly change the derivatives
        LevenbergMarquardt method(1.0e-6, 1.0e-13, 1.0e-13);
        // theta and sigma are free; with k free as well the problem is close to singular
        model->calibrate(helpers, method, EndCriteria(10000, 100, 1e-13, 1e-15, 1e-13), Constraint(), {},
                         {false, true, false, true});
        c.params = model->params();
        c.values = modelValues(swaptions);
        c.error = model->value(c.params, helpers);
        c.endCriteria = Integer(model->endCriteria());
        return c;
    }

    void widen(Array& change, const Array& a, const Array& b) {
        for (Size i = 0; i < a.size(); ++i)
            change[i] = std::max(change[i], std::fabs(a[i] - b[i]));
    }
}

int main() {
    ReferenceWriter out("model/shortrate/cir_feller_constraint", QL_VERSION, "cir_feller_constraint_probe");
    const Date today(15, February, 2027), settlement(19, February, 2027);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(settlement, 0.04875825, Actual365Fixed()));

    // the parameters are r0, theta, k, sigma; the constraint tests theta, k, sigma, r0
    struct Start { std::string name; Real r0, theta, k, sigma; };
    const std::vector<Start> starts{
        {"inside", 0.05, 0.06, 0.5, 0.04},      {"above", 0.05, 0.06, 0.5, 0.25},
        {"on_the_limit", 0.05, 0.5, 1.0, 1.0},  {"zero_sigma", 0.05, 0.06, 0.5, 0.0},
        {"negative_theta", 0.05, -0.06, 0.5, 0.04}, {"negative_r0", -0.05, 0.06, 0.5, 0.04}};
    const std::vector<std::vector<Real>> trials{
        {0.06, 0.5, 0.04, 0.05},   // the start of the first case
        {0.06, 0.5, 0.2449, 0.05}, // just below the limit
        {0.06, 0.5, 0.2450, 0.05}, // just above it
        {0.01, 0.1, 0.2, 0.05},    // violates the condition for its own theta and k, not for the first ones
        {0.60, 5.0, 0.3, 0.05},    // the other way round
        {0.06, 0.5, 0.0, 0.05},  {0.06, 0.5, -0.1, 0.05}, {-0.06, 0.5, 0.04, 0.05},
        {0.06, 0.0, 0.04, 0.05}, {0.06, 0.5, 0.04, 0.0}};
    for (const auto& s : starts)
        for (const std::string flag : {"default", "true", "false"})
            for (bool extended : {false, true}) {
                std::string error;
                json accepted = json::array();
                try {
                    ext::shared_ptr<CoxIngersollRoss> m;
                    if (extended)
                        m = flag == "default"
                                ? ext::make_shared<ExtendedCoxIngersollRoss>(curve, s.theta, s.k, s.sigma, s.r0)
                                : ext::make_shared<ExtendedCoxIngersollRoss>(curve, s.theta, s.k, s.sigma, s.r0,
                                                                             flag == "true");
                    else
                        m = flag == "default"
                                ? ext::make_shared<CoxIngersollRoss>(s.r0, s.theta, s.k, s.sigma)
                                : ext::make_shared<CoxIngersollRoss>(s.r0, s.theta, s.k, s.sigma, flag == "true");
                    for (const auto& t : trials)
                        accepted.push_back(m->constraint()->test(Array(t.begin(), t.end())));
                } catch (const Error& e) {
                    error = e.what();
                }
                out.addCase("constructor/" + s.name + "/" + flag + (extended ? "/extended" : "/plain"),
                            json{{"r0", s.r0}, {"theta", s.theta}, {"k", s.k}, {"sigma", s.sigma}, {"flag", flag},
                                 {"extended", extended}, {"trials", trials}},
                            json{{"error", error}, {"accepted", accepted}});
            }
    out.addCase("constructor/no_arguments", json{{"trials", trials}}, [&] {
        const CoxIngersollRoss m;
        json accepted = json::array();
        for (const auto& t : trials)
            accepted.push_back(m.constraint()->test(Array(t.begin(), t.end())));
        return json{{"params", toJson(m.params())}, {"accepted", accepted}};
    }());

    // The constraint keeps sigma below 0.1 here. With volatilities of 15% that does not matter, with 90% the
    // unconstrained solution is above it. The low volatilities are flat: when they fall by 3% per year of the start, the
    // least squares are so flat around their minimum that its sigma moves by 2e-8 with the last digit of an input.
    // "change" is how far the results move when the volatility, the rate or r0 change by up to ten units in the last digit.
    for (bool low : {true, false})
        for (bool feller : {true, false}) {
            const Real vol = low ? 0.15 : 0.90, slope = low ? 0.0 : 0.03, rate = 0.04875825, r0 = 0.05;
            const Calibration c = calibrate(vol, slope, feller, rate, r0);
            Array params(c.params.size(), 0.0), values(c.values.size(), 0.0);
            Real error = 0.0;
            for (Integer digits = -10; digits <= 10; ++digits) {
                const Real f = 1.0 + digits * QL_EPSILON;
                for (const Calibration& m : {calibrate(vol * f, slope, feller, rate, r0),
                                             calibrate(vol, slope, feller, rate * f, r0),
                                             calibrate(vol, slope, feller, rate, r0 * f)}) {
                    widen(params, m.params, c.params);
                    widen(values, m.values, c.values);
                    error = std::max(error, std::fabs(m.error - c.error));
                }
            }
            out.addCase(std::string("calibration/") + (low ? "low" : "high") + (feller ? "/feller" : "/free"),
                        json{{"vol", vol}, {"slope", slope}, {"feller", feller}},
                        json{{"params", toJson(c.params)},
                             {"end_criteria", c.endCriteria},
                             {"error", c.error},
                             {"start_values", toJson(c.startValues)},
                             {"values", toJson(c.values)},
                             {"change", json{{"params", toJson(params)}, {"values", toJson(values)}, {"error", error}}}});
        }
    out.write();
    return 0;
}
