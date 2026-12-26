/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertThrows;

import java.math.BigDecimal;

import org.junit.Test;

public class CppComparisonTest {
    @Test
    public void relativeRequiresMatchingNonFiniteValues() {
        final double inf = Double.POSITIVE_INFINITY;
        for (double expected : new double[] { inf, -inf, Double.NaN }) {
            new CppComparison().relative("match", expected, expected, 1e-12).verify();
            for (double actual : new double[] { 0.0, Double.MAX_VALUE, inf, -inf, Double.NaN }) {
                if (Double.compare(actual, expected) != 0) {
                    final CppComparison comparison =
                            new CppComparison().relative("mismatch", actual, expected, 1e-12);
                    assertThrows(AssertionError.class, comparison::verify);
                }
            }
        }
    }

    @Test
    public void finiteJsonCannotStandForInfinity() {
        assertThrows(IllegalArgumentException.class, () -> CppComparison.number(new BigDecimal("1e400")));
        assertThrows(IllegalArgumentException.class, () -> CppComparison.number(new BigDecimal("-1e400")));
        new CppComparison().exact("positive", CppComparison.number("inf"), Double.POSITIVE_INFINITY)
                .exact("negative", CppComparison.number("-infinity"), Double.NEGATIVE_INFINITY)
                .exact("NaN", CppComparison.number("nan"), Double.NaN).verify();
    }

    @Test
    public void relativeEnforcesTheFiniteBoundary() {
        new CppComparison().relative("at limit", 1.125, 1.0, 0.125).verify();
        final CppComparison beyond = new CppComparison().relative("above limit", Math.nextUp(1.125), 1.0, 0.125);
        assertThrows(AssertionError.class, beyond::verify);
    }
}
