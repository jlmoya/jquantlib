/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.function.DoubleSupplier;

import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;

/**
 * Compares everything a vanilla option reports with what {@code option_results.hpp} wrote: a number, NaN, or
 * {@code "absent"} for a result that the engine does not provide.
 */
final class OptionResults {

    /** Whether a result, named as in the reference, is close enough. */
    interface Closeness {
        boolean test(String result, double java, double cpp);
    }

    private OptionResults() {
    }

    static void check(final JSONObject cpp, final VanillaOption option) {
        check(cpp, option, (result, java, expected) -> Tolerance.tight(java, expected));
    }

    static void check(final JSONObject cpp, final VanillaOption option, final Closeness closeness) {
        if (cpp.has("throws")) {
            try {
                fail("C++ throws, Java returns " + option.NPV());
            } catch (final LibraryException expected) {
                return;
            }
        }
        assertEquals("", differences(cpp, option, closeness));
    }

    /** What differs from C++; empty if nothing does. */
    static String differences(final JSONObject cpp, final VanillaOption option) {
        return differences(cpp, option, (result, java, expected) -> Tolerance.tight(java, expected));
    }

    private static String differences(final JSONObject cpp, final VanillaOption option, final Closeness closeness) {
        final StringBuilder wrong = new StringBuilder();
        check(cpp, "npv", option::NPV, closeness, wrong);
        check(cpp, "delta", option::delta, closeness, wrong);
        check(cpp, "gamma", option::gamma, closeness, wrong);
        check(cpp, "theta", option::theta, closeness, wrong);
        check(cpp, "vega", option::vega, closeness, wrong);
        check(cpp, "rho", option::rho, closeness, wrong);
        check(cpp, "dividend_rho", option::dividendRho, closeness, wrong);
        check(cpp, "delta_forward", option::deltaForward, closeness, wrong);
        check(cpp, "elasticity", option::elasticity, closeness, wrong);
        check(cpp, "theta_per_day", option::thetaPerDay, closeness, wrong);
        check(cpp, "strike_sensitivity", option::strikeSensitivity, closeness, wrong);
        check(cpp, "itm_cash_probability", option::itmCashProbability, closeness, wrong);
        return wrong.toString();
    }

    private static void check(final JSONObject cpp, final String result, final DoubleSupplier java,
            final Closeness closeness, final StringBuilder wrong) {
        if (!cpp.has(result))
            // C++ returns whatever was in memory
            return;
        final Object expected = cpp.get(result);
        Object actual;
        try {
            actual = java.getAsDouble();
        } catch (final LibraryException e) {
            actual = "absent";
        }
        final boolean same;
        if (expected instanceof Number && actual instanceof Double)
            same = closeness.test(result, (Double) actual, ((Number) expected).doubleValue());
        else
            same = expected.toString().equals(actual.toString());
        if (!same)
            wrong.append(result).append(' ').append(actual).append(", C++ ").append(expected).append("; ");
    }
}
