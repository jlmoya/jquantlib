// migration-harness/cpp/probes/processes/process_messages_probe.cpp
// What the classes of ql/processes and ql/legacy say when they refuse their arguments.

#include <ql/version.hpp>
#include <ql/legacy/libormarketmodels/lfmcovarproxy.hpp>
#include <ql/legacy/libormarketmodels/lmexpcorrmodel.hpp>
#include <ql/legacy/libormarketmodels/lmlinexpvolmodel.hpp>
#include <ql/math/matrix.hpp>
#include <ql/processes/geometricbrownianprocess.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/processes/stochasticprocessarray.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("processes/process_messages", QL_VERSION, "process_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    typedef std::vector<ext::shared_ptr<StochasticProcess1D> > Processes;

    ext::shared_ptr<StochasticProcess1D> process() {
        return ext::make_shared<GeometricBrownianMotionProcess>(100.0, 0.05, 0.2);
    }

    Matrix unit(Size n) {
        Matrix m(n, n, 0.0);
        for (Size i = 0; i < n; ++i)
            m[i][i] = 1.0;
        return m;
    }
}

int main() {
    refused("array, nothing", [] { StochasticProcessArray(Processes{}, Matrix{}); });
    refused("array, no processes", [] { StochasticProcessArray(Processes{}, unit(2)); });
    refused("array, correlation not square", [] { StochasticProcessArray(Processes{}, Matrix(2, 3, 0.0)); });
    refused("array, size", [] { StochasticProcessArray(Processes{process()}, unit(2)); });
    refused("array, null process", [] { StochasticProcessArray(Processes{process(), nullptr}, unit(2)); });

    refused("Ornstein-Uhlenbeck, volatility", [] { OrnsteinUhlenbeckProcess(0.1, -0.2); });
    refused("covariance proxy, sizes", [] {
        std::vector<Time> times{0.5, 1.0, 1.5};
        LfmCovarianceProxy(ext::make_shared<LmLinearExponentialVolatilityModel>(times, 0.2, 0.3, 0.1, 0.4),
                           ext::make_shared<LmExponentialCorrelationModel>(4, 0.5));
    });
    out.write();
    return 0;
}
