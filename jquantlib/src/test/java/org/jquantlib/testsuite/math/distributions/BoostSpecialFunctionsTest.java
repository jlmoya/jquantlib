package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.BoostGamma;
import org.jquantlib.math.distributions.BoostNonCentralChiSquared;
import org.jquantlib.math.distributions.BoostStudentT;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

/** The functions that C++ QuantLib takes from Boost, see boost_special_functions_probe. */
@RunWith(Parameterized.class)
public class BoostSpecialFunctionsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/distributions/boost_special_functions");

    @Parameters(name = "{0}")
    public static Iterable<String> cases() {
        return REFERENCE.caseNames();
    }

    @Parameter
    public String name;

    private final List<String> different = new ArrayList<>();
    private JSONObject in;
    private JSONObject expected;

    @Test
    public void matchesCpp() {
        in = REFERENCE.getCase(name).inputs();
        expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        switch (in.getString("kind")) {
        case "gamma" -> {
            final double a = in.getDouble("a");
            compare("lgamma", a, expected.getDouble("lgamma"), BoostGamma.lgamma(a), 0.0);
            compare("p", "x", x -> BoostGamma.gammaP(a, x), null);
            compare("q", "x", x -> BoostGamma.gammaQ(a, x), null);
            compare("derivative", "x", x -> BoostGamma.gammaPDerivative(a, x), null);
            compare("p_inverse", "u", u -> BoostGamma.gammaPInv(a, u), x -> BoostGamma.gammaPDerivative(a, x));
            compare("q_inverse", "u", u -> BoostGamma.gammaQInv(a, u), x -> BoostGamma.gammaPDerivative(a, x));
        }
        case "chi2" -> {
            final BoostNonCentralChiSquared d = new BoostNonCentralChiSquared(in.getDouble("df"), in.getDouble("ncp"));
            compare("cdf", "x", d::cdf, null);
            compare("complement", "x", d::complement, null);
            compare("pdf", "x", d::pdf, null);
            compare("quantile", "u", d::quantile, d::pdf);
        }
        default -> {
            final BoostStudentT d = new BoostStudentT(in.getDouble("df"));
            compare("cdf", "x", d::cdf, null);
            compare("pdf", "x", d::pdf, null);
            compare("quantile", "u", d::quantile, d::pdf);
        }
        }
        assertEquals(String.join("\n", different), 0, different.size());
    }

    private void compare(final String what, final String argument, final Ops.DoubleOp f, final Ops.DoubleOp density) {
        final JSONArray arguments = in.getJSONArray(argument);
        for (int i = 0; i < arguments.length(); i++) {
            final double x = arguments.getDouble(i);
            final double e = expected.getJSONArray(what).getDouble(i);
            // A quantile is known only as well as its probability, to which Boost adds some hundred terms one by one.
            // Values below 1e-300 are close to the smallest double and have lost their digits.
            final double noise = density == null ? 1.0e-300 : 32.0 * Math.ulp(Math.max(x, 0.5)) / density.op(e);
            compare(what, x, e, f.op(x), noise);
        }
    }

    private void compare(final String what, final double x, final double e, final double actual, final double noise) {
        // At p = 1 - 1e-8 the direct and complementary chi-square quantiles
        // in Boost differ by up to 2.00903e-9 relative (df = 3.7, ncp = 250).
        final boolean upperTail = what.equals("quantile") && name.startsWith("chi2/") && x == 0.99999999;
        final double bound = 1.0e-14 + (upperTail ? 2.01e-9 : 1.0e-12) * Math.abs(e);
        if (!(Math.abs(actual - e) <= Math.min(bound, Math.max(1.0e-13 * Math.abs(e), noise)))) {
            different.add(name + " " + what + " at " + x + ": java " + actual + ", C++ " + e);
        }
    }

    @Test
    public void argumentsMustBeInRange() {
        assertThrows(LibraryException.class, () -> BoostGamma.gammaP(0.0, 1.0));
        assertThrows(LibraryException.class, () -> BoostGamma.gammaQ(1.0, -1.0));
        assertThrows(LibraryException.class, () -> BoostGamma.gammaPInv(1.0, 1.5));
        assertThrows(LibraryException.class, () -> new BoostNonCentralChiSquared(0.0, 1.0));
        assertThrows(LibraryException.class, () -> new BoostNonCentralChiSquared(1.0, -1.0));
        assertThrows(LibraryException.class, () -> new BoostStudentT(0.0));
    }
}
