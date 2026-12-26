/*
 Copyright (C) 2007 Richard Gomes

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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.function.DoubleUnaryOperator;

import org.jquantlib.QL;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.junit.Test;

/**
 * {@link #testNormal()} is a case of C++'s {@code test-suite/distributions.cpp}.
 *
 * @author Richard Gomes
 */
public class NormalDistributionTest {

	public NormalDistributionTest() {
		QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
	}

	private static final double AVERAGE = 1.0;
	private static final double SIGMA = 2.0;

	private static double gaussian(final double x) {
		final double normFact = SIGMA * Math.sqrt(2 * Math.PI);
		final double dx = x - AVERAGE;
		return Math.exp(-dx * dx / (2.0 * SIGMA * SIGMA)) / normFact;
	}

	private static double gaussianDerivative(final double x) {
		final double normFact = SIGMA * SIGMA * SIGMA * Math.sqrt(2 * Math.PI);
		final double dx = x - AVERAGE;
		return -dx * Math.exp(-dx * dx / (2.0 * SIGMA * SIGMA)) / normFact;
	}

	@Test
	public void testNormal() {
		assertEquals(0.0, new InverseCumulativeNormal().op(0.5), 0.0);

		final NormalDistribution normal = new NormalDistribution(AVERAGE, SIGMA);
		final CumulativeNormalDistribution cum = new CumulativeNormalDistribution(AVERAGE, SIGMA);
		final InverseCumulativeNormal invCum = new InverseCumulativeNormal(AVERAGE, SIGMA);
		final MaddockInverseCumulativeNormal mInvCum = new MaddockInverseCumulativeNormal(AVERAGE, SIGMA);

		checkNorm("normal minus Gaussian", x -> gaussian(x) - normal.op(x), 1.0e-16);
		checkNorm("invCum . cum minus identity", x -> x - invCum.op(cum.op(x)), 1.0e-7);
		checkNorm("Maddock invCum . cum minus identity", x -> x - mInvCum.op(cum.op(x)), 1.0e-7);
		checkNorm("cum.derivative minus Gaussian", x -> gaussian(x) - cum.derivative(x), 1.0e-16);
		checkNorm("normal.derivative minus derivative of the Gaussian",
				x -> gaussianDerivative(x) - normal.derivative(x), 1.0e-16);
	}

	/** The square root of the integral of the squared difference over six standard deviations on both sides. */
	private static void checkNorm(final String what, final DoubleUnaryOperator difference, final double tolerance) {
		final int n = 100001;
		final double xMin = AVERAGE - 6 * SIGMA;
		final double xMax = AVERAGE + 6 * SIGMA;
		final double h = (xMax - xMin) / (n - 1);
		double sum = 0.0;
		for (int i = 0; i < n; i++) {
			final double d = difference.applyAsDouble(xMin + h * i);
			sum += (i == 0 || i == n - 1 ? 0.5 : 1.0) * d * d;
		}
		final double norm = Math.sqrt(h * sum);
		assertTrue("norm of " + what + ": " + norm, norm <= tolerance);
	}

	@Test
	public void testNormalDistribution() {

		// good values from Abram, Stegun
		// QuantLib v1.44.1 values at the published input points.
		final double[][] testvalues = {	{0.0, 0.398942280401433},
									{1.0, 0.241970724519143},
									{2.0, 0.053990966513188},
									{3.0, 0.004431848411938},
									{4.0,0.00013383022576488537},
									{5.0,1.4867195147342977e-06}};


		final NormalDistribution normal = new NormalDistribution();

		for (final double[] testvalue : testvalues) {
			final double z = testvalue[0];
			final double expected = testvalue[1];
			final double computed = normal.op(z);
			final double tolerance = (Math.abs(z)<3.01) ? 1.0e-15: 1.0e-14;

			assertEquals(expected, computed, tolerance);
			assertEquals(expected, normal.op(-z), tolerance);
		}
	}
}
