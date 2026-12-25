// migration-harness/cpp/probes/math/math_messages_probe.cpp
// What the classes of ql/math say when they refuse their arguments.

#include <ql/version.hpp>
#include <ql/math/abcdmathfunction.hpp>
#include <ql/math/distributions/binomialdistribution.hpp>
#include <ql/math/distributions/bivariatenormaldistribution.hpp>
#include <ql/math/distributions/chisquaredistribution.hpp>
#include <ql/math/distributions/gammadistribution.hpp>
#include <ql/math/distributions/normaldistribution.hpp>
#include <ql/math/distributions/poissondistribution.hpp>
#include <ql/math/integrals/gaussianorthogonalpolynomial.hpp>
#include <ql/math/integrals/gaussianquadratures.hpp>
#include <ql/math/integrals/kronrodintegral.hpp>
#include <ql/math/integrals/momentbasedgaussianpolynomial.hpp>
#include <ql/math/integrals/segmentintegral.hpp>
#include <ql/math/integrals/simpsonintegral.hpp>
#include <ql/math/ode/adaptiverungekutta.hpp>
#include <ql/math/randomnumbers/sobolrsg.hpp>
#include <ql/math/statistics/riskstatistics.hpp>
#include <ql/math/statistics/sequencestatistics.hpp>
#include <complex>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("math/math_messages", QL_VERSION, "math_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    class Moments : public MomentBasedGaussianPolynomial<Real> {
      public:
        explicit Moments(Real zero) : zero_(zero) {}
        Real moment(Size i) const override { return i == 0 ? zero_ : 0.5; }
        Real w(Real) const override { return 1.0; }
      private:
        Real zero_;
    };

    void distributions() {
        refused("binomial, p below zero", [] { BinomialDistribution(-0.25, 5); });
        refused("binomial, p above one", [] { BinomialDistribution(1.25, 5); });
        refused("cumulative binomial, p below zero", [] { CumulativeBinomialDistribution(-0.25, 5); });
        refused("cumulative binomial, p above one", [] { CumulativeBinomialDistribution(1.25, 5); });
        refused("binomial coefficient", [] { binomialCoefficientLn(3, 5); });
        refused("Peizer-Pratt, even number", [] { PeizerPrattMethod2Inversion(0.5, 100); });
        refused("non-central chi-square", [] { NonCentralCumulativeChiSquareDistribution(4.0e5, 1.0)(4.198e5); });
        refused("cumulative gamma", [] { CumulativeGammaDistribution(1.0e6)(1.0e6); });
        refused("Moro", [] { MoroInverseCumulativeNormal()(1.25); });
        refused("normal, sigma", [] { NormalDistribution(0.0, -0.5); });
        refused("cumulative normal, sigma", [] { CumulativeNormalDistribution(0.0, -0.5); });
        refused("inverse cumulative normal, sigma", [] { InverseCumulativeNormal(0.0, -0.5); });
        refused("Moro, sigma", [] { MoroInverseCumulativeNormal(0.0, -0.5); });
        refused("Poisson", [] { PoissonDistribution(-0.125); });
        refused("inverse Poisson", [] { InverseCumulativePoisson(0.5)(1.5); });
        refused("bivariate 78, rho below", [] { BivariateCumulativeNormalDistributionDr78(-1.5); });
        refused("bivariate 78, rho above", [] { BivariateCumulativeNormalDistributionDr78(1.5); });
        refused("bivariate 04, rho below", [] { BivariateCumulativeNormalDistributionWe04DP(-1.5); });
    }

    void integrals() {
        refused("integrator, accuracy", [] { SimpsonIntegral(1.0e-17, 100); });
        refused("segments", [] { SegmentIntegral(0); });
        refused("Kronrod adaptive, evaluations", [] { GaussKronrodAdaptive(1.0e-8, 10); });
        refused("tabulated Gauss-Legendre, order", [] { TabulatedGaussLegendre(8); });
        refused("Jacobi, beta", [] { GaussJacobiPolynomial(0.5, -1.0); });
        refused("Jacobi, b_0", [] { GaussJacobiPolynomial(0.5, -0.5).beta(0); });
        refused("moments", [] { Moments(1.25).mu_0(); });
        refused("moments, almost one", [] { Moments(1.0 + 60 * QL_EPSILON).mu_0(); });
        const SegmentIntegral segments(10);
        const auto one = [](Real) { return 1.0; };
        out.addCase("segments, limits that are close", json::object(),
                    json{segments(one, 1.0, 1.0 + 20 * QL_EPSILON), segments(one, 1.0, 1.0 + 80 * QL_EPSILON)});
    }

    void abcd() {
        refused("abcd, c", [] { AbcdMathFunction::validate(0.1, 0.2, -0.0123456789, 0.3); });
        refused("abcd, d", [] { AbcdMathFunction::validate(0.1, 0.2, 0.3, -0.0123456789); });
        refused("abcd, a+d", [] { AbcdMathFunction::validate(-0.1234567, 0.2, 0.3, 0.0123456789); });
        refused("abcd, b", [] { AbcdMathFunction::validate(0.0123456789, -0.3, 0.7, 0.001); });
    }

    void others() {
        refused("Runge-Kutta, step", [] {
            AdaptiveRungeKutta<Real>(1.0e-6, 0.125)([](Real x, Real) { return x <= 1.0 ? 0.0 : 1.0e30; }, 1.0, 1.0, 2.0);
        });
        refused("Runge-Kutta, step of a complex function", [] {
            AdaptiveRungeKutta<std::complex<Real>>(1.0e-6, 0.125)(
                [](Real x, std::complex<Real>) { return std::complex<Real>(0.0, x <= 1.0 ? 0.0 : 1.0e30); },
                1.0, 1.0, 2.0);
        });
        refused("Sobol, dimension", [] { SobolRsg(100000); });
    }

    void statistics() {
        RiskStatistics s;
        for (const Real x : {-0.5, 0.25, 0.75, 1.5})
            s.add(x);
        refused("percentile", [&] { s.percentile(1.25); });
        refused("top percentile", [&] { s.topPercentile(0.0); });
        refused("Gaussian percentile, below", [&] { s.gaussianPercentile(-0.125); });
        refused("Gaussian percentile, above", [&] { s.gaussianPercentile(1.125); });
        refused("Gaussian top percentile", [&] { s.gaussianTopPercentile(1.125); });
        refused("Gaussian potential upside", [&] { s.gaussianPotentialUpside(0.875); });
        refused("Gaussian value at risk", [&] { s.gaussianValueAtRisk(0.875); });
        refused("Gaussian expected shortfall", [&] { s.gaussianExpectedShortfall(0.875); });
        refused("regret", [&] { s.regret(0.0); });
        refused("potential upside", [&] { s.potentialUpside(0.875); });
        refused("value at risk", [&] { s.valueAtRisk(0.875); });
        refused("expected shortfall", [&] { s.expectedShortfall(0.875); });
        const GeneralStatistics empty;
        refused("empty sample, percentile", [&] { empty.percentile(0.5); });
        const StatsHolder holder(0.5, 1.5);
        const GenericGaussianStatistics<StatsHolder> gaussian(holder);
        refused("holder, percentile", [&] { gaussian.gaussianPercentile(-0.125); });
        refused("holder, value at risk", [&] { gaussian.gaussianValueAtRisk(0.875); });
        SequenceStatistics sequence;
        out.addCase("empty sequence", json::object(),
                    {{"samples", sequence.samples()}, {"weight", sequence.weightSum()}, {"size", sequence.size()},
                     {"mean", sequence.mean()}});
        refused("empty sequence, covariance", [&] { sequence.covariance(); });
        refused("sequence, no data", [&] { sequence.add(std::vector<Real>()); });
        sequence.add(std::vector<Real>{0.1, 0.2, 0.3});
        refused("sequence, other size", [&] { sequence.add(std::vector<Real>{0.1, 0.2}); });
    }
}

int main() {
    distributions();
    integrals();
    abcd();
    others();
    statistics();
    out.write();
    return 0;
}
