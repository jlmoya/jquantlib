/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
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

    private record WeightedMovement(double i, double k) { }

    /**
     * Maximum relative change of the two exponentially weighted functions in QuantLib 1.44.1
     * (modifiedbessel.cpp:233-264) when either argument component moves one ulp in either direction.
     * Weighting precedes the subtraction at lines 199-201, so K and weighted K can cancel differently.
     * At order -7, weighted I is zero at the argument and all four neighbours and must match exactly.
     */
    private static final Map<String, WeightedMovement> CANCELLED = Map.of(
            "order 30.0 at (12.0+5.1i)", new WeightedMovement(6.145727663865685e-11, 6.9573239888562756e-15),
            "order 30.0 at (15.0-3.0i)", new WeightedMovement(4.2605135830283011e-10, 6.4033813064464089e-15),
            "order 30.0 at (-20.0+1.0i)", new WeightedMovement(3.9024528650012351e-9, 3.9024528558973995e-9),
            "order -7.0 at (8.0-5.0i)", new WeightedMovement(0.0, 3.6456500970781052e-11),
            "order 0.5 at 7.5", new WeightedMovement(1.9053332096512826e-16, 3.1142839957610735e-10),
            "order -0.5 at 7.5", new WeightedMovement(3.8106640879198767e-16, 3.1142839957610735e-10));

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
                order(nu, name + " at " + x, row, moved.getJSONArray(i),
                        () -> Complex.real(ModifiedBesselFunction.i(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.k(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.iExpWeighted(nu, x)),
                        () -> Complex.real(ModifiedBesselFunction.kExpWeighted(nu, x)));
            }
            final JSONArray movedComplex = cpp.getJSONObject("moved").getJSONArray("complex");
            final JSONArray rows = cpp.getJSONArray("complex");
            for (int i = 0; i < rows.length(); i++) {
                final JSONArray row = rows.getJSONArray(i);
                final Complex z = number(row.get(0));
                order(nu, name + " at " + z, row, movedComplex.getJSONArray(i),
                        () -> ModifiedBesselFunction.i(nu, z), () -> ModifiedBesselFunction.k(nu, z),
                        () -> ModifiedBesselFunction.iExpWeighted(nu, z),
                        () -> ModifiedBesselFunction.kExpWeighted(nu, z));
            }
        }
        comparison.verify();
    }

    @Test
    public void weightedKRejectsAnErrorWithinPlainKMovement() {
        final ReferenceReader reference = ReferenceReader.load("math/modified_bessel");
        for (final double nu : new double[] {0.5, -0.5}) {
            final String at = "order " + nu + " at 7.5";
            final JSONObject cpp = (JSONObject) reference.getCase("order " + nu).expectedRaw();
            final JSONArray row = cpp.getJSONArray("real").getJSONArray(9);
            final JSONArray moved = cpp.getJSONObject("moved").getJSONArray("real").getJSONArray(9);
            assertEquals(7.5, row.getDouble(0), 0.0);
            // A relative error of 3.4e-10 falls between the one-ulp movements of weighted K and K.
            final ModifiedBesselFunctionReferenceTest test = new ModifiedBesselFunctionReferenceTest();
            test.order(nu, at, row, moved, () -> number(row.get(1)), () -> number(row.get(2)),
                    () -> number(row.get(3)), () -> number(row.get(4)).mul(1.0 + 3.4e-10));
            final AssertionError failure = assertThrows(at, AssertionError.class, test.comparison::verify);
            assertTrue(failure.getMessage().contains("weighted K of " + at));
        }
    }

    private static Complex number(final Object cpp) {
        if (cpp instanceof JSONArray parts) {
            return new Complex(CppComparison.number(parts.get(0)), CppComparison.number(parts.get(1)));
        }
        return Complex.real(CppComparison.number(cpp));
    }

    /**
     * The row holds the argument, I, K, weighted I and weighted K. The fixture measures only plain I and K.
     * Cap each weighted movement by the corresponding plain one to retain the tighter bound.
     */
    private void order(final double nu, final String at, final JSONArray row, final JSONArray moved,
            final Supplier<Complex> i, final Supplier<Complex> k,
            final Supplier<Complex> weightedI, final Supplier<Complex> weightedK) {
        final WeightedMovement weighted = CANCELLED.get(at);
        final double plainI = moved.getDouble(0);
        final double plainK = moved.getDouble(1);
        check("I", at, row.get(1), weighted == null ? 0.0 : plainI, i);
        check("weighted I", at, row.get(3), weighted == null ? 0.0 : Math.min(plainI, weighted.i()), weightedI);

        final double distance = Math.abs(nu - Math.rint(nu));
        final Complex argument = number(row.get(0));
        if (distance >= 1.0e-9 && distance < 1.0e-5 && argument.abs() < 13.0) {
            final List<Complex> expected = List.of(number(row.get(2)), number(row.get(4)));
            final List<Complex> actual = List.of(k.get(), weightedK.get());
            if (nu == 1.9999999989 && argument.equals(new Complex(8.0, -5.0))) {
                // QuantLib 1.44.1 modifiedbessel.cpp:198-201 subtracts nearly equal I values.
                // A one-ulp input step moves Re K by 4.199e-5 and Re weighted K by 1.262e-8.
                // Require one complete C++ pair, including both imaginary parts. The second
                // pair is from the Linux modified_bessel_probe, case 14, complex row 4.
                final List<Complex> linux = List.of(
                        new Complex(0.00012273009274904736, -0.00020670331410365875),
                        new Complex(-5.677276083169338e-08, -5.992680310012078e-08));
                comparison.same("K and weighted K of " + at + ": " + actual + ", C++ " + expected + " or " + linux,
                        actual.equals(expected) || actual.equals(linux), true);
            } else {
                comparison.same("K and weighted K of " + at, actual, expected);
            }
        } else {
            check("K", at, row.get(2), weighted == null ? 0.0 : plainK, k);
            check("weighted K", at, row.get(4), weighted == null ? 0.0 : Math.min(plainK, weighted.k()), weightedK);
        }
    }

    private void check(final String name, final String at, final Object cpp, final double movement,
            final Supplier<Complex> function) {
        final String what = name + " of " + at;
        if (cpp instanceof String message && message.startsWith("error: ")) {
            comparison.same(what, assertThrows(LibraryException.class, function::get).getMessage(), message.substring(7));
        } else {
            final Complex expected = number(cpp);
            final Complex java = function.get();
            if (Double.isFinite(expected.real()) && Double.isFinite(expected.imag())) {
                final double tolerance = Math.max(1.0e-12, movement);
                comparison.same(what + " is " + java + ", C++ " + expected + ", within " + tolerance,
                        java.sub(expected).abs() <= tolerance * expected.abs(), true);
            } else {
                comparison.exact(what + ", real part", java.real(), expected.real());
                comparison.exact(what + ", imaginary part", java.imag(), expected.imag());
            }
        }
    }
}
