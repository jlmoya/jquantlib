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

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.CumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareSankaranApprox;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The chi-square classes over degrees of freedom, non-centrality and argument. Expected values:
 * {@code migration-harness/cpp/probes/math/distributions/chi_square_family_probe.cpp}.
 */
public class ChiSquareFamilyTest {

    private final CppComparison comparison = new CppComparison();

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/distributions/chi_square_family");
        for ( final String name : reference.caseNames() ) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final double df = in.getDouble("df");
            final double ncp = in.getDouble("ncp");
            final double[] x = CppComparison.numbers(in.getJSONArray("arguments"));
            compare(name + ": cdf", new NonCentralCumulativeChiSquareDistribution(df, ncp), x,
                    cpp.getJSONArray("cdf"));
            if ( !cpp.has("central") ) {
                continue;
            }
            compare(name + ": central", new CumulativeChiSquareDistribution(df), x, cpp.getJSONArray("central"));
            compare(name + ": sankaran", new NonCentralCumulativeChiSquareSankaranApprox(df, ncp), x,
                    cpp.getJSONArray("sankaran"));
            final double[] p = CppComparison.numbers(in.getJSONArray("probabilities"));
            compare(name + ": inverse", new InverseNonCentralCumulativeChiSquareDistribution(df, ncp), p,
                    cpp.getJSONArray("inverse"));
            compare(name + ": accurate inverse",
                    new InverseNonCentralCumulativeChiSquareDistribution(df, ncp, 100, 1.0e-13), p,
                    cpp.getJSONArray("accurate_inverse"));
        }
        comparison.verify();
    }

    private void compare(final String name, final Ops.DoubleOp f, final double[] arguments, final JSONArray cpp) {
        for ( int i = 0; i < arguments.length; ++i ) {
            final String what = name + " at " + arguments[i];
            double value = Double.NaN;
            boolean found = true;
            try {
                value = f.op(arguments[i]);
            } catch ( final LibraryException | ArithmeticException e ) {
                found = false;
            }
            // an object holds the message of an error; the solvers of the port word it differently
            comparison.same(what + ": found", found, !(cpp.get(i) instanceof JSONObject));
            if ( found && !(cpp.get(i) instanceof JSONObject) ) {
                comparison.tight(what, value, CppComparison.number(cpp.get(i)));
            }
        }
    }
}
