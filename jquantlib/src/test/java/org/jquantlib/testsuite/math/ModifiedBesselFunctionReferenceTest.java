/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertThrows;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.ModifiedBesselFunction;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The modified Bessel functions, plain and exponentially weighted. Reference:
 * {@code migration-harness/cpp/probes/python/math_modifiedbessel.cpp}.
 */
public class ModifiedBesselFunctionReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/math_modifiedbessel");

    /**
     * Where the last bit of a power or a quotient shows: the expansion for large arguments cancels for the order 30, and K is
     * the difference of two values of I that agree in six digits.
     */
    private static final Set<String> CANCELLED = Set.of("order 30.0 at (12.0+5.1i)", "order 30.0 at (15.0-3.0i)",
            "order 30.0 at (-20.0+1.0i)", "order -7.0 at (8.0-5.0i)", "order 0.5 at 7.5", "order -0.5 at 7.5");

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

    /**
     * Orders at and next to an integer, and arguments on both sides of 13, where the expansion for large arguments starts.
     * Reference: {@code migration-harness/cpp/probes/math/modified_bessel_probe.cpp}.
     */
    @Test
    public void ordersAtAndNextToIntegers() {
        final ReferenceReader reference = ReferenceReader.load("math/modified_bessel");
        for (final String name : reference.caseNames()) {
            final double nu = reference.getCase(name).inputs().getDouble("nu");
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final JSONArray moved = cpp.getJSONObject("moved").getJSONArray("real");
            final JSONArray reals = cpp.getJSONArray("real");
            for (int i = 0; i < reals.length(); i++) {
                final JSONArray row = reals.getJSONArray(i);
                final double x = row.getDouble(0);
                order(nu, x, name + " at " + x, row, moved.getJSONArray(i), List.of(
                        () -> Complex.real(ModifiedBesselFunction.i(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.k(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.iExpWeighted(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.kExpWeighted(nu, x))));
            }
            final JSONArray movedComplex = cpp.getJSONObject("moved").getJSONArray("complex");
            final JSONArray rows = cpp.getJSONArray("complex");
            for (int i = 0; i < rows.length(); i++) {
                final JSONArray row = rows.getJSONArray(i);
                final Complex z = number(row.get(0));
                order(nu, z.abs(), name + " at " + z, row, movedComplex.getJSONArray(i), List.of(
                        () -> ModifiedBesselFunction.i(nu, z), () -> ModifiedBesselFunction.k(nu, z),
                        () -> ModifiedBesselFunction.iExpWeighted(nu, z),
                        () -> ModifiedBesselFunction.kExpWeighted(nu, z)));
            }
        }
        comparison.verify();
    }

    private static Complex number(final Object cpp) {
        if (cpp instanceof JSONArray parts) {
            return new Complex(CppComparison.number(parts.get(0)), CppComparison.number(parts.get(1)));
        }
        return Complex.real(CppComparison.number(cpp));
    }

    /**
     * The row holds the argument, I, K, weighted I and weighted K; "moved" is how far I and K of C++ itself move when the
     * argument changes in the last bit, at most 3.9e-9 for the rows of CANCELLED.
     */
    private void order(final double nu, final double modulus, final String at, final JSONArray row, final JSONArray moved,
            final List<Supplier<Complex>> functions) {
        final String[] names = { "I", "K", "weighted I", "weighted K" };
        // next to the band of 1e-9 around an integer C++ divides a difference that has cancelled by sin(nu pi)
        final double distance = Math.abs(Math.abs(nu) - Math.rint(Math.abs(nu)));
        final boolean noise = distance >= 1.0e-9 && distance < 1.0e-5 && modulus < 13.0;
        for (int j = 0; j < names.length; j++) {
            final String what = names[j] + " of " + at;
            final Object cpp = row.get(j + 1);
            final Supplier<Complex> function = functions.get(j);
            if (cpp instanceof String && ((String) cpp).startsWith("error: ")) {
                comparison.same(what, assertThrows(LibraryException.class, function::get).getMessage(),
                        ((String) cpp).substring(7));
            } else if (!(noise && j % 2 == 1)) {
                final Complex expected = number(cpp);
                final Complex java = function.get();
                if (Double.isFinite(expected.real()) && Double.isFinite(expected.imag())) {
                    final double tolerance = CANCELLED.contains(at) ? Math.max(1.0e-12, moved.getDouble(j % 2)) : 1.0e-12;
                    comparison.same(what + " is " + java + ", C++ " + expected + ", within " + tolerance,
                            java.sub(expected).abs() <= tolerance * expected.abs(), true);
                } else {
                    comparison.exact(what + ", real part", java.real(), expected.real());
                    comparison.exact(what + ", imaginary part", java.imag(), expected.imag());
                }
            }
        }
    }
}
