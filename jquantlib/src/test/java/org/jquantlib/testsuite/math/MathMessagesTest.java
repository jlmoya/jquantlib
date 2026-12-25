/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import java.util.Map;

import org.jquantlib.math.AbcdMathFunction;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionDr78;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionWe04DP;
import org.jquantlib.math.distributions.CumulativeBinomialDistribution;
import org.jquantlib.math.distributions.CumulativeGammaDistribution;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.InverseCumulativePoisson;
import org.jquantlib.math.distributions.MoroInverseCumulativeNormal;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.distributions.PoissonDistribution;
import org.jquantlib.math.integrals.GaussJacobiPolynomial;
import org.jquantlib.math.integrals.GaussKronrodAdaptive;
import org.jquantlib.math.integrals.MomentBasedGaussianPolynomial;
import org.jquantlib.math.integrals.SegmentIntegral;
import org.jquantlib.math.integrals.SimpsonIntegral;
import org.jquantlib.math.integrals.TabulatedGaussLegendre;
import org.jquantlib.math.ode.AdaptiveRungeKutta;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.statistics.GaussianStatsHolder;
import org.jquantlib.math.statistics.GenericSequenceStatistics;
import org.jquantlib.math.statistics.RiskStatistics;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * What the classes of the math package say when they refuse their arguments, against C++. Reference:
 * {@code migration-harness/cpp/probes/math/math_messages_probe.cpp}.
 */
public class MathMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/math_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    @Test
    public void distributions() {
        refused("binomial, p below zero", () -> new BinomialDistribution(-0.25, 5));
        refused("binomial, p above one", () -> new BinomialDistribution(1.25, 5));
        refused("cumulative binomial, p below zero", () -> new CumulativeBinomialDistribution(-0.25, 5));
        refused("cumulative binomial, p above one", () -> new CumulativeBinomialDistribution(1.25, 5));
        refused("Peizer-Pratt, even number", () -> BinomialDistribution.PeizerPrattMethod2Inversion(0.5, 100));
        refused("non-central chi-square", () -> new NonCentralCumulativeChiSquareDistribution(4.0e5, 1.0).op(4.198e5));
        refused("cumulative gamma", () -> new CumulativeGammaDistribution(1.0e6).op(1.0e6));
        refused("Moro", () -> new MoroInverseCumulativeNormal().op(1.25));
        refused("normal, sigma", () -> new NormalDistribution(0.0, -0.5));
        refused("cumulative normal, sigma", () -> new CumulativeNormalDistribution(0.0, -0.5));
        refused("inverse cumulative normal, sigma", () -> new InverseCumulativeNormal(0.0, -0.5));
        refused("Moro, sigma", () -> new MoroInverseCumulativeNormal(0.0, -0.5));
        refused("Poisson", () -> new PoissonDistribution(-0.125));
        refused("inverse Poisson", () -> new InverseCumulativePoisson(0.5).op(1.5));
        refused("bivariate 78, rho below", () -> new BivariateCumulativeNormalDistributionDr78(-1.5));
        refused("bivariate 78, rho above", () -> new BivariateCumulativeNormalDistributionDr78(1.5));
        refused("bivariate 04, rho below", () -> new BivariateCumulativeNormalDistributionWe04DP(-1.5));
        check.assertNoDifference();
    }

    private static MomentBasedGaussianPolynomial moments(final double zero) {
        return new MomentBasedGaussianPolynomial() {
            @Override
            public double moment(final int i) {
                return i == 0 ? zero : 0.5;
            }

            @Override
            public double w(final double x) {
                return 1.0;
            }
        };
    }

    @Test
    public void integrals() {
        refused("integrator, accuracy", () -> new SimpsonIntegral(1.0e-17, 100));
        refused("segments", () -> new SegmentIntegral(0));
        refused("Kronrod adaptive, evaluations", () -> new GaussKronrodAdaptive(1.0e-8, 10));
        refused("tabulated Gauss-Legendre, order", () -> new TabulatedGaussLegendre(8));
        refused("Jacobi, beta", () -> new GaussJacobiPolynomial(0.5, -1.0));
        refused("Jacobi, b_0", () -> new GaussJacobiPolynomial(0.5, -0.5).beta(0));
        refused("moments", () -> moments(1.25).mu_0());
        refused("moments, almost one", () -> moments(1.0 + 60 * Constants.QL_EPSILON).mu_0());
        final SegmentIntegral segments = new SegmentIntegral(10);
        check.values("segments, limits that are close",
                REFERENCE.getCase("segments, limits that are close").expectedRaw(),
                () -> new double[] {segments.op(x -> 1.0, 1.0, 1.0 + 20 * Constants.QL_EPSILON),
                        segments.op(x -> 1.0, 1.0, 1.0 + 80 * Constants.QL_EPSILON)});
        check.assertNoDifference();
    }

    @Test
    public void abcd() {
        refused("abcd, c", () -> AbcdMathFunction.validate(0.1, 0.2, -0.0123456789, 0.3));
        refused("abcd, d", () -> AbcdMathFunction.validate(0.1, 0.2, 0.3, -0.0123456789));
        refused("abcd, a+d", () -> AbcdMathFunction.validate(-0.1234567, 0.2, 0.3, 0.0123456789));
        refused("abcd, b", () -> AbcdMathFunction.validate(0.0123456789, -0.3, 0.7, 0.001));
        check.assertNoDifference();
    }

    @Test
    public void others() {
        refused("Runge-Kutta, step", () -> new AdaptiveRungeKutta(1.0e-6, 0.125).solve(
                (final double x, final double y) -> x <= 1.0 ? 0.0 : 1.0e30, 1.0, 1.0, 2.0));
        refused("Runge-Kutta, step of a complex function", () -> new AdaptiveRungeKutta(1.0e-6, 0.125).solveComplex(
                (final double x, final Complex y) -> new Complex(0.0, x <= 1.0 ? 0.0 : 1.0e30),
                new Complex(1.0, 0.0), 1.0, 2.0));
        refused("Sobol, dimension", () -> new SobolRsg(100000));
        check.assertNoDifference();
    }

    @Test
    public void statistics() {
        final RiskStatistics s = new RiskStatistics();
        for ( final double x : new double[] {-0.5, 0.25, 0.75, 1.5} ) {
            s.add(x);
        }
        refused("percentile", () -> s.percentile(1.25));
        refused("top percentile", () -> s.topPercentile(0.0));
        refused("Gaussian percentile, below", () -> s.gaussianPercentile(-0.125));
        refused("Gaussian percentile, above", () -> s.gaussianPercentile(1.125));
        refused("Gaussian top percentile", () -> s.gaussianTopPercentile(1.125));
        refused("Gaussian potential upside", () -> s.gaussianPotentialUpside(0.875));
        refused("Gaussian value at risk", () -> s.gaussianValueAtRisk(0.875));
        refused("Gaussian expected shortfall", () -> s.gaussianExpectedShortfall(0.875));
        refused("regret", () -> s.regret(0.0));
        refused("potential upside", () -> s.potentialUpside(0.875));
        refused("value at risk", () -> s.valueAtRisk(0.875));
        refused("expected shortfall", () -> s.expectedShortfall(0.875));
        refused("empty sample, percentile", () -> new RiskStatistics().percentile(0.5));
        final GaussianStatsHolder holder = new GaussianStatsHolder(0.5, 1.5);
        refused("holder, percentile", () -> holder.gaussianPercentile(-0.125));
        refused("holder, value at risk", () -> holder.gaussianValueAtRisk(0.875));
        check.assertNoDifference();
    }

    @Test
    public void sequenceStatistics() {
        final GenericSequenceStatistics sequence = new GenericSequenceStatistics();
        final Map<?, ?> empty = ((org.json.JSONObject) REFERENCE.getCase("empty sequence").expectedRaw()).toMap();
        check.value("samples", empty.get("samples"), sequence::samples);
        check.value("size", empty.get("size"), sequence::size);
        check.value("weight", empty.get("weight"), sequence::weightSum);
        check.value("mean", 0, () -> sequence.mean().size());
        refused("empty sequence, covariance", sequence::covariance);
        refused("sequence, no data", () -> sequence.add(new double[0]));
        sequence.add(new double[] {0.1, 0.2, 0.3});
        refused("sequence, other size", () -> sequence.add(new double[] {0.1, 0.2}));
        check.assertNoDifference();
    }
}
