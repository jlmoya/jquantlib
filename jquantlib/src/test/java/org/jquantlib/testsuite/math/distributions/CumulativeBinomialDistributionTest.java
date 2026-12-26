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

import org.jquantlib.QL;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.jquantlib.math.distributions.CumulativeBinomialDistribution;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * @author Dominik Holenstein
 */

public class CumulativeBinomialDistributionTest {

    public CumulativeBinomialDistributionTest() {
        QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
    }

    /**
     * Against C++ and not against the exact sums: its incomplete beta function is up to 2.3e-12 away from them.
     */
    @Test
    public void testCumulativeBinomialDistribution() {
        final ReferenceReader reader = ReferenceReader.load("math/distributions/cumulative_binomial");
        final CppComparison comparison = new CppComparison();
        for (final String name : reader.caseNames()) {
            final JSONObject inputs = reader.getCase(name).inputs();
            final double p = inputs.getDouble("p");
            final int n = inputs.getInt("n");
            final JSONObject cpp = (JSONObject) reader.getCase(name).expectedRaw();
            final JSONArray probabilities = cpp.getJSONArray("probabilities");
            final JSONArray cumulative = cpp.getJSONArray("cumulative");
            final BinomialDistribution binomial = new BinomialDistribution(p, n);
            final CumulativeBinomialDistribution sum = new CumulativeBinomialDistribution(p, n);
            for (int k = 0; k < cumulative.length(); k++) {
                comparison.tight(name + ": exactly " + k, binomial.op(k), probabilities.getDouble(k));
                comparison.tight(name + ": at most " + k, sum.op(k), cumulative.getDouble(k));
            }
        }
        comparison.verify();
    }
}
