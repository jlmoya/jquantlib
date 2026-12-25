/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The definition of every interest-rate index against C++, and the dates it gives over two years. Reference:
 * {@code migration-harness/cpp/probes/indexes/index_definitions_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class IndexDefinitionsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("indexes/index_definitions");

    private final String name;

    public IndexDefinitionsTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Class<?> javaClass(final String cpp) throws ClassNotFoundException {
        final String simpleName = cpp.equals("Cdi") ? "Brlcdi" : cpp;
        try {
            return Class.forName("org.jquantlib.indexes.ibor." + simpleName);
        } catch (final ClassNotFoundException e) {
            return Class.forName("org.jquantlib.indexes." + simpleName);
        }
    }

    private static InterestRateIndex index(final JSONObject in) throws Throwable {
        final Class<?> c = javaClass(in.getString("class"));
        try {
            return (InterestRateIndex) switch (in.getString("kind")) {
                case "plain" -> c.getConstructor().newInstance();
                case "daily" -> c.getConstructor(int.class).newInstance(in.getInt("settlement_days"));
                case "tenor" -> c.getConstructor(Period.class)
                        .newInstance(new Period(in.getInt("length"), TimeUnit.values()[in.getInt("unit")]));
                default -> throw new IllegalArgumentException(in.getString("kind"));
            };
        } catch (final InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static JSONObject describe(final InterestRateIndex index) {
        final JSONObject j = new JSONObject();
        j.put("name", index.name());
        j.put("family", index.familyName());
        j.put("tenor_length", index.tenor().length());
        j.put("tenor_unit", index.tenor().units().ordinal());
        j.put("fixing_days", index.fixingDays());
        j.put("currency", index.currency().code());
        j.put("calendar", index.fixingCalendar().name());
        j.put("day_counter", index.dayCounter().name());
        if (index instanceof final IborIndex ibor) {
            j.put("convention", ibor.businessDayConvention().ordinal());
            j.put("end_of_month", ibor.endOfMonth());
        }
        if (index instanceof final SwapIndex swap) {
            j.put("fixed_tenor_length", swap.fixedLegTenor().length());
            j.put("fixed_tenor_unit", swap.fixedLegTenor().units().ordinal());
            j.put("convention", swap.fixedLegConvention().ordinal());
            j.put("ibor_index", swap.iborIndex().name());
        }
        final StringBuilder valid = new StringBuilder();
        final StringBuilder dates = new StringBuilder();
        int n = 0;
        final long last = new Date(31, Month.December, 2027).serialNumber();
        for (long s = new Date(1, Month.January, 2026).serialNumber(); s <= last; s++) {
            final Date d = new Date(s);
            final boolean ok = index.isValidFixingDate(d);
            assertEquals("isValidFixingDate changed its argument", s, d.serialNumber());
            valid.append(ok ? '1' : '0');
            if (ok && n++ % 4 == 0) {
                final Date value = index.valueDate(d);
                dates.append(value.sub(d));
                if (!(index instanceof SwapIndex)) {
                    dates.append(':').append(index.maturityDate(value).sub(value));
                }
                dates.append(':').append(value.sub(index.fixingDate(value))).append(' ');
            }
        }
        j.put("valid", valid.toString());
        j.put("dates", dates.toString());
        return j;
    }

    @Test
    public void matchesCpp() throws Throwable {
        new Settings().setEvaluationDate(new Date(15, Month.January, 2026));
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final JSONObject actual;
        try {
            actual = describe(index(REFERENCE.getCase(name).inputs()));
        } catch (final LibraryException e) {
            if (!expected.has("error")) {
                throw e;
            }
            return;
        }
        if (expected.has("error")) {
            fail("C++ refuses this with: " + expected.getString("error"));
        }
        final List<String> differences = new ArrayList<>();
        for (final String key : new TreeSet<>(expected.keySet())) {
            final String cpp = String.valueOf(expected.get(key));
            final String java = String.valueOf(actual.opt(key));
            if (!cpp.equals(java)) {
                int i = 0;
                while (key.equals("valid") && cpp.charAt(i) == java.charAt(i)) {
                    i++;
                }
                differences.add(key.equals("valid")
                        ? "valid fixing date " + new Date(1, Month.January, 2026).add(i)
                        : key.equals("dates") ? "value and maturity dates" : key + ": C++ " + cpp + ", Java " + java);
            }
        }
        assertEquals("differences from C++", List.of(), differences);
    }
}
