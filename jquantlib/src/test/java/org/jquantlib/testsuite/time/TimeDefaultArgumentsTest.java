/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.ASX;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.ECB;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Arguments that a caller leaves out have the values of C++'s default arguments. The keys of the reference end with the
 * number of arguments given. Reference: {@code cpp/probes/time/time_default_arguments_probe.cpp}.
 */
public class TimeDefaultArgumentsTest {

    private final JSONObject cpp = (JSONObject) ReferenceReader.load("time/time_default_arguments").getCase("time")
            .expectedRaw();
    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(15, Month.September, 2025));
    }

    @After
    public void restoreSettings() {
        new Settings().setEvaluationDate(savedDate);
    }

    private void dates(final String name, final List<Date> calculated) {
        final JSONArray expected = cpp.getJSONArray(name);
        check.same(name + ", size", expected.length(), calculated::size);
        for (int i = 0; i < expected.length(); ++i) {
            final Date d = calculated.get(i);
            check.date(name + "[" + i + "]", expected.get(i), () -> d);
        }
    }

    private void properties(final String name, final Schedule s) {
        check.same(name, cpp.getJSONArray(name).toList(), () -> List.of(s.hasTerminationDateBusinessDayConvention(),
                s.hasTenor(), s.hasRule(), s.hasEndOfMonth(), s.hasIsRegular()));
    }

    @Test
    public void schedules() {
        final List<Date> ds = List.of(new Date(1, Month.March, 2025), new Date(1, Month.September, 2025),
                new Date(1, Month.March, 2026));
        final Calendar cal = new Target();
        final BusinessDayConvention f = BusinessDayConvention.Following;
        final BusinessDayConvention p = BusinessDayConvention.Preceding;
        final Period half = new Period(6, TimeUnit.Months);
        final DateGeneration.Rule forward = DateGeneration.Rule.Forward;
        properties("Schedule/4", new Schedule(ds, cal, f, p));
        properties("Schedule/5", new Schedule(ds, cal, f, p, half));
        properties("Schedule/6", new Schedule(ds, cal, f, p, half, forward));
        properties("Schedule/7", new Schedule(ds, cal, f, p, half, forward, true));
        dates("Schedule/9", new Schedule(new Date(20, Month.January, 2025), new Date(5, Month.June, 2026), half, cal,
                f, f, forward, false, new Date(10, Month.March, 2025)).dates());
        check.assertNoDifference();
    }

    @Test
    public void calendars() {
        final Calendar cal = new Target();
        final Date last = new Date(5, Month.January, 2026);
        dates("Calendar::holidayList/2", cal.holidayList(new Date(20, Month.December, 2025), last));
        final Date first = new Date(22, Month.December, 2025);
        check.same("businessDaysBetween", cpp.getJSONArray("Calendar::businessDaysBetween/3").toList(),
                () -> List.of(cal.businessDaysBetween(first, last, true), cal.businessDaysBetween(first, last, false)));
        check.date("advance", cpp.get("Calendar::advance/4"), () -> cal.advance(new Date(30, Month.January, 2026), 1,
                TimeUnit.Months, BusinessDayConvention.Preceding));
        check.assertNoDifference();
    }

    @Test
    public void codes() {
        check.date("ASX.nextDate", cpp.get("ASX::nextDate/1"), () -> ASX.nextDate("Z5"));
        check.same("ASX.nextCode/1", cpp.get("ASX::nextCode/1"), () -> ASX.nextCode("Z5"));
        check.same("ASX.nextCode/2", cpp.get("ASX::nextCode/2"), () -> ASX.nextCode("Z5", false));
        dates("ECB::nextDates/1", ECB.nextDates("DEC23"));
        check.assertNoDifference();
    }

    /** The last argument of a date with a time of day is a number of microseconds, 0 if left out. */
    @Test
    public void timeOfDay() {
        final Date expected = new Date(3, 4, 2025, 5, 6, 7, 8, 0);
        check.same("int", true, () -> new Date(3, 4, 2025, 5, 6, 7, 8).eq(expected));
        check.same("Month", true, () -> new Date(3, Month.April, 2025, 5, 6, 7, 8).eq(expected));
        check.same("millisecond", 8, () -> new Date(3, 4, 2025, 5, 6, 7, 8).milliseconds());
        check.same("microsecond", 0, () -> new Date(3, 4, 2025, 5, 6, 7, 8).microseconds());
        check.assertNoDifference();
    }
}
