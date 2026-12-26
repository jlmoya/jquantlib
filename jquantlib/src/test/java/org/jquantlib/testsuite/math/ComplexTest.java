/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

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
package org.jquantlib.testsuite.math;

import java.util.function.Supplier;

import org.jquantlib.math.Complex;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Products, quotients, roots, logarithms, powers and exponentials of complex numbers against {@code std::complex<double>}, also
 * with zeros, infinities and NaN. Products, quotients and moduli have to be the same to the last bit. Reference:
 * {@code cpp/probes/math/complex_arithmetic_probe.cpp}.
 */
public class ComplexTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/complex_arithmetic");

    private final ReferenceCheck check = new ReferenceCheck();

    private static double number(final String text) {
        return switch (text) {
        case "inf" -> Double.POSITIVE_INFINITY;
        case "-inf" -> Double.NEGATIVE_INFINITY;
        case "nan", "-nan" -> Double.NaN;
        default -> Double.parseDouble(text);
        };
    }

    private static Complex complex(final String text) {
        final String[] parts = text.split(" ");
        return new Complex(number(parts[0]), number(parts[1]));
    }

    private void number(final String what, final String cpp, final Supplier<Complex> calculated) {
        final Complex expected = complex(cpp);
        check.value(what + ", real", expected.real(), () -> calculated.get().real());
        check.value(what + ", imaginary", expected.imag(), () -> calculated.get().imag());
    }

    private void exact(final String what, final String cpp, final Supplier<Complex> calculated) {
        check.same(what, complex(cpp), calculated);
    }

    /** A root: each part to a few roundings of its modulus, because C++ takes it from the polar form. */
    private void root(final Complex a, final String cpp) {
        final Complex expected = complex(cpp);
        final Complex root = a.sqrt();
        final double size = 4.0e-16 * Math.sqrt(a.abs());
        final boolean near = size > 0.0 && size < Double.POSITIVE_INFINITY
                && Math.abs(root.real() - expected.real()) <= size && Math.abs(root.imag() - expected.imag()) <= size;
        check.same("sqrt" + a, expected, () -> near ? expected : root);
    }

    private void compareRandom(final String name) {
        final ReferenceReader.Case values = REFERENCE.getCase(name);
        final JSONObject cpp = (JSONObject) values.expectedRaw();
        final JSONArray numbers = values.inputs().getJSONArray("numbers");
        final JSONArray divisors = values.inputs().getJSONArray("divisors");
        for (int i = 0; i < numbers.length(); ++i) {
            final Complex a = complex(numbers.getString(i));
            final Complex b = complex(divisors.getString(i));
            exact(a + " / " + b, cpp.getJSONArray("quotients").getString(i), () -> a.div(b));
            exact("abs" + a, cpp.getJSONArray("moduli").getString(i), () -> Complex.real(a.abs()));
            root(a, cpp.getJSONArray("roots").getString(i));
        }
        check.assertNoDifference();
    }

    private void compare(final String name) {
        final ReferenceReader.Case values = REFERENCE.getCase(name);
        final JSONObject cpp = (JSONObject) values.expectedRaw();
        final JSONArray numbers = values.inputs().getJSONArray("numbers");
        int realPower = 0;
        for (int i = 0; i < numbers.length(); ++i) {
            final Complex a = complex(numbers.getString(i));
            number("exp" + a, cpp.getJSONArray("exponentials").getString(i), a::exp);
            number("log" + a, cpp.getJSONArray("logarithms").getString(i), a::log);
            root(a, cpp.getJSONArray("roots").getString(i));
            exact("abs" + a, cpp.getJSONArray("moduli").getString(i), () -> Complex.real(a.abs()));
            for (int j = 0; j < numbers.length(); ++j) {
                final Complex b = complex(numbers.getString(j));
                final int k = i * numbers.length() + j;
                exact(a + " * " + b, cpp.getJSONArray("products").getString(k), () -> a.mul(b));
                exact(a + " / " + b, cpp.getJSONArray("quotients").getString(k), () -> a.div(b));
                number(a + " ^ " + b, cpp.getJSONArray("powers").getString(k), () -> a.pow(b));
                if (b.imag() == 0.0) {
                    number(a + " ^ " + b.real(), cpp.getJSONArray("real_powers").getString(realPower++),
                            () -> a.pow(b.real()));
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void digits() {
        compare("digits");
    }

    @Test
    public void zerosInfinitiesAndNaN() {
        compare("special values");
    }

    @Test
    public void signedZeros() {
        compare("signed zeros");
    }

    @Test
    public void random() {
        compareRandom("random");
    }

    @Test
    public void allSizes() {
        compareRandom("random, all sizes");
    }

    @Test
    public void extremeSizes() {
        compareRandom("random, extreme sizes");
    }
}
