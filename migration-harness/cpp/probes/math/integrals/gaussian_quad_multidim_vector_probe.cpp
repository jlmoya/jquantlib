// migration-harness/cpp/probes/math/integrals/gaussian_quad_multidim_vector_probe.cpp
// The integral of a vector of functions next to the integrals of its components. They differ: the vector version
// gives its first node the weight one.

#include "../../common.hpp"
#include <ql/experimental/math/multidimquadrature.hpp>
#include <ql/version.hpp>
#include <cmath>

using namespace QuantLib;
using jqml_harness::json;

typedef std::vector<Real> Row;

int main() {
    jqml_harness::ReferenceWriter out("math/integrals/gaussian_quad_multidim_vector", QL_VERSION,
                                      "math/integrals/gaussian_quad_multidim_vector_probe.cpp");
    const std::vector<std::function<Real(const Row&)> > functions = {
        [](const Row&) { return 1.0; },
        [](const Row& x) { return x.front() * x.front() * x.back() * x.back(); },
        [](const Row& x) { return (1.0 + x.front()) * (2.0 + x.back()); },
        // falls off as slowly as the density of a Student distribution
        [](const Row& x) {
            Real product = 1.0;
            for (Real v : x) product *= std::pow(1.0 + v * v / 3.0, -3.0);
            return product;
        }};
    for (Size dimension : {1, 2, 3}) {
        for (Size order : {5, 16, 25}) {
            GaussianQuadMultidimIntegrator integrator(dimension, order);
            Row scalar;
            for (const auto& f : functions) scalar.push_back(integrator.integrate<Real>(f));
            const Row vector = integrator.integrate<Row>(std::function<Row(const Row&)>([&](const Row& x) {
                Row values;
                for (const auto& f : functions) values.push_back(f(x));
                return values;
            }));
            out.addCase("dimension_" + std::to_string(dimension) + "_order_" + std::to_string(order),
                        {{"dimension", dimension}, {"order", order}}, {{"scalar", scalar}, {"vector", vector}});
        }
    }
    out.write();
    return 0;
}
