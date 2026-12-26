#include <ql/version.hpp>
#include <ql/indexes/ibor/tonar.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/methods/finitedifferences/dplusdminus.hpp>
#include <ql/methods/finitedifferences/impliciteuler.hpp>
#include <ql/pricingengines/blackdeltacalculator.hpp>
#include "common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("deprecated_api", QL_VERSION, "deprecated_api_probe");
    const std::vector<Real> x{0, 1, 2, 3, 4, 5}, y{1, 1.4, 1.8, 1.6, 1.1, 1.2};
    const auto sample = [&](const std::string& name, const auto& factory) {
        const auto f = factory.interpolate(x.begin(), x.end(), y.begin());
        json values = json::array();
        for (Real t : {0.25, 1.5, 2.25, 3.75, 4.5})
            values.push_back(f(t));
        out.addCase(name, json::object(), values);
    };
    sample("cubic", DefaultLogCubic());
    sample("shared", DefaultLogMixedLinearCubic(2));
    sample("split", DefaultLogMixedLinearCubic(2, MixedInterpolation::SplitRanges));
    for (auto type : {Option::Call, Option::Put}) {
        const BlackDeltaPremiumAdjustedSolverClass solve(type, DeltaVolQuote::PaSpot, 1.2, 0.96, 0.98, 0.2, 0.25);
        const BlackDeltaPremiumAdjustedMaxStrikeClass maximum(type, DeltaVolQuote::PaSpot, 1.2, 0.96, 0.98, 0.2);
        out.addCase(type == Option::Call ? "call" : "put", json::object(), {solve(1.3), maximum(1.3)});
    }
    out.addCase("alias", json::object(), Tona().name());
    const DPlusDMinus op(5, 0.5);
    Array a{1., 2., 4., 6., 9.};
    const auto derivative = op.applyTo(a);
    out.addCase("derivative", json::object(), std::vector<Real>(derivative.begin(), derivative.end()));
    ImplicitEuler<TridiagonalOperator> scheme(op, {});
    scheme.setStep(0.01);
    scheme.step(a, 0.5);
    out.addCase("implicit", json::object(), std::vector<Real>(a.begin(), a.end()));
    out.write();
}
