/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;
import org.json.JSONObject;

/**
 * One case of a reference that keeps inputs and results in one JSON object. Dates are serial numbers, 0 is the null
 * date, and null is a result that C++ does not have: there the call must fail.
 */
public final class CppCase {

    private final String name;
    private final JSONObject cpp;
    private final CppComparison comparison;

    /** One case, for a reference that nests them deeper. */
    public CppCase(final String name, final JSONObject cpp, final CppComparison comparison) {
        this.name = name;
        this.cpp = cpp;
        this.comparison = comparison;
    }

    /** All cases of a reference; what they find different is reported by the comparison. */
    public static List<CppCase> of(final String reference, final CppComparison comparison) {
        final ReferenceReader reader = ReferenceReader.load(reference);
        final List<CppCase> result = new ArrayList<>();
        for (final String name : reader.caseNames()) {
            result.add(new CppCase(name, (JSONObject) reader.getCase(name).expectedRaw(), comparison));
        }
        return result;
    }

    public String name() {
        return name;
    }

    /** The values of C++. */
    public JSONObject cpp() {
        return cpp;
    }

    public Date date(final String key) {
        final long serial = cpp.getLong(key);
        return serial == 0 ? new Date() : new Date(serial);
    }

    public void same(final String key, final Date java) {
        comparison.same(name + ": " + key, java == null ? 0L : java.serialNumber(), cpp.getLong(key));
    }

    public void same(final String key, final Object java) {
        comparison.same(name + ": " + key, java, cpp.opt(key));
    }

    public void tight(final String key, final DoubleSupplier java) {
        final double value;
        try {
            value = java.getAsDouble();
        } catch (final LibraryException | ArithmeticException e) { // the solvers throw the second one
            comparison.same(name + ": " + key, "\"" + e.getMessage() + "\"", cpp.isNull(key) ? "\"" + e.getMessage()
                    + "\"" : cpp.get(key));
            return;
        }
        if (cpp.isNull(key)) {
            comparison.same(name + ": " + key, value, "an error");
        } else {
            comparison.tight(name + ": " + key, value, CppComparison.number(cpp.get(key)));
        }
    }
}
