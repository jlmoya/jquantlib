/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.math.CubicRoots;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.volatilities.Sabr;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link Sabr#sabrGuess} and {@link CubicRoots} against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/sabr_guess_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class SabrGuessReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/volatility/sabr_guess");

    private final String name;

    public SabrGuessReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static void check(final String what, final double java, final double cpp) {
        if (Double.isNaN(cpp)) {
            assertTrue(what + " " + java + ", C++ NaN", Double.isNaN(java));
        } else {
            assertTrue(what + " " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
        }
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        if (name.startsWith("cubic/")) {
            final JSONArray c = in.getJSONArray("coefficients");
            final JSONArray cpp = REFERENCE.getCase(name).expectedArray();
            final double[] roots = CubicRoots.cubicRoots(c.getDouble(0), c.getDouble(1), c.getDouble(2),
                    c.getDouble(3));
            assertEquals(cpp.length(), roots.length);
            for (int i = 0; i < roots.length; i++) {
                check("root " + i, roots[i], cpp.getDouble(i));
            }
        } else {
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final double[] guess = new Sabr().sabrGuess(in.getDouble("k_m"), in.getDouble("vol_m"),
                    in.getDouble("k_0"), in.getDouble("vol_0"), in.getDouble("k_p"), in.getDouble("vol_p"),
                    in.getDouble("forward"), in.getDouble("expiry"), in.getDouble("beta"), in.getDouble("shift"),
                    VolatilityType.valueOf(in.getString("type")));
            assertEquals(4, guess.length);
            check("alpha", guess[0], cpp.getDouble("alpha"));
            check("beta", guess[1], cpp.getDouble("beta"));
            check("nu", guess[2], cpp.getDouble("nu"));
            check("rho", guess[3], cpp.getDouble("rho"));
        }
    }
}
