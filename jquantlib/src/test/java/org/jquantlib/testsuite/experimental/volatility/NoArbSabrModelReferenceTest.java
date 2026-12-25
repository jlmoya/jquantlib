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
package org.jquantlib.testsuite.experimental.volatility;

import org.jquantlib.experimental.volatility.NoArbSabrModel;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The no-arbitrage SABR model, also for a beta close to one. Expected values:
 * {@code migration-harness/cpp/probes/python/experimental_noarbsabrmodel.cpp}.
 */
public class NoArbSabrModelReferenceTest {

    @Test
    public void forwardPricesAndDensity() {
        final CppComparison comparison = new CppComparison();
        final JSONArray cases =
                (JSONArray) ReferenceReader.load("python/experimental_noarbsabrmodel").getCase("cases").expectedRaw();
        for (final Object o : cases) {
            final JSONObject c = (JSONObject) o;
            final NoArbSabrModel model = new NoArbSabrModel(c.getDouble("t"), c.getDouble("forward"),
                    c.getDouble("alpha"), c.getDouble("beta"), c.getDouble("nu"), c.getDouble("rho"));
            final String name = "beta " + c.getDouble("beta") + ": ";
            comparison.tight(name + "absorption", model.absorptionProbability(), c.getDouble("absorption"));
            comparison.tight(name + "numerical forward", model.numericalForward(), c.getDouble("numerical_forward"));
            for (final Object row : c.getJSONArray("values")) {
                final double[] v = CppComparison.numbers((JSONArray) row);
                comparison.tight(name + "price at " + v[0], model.optionPrice(v[0]), v[1]);
                comparison.tight(name + "digital at " + v[0], model.digitalOptionPrice(v[0]), v[2]);
                comparison.tight(name + "density at " + v[0], model.density(v[0]), v[3]);
            }
        }
        comparison.verify();
    }
}
