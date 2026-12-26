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
package org.jquantlib.testsuite.math.matrixutilities;

import org.jquantlib.math.matrixutilities.CholeskyDecomposition;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * The flexible Cholesky decomposition of matrices with small pivots. Reference:
 * {@code cpp/probes/math/matrixutilities/cholesky_small_pivots_probe.cpp}.
 */
public class CholeskySmallPivotsTest {

    @Test
    public void factors() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final Object o : (JSONArray) ReferenceReader.load("math/matrixutilities/cholesky_small_pivots").getCase("factors")
                .expectedRaw()) {
            final JSONArray row = (JSONArray) o;
            final double b = row.getDouble(1);
            final Matrix m = new Matrix(new double[][] { { row.getDouble(0), b }, { b, row.getDouble(2) } });
            check.values("matrix " + m, new JSONArray(row.toList().subList(3, 6)), 0.0, () -> {
                final Matrix l = CholeskyDecomposition.CholeskyDecomposition(m, true);
                return new double[] { l.get(0, 0), l.get(1, 0), l.get(1, 1) };
            });
        }
        check.assertNoDifference();
    }
}
