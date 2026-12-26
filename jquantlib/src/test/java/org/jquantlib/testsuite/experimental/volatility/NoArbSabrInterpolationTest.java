/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.volatility;

import org.jquantlib.experimental.volatility.NoArbSabrInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.volatilities.Sabr;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** {@link NoArbSabrInterpolation} finds the parameters of a smile that was made with the SABR formula. */
public class NoArbSabrInterpolationTest {

    @Test
    public void testCalibrationRecoversInputs() {
        // True SABR params (within Doust admissible bounds)
        final double trueAlpha = 0.05;
        final double trueBeta  = 0.5;
        final double trueNu    = 0.30;
        final double trueRho   = -0.30;

        final double forward   = 0.05;
        final double t         = 1.0;

        // Synthetic strike grid
        final double[] strikes = {0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08};
        final double[] vols    = new double[strikes.length];
        final Sabr sabr = new Sabr();
        for (int i = 0; i < strikes.length; ++i) {
            vols[i] = sabr.unsafeSabrVolatility(strikes[i], forward, t,
                    trueAlpha, trueBeta, trueNu, trueRho);
        }

        // Calibrate (all 4 free)
        final NoArbSabrInterpolation interp = new NoArbSabrInterpolation(
                new Array(strikes), new Array(vols), t, forward,
                trueAlpha, trueBeta, trueNu, trueRho,
                false, false, false, false,
                true, null, null);
        interp.update();

        // C++ fits the no-arbitrage model to Hagan quotes with RMS error 4.358e-5.
        assertTrue("No-arbitrage fit", interp.rmsError() < 4.36e-5);
        final double[] cpp = {0.34561500220221875, 0.28756329782437245, 0.24982943758272153,
                0.2246239191122649, 0.20852109217586784, 0.19918126627950128, 0.19453506348863603};
        for (int i = 0; i < strikes.length; ++i) {
            final double computed = interp.op(strikes[i]);
            // A one-ulp quote move changes the C++ fit at 0.08 by 9.8e-13.
            final double tolerance = strikes[i] == 0.08 ? 1e-12 : 1e-14 + 1e-12 * cpp[i];
            assertEquals("C++ fit at strike " + strikes[i], cpp[i], computed, tolerance);
            // The largest C++ calibration residual is 0.0004274101 at the lowest strike.
            assertEquals("vol at strike " + strikes[i],
                    vols[i], computed, 4.275e-4);
        }
    }
}
