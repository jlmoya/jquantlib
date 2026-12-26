// migration-harness/cpp/probes/model/shortrate/twofactormodels/two_factor_dynamics_probe.cpp
// The joint process of the two state variables of a two-factor model whose variables differ.

#include <ql/version.hpp>
#include <ql/models/shortrate/twofactormodels/g2.hpp>
#include <ql/processes/stochasticprocessarray.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json list(const Array& a) {
        json result = json::array();
        for (const Real x : a)
            result.push_back(x);
        return result;
    }

    json list(const Matrix& m) {
        json result = json::array();
        for (Size i = 0; i < m.rows(); ++i)
            for (Size j = 0; j < m.columns(); ++j)
                result.push_back(m[i][j]);
        return result;
    }

}

int main() {
    ReferenceWriter out("model/shortrate/twofactormodels/two_factor_dynamics", QL_VERSION, "two_factor_dynamics_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.04, Actual365Fixed()));
    const Real a = 0.12, sigma = 0.011, b = 0.45, eta = 0.017, rho = -0.6;
    const G2 model(curve, a, sigma, b, eta, rho);
    const auto dynamics = model.dynamics();
    const auto process = dynamics->process();
    const Array x = {0.01, -0.02};
    const Array dw = {0.7, -1.3};
    out.addCase("joint process", {{"a", a}, {"sigma", sigma}, {"b", b}, {"eta", eta}, {"rho", rho}},
                {{"size", process->size()},
                 {"factors", process->factors()},
                 {"initialValues", list(process->initialValues())},
                 {"drift", list(process->drift(0.5, x))},
                 {"diffusion", list(process->diffusion(0.5, x))},
                 {"expectation", list(process->expectation(0.5, x, 0.25))},
                 {"stdDeviation", list(process->stdDeviation(0.5, x, 0.25))},
                 {"covariance", list(process->covariance(0.5, x, 0.25))},
                 {"evolve", list(process->evolve(0.5, x, 0.25, dw))},
                 {"correlation", dynamics->correlation()}});
    out.write();
    return 0;
}
