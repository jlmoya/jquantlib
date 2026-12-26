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
 * Products, quotients and exponentials of complex numbers against {@code std::complex<double>}, also with zeros, infinities and
 * NaN. Reference: {@code cpp/probes/math/complex_arithmetic_probe.cpp}.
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

    private void compare(final String name) {
        final ReferenceReader.Case values = REFERENCE.getCase(name);
        final JSONObject cpp = (JSONObject) values.expectedRaw();
        final JSONArray numbers = values.inputs().getJSONArray("numbers");
        for (int i = 0; i < numbers.length(); ++i) {
            final Complex a = complex(numbers.getString(i));
            number("exp" + a, cpp.getJSONArray("exponentials").getString(i), a::exp);
            for (int j = 0; j < numbers.length(); ++j) {
                final Complex b = complex(numbers.getString(j));
                final int k = i * numbers.length() + j;
                number(a + " * " + b, cpp.getJSONArray("products").getString(k), () -> a.mul(b));
                number(a + " / " + b, cpp.getJSONArray("quotients").getString(k), () -> a.div(b));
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
}
