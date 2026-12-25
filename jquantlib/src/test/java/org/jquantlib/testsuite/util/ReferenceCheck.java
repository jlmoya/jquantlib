/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Compares calculated values with those of a C++ reference and reports all differences at once, so that one run shows
 * everything that is wrong. An exception where C++ has a value is a difference too.
 */
public final class ReferenceCheck {

    private static final Pattern LONG_DATE = Pattern.compile("([A-Z][a-z]+) (\\d+)(?:st|nd|rd|th)?, (\\d{4})");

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
        final double error = Math.abs(actual - expected);
        if (Double.compare(actual, expected) != 0
                && !(error <= Math.max(Tolerance.TIGHT_ABS, relative * Math.abs(expected)))) {
            differences.add(what + ": " + actual + ", C++ " + expected + ", difference " + error);
        }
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
        final boolean equal = cpp instanceof Number && actual instanceof Number
                ? ((Number) cpp).longValue() == ((Number) actual).longValue()
                : cpp.equals(actual);
        if (!equal) {
            differences.add(what + ": " + actual + ", C++ " + cpp);
        }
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

    /** C++ refuses this. The messages are compared without blanks and with the dates as serial numbers. */
    public void error(final String what, final Object cpp, final Runnable refused) {
        compared++;
        try {
            refused.run();
        } catch (final LibraryException e) {
            if (!normalized(String.valueOf(e.getMessage())).equals(normalized((String) cpp))) {
                differences.add(what + ": '" + e.getMessage() + "', C++ '" + cpp + "'");
            }
            return;
        } catch (final RuntimeException e) {
            differences.add(what + ": " + e + ", C++ '" + cpp + "'");
            return;
        }
        differences.add(what + ": no error, C++ '" + cpp + "'");
    }

    private static String normalized(final String message) {
        final Matcher m = LONG_DATE.matcher(message);
        final StringBuilder text = new StringBuilder();
        while (m.find()) {
            final Date d = new Date(Integer.parseInt(m.group(2)), Month.valueOf(m.group(1)),
                    Integer.parseInt(m.group(3)));
            m.appendReplacement(text, Long.toString(d.serialNumber()));
        }
        m.appendTail(text);
        return text.toString().replace(" ", "");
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
