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

/*
 Copyright (C) 2014 Peter Caspers
 Copyright (C) 2026 Aaditya Panikath

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/
package org.jquantlib.testsuite.experimental.volatility;

import static org.junit.Assert.assertEquals;

import org.jquantlib.QL;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.instruments.Option;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.junit.Test;

/** Java port of {@code test-suite/zabr.cpp}. */
public class ZabrTest {

    public ZabrTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testConsistency() {
        final double tol = 1.0e-4;

        final double tau = 5.0;
        final double forward = 0.03;
        final double[] parameters = {0.08, 0.70, 0.20, -0.30, 1.0};

        final SabrSmileSection sabr = new SabrSmileSection(tau, forward, new double[] {0.08, 0.70, 0.20, -0.30});
        final ZabrSmileSection[] zabr = {
                new ZabrSmileSection(tau, forward, parameters, Evaluation.ShortMaturityLognormal),
                new ZabrSmileSection(tau, forward, parameters, Evaluation.ShortMaturityNormal),
                new ZabrSmileSection(tau, forward, parameters, Evaluation.LocalVolatility),
                // fewer intermediate points than recommended, as in C++, to speed up the test
                new ZabrSmileSection(tau, forward, parameters, Evaluation.FullFd, new double[0], 2)
        };

        for (double k = 0.0001; k <= 0.70; k += 0.0001) {
            final double expected = sabr.optionPrice(k, Option.Type.Call);
            for (final ZabrSmileSection section : zabr) {
                assertEquals(section.evaluation() + " at " + k, expected,
                        section.optionPrice(k, Option.Type.Call), tol);
            }
        }
    }
}
