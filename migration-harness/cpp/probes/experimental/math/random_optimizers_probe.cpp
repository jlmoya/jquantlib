// migration-harness/cpp/probes/experimental/math/random_optimizers_probe.cpp
//
// The optimizers of ql/experimental/math that draw random numbers, and what they draw from
// std::mt19937: every value here depends on the distributions of the standard library in use.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/cashflows/couponpricer.hpp>
#include <ql/experimental/catbonds/catbond.hpp>
#include <ql/experimental/catbonds/catrisk.hpp>
#include <ql/experimental/catbonds/montecarlocatbondengine.hpp>
#include <ql/experimental/catbonds/riskynotional.hpp>
#include <ql/experimental/math/fireflyalgorithm.hpp>
#include <ql/experimental/math/hybridsimulatedannealing.hpp>
#include <ql/experimental/math/isotropicrandomwalk.hpp>
#include <ql/experimental/math/levyflightdistribution.hpp>
#include <ql/experimental/math/particleswarmoptimization.hpp>
#include <ql/math/optimization/constraint.hpp>
#include <ql/math/optimization/problem.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actualactual.hpp>

#include <functional>
#include <random>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    template <class F>
    std::string messageOf(F f) {
        try {
            f();
            return "";
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    // a valley with many local minima, not symmetric in its coordinates
    class Hills : public CostFunction {
      public:
        Real value(const Array& x) const override {
            Real sum = 0.0;
            for (Size i = 0; i < x.size(); ++i) {
                Real d = x[i] - 0.3 * Real(i + 1);
                sum += Real(i + 1) * d * d + 0.5 * (1.0 - std::cos(4.0 * d));
            }
            return sum;
        }
        Array values(const Array& x) const override {
            Array y(x.size());
            for (Size i = 0; i < x.size(); ++i)
                y[i] = x[i] - 0.3 * Real(i + 1);
            return y;
        }
    };

    Array lower(Size n) {
        Array a(n);
        for (Size i = 0; i < n; ++i)
            a[i] = -2.0 - Real(i);
        return a;
    }

    Array upper(Size n) {
        Array a(n);
        for (Size i = 0; i < n; ++i)
            a[i] = 3.0 + 0.5 * Real(i);
        return a;
    }

    json toJson(const Array& a) {
        json j = json::array();
        for (Real x : a)
            j.push_back(x);
        return j;
    }

    json run(OptimizationMethod& method, Size n, Size iterations, Size runs = 1) {
        json result = json::array();
        for (Size r = 0; r < runs; ++r) {
            Hills f;
            NonhomogeneousBoundaryConstraint constraint(lower(n), upper(n));
            Problem p(f, constraint, Array(n, 1.0));
            EndCriteria ec(iterations, iterations - 1, 1e-8, 1e-8, 1e-8);
            EndCriteria::Type type = method.minimize(p, ec);
            result.push_back({{"type", int(type)},
                              {"evaluations", p.functionEvaluation()},
                              {"value", p.functionValue()},
                              {"x", toJson(p.currentValue())}});
        }
        return result;
    }

    typedef ParticleSwarmOptimization PSO;

    json swarm(const ext::shared_ptr<PSO::Topology>& t, const ext::shared_ptr<PSO::Inertia>& i,
               Size n, Size iterations, Size runs = 1) {
        PSO pso(12, t, i, 2.05, 2.05, 42UL);
        return run(pso, n, iterations, runs);
    }

    json fireflies(const ext::shared_ptr<FireflyAlgorithm::Intensity>& i,
                   const ext::shared_ptr<FireflyAlgorithm::RandomWalk>& w,
                   Size Mde, Size n, Size iterations, Size runs = 1) {
        FireflyAlgorithm fa(12, i, w, Mde, 0.6, 0.3, 42);
        return run(fa, n, iterations, runs);
    }

}

int main() {
    ReferenceWriter out("experimental/math/random_optimizers", QL_VERSION, "random_optimizers_probe");

    // what the distributions give
    {
        json e;
        const int n = 12;
        std::mt19937 g(42);
        std::uniform_real_distribution<Real> uniform(0.0, 1.0);
        for (int i = 0; i < n; ++i) e["uniform"].push_back(uniform(g));
        g.seed(42);
        std::normal_distribution<Real> normal(0.5, 2.0);
        for (int i = 0; i < n; ++i) e["normal"].push_back(normal(g));
        g.seed(42);
        std::cauchy_distribution<Real> cauchy(0.0, 1.0);
        for (int i = 0; i < n; ++i) e["cauchy"].push_back(cauchy(g));
        g.seed(42);
        std::exponential_distribution<Real> exponential(0.4);
        for (int i = 0; i < n; ++i) e["exponential"].push_back(exponential(g));
        for (Real a : {0.4, 1.0, 3.5}) {
            g.seed(42);
            std::gamma_distribution<Real> gamma(a);
            json v = json::array();
            for (int i = 0; i < n; ++i) v.push_back(gamma(g));
            e["gamma"].push_back(v);
        }
        for (Size b : {1, 2, 4, 5, 100, 1000}) {
            g.seed(42);
            std::uniform_int_distribution<Size> integers(1, b);
            json v = json::array();
            for (int i = 0; i < n; ++i) v.push_back(integers(g));
            v.push_back(std::uint64_t(g()));
            e["integers"].push_back(v);
        }
        std::mt19937 d;
        e["default seed"] = std::uint64_t(d());
        std::mt19937 z(0);
        e["seed zero"] = std::uint64_t(z());
        out.addCase("distributions", {{"seed", 42}}, e);
    }

    // isotropic random walk
    {
        json e = json::array();
        for (Size n : {1, 2, 4}) {
            IsotropicRandomWalk<LevyFlightDistribution, std::mt19937> walk(
                std::mt19937(7), LevyFlightDistribution(0.5, 1.5), 1, Array(1, 1.0), 7);
            for (int k = 0; k < 3; ++k) {
                if (k == 0) walk.setDimension(n);
                if (k == 1) walk.setDimension(n, lower(n), upper(n));
                if (k == 2) walk.setDimension(n, Array(n, 0.25));
                Array x(n);
                walk.nextReal(&x[0]);
                e.push_back(toJson(x));
                walk.nextReal(&x[0]);
                e.push_back(toJson(x));
            }
        }
        out.addCase("isotropic walk", {{"dimensions", {1, 2, 4}}}, e);
    }

    // particle swarm
    {
        json e;
        auto global = ext::make_shared<GlobalTopology>();
        auto trivial = ext::make_shared<TrivialInertia>();
        e["global, trivial"] = swarm(global, trivial, 3, 15);
        e["global, trivial, again"] = swarm(global, trivial, 3, 5, 2);
        e["global, simple random"] = swarm(global, ext::make_shared<SimpleRandomInertia>(0.5, 9), 3, 15);
        e["global, adaptive"] = swarm(global, ext::make_shared<AdaptiveInertia>(0.1, 2.0), 3, 15);
        e["global, levy"] = swarm(global, ext::make_shared<LevyFlightInertia>(1.5, 2, 13), 3, 15);
        e["global, levy, one dimension"] = swarm(global, ext::make_shared<LevyFlightInertia>(1.5, 2, 13), 1, 15);
        e["neighbors, trivial"] = swarm(ext::make_shared<KNeighbors>(3), trivial, 3, 15);
        e["one neighbor, trivial"] = swarm(ext::make_shared<KNeighbors>(), trivial, 2, 15);
        e["clubs, trivial"] = swarm(ext::make_shared<ClubsTopology>(5, 5, 5, 1, 4, 17), trivial, 3, 15);
        PSO inertial(10, global, trivial, 0.7, 1.4, 1.5, 3);
        e["omega"] = run(inertial, 2, 15);
        out.addCase("particle swarm", {{"M", 12}}, e);
    }

    // fireflies
    {
        json e;
        auto exponential = ext::make_shared<ExponentialIntensity>(1.0, 0.1, 0.1);
        auto inverse = ext::make_shared<InverseLawSquareIntensity>(1.0, 0.1);
        e["exponential, gaussian"] =
            fireflies(exponential, ext::make_shared<GaussianWalk>(0.5, 0.9, 2), 0, 3, 10);
        e["exponential, levy"] =
            fireflies(exponential, ext::make_shared<LevyFlightWalk>(1.5, 0.05, 0.9, 2), 0, 3, 10);
        e["inverse, levy, one dimension"] =
            fireflies(inverse, ext::make_shared<LevyFlightWalk>(1.5, 0.05, 0.9, 2), 0, 1, 10);
        e["inverse, decreasing"] =
            fireflies(inverse, ext::make_shared<DecreasingGaussianWalk>(0.5, 0.9, 2), 0, 2, 10);
        e["mixed"] =
            fireflies(exponential, ext::make_shared<GaussianWalk>(0.5, 0.9, 2), 5, 3, 10);
        e["mixed, again"] =
            fireflies(exponential, ext::make_shared<GaussianWalk>(0.5, 0.9, 2), 5, 3, 5, 2);
        e["differential evolution"] =
            fireflies(exponential, ext::make_shared<GaussianWalk>(0.5, 0.9, 2), 12, 3, 20);
        out.addCase("fireflies", {{"M", 12}}, e);
    }

    // simulated annealing
    {
        json e;
        const Size n = 2;
        const Array lo = lower(n), up = upper(n);
        ProbabilityBoltzmannDownhill downhill(5);
        TemperatureExponential cooling(2.0, n, 0.9);
        {
            HybridSimulatedAnnealing<SamplerGaussian, ProbabilityBoltzmannDownhill, TemperatureExponential>
                sa(SamplerGaussian(3), downhill, cooling, ReannealingTrivial(), 2.0, 0.01, 0,
                   decltype(sa)::NoResetScheme, 0, ext::shared_ptr<OptimizationMethod>());
            e["gaussian"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerLogNormal, ProbabilityBoltzmann, TemperatureBoltzmann>
                sa(SamplerLogNormal(3), ProbabilityBoltzmann(5), TemperatureBoltzmann(0.5, n),
                   ReannealingTrivial(), 0.5, 0.01, 0,
                   decltype(sa)::ResetToOrigin, 6, ext::shared_ptr<OptimizationMethod>());
            e["lognormal"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerMirrorGaussian, ProbabilityBoltzmannDownhill, TemperatureExponential,
                                     ReannealingFiniteDifferences>
                sa(SamplerMirrorGaussian(lo, up, 3), downhill, cooling,
                   ReannealingFiniteDifferences(2.0, n, lo, up), 9.0, 0.01, 7,
                   decltype(sa)::ResetToBestPoint, 5, ext::shared_ptr<OptimizationMethod>());
            e["mirror"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerRingGaussian, ProbabilityAlwaysDownhill, TemperatureCauchy1D>
                sa(SamplerRingGaussian(lo, up, 3), ProbabilityAlwaysDownhill(), TemperatureCauchy1D(9.0, n),
                   ReannealingTrivial(), 9.0, 0.01, 0,
                   decltype(sa)::NoResetScheme, 0, ext::shared_ptr<OptimizationMethod>());
            e["ring"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerCauchy, ProbabilityBoltzmannDownhill, TemperatureCauchy>
                sa(SamplerCauchy(3), downhill, TemperatureCauchy(2.0, n), ReannealingTrivial(), 2.0, 0.01, 0,
                   decltype(sa)::NoResetScheme, 0, ext::shared_ptr<OptimizationMethod>());
            e["cauchy"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerVeryFastAnnealing, ProbabilityBoltzmannDownhill,
                                     TemperatureVeryFastAnnealing>
                sa(SamplerVeryFastAnnealing(lo, up, 3), downhill, TemperatureVeryFastAnnealing(2.0, 1e-3, 30.0, n),
                   ReannealingTrivial(), 2.0, 0.01, 0,
                   decltype(sa)::NoResetScheme, 0, ext::shared_ptr<OptimizationMethod>());
            e["very fast"] = run(sa, n, 25);
        }
        {
            // the other arguments have their defaults: Levenberg-Marquardt starts from every best point
            HybridSimulatedAnnealing<SamplerGaussian, ProbabilityBoltzmannDownhill, TemperatureExponential,
                                     ReannealingFiniteDifferences>
                sa(SamplerGaussian(3), downhill, cooling, ReannealingFiniteDifferences(2.0, n), 2.0);
            e["best points"] = run(sa, n, 25);
        }
        {
            HybridSimulatedAnnealing<SamplerGaussian, ProbabilityBoltzmannDownhill, TemperatureExponential>
                sa(SamplerGaussian(3), downhill, cooling);
            e["default arguments"] = run(sa, n, 60);
        }
        {
            HybridSimulatedAnnealing<SamplerGaussian, ProbabilityBoltzmannDownhill, TemperatureExponential>
                sa(SamplerGaussian(3), downhill, cooling, ReannealingTrivial(), 2.0, 0.01, 0,
                   decltype(sa)::NoResetScheme, 0, ext::make_shared<LevenbergMarquardt>(),
                   decltype(sa)::EveryNewPoint);
            e["new points"] = run(sa, n, 10);
        }
        out.addCase("annealing", {{"n", n}}, e);
    }

    // catastrophes of a beta risk
    {
        json e;
        const Date start(2, January, 2015), end(2, January, 2018);
        // shape parameters below and above one
        for (Real deviation : {15.0, 4.0}) {
            BetaRisk risk(100.0, 1.5, 10.0, deviation);
            for (int s = 0; s < 2; ++s) {
                auto simulation = risk.newSimulation(start, end);
                json paths = json::array();
                std::vector<std::pair<Date, Real>> path;
                for (int i = 0; i < 6; ++i) {
                    simulation->nextPath(path);
                    json p = json::array();
                    for (auto& event : path) {
                        p.push_back(event.first.serialNumber());
                        p.push_back(event.second);
                    }
                    paths.push_back(p);
                }
                e["paths"].push_back(paths);
            }
        }
        BetaRisk risk(100.0, 100.0, 10.0, 15.0);
        auto simulation = risk.newSimulation(start, end);
        std::vector<std::pair<Date, Real>> path;
        Real sum = 0.0, squares = 0.0, events = 0.0;
        for (int i = 0; i < 100000; ++i) {
            simulation->nextPath(path);
            Real loss = 0.0;
            for (auto& event : path) loss += event.second;
            sum += loss;
            squares += loss * loss;
            events += Real(path.size());
        }
        e["sums"] = {sum, squares, events};
        out.addCase("beta risk", {{"maxLoss", 100.0}}, e);
    }

    // the bond of test-suite/catbonds.cpp, testCatBondWithGeneratedEventsProportional
    {
        const Date today(22, November, 2004);
        Settings::instance().evaluationDate() = today;
        Handle<YieldTermStructure> forward(ext::make_shared<FlatForward>(today, 0.025, Actual360()));
        Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(today, 0.03, Actual360()));
        auto index = ext::make_shared<USDLibor>(6 * Months, forward);
        Schedule schedule(Date(30, November, 2004), Date(30, November, 2008), Period(Semiannual),
                          UnitedStates(UnitedStates::GovernmentBond), ModifiedFollowing, ModifiedFollowing,
                          DateGeneration::Backward, false);
        auto risk = ext::make_shared<BetaRisk>(5000, 50, 500, 500);
        auto notional = ext::make_shared<ProportionalNotionalRisk>(ext::make_shared<NoOffset>(), 500, 1500);
        FloatingCatBond bond(1, 1000000.0, schedule, index, ActualActual(ActualActual::ISMA), notional,
                             ModifiedFollowing, 1, std::vector<Rate>(), std::vector<Spread>(), std::vector<Rate>(),
                             std::vector<Rate>(), false, 100.0, Date(30, November, 2004));
        bond.setPricingEngine(ext::make_shared<MonteCarloCatBondEngine>(risk, discount));
        setCouponPricer(bond.cashflows(),
                        ext::make_shared<BlackIborCouponPricer>(Handle<OptionletVolatilityStructure>()));
        json e;
        e["clean price"] = bond.cleanPrice();
        e["loss probability"] = bond.lossProbability();
        e["exhaustion probability"] = bond.exhaustionProbability();
        e["expected loss"] = bond.expectedLoss();
        out.addCase("cat bond", {{"face amount", 1000000.0}}, e);
    }

    // refusals
    {
        json e;
        auto global = ext::make_shared<GlobalTopology>();
        auto trivial = ext::make_shared<TrivialInertia>();
        auto intensity = ext::make_shared<ExponentialIntensity>(1.0, 0.1, 0.1);
        auto walk = ext::make_shared<GaussianWalk>(0.5, 0.9, 2);
        e["phi"] = messageOf([&] { PSO pso(12, global, trivial, 2.0, 2.0, 42UL); });
        e["no topology"] = messageOf([&] {
            PSO pso(12, ext::shared_ptr<PSO::Topology>(), trivial, 2.05, 2.05, 42UL);
            run(pso, 2, 5);
        });
        e["no inertia"] = messageOf([&] {
            PSO pso(12, global, ext::shared_ptr<PSO::Inertia>(), 2.05, 2.05, 42UL);
            run(pso, 2, 5);
        });
        e["subpopulation"] = messageOf([&] { FireflyAlgorithm fa(12, intensity, walk, 13, 0.6, 0.3, 42); });
        e["simple random threshold"] = messageOf([&] { SimpleRandomInertia i(1.0, 9); });
        e["decreasing threshold"] = messageOf([&] { DecreasingInertia i(1.0); });
        e["no neighbors"] = messageOf([&] { KNeighbors t(0); });
        e["many neighbors"] = messageOf([&] { swarm(ext::make_shared<KNeighbors>(12), trivial, 2, 5); });
        e["total clubs"] = messageOf([&] { ClubsTopology t(6, 5, 5, 1, 4, 17); });
        e["default clubs"] = messageOf([&] { ClubsTopology t(2, 5, 5, 3, 4, 17); });
        e["maximum clubs"] = messageOf([&] { ClubsTopology t(4, 5, 3, 1, 4, 17); });
        e["more maximum than total clubs"] = messageOf([&] { ClubsTopology t(4, 5, 6, 1, 4, 17); });
        e["levy alpha"] = messageOf([&] { LevyFlightDistribution d(1.0, 0.0); });
        e["walk weights"] = messageOf([&] {
            IsotropicRandomWalk<LevyFlightDistribution, std::mt19937> w(
                std::mt19937(7), LevyFlightDistribution(1.0, 1.5), 2, Array(1, 1.0), 7);
        });
        e["sampler"] = messageOf([&] {
            Array a(2), b(1);
            SamplerGaussian(3)(a, b, a);
        });
        out.addCase("refusals", {{"n", 2}}, e);
    }

    out.write();
    return 0;
}
