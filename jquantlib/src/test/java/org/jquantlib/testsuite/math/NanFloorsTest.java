/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;

import org.jquantlib.experimental.volatility.SviSmileSection;
import org.jquantlib.pricingengines.vanilla.FordeHestonExpansion;
import org.jquantlib.pricingengines.vanilla.HestonExpansion;
import org.jquantlib.pricingengines.vanilla.LPP2HestonExpansion;
import org.jquantlib.pricingengines.vanilla.LPP3HestonExpansion;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * {@code std::max(floor, x)} of C++ gives the floor when x is not a number, unlike {@link Math#max}. Reference:
 * {@code migration-harness/cpp/probes/math/nan_floors_probe.cpp}.
 */
public class NanFloorsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/nan_floors");
    private static final double KAPPA = 1.5, THETA = 0.04, SIGMA = 0.3, V0 = 0.05, RHO = -0.4, TERM = 1.0;

    private static double cpp(final String name) {
        return ((Number) REFERENCE.getCase(name).expectedRaw()).doubleValue();
    }

    @Test
    public void testSvi() {
        final SviSmileSection svi = new SviSmileSection(1.0, 100.0, new double[] {0.04, 0.1, 0.1, -0.3, 0.0});
        assertEquals(cpp("svi"), svi.volatility(Double.NaN), 0.0);
    }

    private static void check(final String name, final HestonExpansion expansion) {
        assertEquals(cpp(name), expansion.impliedVolatility(Double.NaN, 100.0), 0.0);
    }

    @Test
    public void testHestonExpansions() {
        check("lpp2", new LPP2HestonExpansion(KAPPA, THETA, SIGMA, V0, RHO, TERM));
        check("lpp3", new LPP3HestonExpansion(KAPPA, THETA, SIGMA, V0, RHO, TERM));
        check("forde", new FordeHestonExpansion(KAPPA, THETA, SIGMA, V0, RHO, TERM));
    }
}
