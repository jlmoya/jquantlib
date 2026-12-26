/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.math.distributions;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.ErrorFunction;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.jquantlib.math.distributions.BivariateCumulativeStudentDistribution;
import org.jquantlib.math.distributions.CumulativeBinomialDistribution;
import org.jquantlib.math.distributions.CumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.CumulativeStudentDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.InverseCumulativePoisson;
import org.jquantlib.math.distributions.InverseCumulativeStudent;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.math.distributions.MoroInverseCumulativeNormal;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.distributions.PoissonDistribution;
import org.jquantlib.math.distributions.StudentDistribution;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;

/**
 * The cases that v1.44.1 added to {@code test-suite/distributions.cpp}. The values of Boost in them come from
 * {@code cpp/probes/math/distributions/distribution_edges_probe.cpp}.
 */
public class DistributionsCppSuiteTest {

    private static final double INFINITY = Double.POSITIVE_INFINITY;

    /** BOOST_CHECK_CLOSE, with its tolerance in percent. */
    private static void close(final double actual, final double expected, final double percent) {
        final double limit = percent / 100.0 * Math.min(Math.abs(actual), Math.abs(expected));
        assertTrue(actual + ", expected " + expected, Math.abs(actual - expected) <= limit);
    }

    private static void refused(final ThrowingRunnable f) {
        assertThrows(LibraryException.class, f);
    }

    private static void refused(final String text, final ThrowingRunnable f) {
        final String message = assertThrows(LibraryException.class, f).getMessage();
        assertTrue(message, message.contains(text));
    }

    /** A value of the normal distribution of Boost. */
    private static double boost(final String function, final double x) {
        final JSONObject cpp = (JSONObject) ReferenceReader.load("math/distributions/distribution_edges")
                .getCase("boost normal").expectedRaw();
        for (final Object row : cpp.getJSONArray(function)) {
            if (((JSONArray) row).getDouble(0) == x) {
                return ((JSONArray) row).getDouble(1);
            }
        }
        throw new AssertionError(function + " has no value at " + x);
    }

    @Test
    public void testInverseCumulativeNormal() {
        final InverseCumulativeNormal invCum = new InverseCumulativeNormal();
        for (final double p : new double[] { 0.0, 1.0, Constants.QL_EPSILON, 1.0 - Constants.QL_EPSILON }) {
            assertTrue(Double.isFinite(invCum.op(p)));
        }
        assertTrue(invCum.op(0.0) < 0.0);
        assertTrue(invCum.op(1.0) > 0.0);
        close(invCum.op(0.02425), -1.972961049, 1.0e-6);
        close(invCum.op(0.97575), 1.972961049, 1.0e-6);
        close(invCum.op(0.1), -invCum.op(0.9), 1.0e-12);

        // close to an end the result is a finite number that stands for infinity, farther outside there is an error
        assertEquals(Constants.QL_MIN_REAL, invCum.op(-0.5 * Constants.QL_EPSILON), 0.0);
        refused(() -> invCum.op(-2.0 * Constants.QL_EPSILON));
        refused(() -> invCum.op(1.0 + 100.0 * Constants.QL_EPSILON));

        final double[] probabilities = { 1.0e-6, 0.01, 0.1, 0.5, 0.9, 0.99, 1.0 - 1.0e-6 };
        final InverseCumulativeNormal shifted = new InverseCumulativeNormal(3.0, 2.0);
        double previous = -Constants.QL_MAX_REAL;
        for (final double p : probabilities) {
            final double value = invCum.op(p);
            assertTrue(value > previous);
            previous = value;
            close(shifted.op(p), 3.0 + 2.0 * value, 1.0e-12);
        }

        refused(() -> invCum.op(-1.0e-8));
        refused(() -> invCum.op(1.0 + 1.0e-4));
        refused(() -> new InverseCumulativeNormal(0.0, -1.0));
        refused(() -> new InverseCumulativeNormal(0.0, Double.NaN));
    }

    @Test
    public void testMoroInverseCumulativeNormal() {
        final InverseCumulativeNormal invCum = new InverseCumulativeNormal();
        final MoroInverseCumulativeNormal moro = new MoroInverseCumulativeNormal();
        assertTrue(Double.isFinite(moro.op(Constants.QL_EPSILON)));
        assertTrue(Double.isFinite(moro.op(1.0 - Constants.QL_EPSILON)));
        for (final double p : new double[] { 0.0, 1.0, -1.0e-8, 1.0 + 1.0e-8 }) {
            refused(() -> moro.op(p));
        }
        // the approximation changes at 0.08 and 0.92
        for (final double p : new double[] { 0.08, 0.080001, 0.919999, 0.92 }) {
            assertTrue(Double.isFinite(moro.op(p)));
            close(moro.op(p), invCum.op(p), 1.0e-3);
            close(moro.op(p), boost("quantile", p), 1.0e-3);
        }
        assertEquals(0.0, (moro.op(0.080001) - moro.op(0.08)) - (invCum.op(0.080001) - invCum.op(0.08)), 1.0e-4);
        assertEquals(0.0, (moro.op(0.92) - moro.op(0.919999)) - (invCum.op(0.92) - invCum.op(0.919999)), 1.0e-4);
        refused(() -> new MoroInverseCumulativeNormal(0.0, -1.0));
        refused(() -> new MoroInverseCumulativeNormal(0.0, Double.NaN));
    }

    @Test
    public void testMaddockNormalDistributions() {
        final MaddockInverseCumulativeNormal inverse = new MaddockInverseCumulativeNormal();
        final MaddockCumulativeNormal cumulative = new MaddockCumulativeNormal();
        final MaddockInverseCumulativeNormal shiftedInverse = new MaddockInverseCumulativeNormal(3.0, 2.0);
        final MaddockCumulativeNormal shiftedCumulative = new MaddockCumulativeNormal(3.0, 2.0);
        for (final double p : new double[] { 1.0e-10, 1.0e-6, 0.01, 0.1, 0.5, 0.9, 0.99, 1.0 - 1.0e-6, 1.0 - 1.0e-10 }) {
            close(inverse.op(p), boost("quantile", p), 1.0e-10);
            close(cumulative.op(inverse.op(p)), p, 1.0e-10);
            close(shiftedInverse.op(p), boost("shifted_quantile", p), 1.0e-10);
            close(shiftedCumulative.op(3.0 + 2.0 * inverse.op(p)), p, 1.0e-10);
        }
        refused(() -> inverse.op(0.0));
        refused(() -> inverse.op(1.0));
        close(cumulative.op(0.0), 0.5, 1.0e-12);
        assertTrue(cumulative.op(-1.0) < 0.5);
        assertTrue(cumulative.op(1.0) > 0.5);
        for (final double sigma : new double[] { -1.0, Double.NaN }) {
            refused(() -> new MaddockInverseCumulativeNormal(0.0, sigma));
            refused(() -> new MaddockCumulativeNormal(0.0, sigma));
        }
    }

    @Test
    public void testCumulativeNormal() {
        final CumulativeNormalDistribution cumulative = new CumulativeNormalDistribution();
        assertEquals(0.0, cumulative.op(-INFINITY), 0.0);
        assertEquals(1.0, cumulative.op(INFINITY), 0.0);
        // C++ changes to the asymptotic expansion where the probability falls below 1e-8
        final double cdfSwitch = boost("quantile", 1.0e-8);
        for (final double x : new double[] { cdfSwitch - 1.0e-6, cdfSwitch, cdfSwitch + 1.0e-6, 6.0, 10.0, 20.0 }) {
            assertEquals(boost("cdf", x), cumulative.op(x), 1.0e-14);
        }
        for (final double x : new double[] { -6.0, -10.0, -20.0 }) {
            close(cumulative.op(x), boost("cdf", x), 1.0e-5);
        }
        double previous = 0.0;
        for (final double x : new double[] { -20.0, -10.0, -6.0, -1.0, 0.0, 1.0, 6.0, 10.0, 20.0 }) {
            final double value = cumulative.op(x);
            assertTrue(value >= previous);
            assertTrue(value >= 0.0);
            assertTrue(value <= 1.0);
            previous = value;
        }

        final NormalDistribution shiftedNormal = new NormalDistribution(3.0, 2.0);
        final CumulativeNormalDistribution shiftedCumulative = new CumulativeNormalDistribution(3.0, 2.0);
        final NormalDistribution normal = new NormalDistribution();
        for (final double x : new double[] { 1.0, 3.0, 5.0 }) {
            final double standard = (x - 3.0) / 2.0;
            close(shiftedNormal.op(x), normal.op(standard) / 2.0, 1.0e-12);
            close(shiftedCumulative.op(x), cumulative.op(standard), 1.0e-12);
        }
        for (final double sigma : new double[] { 0.0, -1.0 }) {
            refused(() -> new NormalDistribution(0.0, sigma));
            refused(() -> new CumulativeNormalDistribution(0.0, sigma));
        }
        for (final double x : new double[] { Constants.QL_MAX_REAL, -Constants.QL_MAX_REAL, INFINITY, -INFINITY }) {
            assertEquals(0.0, normal.derivative(x), 0.0);
        }
    }

    @Test
    public void testBinomialDistribution() {
        close(BinomialDistribution.binomialCoefficientLn(5, 2), Math.log(10.0), 1.0e-12);
        assertEquals(10.0, BinomialDistribution.binomialCoefficient(5, 2), 0.0);
        assertEquals(1.0, BinomialDistribution.binomialCoefficient(5, 0), 0.0);
        refused("n<k not allowed", () -> BinomialDistribution.binomialCoefficientLn(2, 3));

        final BinomialDistribution pmf = new BinomialDistribution(0.25, 4);
        close(pmf.op(0), Math.pow(0.75, 4), 1.0e-12);
        close(pmf.op(2), 6.0 * Math.pow(0.25, 2) * Math.pow(0.75, 2), 1.0e-12);
        assertEquals(0.0, pmf.op(5), 0.0);

        final BinomialDistribution zeroP = new BinomialDistribution(0.0, 4);
        assertEquals(1.0, zeroP.op(0), 0.0);
        assertEquals(0.0, zeroP.op(1), 0.0);
        final BinomialDistribution oneP = new BinomialDistribution(1.0, 4);
        assertEquals(0.0, oneP.op(3), 0.0);
        assertEquals(1.0, oneP.op(4), 0.0);
        refused("negative p not allowed", () -> new BinomialDistribution(-0.1, 4));
        refused("p>1.0 not allowed", () -> new BinomialDistribution(1.1, 4));

        final CumulativeBinomialDistribution cdf = new CumulativeBinomialDistribution(0.25, 4);
        close(cdf.op(2), pmf.op(0) + pmf.op(1) + pmf.op(2), 1.0e-12);
        assertEquals(1.0, cdf.op(4), 0.0);
        assertEquals(1.0, new CumulativeBinomialDistribution(0.0, 4).op(0), 0.0);
        assertEquals(0.0, new CumulativeBinomialDistribution(1.0, 4).op(3), 0.0);
        refused("negative p not allowed", () -> new CumulativeBinomialDistribution(-0.1, 4));
        refused("p>1.0 not allowed", () -> new CumulativeBinomialDistribution(1.1, 4));

        close(BinomialDistribution.PeizerPrattMethod2Inversion(1.0, 5)
                + BinomialDistribution.PeizerPrattMethod2Inversion(-1.0, 5), 1.0, 1.0e-12);
        assertEquals(0.5, BinomialDistribution.PeizerPrattMethod2Inversion(0.0, 5), 0.0);
        refused("n must be an odd number", () -> BinomialDistribution.PeizerPrattMethod2Inversion(0.0, 4));
    }

    /** The checks that v1.44.1 added to this case; InverseCumulativePoissonTest has the others. */
    @Test
    public void testInverseCumulativePoisson() {
        final InverseCumulativePoisson icp = new InverseCumulativePoisson(1.0);
        assertEquals(0.0, icp.op(0.0), 0.0);
        assertEquals(Constants.QL_MAX_REAL, icp.op(1.0), 0.0);

        final InverseCumulativePoisson icp4 = new InverseCumulativePoisson(4.0);
        double previous = -1.0;
        for (final double p : new double[] { 0.1, 0.5, 0.9, 0.99 }) {
            final double calculated = icp4.op(p);
            assertTrue(calculated > previous);
            previous = calculated;
        }
    }

    @Test
    public void testPoissonInvalidParameters() {
        refused("mu must be non negative", () -> new PoissonDistribution(-1.0));
        refused("mu must be non negative", () -> new PoissonDistribution(Double.NaN));
        refused("lambda must be positive", () -> new InverseCumulativePoisson(0.0));
        refused("lambda must be positive", () -> new InverseCumulativePoisson(-1.0));
        final InverseCumulativePoisson inverse = new InverseCumulativePoisson();
        for (final double p : new double[] { -0.1, 1.1, Double.NaN }) {
            refused("only defined on the interval [0,1]", () -> inverse.op(p));
        }
    }

    @Test
    public void testInverseCumulativeStudent() {
        final InverseCumulativeStudent inverseCauchy = new InverseCumulativeStudent(1);
        final InverseCumulativeStudent inverseStudent2 = new InverseCumulativeStudent(2);
        for (final double p : new double[] { 1.0e-12, 1.0e-9, 1.0e-6, 1.0e-4, 0.001, 0.01, 0.10, 0.25, 0.50, 0.75, 0.90,
                0.99, 0.999, 1.0 - 1.0e-4, 1.0 - 1.0e-6, 1.0 - 1.0e-9, 1.0 - 1.0e-12 }) {
            final double cauchy = p < 0.5 ? -1.0 / Math.tan(Math.PI * p)
                    : p > 0.5 ? 1.0 / Math.tan(Math.PI * (1.0 - p)) : 0.0;
            assertTight("p " + p, cauchy, inverseCauchy.op(p), 1.0e-10 * Math.max(1.0, Math.abs(cauchy)));
            final double student2 = (2.0 * p - 1.0) / Math.sqrt(2.0 * p * (1.0 - p));
            assertTight("p " + p, student2, inverseStudent2.op(p), 1.0e-12 * Math.max(1.0, Math.abs(student2)));
        }

        final InverseCumulativeStudent inverse = new InverseCumulativeStudent(4);
        assertEquals(Constants.QL_MIN_REAL, inverse.op(0.0), 0.0);
        assertEquals(Constants.QL_MAX_REAL, inverse.op(1.0), 0.0);
        refused(() -> inverse.op(-0.1));
        refused(() -> inverse.op(1.1));

        for (final int n : new int[] { 3, 4, 5, 10, 30, 100 }) {
            final InverseCumulativeStudent inv = new InverseCumulativeStudent(n);
            final CumulativeStudentDistribution cdf = new CumulativeStudentDistribution(n);
            double previous = Constants.QL_MIN_REAL;
            for (final double p : new double[] { 1.0e-10, 1.0e-8, 1.0e-6, 1.0e-4, 0.001, 0.01, 0.10, 0.25, 0.50, 0.75,
                    0.90, 0.99, 0.999, 1.0 - 1.0e-4, 1.0 - 1.0e-6, 1.0 - 1.0e-8, 1.0 - 1.0e-10 }) {
                final double x = inv.op(p);
                assertTrue("n " + n + ", p " + p, x > previous);
                previous = x;
                assertEquals("n " + n + ", p " + p, p, cdf.op(x), 1.0e-8);
            }
            for (final double p : new double[] { 1.0e-8, 1.0e-6, 1.0e-4, 0.001, 0.01, 0.10, 0.25 }) {
                final double lower = inv.op(p);
                final double upper = inv.op(1.0 - p);
                assertEquals("n " + n + ", p " + p, 0.0, lower + upper,
                        1.0e-8 * Math.max(1.0, Math.max(Math.abs(lower), Math.abs(upper))));
            }
        }
    }

    @Test
    public void testStudentDistribution() {
        final StudentDistribution cauchy = new StudentDistribution(1);
        close(cauchy.op(0.0), 1.0 / Math.PI, 1.0e-10);
        close(cauchy.op(1.0), 0.5 / Math.PI, 1.0e-10);
        final StudentDistribution student = new StudentDistribution(5);
        close(student.op(-1.0), student.op(1.0), 1.0e-12);
        final CumulativeStudentDistribution cumulative = new CumulativeStudentDistribution(5);
        close(cumulative.op(0.0), 0.5, 1.0e-12);
        close(cumulative.op(-1.0), 1.0 - cumulative.op(1.0), 1.0e-12);
        refused("invalid parameter for t-distribution", () -> new StudentDistribution(0));
        refused("invalid parameter for t-distribution", () -> new CumulativeStudentDistribution(0));
    }

    @Test
    public void testBivariateCumulativeStudentInvalidParameters() {
        refused("degrees of freedom must be positive", () -> new BivariateCumulativeStudentDistribution(0, 0.0));
        for (final double rho : new double[] { -1.1, 1.1, Double.NaN, INFINITY, -INFINITY }) {
            refused("rho must be in [-1, 1]", () -> new BivariateCumulativeStudentDistribution(1, rho));
        }
    }

    @Test
    public void testBivariateCumulativeStudentBoundaryContinuity() {
        final int n = 5;
        final CumulativeStudentDistribution univariate = new CumulativeStudentDistribution(n);
        final BivariateCumulativeStudentDistribution positive = new BivariateCumulativeStudentDistribution(n, 1.0);
        final BivariateCumulativeStudentDistribution negative = new BivariateCumulativeStudentDistribution(n, -1.0);
        final BivariateCumulativeStudentDistribution symmetric = new BivariateCumulativeStudentDistribution(n, 0.5);
        final double[] points = { -2.0, -0.25, 0.0, 1.5 };
        final double tolerance = 1.0e-10;
        for (final double x : points) {
            for (final double y : points) {
                assertTight(univariate.op(Math.min(x, y)), positive.op(x, y), tolerance);
                assertTight(x < -y ? 0.0 : univariate.op(x) - univariate.op(-y), negative.op(x, y), tolerance);
            }
        }
        assertTight(symmetric.op(-1.25, 0.75), symmetric.op(0.75, -1.25), tolerance);
        final double epsilon = 1.0e-7;
        assertEquals(positive.op(1.0, 1.0 - epsilon), positive.op(1.0, 1.0 + epsilon), 1.0e-6);
        assertEquals(negative.op(1.0, -1.0 + 2.0 * epsilon), negative.op(1.0, -1.0 + epsilon), 1.0e-6);
        assertEquals(negative.op(1.0, -1.0 - 2.0 * epsilon), negative.op(1.0, -1.0 - epsilon), 1.0e-6);
    }

    @Test
    public void testCumulativeNormalTail() {
        final ErrorFunction erf = new ErrorFunction();
        for (final double x : new double[] { 6.0, 6.5, 7.0, 10.0, 28.0, 100.0 }) {
            assertEquals(1.0, erf.op(x), 0.0);
            assertEquals(-1.0, erf.op(-x), 0.0);
        }
        final CumulativeNormalDistribution cum = new CumulativeNormalDistribution();
        for (final double z : new double[] { 8.5, 9.0, 10.0, 20.0, 40.0 }) {
            assertEquals(1.0, cum.op(z), 0.0);
        }
        increases(erf::op, 5.5, 1000);
        increases(cum, 7.0, 3000);
    }

    private static void increases(final Ops.DoubleOp f, final double from, final int steps) {
        double previous = f.op(from);
        for (int i = 1; i <= steps; ++i) {
            final double x = from + i * 0.001;
            final double y = f.op(x);
            assertTrue("at " + x, y >= previous && y <= 1.0);
            previous = y;
        }
    }

    @Test
    public void testCumulativeChiSquareDistribution() {
        final CumulativeChiSquareDistribution chiSquare = new CumulativeChiSquareDistribution(2.0);
        assertEquals(0.0, chiSquare.op(-1.0), 0.0);
        assertEquals(0.0, chiSquare.op(0.0), 0.0);
        close(chiSquare.op(2.0), 1.0 - Math.exp(-1.0), 1.0e-5);
        final NonCentralCumulativeChiSquareDistribution nonCentral = new NonCentralCumulativeChiSquareDistribution(4.0, 1.0);
        assertEquals(0.0, nonCentral.op(0.0), 0.0);
        assertEquals(0.0, nonCentral.op(-1.0), 0.0);
    }
}
