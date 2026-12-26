/*
 Copyright (C) 2008 Dominik Holenstein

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

import org.jquantlib.QL;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.junit.Test;

/**
 * @author Dominik Holenstein
 **/

public class BinomialDistributionTest {

    /** The numbers of ways to choose 0 to 16 out of 16; their sum is 2^16. */
    private static final int[] COEFFICIENTS = { 1, 16, 120, 560, 1820, 4368, 8008, 11440, 12870, 11440, 8008, 4368, 1820, 560,
            120, 16, 1 };

    public BinomialDistributionTest() {
        QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
    }

    @Test
    public void testBinomialDistribution() {
        final int n = 16;
        final BinomialDistribution binomial = new BinomialDistribution(0.5, n);
        for (int i = 0; i <= n; i++) {
            final double expected = COEFFICIENTS[i] / 65536.0;
            assertEquals(i + " successes", expected, binomial.op(i), 1.0e-12 * expected);
        }
        assertEquals(n + 1 + " successes", 0.0, binomial.op(n + 1), 0.0);
    }
}
