/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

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

package org.jquantlib.testsuite.math.interpolations;

import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Single and repeated SABR fits using the Halton restart loop in xabrinterpolation.hpp. */
public class XABRInterpolationImplTest {

    @Test
    public void singleIterDeterministic_matchesCpp() {
        final ReferenceReader reader =
                ReferenceReader.load("math/interpolations/xabr_restart_loop");
        final Case c = reader.getCase("single_iter_deterministic");
        final JSONObject in = c.inputs();
        final JSONObject exp = (JSONObject) c.expectedRaw();

        final SABRInterpolation sabr = build(in);
        sabr.update();

        assertFit("alpha", sabr.alpha(), exp.getDouble("alpha"));
        assertFit("beta",  sabr.beta(),  exp.getDouble("beta"));
        assertFit("nu",    sabr.nu(),    exp.getDouble("nu"));
        assertFit("rho",   sabr.rho(),   exp.getDouble("rho"));
        assertTightFit("error", sabr.rmsError(), exp.getDouble("error"));
        assertFit("maxError", sabr.maxError(), exp.getDouble("maxError"));
        assertEquals("endCriteria",
                exp.getString("endCriteria"), sabr.endCriteria().name());
    }

    @Test
    public void multiIterConvergence_recoversTrueParams() {
        final ReferenceReader reader =
                ReferenceReader.load("math/interpolations/xabr_restart_loop");
        final Case c = reader.getCase("multi_iter_convergence");
        final JSONObject in = c.inputs();
        final JSONObject exp = (JSONObject) c.expectedRaw();

        final SABRInterpolation sabr = build(in);
        sabr.update();

        assertTightFit("alpha", sabr.alpha(), exp.getDouble("alpha"));
        assertTightFit("beta",  sabr.beta(),  exp.getDouble("beta"));
        assertTightFit("nu",    sabr.nu(),    exp.getDouble("nu"));
        assertTightFit("rho",   sabr.rho(),   exp.getDouble("rho"));
        assertTightFit("error", sabr.rmsError(), exp.getDouble("error"));
        assertTightFit("maxError", sabr.maxError(), exp.getDouble("maxError"));
        assertEquals("endCriteria",
                exp.getString("endCriteria"), sabr.endCriteria().name());
    }

    private static SABRInterpolation build(final JSONObject in) {
        final JSONArray strikesJson = in.getJSONArray("strikes");
        final JSONArray volsJson = in.getJSONArray("volatilities");
        final double[] strikes = new double[strikesJson.length()];
        final double[] vols = new double[volsJson.length()];
        for (int i = 0; i < strikes.length; i++) {
            strikes[i] = strikesJson.getDouble(i);
            vols[i] = volsJson.getDouble(i);
        }
        // Match the C++ probe: EndCriteria(60000, 100, 1e-8, 1e-8, 1e-8) is
        // the XABR default; LM(1e-8, 1e-8, 1e-8) is the C++ probe's choice.
        final EndCriteria ec = new EndCriteria(60000, 100, 1e-8, 1e-8, 1e-8);
        final LevenbergMarquardt lm = new LevenbergMarquardt(1e-8, 1e-8, 1e-8);
        return new SABRInterpolation(
                new Array(strikes), new Array(vols),
                in.getDouble("expiry"), in.getDouble("forward"),
                in.getDouble("alpha"), in.getDouble("beta"),
                in.getDouble("nu"),    in.getDouble("rho"),
                in.getBoolean("alphaIsFixed"), in.getBoolean("betaIsFixed"),
                in.getBoolean("nuIsFixed"),    in.getBoolean("rhoIsFixed"),
                /*vegaWeighted*/ false,
                ec, lm,
                in.getDouble("errorAccept"),
                in.getBoolean("useMaxError"),
                in.getInt("maxGuesses"),
                /*shift*/ 0.0);
    }

    private static void assertTightFit(final String label, final double got, final double expected) {
        final double tight = 1e-14 + 1e-12 * Math.abs(expected);
        assertEquals(label, expected, got, label.equals("maxError") ? Math.min(2.7e-13, tight) : tight);
    }

    private static void assertFit(final String label, final double got, final double expected) {
        // C++ restart fits differ by up to 3.591e-11 relative between Linux and macOS.
        // One ulp in a quoted volatility moves the maximum error by 2.6e-13 absolute.
        final double tolerance = label.equals("maxError") ? 2.7e-13 : 1e-14 + 3.6e-11 * Math.abs(expected);
        assertEquals(label, expected, got, tolerance);
    }
}
