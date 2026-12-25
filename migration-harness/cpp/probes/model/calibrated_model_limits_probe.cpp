// migration-harness/cpp/probes/model/calibrated_model_limits_probe.cpp
// Bounds that the constraint of a calibrated model gives to an optimizer, and what CalibratedModel refuses.

#include <ql/version.hpp>
#include <ql/math/optimization/constraint.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/models/model.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <limits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json list(const Array& values) {
        json out = json::array();
        for (const Real v : values)
            out.push_back(v);
        return out;
    }
    template <class F>
    std::string message(const F& f) {
        try {
            f();
        } catch (std::exception& e) {
            return e.what();
        }
        return "";
    }
    struct Helper : CalibrationHelper {
        Real calibrationError() override { return 0.0; }
    };
}

int main() {
    ReferenceWriter out("model/calibrated_model_limits", QL_VERSION, "calibrated_model_limits_probe");
    const Date today(15, January, 2024);
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    Vasicek vasicek(0.02, 0.1, 0.05, 0.01, 0.0);
    HestonModel heston(ext::make_shared<HestonProcess>(
        curve, curve, Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)), 0.04, 1.5, 0.05, 0.3, -0.7));
    const auto bounds = [&](const std::string& name, const Constraint& c, const Array& params) {
        out.addCase(name, json::object(),
                    {{"upper", list(c.upperBound(params))}, {"lower", list(c.lowerBound(params))}});
    };
    bounds("vasicek", *vasicek.constraint(), vasicek.params());
    bounds("vasicek_and_boundary", CompositeConstraint(*vasicek.constraint(), BoundaryConstraint(-0.5, 0.75)),
           vasicek.params());
    bounds("heston", *heston.constraint(), heston.params());

    const std::vector<ext::shared_ptr<CalibrationHelper>> none,
        helpers(5, ext::make_shared<Helper>());
    LevenbergMarquardt method;
    const EndCriteria ec(100, 10, 1e-8, 1e-8, 1e-8);
    json errors = json::object();
    errors["no_instruments"] = message([&] { vasicek.calibrate(none, method, ec); });
    errors["weights"] = message([&] { vasicek.calibrate(helpers, method, ec, Constraint(), {1.0}); });
    errors["fixed"] = message([&] { vasicek.calibrate(helpers, method, ec, Constraint(), {}, {true}); });
    errors["params_too_small"] = message([&] { vasicek.setParams(Array(3, 0.1)); });
    errors["params_too_big"] = message([&] { vasicek.setParams(Array(5, 0.1)); });
    out.addCase("errors", json::object(), errors);
    out.addCase("positive_nan", json::object(),
                PositiveConstraint().test(Array(1, std::numeric_limits<Real>::quiet_NaN())));
    out.write();
    return 0;
}
