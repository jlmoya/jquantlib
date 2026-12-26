/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.volatility;

import org.jquantlib.experimental.volatility.NoArbSabrModel;
import org.jquantlib.experimental.volatility.NoArbSabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.termstructures.volatilities.Sabr;
import org.junit.Test;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The constructors of {@link ZabrModel} and {@link NoArbSabrModel} check their arguments, and the volatility of a
 * {@link NoArbSabrSmileSection} at the money is close to that of the SABR formula.
 */
public class ZabrAndNoArbSabrSmokeTest {

    private static final double TOL = 1e-12;

    @Test
    public void testZabrModelConstructor() {
        final ZabrModel m = new ZabrModel(1.0, 100.0, 0.10, 0.5, 0.40, -0.20, 0.5);
        assertEquals(1.0, m.expiryTime(), 0.0);
        assertEquals(100.0, m.forward(), 0.0);
        assertEquals(0.10, m.alpha(), 0.0);
        assertEquals(0.5, m.beta(), 0.0);
        // nu_ stored is the C++ transformation: nu * alpha^(1-gamma)
        assertTight(0.40 * Math.pow(0.10, 0.5), m.nu(), TOL);
        assertEquals(-0.20, m.rho(), 0.0);
        assertEquals(0.5, m.gamma(), 0.0);
    }

    @Test(expected = Exception.class)
    public void testZabrModelRejectsNegativeGamma() {
        new ZabrModel(1.0, 100.0, 0.10, 0.5, 0.40, -0.20, -0.1);
    }

    @Test
    public void testNoArbSabrModelConstructor() {
        // forward=0.05, beta=0.5, alpha picked so sigmaI is in (0.05, 1.0)
        // sigmaI = alpha * forward^(beta-1) = alpha * 0.05^(-0.5) ≈ alpha * 4.472
        // pick alpha = 0.05  ⇒ sigmaI ≈ 0.224 ∈ [0.05, 1.0] OK
        final NoArbSabrModel m = new NoArbSabrModel(1.0, 0.05, 0.05, 0.5, 0.30, -0.30);
        assertEquals(1.0, m.expiryTime(), 0.0);
        assertEquals(0.05, m.forward(), 0.0);
        assertEquals(0.05, m.alpha(), 0.0);
    }

    @Test(expected = Exception.class)
    public void testNoArbSabrModelRejectsBetaOutOfBounds() {
        new NoArbSabrModel(1.0, 0.05, 0.05, 0.999, 0.30, -0.30);
    }

    @Test
    public void testNoArbSabrSmileSectionAtmAgreesWithHagan() {
        // alpha, beta, nu, rho selected so unsafeSabrVolatility succeeds.

        final double[] params = {0.05, 0.5, 0.30, -0.30};
        final NoArbSabrSmileSection s = new NoArbSabrSmileSection(1.0, 0.05, params);

        final double vol = s.volatility(0.05);

        final double hagan = new Sabr().unsafeSabrVolatility(
                0.05, 0.05, 1.0, params[0], params[1], params[2], params[3]);

        assertEquals("C++ no-arbitrage ATM", 0.22487479845263542, vol, 2.3e-13);
        // The no-arbitrage correction at the money in C++ is 0.00026338973.
        assertEquals("NoArbSabr ATM vol should be close to Hagan SABR formula",
                hagan, vol, 2.634e-4);
        assertTrue("Volatility should be positive", vol > 0.0);
    }
}
