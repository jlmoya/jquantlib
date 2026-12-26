/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;

import org.json.JSONArray;
import org.junit.Test;

public class ReferenceCheckTest {

    @Test
    public void nonFiniteValuesMustMatch() {
        final double[] values = { Double.NEGATIVE_INFINITY, -1.0, Double.POSITIVE_INFINITY, Double.NaN };
        for (final double expected : values) {
            for (final double actual : values) {
                final ReferenceCheck check = new ReferenceCheck();
                check.value("scalar", expected, () -> actual);
                if (Double.compare(expected, actual) == 0) {
                    check.assertNoDifference();
                } else {
                    assertThrows("expected " + expected + ", actual " + actual,
                            AssertionError.class, check::assertNoDifference);
                }
            }
        }
    }

    @Test
    public void reportsEachMismatchedInfinityInAnArray() {
        final ReferenceCheck check = new ReferenceCheck();
        final JSONArray expected = new JSONArray().put("Infinity").put("-Infinity").put("NaN");
        check.values("array", expected, Tolerance.TIGHT_REL, () -> new double[] { 0.0, Double.POSITIVE_INFINITY, Double.NaN });
        final AssertionError error = assertThrows(AssertionError.class, check::assertNoDifference);
        assertTrue(error.getMessage(), error.getMessage().contains("array[0]"));
        assertTrue(error.getMessage(), error.getMessage().contains("array[1]"));
    }

    @Test
    public void exactNumbersDoNotConvertInfinityToALong() {
        final ReferenceCheck check = new ReferenceCheck();
        check.same("maximum", Double.POSITIVE_INFINITY, () -> Double.POSITIVE_INFINITY);
        check.same("count", 7, () -> 7L);
        check.assertNoDifference();
        check.same("positive", Double.POSITIVE_INFINITY, () -> Double.MAX_VALUE);
        check.same("negative", Long.MIN_VALUE, () -> Double.NEGATIVE_INFINITY);
        check.same("zero", 0, () -> Double.NaN);
        final AssertionError error = assertThrows(AssertionError.class, check::assertNoDifference);
        assertTrue(error.getMessage(), error.getMessage().contains("3 of 5"));
    }

    @Test
    public void finiteNumbersMustNotBecomeInfinityDuringComparison() {
        final BigDecimal large = new BigDecimal("1e400");
        final ReferenceCheck check = new ReferenceCheck();
        check.same("exact", Double.POSITIVE_INFINITY, () -> large);
        check.value("scalar", large, () -> Double.POSITIVE_INFINITY);
        check.value("text", "-1e400", () -> Double.NEGATIVE_INFINITY);
        final AssertionError error = assertThrows(AssertionError.class, check::assertNoDifference);
        assertTrue(error.getMessage(), error.getMessage().contains("3 of 3"));
    }

    @Test
    public void exactNumbersPreserveFractionsAndHighBits() {
        final ReferenceCheck check = new ReferenceCheck();
        check.same("integer", new BigDecimal("7.00"), () -> 7L);
        check.same("binary", 7L, () -> 7.0);
        check.assertNoDifference();
        check.same("fraction", 7L, () -> 7.5);
        check.same("high bit", new BigDecimal("18446744073709551617"), () -> 1L);
        check.same("rounded", Long.MAX_VALUE, () -> (double) Long.MAX_VALUE);
        final AssertionError error = assertThrows(AssertionError.class, check::assertNoDifference);
        assertTrue(error.getMessage(), error.getMessage().contains("3 of 5"));
    }

    @Test
    public void finiteBoundsStillApply() {
        final ReferenceCheck check = new ReferenceCheck();
        check.value("absolute", 0.0, () -> Tolerance.TIGHT_ABS);
        check.value("relative", 2.0, () -> 2.0 + 1.5e-12);
        check.assertNoDifference();
        check.value("outside", 0.0, () -> Math.nextUp(Tolerance.TIGHT_ABS));
        assertThrows(AssertionError.class, check::assertNoDifference);
    }
}
