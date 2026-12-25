// migration-harness/cpp/probes/math/errors_probe.cpp
// Arguments that solvers, integrals, distributions, interpolations, copulas, matrices and periods do not accept, and
// some at the limit that they do.

#include <ql/version.hpp>
#include <functional>
#include <ql/math/beta.hpp>
#include <ql/math/copulas/all.hpp>
#include <ql/math/distributions/binomialdistribution.hpp>
#include <ql/math/distributions/bivariatenormaldistribution.hpp>
#include <ql/math/distributions/chisquaredistribution.hpp>
#include <ql/math/distributions/gammadistribution.hpp>
#include <ql/math/distributions/normaldistribution.hpp>
#include <ql/math/distributions/poissondistribution.hpp>
#include <ql/math/distributions/studenttdistribution.hpp>
#include <ql/math/incompletegamma.hpp>
#include <ql/math/integrals/gaussianquadratures.hpp>
#include <ql/math/integrals/gausslobattointegral.hpp>
#include <ql/math/integrals/kronrodintegral.hpp>
#include <ql/math/integrals/segmentintegral.hpp>
#include <ql/math/integrals/simpsonintegral.hpp>
#include <ql/math/integrals/trapezoidintegral.hpp>
#include <ql/math/interpolations/bilinearinterpolation.hpp>
#include <ql/math/interpolations/convexmonotoneinterpolation.hpp>
#include <ql/math/interpolations/kernelinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/math/kernelfunctions.hpp>
#include <ql/math/matrixutilities/bicgstab.hpp>
#include <ql/math/matrixutilities/choleskydecomposition.hpp>
#include <ql/math/matrixutilities/gmres.hpp>
#include <ql/math/matrixutilities/pseudosqrt.hpp>
#include <ql/math/ode/adaptiverungekutta.hpp>
#include <ql/math/solvers1d/bisection.hpp>
#include <ql/math/solvers1d/brent.hpp>
#include <ql/math/solvers1d/falseposition.hpp>
#include <ql/math/solvers1d/finitedifferencenewtonsafe.hpp>
#include <ql/math/solvers1d/halley.hpp>
#include <ql/math/solvers1d/newton.hpp>
#include <ql/math/solvers1d/newtonsafe.hpp>
#include <ql/math/solvers1d/ridder.hpp>
#include <ql/math/solvers1d/secant.hpp>
#include <ql/math/statistics/histogram.hpp>
#include <ql/models/parameter.hpp>
#include <ql/time/period.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json results = json::object();
    json solverTexts = json::object();

    void call(const std::string& name, const std::function<Real()>& f) {
        try {
            results[name] = f();
        } catch (const std::exception&) {
            results[name] = "error";
        }
    }

    void solve(const std::string& name, const std::function<Real()>& f) {
        call(name, f);
        try {
            f();
        } catch (const std::exception& e) {
            solverTexts[name] = e.what();
        }
    }

    struct Square {
        Real shift;
        Real operator()(Real x) const { return x * x + shift; }
        Real derivative(Real x) const { return 2.0 * x; }
        Real secondDerivative(Real) const { return 2.0; }
    };

    template <class Solver>
    void solver(const std::string& name) {
        const Square f{-2.0};
        solve(name + "/too few evaluations", [&] {
            Solver s;
            s.setMaxEvaluations(3);
            return s.solve(f, 1.0e-10, 1.7, 0.0, 2.0);
        });
        solve(name + "/no bracket", [] { return Solver().solve(Square{1.0}, 1.0e-10, 1.0, 0.1); });
        solve(name + "/not bracketed", [&] { return Solver().solve(f, 1.0e-10, 2.5, 2.0, 3.0); });
        solve(name + "/accuracy", [&] { return Solver().solve(f, 0.0, 1.5, 0.0, 2.0); });
        solve(name + "/range", [&] { return Solver().solve(f, 1.0e-10, 1.5, 2.0, 0.0); });
        solve(name + "/guess", [&] { return Solver().solve(f, 1.0e-10, 2.0, 0.0, 2.0); });
        solve(name + "/lower bound", [&] {
            Solver s;
            s.setLowerBound(0.5);
            return s.solve(f, 1.0e-10, 1.5, 0.0, 2.0);
        });
        solve(name + "/upper bound", [&] {
            Solver s;
            s.setUpperBound(1.95);
            return s.solve(f, 1.0e-10, 1.5, 0.0, 2.0);
        });
        solve(name + "/small guess", [&] { return Solver().solve(f, 1.0e-10, -0.5, 0.0, 2.0); });
    }

    template <class C>
    void copula(const std::string& name, const C& c) {
        call(name + "/first", [&] { return c(1.1, 0.5); });
        call(name + "/second", [&] { return c(0.5, -0.1); });
    }
}

int main() {
    ReferenceWriter out("math/errors", QL_VERSION, "errors_probe");
    solver<Bisection>("Bisection");
    solver<Brent>("Brent");
    solver<FalsePosition>("FalsePosition");
    solver<FiniteDifferenceNewtonSafe>("FiniteDifferenceNewtonSafe");
    solver<Halley>("Halley");
    solver<Newton>("Newton");
    solver<NewtonSafe>("NewtonSafe");
    solver<Ridder>("Ridder");
    solver<Secant>("Secant");

    const auto f = [](Real x) { return std::exp(x); };
    call("Simpson", [&] { return SimpsonIntegral(1.0e-12, 3)(f, 0.0, 3.0); });
    call("Trapezoid", [&] { return TrapezoidIntegral<Default>(1.0e-12, 3)(f, 0.0, 3.0); });
    call("TrapezoidMidPoint", [&] { return TrapezoidIntegral<MidPoint>(1.0e-12, 3)(f, 0.0, 3.0); });
    call("Trapezoid/accuracy", [&] { return TrapezoidIntegral<Default>(0.0, 3)(f, 0.0, 3.0); });
    call("GaussLobatto", [&] { return GaussLobattoIntegral(10, 1.0e-12)(f, 0.0, 3.0); });
    call("GaussKronrodAdaptive", [&] { return GaussKronrodAdaptive(1.0e-14, 30)([](Real x) { return std::sqrt(x); }, 0.0, 3.0); });
    call("GaussKronrodAdaptive/evaluations", [&] { return GaussKronrodAdaptive(1.0e-10, 14)(f, 0.0, 3.0); });
    call("Segment", [&] { return SegmentIntegral(0)(f, 0.0, 3.0); });
    for (const Size order : {5, 6, 7, 12, 20, 21})
        call("TabulatedGaussLegendre/" + std::to_string(order), [&] { return TabulatedGaussLegendre(order)(f); });

    call("Gamma", [] { return CumulativeGammaDistribution(-1.0)(1.0); });
    call("Gamma/0", [] { return CumulativeGammaDistribution(0.0)(1.0); });
    call("Gamma/negative x", [] { return CumulativeGammaDistribution(1.0)(-1.0); });
    call("GammaFunction", [] { return GammaFunction().logValue(0.0); });
    call("IncompleteGamma", [] { return incompleteGammaFunction(0.0, 1.0); });
    call("IncompleteGamma/negative x", [] { return incompleteGammaFunction(1.0, -1.0); });
    call("IncompleteGamma/series", [] { return incompleteGammaFunction(5.0, 4.0, 1.0e-13, 3); });
    call("IncompleteGamma/fraction", [] { return incompleteGammaFunction(5.0, 7.0, 1.0e-13, 3); });
    call("IncompleteBeta", [] { return incompleteBetaFunction(2.0, 3.0, 1.1); });
    call("IncompleteBeta/a", [] { return incompleteBetaFunction(0.0, 3.0, 0.5); });
    call("IncompleteBeta/iterations", [] { return incompleteBetaFunction(20.0, 30.0, 0.4, 1.0e-16, 2); });
    call("Normal", [] { return NormalDistribution(0.0, 0.0)(1.0); });
    call("InverseNormal/0", [] { return InverseCumulativeNormal()(0.0); });
    call("InverseNormal/1", [] { return InverseCumulativeNormal()(1.0); });
    call("InverseNormal/below", [] { return InverseCumulativeNormal()(-0.1); });
    call("InverseNormal/above", [] { return InverseCumulativeNormal()(1.1); });
    call("MoroInverseNormal", [] { return MoroInverseCumulativeNormal()(0.0); });
    call("Binomial", [] { return BinomialDistribution(1.1, 10)(3); });
    call("Binomial/0", [] { return BinomialDistribution(0.0, 10)(0); });
    call("Binomial/1", [] { return BinomialDistribution(1.0, 10)(10); });
    call("CumulativeBinomial", [] { return CumulativeBinomialDistribution(-0.1, 10)(3); });
    call("Peizer-Pratt", [] { return PeizerPrattMethod2Inversion(0.3, 10); });
    call("Poisson", [] { return PoissonDistribution(-1.0)(3); });
    call("Poisson/0", [] { return PoissonDistribution(0.0)(0); });
    call("InversePoisson", [] { return InverseCumulativePoisson(0.0)(0.5); });
    call("InversePoisson/above", [] { return InverseCumulativePoisson(1.0)(1.1); });
    call("Student", [] { return StudentDistribution(0)(1.0); });
    call("CumulativeStudent", [] { return CumulativeStudentDistribution(0)(1.0); });
    call("InverseStudent", [] { return InverseCumulativeStudent(3)(1.1); });
    call("NonCentralChiSquare", [] { return NonCentralCumulativeChiSquareDistribution(4.0, 1.0)(-1.0); });
    call("InverseNonCentralChiSquare", [] { return InverseNonCentralCumulativeChiSquareDistribution(4.0, 1.0, 1)(0.99); });
    call("BivariateNormalDr78", [] { return BivariateCumulativeNormalDistributionDr78(1.1)(0.0, 0.0); });
    call("BivariateNormalWe04DP", [] { return BivariateCumulativeNormalDistributionWe04DP(-1.1)(0.0, 0.0); });

    const std::vector<Real> x = {1.0, 2.0, 3.0, 4.0}, y = {1.0, 1.5, 1.2, 2.0}, falling = {1.0, 3.0, 2.0, 4.0};
    const LinearInterpolation linear(x.begin(), x.end(), y.begin());
    call("Linear/below", [&] { return linear(0.9); });
    call("Linear/above", [&] { return linear(4.1); });
    call("Linear/end", [&] { return linear(4.0); });
    call("Linear/extrapolated", [&] { return linear(4.1, true); });
    call("Linear/derivative", [&] { return linear.derivative(0.9); });
    call("Linear/primitive", [&] { return linear.primitive(4.1); });
    call("Linear/one point", [&] { return LinearInterpolation(x.begin(), x.begin() + 1, y.begin())(1.0); });
    const LogLinearInterpolation logLinear(x.begin(), x.end(), y.begin());
    call("LogLinear/primitive", [&] { return logLinear.primitive(2.5); });
    call("LogLinear/below", [&] { return logLinear(0.9); });
    const std::vector<Real> negative = {1.0, -1.0, 1.0, 1.0};
    call("LogLinear/negative", [&] { return LogLinearInterpolation(x.begin(), x.end(), negative.begin())(1.5); });
    const ConvexMonotoneInterpolation<std::vector<Real>::const_iterator, std::vector<Real>::const_iterator> convex(
        x.begin(), x.end(), y.begin(), 0.3, 0.7, true);
    call("ConvexMonotone/derivative", [&] { return convex.derivative(2.5); });
    call("ConvexMonotone/secondDerivative", [&] { return convex.secondDerivative(2.5); });
    const KernelInterpolation kernel(x.begin(), x.end(), y.begin(), GaussianKernel(0.0, 1.0));
    call("Kernel/primitive", [&] { return kernel.primitive(2.5); });
    call("Kernel/derivative", [&] { return kernel.derivative(2.5); });
    call("Kernel/secondDerivative", [&] { return kernel.secondDerivative(2.5); });
    Matrix z(4, 4, 1.0);
    const BilinearInterpolation bilinear(x.begin(), x.end(), x.begin(), x.end(), z);
    call("Bilinear/below", [&] { return bilinear(0.9, 2.0); });
    call("Bilinear/above", [&] { return bilinear(2.0, 4.1); });
    call("Bilinear/extrapolated", [&] { return bilinear(2.0, 4.1, true); });

    copula("Clayton", ClaytonCopula(1.0));
    copula("Frank", FrankCopula(1.0));
    copula("Galambos", GalambosCopula(1.0));
    copula("Gaussian", GaussianCopula(0.5));
    copula("Gumbel", GumbelCopula(2.0));
    copula("HuslerReiss", HuslerReissCopula(1.0));
    copula("Independent", IndependentCopula());
    copula("MarshallOlkin", MarshallOlkinCopula(1.0, 1.0));
    copula("Max", MaxCopula());
    copula("Min", MinCopula());
    copula("Plackett", PlackettCopula(2.0));
    copula("AliMikhailHaq", AliMikhailHaqCopula(0.5));
    copula("FarlieGumbelMorgenstern", FarlieGumbelMorgensternCopula(0.5));
    call("Clayton/theta", [] { return ClaytonCopula(-1.1)(0.5, 0.5); });
    call("Clayton/0", [] { return ClaytonCopula(0.0)(0.5, 0.5); });
    call("Frank/theta", [] { return FrankCopula(0.0)(0.5, 0.5); });
    call("Galambos/theta", [] { return GalambosCopula(-0.1)(0.5, 0.5); });
    call("Gaussian/rho", [] { return GaussianCopula(1.1)(0.5, 0.5); });
    call("Gumbel/theta", [] { return GumbelCopula(0.9)(0.5, 0.5); });
    call("HuslerReiss/theta", [] { return HuslerReissCopula(-0.1)(0.5, 0.5); });
    call("MarshallOlkin/a1", [] { return MarshallOlkinCopula(-0.1, 1.0)(0.5, 0.5); });
    call("MarshallOlkin/a2", [] { return MarshallOlkinCopula(1.0, -0.1)(0.5, 0.5); });
    call("Plackett/theta", [] { return PlackettCopula(-0.1)(0.5, 0.5); });
    call("Plackett/1", [] { return PlackettCopula(1.0)(0.5, 0.5); });
    call("AliMikhailHaq/theta", [] { return AliMikhailHaqCopula(1.1)(0.5, 0.5); });
    call("FarlieGumbelMorgenstern/theta", [] { return FarlieGumbelMorgensternCopula(1.1)(0.5, 0.5); });

    const Matrix indefinite = {{1.0, 2.0}, {2.0, 1.0}}, asymmetric = {{1.0, 0.5}, {0.4, 1.0}};
    call("pseudoSqrt/None", [&] { return pseudoSqrt(indefinite, SalvagingAlgorithm::None)[0][0]; });
    call("pseudoSqrt/Spectral", [&] { return pseudoSqrt(indefinite, SalvagingAlgorithm::Spectral)[0][0]; });
    call("pseudoSqrt/asymmetric", [&] { return pseudoSqrt(asymmetric, SalvagingAlgorithm::Spectral)[0][0]; });
    call("rankReducedSqrt/None", [&] { return rankReducedSqrt(indefinite, 1, 1.0, SalvagingAlgorithm::None)[0][0]; });
    call("rankReducedSqrt/Hypersphere", [&] { return rankReducedSqrt(indefinite, 1, 1.0, SalvagingAlgorithm::Hypersphere)[0][0]; });
    call("rankReducedSqrt/rank", [&] { return rankReducedSqrt(indefinite, 0, 1.0, SalvagingAlgorithm::Spectral)[0][0]; });
    call("rankReducedSqrt/percentage", [&] { return rankReducedSqrt(indefinite, 1, 0.0, SalvagingAlgorithm::Spectral)[0][0]; });
    call("Cholesky", [&] { return CholeskyDecomposition(indefinite)[0][0]; });
    const auto product = [&](const Array& a) { return indefinite * a; };
    call("GMRES/iterations", [&] { return GMRES(product, 0, 1.0e-10).solve(Array(2, 1.0)).x[0]; });
    call("GMRES", [&] { return GMRES(product, 1, 1.0e-10).solve({1.0, 0.0}).x[0]; });
    call("GMRES/restart", [&] { return GMRES(product, 1, 1.0e-10).solveWithRestart(2, {1.0, 0.0}).x[0]; });
    call("BiCGstab", [&] { return BiCGstab(product, 1, 1.0e-10).solve({1.0, 0.0}).x[0]; });

    typedef AdaptiveRungeKutta<Real> RungeKutta;
    const RungeKutta::OdeFct1d ode = [](Real, Real u) { return u; };
    call("RungeKutta/minimal step", [&] { return RungeKutta(1.0e-12, 1.0e-4, 0.5)(ode, 1.0, 0.0, 1.0); });
    const std::vector<Real> data = {1.0, 2.0, 2.5, 4.0};
    call("Histogram/None", [&] { return (Real)Histogram(data.begin(), data.end(), Histogram::None).bins(); });
    call("Histogram/no data", [&] { return (Real)Histogram(data.begin(), data.begin(), 3).bins(); });

    call("ConstantParameter", [] { return ConstantParameter(-1.0, PositiveConstraint())(0.0); });
    call("ConstantParameter/0", [] { return ConstantParameter(0.0, PositiveConstraint())(0.0); });
    call("ConstantParameter/1", [] { return ConstantParameter(1.0, PositiveConstraint())(0.0); });

    const std::vector<Period> periods = {1 * Months, 10 * Days, 2 * Weeks, 1 * Years, 0 * Days, 0 * Months, 30 * Days};
    for (Size i = 0; i < periods.size(); ++i)
        for (Size j = 0; j < periods.size(); ++j) {
            const std::string pair = std::to_string(i) + "," + std::to_string(j);
            const Period &p = periods[i], &q = periods[j];
            call("Period/sum length/" + pair, [&] { return (Real)(p + q).length(); });
            call("Period/sum units/" + pair, [&] { return (Real)(p + q).units(); });
            call("Period/difference length/" + pair, [&] { return (Real)(p - q).length(); });
            call("Period/less/" + pair, [&] { return p < q ? 1.0 : 0.0; });
            call("Period/equal/" + pair, [&] { return p == q ? 1.0 : 0.0; });
        }
    for (Size i = 0; i < periods.size(); ++i) {
        const std::string n = std::to_string(i);
        for (const Integer d : {0, 2, 3, 5})
            call("Period/divided length/" + n + "/" + std::to_string(d), [&] { return (Real)(periods[i] / d).length(); });
        call("Period/years/" + n, [&] { return years(periods[i]); });
        call("Period/months/" + n, [&] { return months(periods[i]); });
        call("Period/weeks/" + n, [&] { return weeks(periods[i]); });
        call("Period/days/" + n, [&] { return days(periods[i]); });
        call("Period/frequency/" + n, [&] { return (Real)periods[i].frequency(); });
    }
    call("Period/no frequency", [] { return (Real)Period(NoFrequency).length(); });
    call("Period/other frequency", [] { return (Real)Period(OtherFrequency).length(); });
    out.addCase("errors", json::object(), results);
    out.addCase("solver texts", json::object(), solverTexts);
    out.write();
    return 0;
}
