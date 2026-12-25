/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertThrows;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.ModifiedBesselFunction;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The modified Bessel functions, plain and exponentially weighted. Reference:
 * {@code migration-harness/cpp/probes/python/math_modifiedbessel.cpp}.
 */
public class ModifiedBesselFunctionReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/math_modifiedbessel");

    private final CppComparison comparison = new CppComparison();

    @Test
    public void realArguments() {
        for (final Object o : REFERENCE.getCase("real").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final double nu = cpp.getDouble("nu");
            final double x = cpp.getDouble("x");
            final String at = " of order " + nu + " at " + x;
            comparison.relative("I" + at, ModifiedBesselFunction.i(nu, x), cpp.getDouble("i"), 1.0e-12);
            comparison.relative("weighted I" + at, ModifiedBesselFunction.iExpWeighted(nu, x),
                    cpp.getDouble("i_weighted"), 1.0e-12);
            if (cpp.has("k")) {
                comparison.relative("K" + at, ModifiedBesselFunction.k(nu, x), cpp.getDouble("k"), 1.0e-12);
                comparison.relative("weighted K" + at, ModifiedBesselFunction.kExpWeighted(nu, x),
                        cpp.getDouble("k_weighted"), 1.0e-12);
            }
        }
        comparison.verify();
    }

    @Test
    public void complexArguments() {
        for (final Object o : REFERENCE.getCase("complex").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final double nu = cpp.getDouble("nu");
            final Complex z = complex(cpp, "z");
            final String at = " of order " + nu + " at " + z;
            compare("I" + at, ModifiedBesselFunction.i(nu, z), complex(cpp, "i"));
            compare("weighted I" + at, ModifiedBesselFunction.iExpWeighted(nu, z), complex(cpp, "i_weighted"));
            if (cpp.has("k")) {
                compare("K" + at, ModifiedBesselFunction.k(nu, z), complex(cpp, "k"));
                compare("weighted K" + at, ModifiedBesselFunction.kExpWeighted(nu, z), complex(cpp, "k_weighted"));
            }
        }
        comparison.verify();
    }

    @Test
    public void atZeroAndBelow() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("at_zero").expectedRaw();
        final double nu = cpp.getDouble("nu");
        comparison.exact("I", ModifiedBesselFunction.i(nu, 0.0), CppComparison.number(cpp.get("i")));
        comparison.exact("weighted I", ModifiedBesselFunction.iExpWeighted(nu, 0.0),
                CppComparison.number(cpp.get("i_weighted")));
        comparison.exact("K", ModifiedBesselFunction.k(-nu, 0.0), CppComparison.number(cpp.get("k")));
        comparison.same("negative argument",
                assertThrows(LibraryException.class, () -> ModifiedBesselFunction.i(0.5, -1.0)).getMessage(),
                REFERENCE.getCase("negative_error").expectedString());
        comparison.verify();
    }

    private static Complex complex(final JSONObject cpp, final String key) {
        final double[] parts = CppComparison.numbers(cpp.getJSONArray(key));
        return new Complex(parts[0], parts[1]);
    }

    /** Relative to the modulus: a part that nearly vanishes has the rounding of the other one. */
    private void compare(final String what, final Complex java, final Complex cpp) {
        comparison.relative(what + " (" + java + ", C++ " + cpp + "), distance over modulus",
                1.0 + java.sub(cpp).abs() / cpp.abs(), 1.0, 1.0e-12);
    }
}
