// migration-harness/cpp/probes/model/calibrated_model_probe.cpp
// CalibratedModel: results kept from a calibration with free, fixed and weighted parameters, its checks, and the
// default arguments of ExtendedCoxIngersollRoss.

#include <ql/version.hpp>
#include <functional>
#include <ql/math/optimization/conjugategradient.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/math/optimization/simplex.hpp>
#include <ql/models/calibrationhelper.hpp>
#include <ql/models/shortrate/onefactormodels/extendedcoxingersollross.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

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

    struct BondHelper : public CalibrationHelper {
        BondHelper(const Vasicek& model, Time t, Rate rate) : model(model), t(t), price(std::exp(-rate * t)) {}
        Real calibrationError() override { return 100.0 * (model.discountBond(0.0, t, 0.04) / price - 1.0); }
        const Vasicek& model;
        Time t;
        Real price;
    };

    struct Counter : public Observer {
        void update() override { ++n; }
        int n = 0;
    };

    std::vector<Real> vec(const Array& a) { return {a.begin(), a.end()}; }
}

int main() {
    ReferenceWriter out("model/calibrated_model", QL_VERSION, "calibrated_model_probe");
    const std::vector<Time> times = {1.0, 3.0, 5.0, 10.0};
    const std::vector<Rate> rates = {0.042, 0.038, 0.03, 0.015};

    const auto run = [&](const std::function<json(Vasicek&, const std::vector<ext::shared_ptr<CalibrationHelper>>&)>& f) {
        Vasicek model(0.04, 0.2, 0.05, 0.06, 0.01);
        std::vector<ext::shared_ptr<CalibrationHelper>> helpers;
        for (Size i = 0; i < times.size(); ++i)
            helpers.push_back(ext::make_shared<BondHelper>(model, times[i], rates[i]));
        return f(model, helpers);
    };

    for (const std::string method : {"LevenbergMarquardt", "LevenbergMarquardtJacobian", "Simplex", "ConjugateGradient"})
        for (const std::vector<bool>& fixed :
             std::vector<std::vector<bool>>{{}, {false, false, false, true}, {true, false, false, true}})
            for (const std::vector<Real>& weights : std::vector<std::vector<Real>>{{}, {1.0, 2.0, 0.5, 1.5}}) {
                // b and lambda have almost the same effect: least squares cannot tell them apart, and the other
                // methods stop before the solution
                if (method.rfind("Levenberg", 0) == 0 && (fixed.empty() || !fixed[0]))
                    continue;
                const Size iterations = 12;
                const EndCriteria endCriteria(iterations, 2, 1.0e-10, 1.0e-10, 1.0e-10);
                out.addCase(method + "/" + std::to_string(fixed.size()) + (fixed.empty() || !fixed[0] ? "" : "a") + "/" +
                                std::to_string(weights.size()),
                            {{"method", method}, {"fixed", fixed}, {"weights", weights}, {"iterations", iterations}},
                            run([&](Vasicek& model, const auto& helpers) {
                                ext::shared_ptr<OptimizationMethod> m;
                                if (method == "Simplex")
                                    m = ext::make_shared<Simplex>(0.01);
                                else if (method == "ConjugateGradient")
                                    m = ext::make_shared<ConjugateGradient>();
                                else
                                    m = ext::make_shared<LevenbergMarquardt>(1.0e-8, 1.0e-8, 1.0e-8,
                                                                             method != "LevenbergMarquardt");
                                Counter counter;
                                const auto observed = ext::shared_ptr<Observable>(&model, [](Observable*) {});
                                counter.registerWith(observed);
                                model.calibrate(helpers, *m, endCriteria, Constraint(), weights, fixed);
                                return json{{"params", vec(model.params())},
                                            {"problemValues", vec(model.problemValues())},
                                            {"functionEvaluation", model.functionEvaluation()},
                                            {"endCriteria", Integer(model.endCriteria())},
                                            {"value", model.value(model.params(), helpers)},
                                            {"notifications", counter.n}};
                            }));
            }

    LevenbergMarquardt lm;
    const auto calibrate = [&](const std::vector<Real>& weights, const std::vector<bool>& fixed, bool instruments) {
        return get([&] {
            return run([&](Vasicek& model, const auto& helpers) {
                model.calibrate(instruments ? helpers : std::vector<ext::shared_ptr<CalibrationHelper>>(), lm,
                                EndCriteria(10, 5, 1.0e-10, 1.0e-10, 1.0e-10), Constraint(), weights, fixed);
                return json("ok");
            });
        });
    };
    const auto setParams = [&](const Array& a) {
        return get([&] {
            return run([&](Vasicek& model, const auto&) {
                model.setParams(a);
                return json(vec(model.params()));
            });
        });
    };
    out.addCase("checks", json::object(),
                {{"noInstruments", calibrate({}, {}, false)},
                 {"fewerWeights", calibrate({1.0, 1.0}, {}, true)},
                 {"moreWeights", calibrate({1.0, 1.0, 1.0, 1.0, 1.0}, {}, true)},
                 {"fewerFixed", calibrate({}, {true, false}, true)},
                 {"allFixed", calibrate({}, {true, true, true, true}, true)},
                 {"fewerParams", setParams(Array(3, 0.1))},
                 {"moreParams", setParams(Array(5, 0.1))},
                 {"params", setParams(Array(4, 0.1))}});

    const Handle<YieldTermStructure> curve(
        ext::make_shared<FlatForward>(Date(15, May, 2026), 0.03, Actual365Fixed()));
    json defaults = json::array();
    for (const auto& m : {ext::make_shared<ExtendedCoxIngersollRoss>(curve),
                          ext::make_shared<ExtendedCoxIngersollRoss>(curve, 0.12),
                          ext::make_shared<ExtendedCoxIngersollRoss>(curve, 0.12, 0.2),
                          ext::make_shared<ExtendedCoxIngersollRoss>(curve, 0.12, 0.2, 0.15),
                          ext::make_shared<ExtendedCoxIngersollRoss>(curve, 0.12, 0.2, 0.15, 0.04)})
        defaults.push_back({{"params", vec(m->params())},
                            {"option", m->discountBondOption(Option::Call, 0.9, 1.0, 4.0)},
                            {"feller", m->constraint()->test(Array(4, 0.5))}});
    out.addCase("extendedCoxIngersollRoss", json::object(), defaults);
    out.write();
    return 0;
}
