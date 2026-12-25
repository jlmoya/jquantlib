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

package org.jquantlib.testsuite.math.statistics;

import static org.junit.Assert.assertEquals;

import org.jquantlib.QL;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.statistics.IncrementalStatistics;
import org.junit.Test;

/**
 * Java port of {@code test-suite/stats.cpp::testIncrementalStatistics}: 500000 weighted uniform samples against cached
 * values, then samples around 1e8 with a deviation of 0.1, where a variance from raw moments loses all its digits.
 */
public class IncrementalStatisticsTest {

    public IncrementalStatisticsTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testIncrementalStatistics() {
        QL.info("Testing incremental statistics...");

        // Reference C++ test-suite/stats.cpp:324
        final MersenneTwisterUniformRng mt = new MersenneTwisterUniformRng(42);
        final IncrementalStatistics stat = new IncrementalStatistics();

        for (int i = 0; i < 500000; ++i) {
            final double x = 2.0 * (mt.next().value() - 0.5) * 1234.0;
            final double w = mt.next().value();
            stat.add(x, w);
        }

        final double tightRel = 1.0e-12;
        final double tightAbs = 1.0e-14;
        assertEquals(500000, stat.samples());
        assertClose("weightSum",         2.5003623600676749e+05, stat.weightSum(),         tightRel, tightAbs);
        assertClose("mean",              4.9122325964293845e-01, stat.mean(),              tightRel, tightAbs);
        assertClose("variance",          5.0706503959683329e+05, stat.variance(),          tightRel, tightAbs);
        assertClose("standardDeviation", 7.1208499464378076e+02, stat.standardDeviation(), tightRel, tightAbs);
        assertClose("errorEstimate",     1.0070402569876076e+00, stat.errorEstimate(),     tightRel, tightAbs);
        assertClose("skewness",         -1.7360169326720038e-03, stat.skewness(),          tightRel, tightAbs);
        assertClose("kurtosis",         -1.1990742562085395e+00, stat.kurtosis(),          tightRel, tightAbs);
        assertClose("min",              -1.2339945045639761e+03, stat.min(),               tightRel, tightAbs);
        assertClose("max",               1.2339958308008499e+03, stat.max(),               tightRel, tightAbs);
        assertClose("downsideVariance",  5.0786776146975247e+05, stat.downsideVariance(),  tightRel, tightAbs);
        assertClose("downsideDeviation", 7.1264841364431061e+02, stat.downsideDeviation(), tightRel, tightAbs);

        final InverseCumulativeNormal icn = new InverseCumulativeNormal();
        final IncrementalStatistics stat2 = new IncrementalStatistics();
        for (int i = 0; i < 500000; ++i) {
            final double x = icn.op(mt.next().value()) * 1e-1 + 1e8;
            stat2.add(x, 1.0);
        }
        final double tol = 1.0e-5;
        assertEquals("stat2.variance close to 1e-2", 1.0e-2, stat2.variance(), tol);
    }

    private static void assertClose(final String name, final double expected, final double actual,
                                    final double relTol, final double absTol) {
        final double diff = Math.abs(expected - actual);
        final double tol = Math.max(absTol, relTol * Math.abs(expected));
        if (diff > tol) {
            throw new AssertionError(name + ": expected=" + expected + " actual=" + actual
                    + " diff=" + diff + " tol=" + tol);
        }
    }
}
