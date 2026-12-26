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

package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.jquantlib.QL;
import org.jquantlib.math.randomnumbers.Xoshiro256StarStarUniformRng;
import org.jquantlib.math.randomnumbers.ZigguratGaussianRng;
import org.jquantlib.math.statistics.IncrementalStatistics;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Java port of QuantLib v1.44.1 test-suite/zigguratgaussian.cpp, and the draws of
 * {@code cpp/probes/math/randomnumbers/ziggurat_gaussian_probe.cpp}.
 *
 * <p>Statistical sanity check on
 * {@code ZigguratGaussianRng<Xoshiro256StarStarUniformRng>::nextReal()}: with
 * seed 42 and 10<sup>7</sup> draws, the sample {mean, variance, skewness,
 * kurtosis} should be close to {0, 1, 0, 0}. Tolerances match C++ exactly
 * (0.001 mean, 0.005 variance, 0.001 skewness, 0.03 kurtosis).
 */
public class ZigguratGaussianTest {

    public ZigguratGaussianTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testStatisticsOfNextReal() {
        QL.info("Testing ZigguratGaussianRng<Xoshiro256StarStarUniformRng>::nextReal() for "
                + "mean, variance, skewness and kurtosis...");

        final long seed = 42L;
        final Xoshiro256StarStarUniformRng uniform = new Xoshiro256StarStarUniformRng(seed);
        final ZigguratGaussianRng random = new ZigguratGaussianRng(uniform);

        final IncrementalStatistics randoms = new IncrementalStatistics();
        final int iterations = 10_000_000;
        for (int j = 0; j < iterations; ++j) {
            randoms.add(random.next().value());
        }

        final double mean = randoms.mean();
        final double variance = randoms.variance();
        final double skewness = randoms.skewness();
        final double kurtosis = randoms.kurtosis();

        if (Math.abs(mean) > 0.001) {
            fail("Mean " + mean + " for seed " + seed + " is not close to 0.");
        }
        if (Math.abs(1.0 - variance) > 0.005) {
            fail("Variance " + variance + " for seed " + seed + " is not close to 1.");
        }
        if (Math.abs(skewness) > 0.001) {
            fail("Skewness " + skewness + " for seed " + seed + " is not close to 0.");
        }
        if (Math.abs(kurtosis) > 0.03) {
            fail("Kurtosis " + kurtosis + " for seed " + seed + " is not close to 0.");
        }
    }

    /** A generator that returns the given numbers one after the other. */
    private static final class ScriptedRng extends Xoshiro256StarStarUniformRng {
        private final long[] ints;
        private final double[] reals;
        private int intPos = 0;
        private int realPos = 0;

        ScriptedRng(final long[] ints, final double[] reals) {
            super(1L);
            this.ints = ints;
            this.reals = reals;
        }

        @Override
        public long nextInt64() {
            return ints[intPos++];
        }

        @Override
        public double nextReal() {
            return reals[realPos++];
        }
    }

    /** The 64 bits from which the generator takes this layer and this u. */
    private static long drawFor(final int layer, final double u) {
        assertTrue(layer >= 0 && layer <= 0xFF);
        assertTrue(u >= -1.0 && u < 1.0);
        final long bucket = Math.round((u + 1.0) / 2.0 * (1L << 53) - 0.5);
        assertTrue(bucket < (1L << 53));
        return (bucket << 11) | layer;
    }

    /**
     * Layer 1 runs from 3.654 down to 3.449; 3.5 misses the rectangle, and the height drawn with 0.5 is 0.00193, below
     * the density 0.00219. The second draw, 0.1035 of layer 200, is used only if the first is rejected.
     */
    @Test
    public void testWedgeDrawIsAccepted() {
        final double normX1 = 3.654152885361008796;
        final double wedgeX = 3.5;
        final ZigguratGaussianRng random = new ZigguratGaussianRng(new ScriptedRng(
                new long[] { drawFor(1, wedgeX / normX1), drawFor(200, 0.1) }, new double[] { 0.5 }));
        assertEquals(wedgeX, random.next().value(), 1.0e-12);
    }

    @Test
    public void drawsOfCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/randomnumbers/ziggurat_gaussian");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final ZigguratGaussianRng rng = new ZigguratGaussianRng(
                    new Xoshiro256StarStarUniformRng(reference.getCase(name).inputs().getLong("seed")));
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final JSONArray draws = cpp.getJSONArray("draws");
            for (int i = 0; i < draws.length(); i++) {
                check.value(name + " draw " + i, draws.get(i), 0.0, rng::nextReal);
            }
            final JSONArray later = cpp.getJSONArray("every 10001st");
            for (int i = 0; i < later.length(); i++) {
                for (int j = 0; j < 10000; j++) {
                    rng.nextReal();
                }
                check.value(name + " later draw " + i, later.get(i), 0.0, rng::nextReal);
            }
            check.value(name + " weight", cpp.get("weight"), 0.0, () -> rng.next().weight());
        }
        check.assertNoDifference();
    }
}
