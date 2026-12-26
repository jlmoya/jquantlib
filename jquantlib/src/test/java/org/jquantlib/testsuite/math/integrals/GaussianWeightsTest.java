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
package org.jquantlib.testsuite.math.integrals;

import java.util.Map;

import org.jquantlib.math.integrals.GaussHermitePolynomial;
import org.jquantlib.math.integrals.GaussHyperbolicPolynomial;
import org.jquantlib.math.integrals.GaussJacobiPolynomial;
import org.jquantlib.math.integrals.GaussLaguerrePolynomial;
import org.jquantlib.math.integrals.GaussLegendrePolynomial;
import org.jquantlib.math.integrals.GaussianOrthogonalPolynomial;
import org.jquantlib.math.integrals.GaussianQuadrature;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Gauss quadratures of high orders, where the weight function underflows. Reference:
 * {@code cpp/probes/math/integrals/gaussian_weights_probe.cpp}.
 */
public class GaussianWeightsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/integrals/gaussian_weights");
    private static final Map<String, GaussianOrthogonalPolynomial> POLYNOMIALS = Map.of(
            "laguerre", new GaussLaguerrePolynomial(),
            "laguerre with power", new GaussLaguerrePolynomial(0.7),
            "hermite", new GaussHermitePolynomial(),
            "hermite with power", new GaussHermitePolynomial(0.3),
            "hyperbolic", new GaussHyperbolicPolynomial(),
            "legendre", new GaussLegendrePolynomial(),
            "jacobi", new GaussJacobiPolynomial(0.4, -0.3));

    private final ReferenceCheck check = new ReferenceCheck();

    /** The part of the name before the order, or before "logarithm". */
    private static GaussianOrthogonalPolynomial polynomial(final String name) {
        return POLYNOMIALS.get(name.substring(0, name.lastIndexOf(' ')));
    }

    @Test
    public void nodesAndWeights() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            if (cpp.has("nodes")) {
                final int order = REFERENCE.getCase(name).inputs().getInt("order");
                final GaussianQuadrature quadrature = new GaussianQuadrature(order, polynomial(name));
                for (final Object o : cpp.getJSONArray("nodes")) {
                    final JSONArray node = (JSONArray) o;
                    final int i = node.getInt(0);
                    final double weight = node.getDouble(2);
                    check.value(name + " node " + i, node.get(1), () -> quadrature.x(i));
                    check.value(name + " weight " + i, weight, () -> quadrature.weight(i));
                }
                check.same(name + " zeros", cpp.get("zeros"), () -> {
                    int zeros = 0;
                    for (int i = 0; i < order; i++) {
                        zeros += quadrature.weight(i) == 0.0 ? 1 : 0;
                    }
                    return zeros;
                });
                check.value(name + " integral", cpp.get("integral"), () -> quadrature.op(u -> Math.exp(-u * u)));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void logarithmOfTheWeightFunction() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            if (cpp.has("log_w")) {
                for (final Object o : cpp.getJSONArray("log_w")) {
                    final double x = ((JSONArray) o).getDouble(0);
                    check.value(name + " at " + x, ((JSONArray) o).get(1), () -> polynomial(name).logW(x));
                }
            }
        }
        check.assertNoDifference();
    }
}
