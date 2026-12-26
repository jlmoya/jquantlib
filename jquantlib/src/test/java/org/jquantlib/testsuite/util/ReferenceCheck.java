/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Compares calculated values with those of a C++ reference and reports all differences at once, so that one run shows
 * everything that is wrong. An exception where C++ has a value is a difference too.
 */
public final class ReferenceCheck {

    private final List<String> differences = new ArrayList<>();
    private int compared = 0;

    /** A number within 1e-12 relative and 1e-14 absolute; the non-finite ones are strings in a reference. */
    public void value(final String what, final Object cpp, final DoubleSupplier calculated) {
        value(what, cpp, Tolerance.TIGHT_REL, calculated);
    }

    public void value(final String what, final Object cpp, final double relative, final DoubleSupplier calculated) {
        final double expected = cpp instanceof String ? Double.parseDouble((String) cpp) : ((Number) cpp).doubleValue();
        compared++;
        final double actual;
        try {
            actual = calculated.getAsDouble();
        } catch (final RuntimeException e) {
            differences.add(what + ": C++ " + expected + ", but " + e);
            return;
        }
        // A finite JSON decimal can overflow during conversion to double.
        if (Double.isInfinite(expected) && !explicitInfinity(cpp)) {
            differences.add(what + ": " + actual + ", C++ " + cpp + " exceeds the double range");
            return;
        }
        if (Double.compare(actual, expected) == 0) {
            return;
        }
        // An infinite reference would make both the error and the relative bound infinite.
        final double error = Math.abs(actual - expected);
        if (!Double.isFinite(expected) || !Double.isFinite(actual)
                || !(error <= Math.max(Tolerance.TIGHT_ABS, relative * Math.abs(expected)))) {
            differences.add(what + ": " + actual + ", C++ " + expected + ", difference " + error);
        }
    }

    private static boolean explicitInfinity(final Object value) {
        return switch (value.toString().trim()) {
        case "Infinity", "+Infinity", "-Infinity" -> true;
        default -> false;
        };
    }

    public void values(final String what, final Object cpp, final Supplier<double[]> calculated) {
        values(what, cpp, Tolerance.TIGHT_REL, calculated);
    }

    public void values(final String what, final Object cpp, final double relative,
            final Supplier<double[]> calculated) {
        final JSONArray expected = (JSONArray) cpp;
        final double[] actual;
        try {
            actual = calculated.get();
        } catch (final RuntimeException e) {
            compared++;
            differences.add(what + ": " + e);
            return;
        }
        same(what + ", size", expected.length(), () -> actual.length);
        for (int i = 0; i < Math.min(actual.length, expected.length()); ++i) {
            final double x = actual[i];
            value(what + "[" + i + "]", expected.get(i), relative, () -> x);
        }
    }

    /** Integers, booleans and strings: no tolerance. */
    public void same(final String what, final Object cpp, final Supplier<?> calculated) {
        compared++;
        final Object actual;
        try {
            actual = calculated.get();
        } catch (final RuntimeException e) {
            differences.add(what + ": C++ " + cpp + ", but " + e);
            return;
        }
        final boolean equal = cpp instanceof Number left && actual instanceof Number right
                ? sameNumber(left, right)
                : cpp.equals(actual);
        if (!equal) {
            differences.add(what + ": " + actual + ", C++ " + cpp);
        }
    }

    private static boolean sameNumber(final Number expected, final Number actual) {
        if (expected.equals(actual)) {
            return true;
        }
        if (nonFinite(expected) || nonFinite(actual)) {
            return false;
        }
        // longValue() would discard fractional parts and high bits of large JSON integers.
        return exactValue(expected).compareTo(exactValue(actual)) == 0;
    }

    private static boolean nonFinite(final Number value) {
        return (value instanceof Double || value instanceof Float) && !Double.isFinite(value.doubleValue());
    }

    private static BigDecimal exactValue(final Number value) {
        if (value instanceof Double || value instanceof Float) {
            return new BigDecimal(value.doubleValue());
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    /** Dates are serial numbers in a reference, a missing one is null. */
    public void date(final String what, final Object cpp, final Supplier<Date> calculated) {
        same(what, cpp == JSONObject.NULL ? Long.valueOf(0) : cpp, () -> {
            final Date d = calculated.get();
            return d == null || d.isNull() ? Long.valueOf(0) : Long.valueOf(d.serialNumber());
        });
    }

    public void dates(final String what, final Object cpp, final Supplier<List<Date>> calculated) {
        same(what, cpp.toString(), () -> {
            final JSONArray serials = new JSONArray();
            for (final Date d : calculated.get()) {
                serials.put(d.serialNumber());
            }
            return serials.toString();
        });
    }

    /** C++ refuses this, with the same message. */
    public void error(final String what, final Object cpp, final Runnable refused) {
        compared++;
        try {
            refused.run();
        } catch (final LibraryException e) {
            if (!cpp.equals(e.getMessage())) {
                differences.add(what + ": '" + e.getMessage() + "', C++ '" + cpp + "'");
            }
            return;
        } catch (final RuntimeException e) {
            differences.add(what + ": " + e + ", C++ '" + cpp + "'");
            return;
        }
        differences.add(what + ": no error, C++ '" + cpp + "'");
    }

    /** Fails with every difference found, and also when nothing was compared. */
    public void assertNoDifference() {
        if (compared == 0) {
            throw new AssertionError("nothing was compared");
        }
        if (!differences.isEmpty()) {
            throw new AssertionError(differences.size() + " of " + compared + " values differ from C++:\n  "
                    + String.join("\n  ", differences));
        }
    }
}
