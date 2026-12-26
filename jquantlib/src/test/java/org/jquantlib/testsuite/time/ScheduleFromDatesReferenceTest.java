/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Schedules built from given dates: which of the optional data they have, and what truncation does to them. Reference:
 * {@code migration-harness/cpp/probes/time/schedule_from_dates_probe.cpp}.
 */
public class ScheduleFromDatesReferenceTest {

    private static final Calendar CALENDAR = new Target();
    private static final BusinessDayConvention CONVENTION = BusinessDayConvention.ModifiedFollowing;

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(10, Month.August, 2026));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void optionalData() {
        final ReferenceReader reference = ReferenceReader.load("time/schedule_from_dates");
        final List<String> failures = new ArrayList<>();
        for (final String name : reference.caseNames()) {
            final Object expected = reference.getCase(name).expectedRaw();
            final Object actual = switch (name) {
                case "dates only" -> describe(new Schedule(dates()));
                case "no dates" -> describe(new Schedule(new ArrayList<>()));
                case "convention" -> describe(new Schedule(dates(), CALENDAR, BusinessDayConvention.Following));
                default -> get(() -> whole(reference.getCase(name).inputs()));
            };
            compare(name, expected, actual, failures);
        }
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    @Test
    public void keepsItsOwnDates() {
        final List<Date> dates = dates();
        final Schedule schedule = new Schedule(dates);
        final long first = dates.get(0).serialNumber();
        dates.get(0).inc();
        dates.remove(4);
        assertEquals(5, schedule.size());
        assertEquals(first, schedule.date(0).serialNumber());

        final Date start = new Date(30, Month.April, 2026);
        final Date end = new Date(30, Month.April, 2027);
        final Schedule fromRule = new Schedule(start, end, new Period(3, TimeUnit.Months), CALENDAR,
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward,
                false);
        end.inc();
        assertEquals(end.serialNumber() - 1, fromRule.endDate().serialNumber());
    }

    private static List<Date> dates() {
        return new ArrayList<>(Arrays.asList(new Date(30, Month.April, 2026), new Date(29, Month.May, 2026),
                new Date(31, Month.July, 2026), new Date(31, Month.August, 2026),
                new Date(30, Month.September, 2026)));
    }

    private static JSONObject whole(final JSONObject in) {
        final Period tenor = switch (in.getString("tenor")) {
            case "1M" -> new Period(1, TimeUnit.Months);
            case "1Y" -> new Period(1, TimeUnit.Years);
            case "4W" -> new Period(4, TimeUnit.Weeks);
            case "30D" -> new Period(30, TimeUnit.Days);
            case "0M" -> new Period(0, TimeUnit.Months);
            default -> null;
        };
        final List<Boolean> regular = new ArrayList<>();
        in.getJSONArray("regular").forEach(b -> regular.add((Boolean) b));
        final int endOfMonth = in.getInt("endOfMonth");
        final Schedule schedule = new Schedule(dates(), CALENDAR, CONVENTION,
                endOfMonth == 0 ? BusinessDayConvention.Unadjusted : null, tenor,
                endOfMonth == 1 ? DateGeneration.Rule.Backward : null,
                endOfMonth < 0 ? null : Boolean.valueOf(endOfMonth == 1), regular);
        final JSONObject result = new JSONObject().put("whole", describe(schedule));
        for (final Date d : new Date[] { new Date(31, Month.July, 2026), new Date(15, Month.August, 2026) }) {
            result.put("until/" + d.serialNumber(), describe(schedule.until(d)));
            result.put("after/" + d.serialNumber(), describe(schedule.after(d)));
        }
        return result;
    }

    private static JSONObject describe(final Schedule s) {
        final JSONArray dates = new JSONArray();
        s.dates().forEach(d -> dates.put(d.serialNumber()));
        final Date none = new Date();
        return new JSONObject()
                .put("dates", dates)
                .put("isRegular", get(() -> new JSONArray(s.isRegular())))
                .put("hasIsRegular", s.hasIsRegular())
                .put("isRegular1", get(() -> s.isRegular(1)))
                .put("isRegular9", get(() -> s.isRegular(9)))
                .put("hasTenor", s.hasTenor())
                .put("tenor", get(() -> s.tenor().getShortFormat()))
                .put("hasRule", s.hasRule())
                .put("rule", get(() -> s.rule().toString()))
                .put("hasEndOfMonth", s.hasEndOfMonth())
                .put("endOfMonth", get(s::endOfMonth))
                .put("hasTermination", s.hasTerminationDateBusinessDayConvention())
                .put("termination", get(() -> s.terminationDateBusinessDayConvention().toString()))
                .put("convention", s.businessDayConvention().toString())
                .put("calendar", s.calendar().name())
                .put("startDate", get(() -> s.startDate().serialNumber()))
                .put("endDate", get(() -> s.endDate().serialNumber()))
                .put("previousDate", s.previousDate(none).serialNumber())
                .put("nextDate", s.nextDate(none).serialNumber());
    }

    private static Object get(final Supplier<Object> value) {
        try {
            return value.get();
        } catch (final LibraryException e) {
            return "error";
        }
    }

    private static void compare(final String name, final Object expected, final Object actual,
            final List<String> failures) {
        if (expected instanceof JSONObject e && actual instanceof JSONObject a) {
            for (final String key : e.keySet()) {
                compare(name + "/" + key, e.get(key), a.get(key), failures);
            }
        } else if (!expected.toString().equals(actual.toString())) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    @Test
    public void emptyScheduleRejectsRegularityFlags() {
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new Schedule(List.of(), new NullCalendar(), BusinessDayConvention.Unadjusted,
                        null, null, null, null, List.of(true)));
        assertEquals("isRegular size (1) must be zero or equal to the number of dates minus 1 (18446744073709551615)",
                error.getMessage());
    }
}
