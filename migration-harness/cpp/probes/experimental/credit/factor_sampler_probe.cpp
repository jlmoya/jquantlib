// migration-harness/cpp/probes/experimental/credit/factor_sampler_probe.cpp
// Samples of the factors of a latent model: uniform numbers that go through the inverse distributions, and the two
// specializations of FactorSampler whose generators give the factors themselves.

#include <ql/version.hpp>
#include <ql/experimental/math/gaussiancopulapolicy.hpp>
#include <ql/experimental/math/latentmodel.hpp>
#include <ql/experimental/math/polarstudenttrng.hpp>
#include <ql/experimental/math/tcopulapolicy.hpp>
#include <ql/math/randomnumbers/boxmullergaussianrng.hpp>
#include <ql/math/randomnumbers/mt19937uniformrng.hpp>
#include <ql/math/randomnumbers/randomsequencegenerator.hpp>
#include <ql/math/randomnumbers/sobolrsg.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    typedef std::vector<std::vector<Real>> Weights;
    typedef RandomSequenceGenerator<MersenneTwisterUniformRng> Uniform;
    typedef RandomSequenceGenerator<BoxMullerGaussianRng<MersenneTwisterUniformRng>> BoxMuller;
    typedef RandomSequenceGenerator<PolarStudentTRng<MersenneTwisterUniformRng>> PolarStudent;

    template <class Policy, class Generator>
    json samples(const Policy& copula, BigNatural seed) {
        const typename LatentModel<Policy>::template FactorSampler<Generator> sampler(copula, seed);
        json j = json::array();
        for (int i = 0; i < 6; ++i) {
            const auto& s = sampler.nextSequence();
            j.push_back({{"value", s.value}, {"weight", s.weight}});
        }
        return j;
    }
}

int main() {
    ReferenceWriter out("experimental/credit/factor_sampler", QL_VERSION, "factor_sampler_probe");
    const Weights one(3, std::vector<Real>(1, 0.4));
    const Weights two{{0.5, 0.3}, {0.4, 0.6}, {0.2, 0.1}};
    json j;
    for (const auto& [name, weights] : std::vector<std::pair<std::string, Weights>>{{"one", one}, {"two", two}}) {
        const GaussianCopulaPolicy gaussian(weights, 0);
        TCopulaPolicy::initTraits orders;
        orders.tOrders = weights[0].size() == 1 ? std::vector<Integer>{3, 5} : std::vector<Integer>{3, 5, 7};
        const TCopulaPolicy student(weights, orders);
        j[name] = {{"gaussian, sobol", samples<GaussianCopulaPolicy, SobolRsg>(gaussian, 42)},
                   {"gaussian, uniform", samples<GaussianCopulaPolicy, Uniform>(gaussian, 42)},
                   {"gaussian, box muller", samples<GaussianCopulaPolicy, BoxMuller>(gaussian, 42)},
                   {"student, uniform", samples<TCopulaPolicy, Uniform>(student, 42)},
                   {"student, polar", samples<TCopulaPolicy, PolarStudent>(student, 42)}};
    }
    out.addCase("samples", json::object(), j);
    out.write();
    return 0;
}
