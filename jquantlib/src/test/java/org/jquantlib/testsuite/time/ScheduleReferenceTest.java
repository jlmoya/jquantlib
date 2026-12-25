/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.DateParser;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Compares the dates and the regular periods of rule-based schedules with C++. Reference:
 * {@code migration-harness/cpp/probes/time/schedule_probe.cpp}.
 */
public class ScheduleReferenceTest {

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(15, Month.January, 2018));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void testDatesAndRegularPeriods() {
        final ReferenceReader ref = ReferenceReader.load("time/schedule");
        final List<String> failures = new ArrayList<>();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final String expected = cpp.has("error")
                    ? "error" : cpp.getString("dates") + " " + cpp.getString("regular");
            String java;
            try {
                java = describe(schedule(in));
            } catch (final LibraryException e) {
                java = "error";
            }
            if (!expected.equals(java)) {
                failures.add(name + " " + in + "\n    java: " + java + "\n    C++:  " + expected + " "
                        + cpp.optString("error"));
            }
        }
        if (!failures.isEmpty()) {
            fail(failures.size() + " differences\n" + String.join("\n", failures));
        }
    }

    private static Schedule schedule(final JSONObject in) {
        final BusinessDayConvention convention = in.getBoolean("adjusted")
                ? BusinessDayConvention.ModifiedFollowing : BusinessDayConvention.Unadjusted;
        return new Schedule(date(in, "effective"), date(in, "termination"),
                new Period(in.getInt("tenor"), TimeUnit.valueOf(in.getString("unit"))), new Target(), convention,
                convention, DateGeneration.Rule.valueOf(in.getString("rule")), in.getBoolean("endOfMonth"),
                date(in, "first"), date(in, "nextToLast"));
    }

    private static Date date(final JSONObject in, final String name) {
        return in.getString(name).isEmpty() ? new Date() : DateParser.parseISO(in.getString(name));
    }

    private static String describe(final Schedule schedule) {
        final StringBuilder result = new StringBuilder();
        for (final Date d : schedule.dates()) {
            result.append(String.format("%04d-%02d-%02d ", d.year(), d.month().value(), d.dayOfMonth()));
        }
        for (final boolean regular : schedule.isRegular()) {
            result.append(regular ? '1' : '0');
        }
        return result.toString();
    }
}
