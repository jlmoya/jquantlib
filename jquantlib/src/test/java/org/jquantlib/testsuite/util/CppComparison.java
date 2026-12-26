/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import static org.junit.Assert.fail;

import org.json.JSONArray;

/**
 * Collects the values that differ from C++, so that one run of a test shows all of them. Infinities and NaN are equal
 * to themselves.
 */
public final class CppComparison {

    private static final int SHOWN = 12;

    private final StringBuilder shown = new StringBuilder();
    private int compared;
    private int different;

    /** The number a reference holds; infinities and NaN are no JSON, a probe writes them as strings. */
    public static double number(final Object raw) {
        if (raw instanceof Number) {
            final double value = ((Number) raw).doubleValue();
            if (!Double.isFinite(value) && !(raw instanceof Double || raw instanceof Float)) {
                throw new IllegalArgumentException("number exceeds the double range: " + raw);
            }
            return value;
        }
        switch (((String) raw).toLowerCase()) {
        case "inf":
        case "infinity":
            return Double.POSITIVE_INFINITY;
        case "-inf":
        case "-infinity":
            return Double.NEGATIVE_INFINITY;
        case "nan":
            return Double.NaN;
        default:
            throw new IllegalArgumentException("not a number: " + raw);
        }
    }

    /** The numbers of a JSON array. */
    public static double[] numbers(final JSONArray raw) {
        final double[] result = new double[raw.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = number(raw.get(i));
        }
        return result;
    }

    public CppComparison exact(final String what, final double java, final double cpp) {
        return check(what, java, cpp, java == cpp);
    }

    /** 1e-12 relative, 1e-14 absolute near zero. */
    public CppComparison tight(final String what, final double java, final double cpp) {
        return check(what, java, cpp, Tolerance.tight(java, cpp));
    }

    /** For a test that says why it needs a relative tolerance of its own. */
    public CppComparison relative(final String what, final double java, final double cpp, final double tolerance) {
        // With an infinite reference, both the difference and the bound can be infinite.
        return check(what, java, cpp, Double.isFinite(cpp) && Double.isFinite(java)
                && Math.abs(java - cpp) <= tolerance * Math.abs(cpp));
    }

    public CppComparison tight(final String what, final double[] java, final double[] cpp) {
        if (sameLength(what, java, cpp)) {
            for (int i = 0; i < cpp.length; i++) {
                tight(what + "[" + i + "]", java[i], cpp[i]);
            }
        }
        return this;
    }

    public CppComparison exact(final String what, final double[] java, final double[] cpp) {
        if (sameLength(what, java, cpp)) {
            for (int i = 0; i < cpp.length; i++) {
                exact(what + "[" + i + "]", java[i], cpp[i]);
            }
        }
        return this;
    }

    public CppComparison same(final String what, final Object java, final Object cpp) {
        return record(what + ": " + java + ", C++ " + cpp, java == null ? cpp == null : java.equals(cpp));
    }

    /** Fails if a value differed, or if nothing was compared at all. */
    public void verify() {
        if (compared == 0) {
            fail("nothing was compared");
        }
        if (different > 0) {
            fail(different + " of " + compared + " values differ from C++:" + shown);
        }
    }

    private boolean sameLength(final String what, final double[] java, final double[] cpp) {
        record(what + ": length " + java.length + ", C++ " + cpp.length, java.length == cpp.length);
        return java.length == cpp.length;
    }

    private CppComparison check(final String what, final double java, final double cpp, final boolean close) {
        return record(what + ": " + java + ", C++ " + cpp, close || Double.compare(java, cpp) == 0);
    }

    private CppComparison record(final String text, final boolean equal) {
        compared++;
        if (!equal && ++different <= SHOWN) {
            shown.append("\n  ").append(text);
        }
        return this;
    }
}
