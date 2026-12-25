/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.calendars;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Every market of every calendar against C++, for every year from 1901 to 2099.
 * <p>
 * The cases come from the {@code time/calendars/full} reference, and the Java
 * calendar is looked up from the case name ({@code "HongKong.HKEx"}). A case
 * without a Java counterpart therefore fails; it cannot be skipped by being
 * left out of a list here.
 * <p>
 * Tolerance tier: exact.
 */
@RunWith(Parameterized.class)
public class FullRangeCalendarReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("time/calendars/full");

    private final String key;
    private final JSONObject expected;

    public FullRangeCalendarReferenceTest(final String key) {
        this.key = key;
        this.expected = (JSONObject) REFERENCE.getCase(key).expectedRaw();
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    /** Resolves {@code "Class.Market"} or {@code "Class"} to a calendar. Enumerators match ignoring case. */
    static Calendar calendar(final String key) throws ReflectiveOperationException {
        final String[] parts = key.split("\\.");
        final String name = parts[0].equals("TARGET") ? "Target" : parts[0];
        final Class<?> type = Class.forName("org.jquantlib.time.calendars." + name);
        if (parts.length == 1) {
            return (Calendar) type.getConstructor().newInstance();
        }
        final Class<?> market = Class.forName(type.getName() + "$Market");
        for (final Object constant : market.getEnumConstants()) {
            if (((Enum<?>) constant).name().equalsIgnoreCase(parts[1])) {
                return (Calendar) type.getConstructor(market).newInstance(constant);
            }
        }
        throw new AssertionError(name + ".Market has no enumerator " + parts[1]);
    }

    @Test
    public void nameMatches() throws ReflectiveOperationException {
        assertEquals(expected.getString("name"), calendar(key).name());
    }

    @Test
    public void weekendMatches() throws ReflectiveOperationException {
        final Calendar cal = calendar(key);
        final JSONArray weekend = expected.getJSONArray("weekend");
        for (int i = 0; i < 7; i++) {
            final Weekday w = Weekday.valueOf(i + 1);
            assertEquals(key + " " + w, weekend.getBoolean(i), cal.isWeekend(w));
        }
    }

    @Test
    public void holidaysMatch() throws ReflectiveOperationException {
        final Calendar cal = calendar(key);
        final JSONObject holidays = expected.getJSONObject("holidays");
        final List<String> differences = new ArrayList<>();
        for (int year = 1901; year <= 2099; year++) {
            if (!holidays.has(Integer.toString(year))) {
                continue;
            }
            final String cpp = holidays.getString(Integer.toString(year));
            final String java = holidaysOf(cal, year);
            if (!cpp.equals(java)) {
                differences.add(year + ": " + describe(cpp, java));
            }
        }
        assertTrue(key + " differs from C++ in " + differences.size() + " year(s):\n"
                + String.join("\n", differences), differences.isEmpty());
    }

    /** Where C++ has no data for a year it throws; Java must not invent an answer. */
    @Test
    public void unsupportedYearsThrow() throws ReflectiveOperationException {
        final Calendar cal = calendar(key);
        final JSONArray unsupported = expected.getJSONArray("unsupported");
        for (int i = 0; i < unsupported.length(); i++) {
            final int year = unsupported.getInt(i);
            assertThrows(key + " " + year, RuntimeException.class, () -> holidaysOf(cal, year));
        }
    }

    private static String holidaysOf(final Calendar cal, final int year) {
        final StringBuilder line = new StringBuilder();
        for (final Date d : Calendar.holidayList(cal,
                new Date(1, Month.January, year), new Date(31, Month.December, year), false)) {
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(String.format("%02d-%02d", d.month().value(), d.dayOfMonth()));
        }
        return line.toString();
    }

    private static String describe(final String cpp, final String java) {
        final List<String> missing = new ArrayList<>(List.of(cpp.split(" ")));
        final List<String> extra = new ArrayList<>(List.of(java.split(" ")));
        missing.removeAll(List.of(java.split(" ")));
        extra.removeAll(List.of(cpp.split(" ")));
        return "missing " + missing + ", extra " + extra;
    }
}
