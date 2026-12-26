package org.jquantlib.testsuite.time;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.ASX;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateParser;
import org.jquantlib.time.ECB;
import org.jquantlib.time.IMM;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.PeriodParser;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.Weekday;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * What the classes of dates refuse, periods read from text, and Actual/Actual (ISMA) on irregular schedules, against C++
 * (time/time_messages_probe.cpp).
 */
public class TimeMessagesReferenceTest {

    private final ReferenceReader reference = ReferenceReader.load("time/time_messages");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final Date later = new Date(16, Month.September, 2016);

    public TimeMessagesReferenceTest() {
        new Settings().setEvaluationDate(today);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private void refused(final String group, final String name, final Runnable what) {
        check.error(name, cpp(group).get(name), what);
    }

    private static Period period(final int length, final TimeUnit units) {
        return new Period(length, units);
    }

    @Test
    public void emptyObjects() {
        final Calendar calendar = new Calendar();
        final DayCounter counter = new DayCounter();
        final Schedule schedule = new Schedule();
        final TimeSeries<Double> series = new TimeSeries<>(Double.class);
        refused("empty", "calendar, name", calendar::name);
        refused("empty", "calendar, business day", () -> calendar.isBusinessDay(today));
        refused("empty", "calendar, weekend", () -> calendar.isWeekend(Weekday.Monday));
        refused("empty", "calendar, add", () -> calendar.addHoliday(today));
        refused("empty", "calendar, remove", () -> calendar.removeHoliday(today));
        refused("empty", "calendar, added", calendar::addedHolidays);
        refused("empty", "calendar, removed", calendar::removedHolidays);
        refused("empty", "calendar, adjust", () -> calendar.adjust(today));
        refused("empty", "calendar, no date", () -> calendar.advance(new Date(), 1, TimeUnit.Days));
        assertEquals("no error", cpp("empty").get("calendar, unadjusted"));
        assertEquals(today, calendar.adjust(today, BusinessDayConvention.Unadjusted));
        refused("empty", "day counter, name", counter::name);
        refused("empty", "day counter, days", () -> counter.dayCount(today, later));
        refused("empty", "day counter, fraction", () -> counter.yearFraction(today, later));
        refused("empty", "schedule, start", schedule::startDate);
        refused("empty", "schedule, end", schedule::endDate);
        refused("empty", "schedule, front", schedule::front);
        refused("empty", "schedule, back", schedule::back);
        refused("empty", "schedule, tenor", schedule::tenor);
        refused("empty", "time series, first", series::firstDate);
        refused("empty", "time series, last", series::lastDate);

        final JSONObject equal = cpp("equal");
        final DayCounter isda = new ActualActual(ActualActual.Convention.ISDA);
        check.same("no counters", equal.get("no counters"), () -> counter.equals(new DayCounter()));
        check.same("one counter", equal.get("one counter"), () -> counter.equals(isda));
        check.same("counter and none", equal.get("counter and none"), () -> isda.equals(counter));
        check.same("no calendars", equal.get("no calendars"), () -> Calendar.eq(calendar, new Calendar()));
        check.same("one calendar", equal.get("one calendar"), () -> Calendar.eq(calendar, new Target()));
        check.assertNoDifference();
    }

    @Test
    public void holidaysAndBusinessDays() {
        final JSONObject cpp = cpp("days");
        final Date saturday = new Date(19, Month.September, 2015);
        final Date monday = new Date(21, Month.September, 2015);
        final Calendar target = new Target();
        check.dates("backwards", cpp.get("backwards"), () -> target.holidayList(monday, saturday, true));
        check.dates("one day", cpp.get("one day"),
                () -> Calendar.holidayList(target, saturday, saturday, true));
        check.dates("no weekends", cpp.get("no weekends"), () -> target.holidayList(saturday, monday, false));
        check.dates("business days", cpp.get("business days"), () -> target.businessDayList(saturday, monday));
        check.assertNoDifference();
    }

    @Test
    public void codesOfContracts() {
        refused("codes", "IMM, no date", () -> IMM.code(today.add(1)));
        refused("codes", "IMM, no code", () -> IMM.date("A5"));
        refused("codes", "IMM, no digit", () -> IMM.nextDate("UU"));
        refused("codes", "ASX, no date", () -> ASX.code(today));
        refused("codes", "ASX, no code", () -> ASX.date("A5"));
        refused("codes", "ECB, no date", () -> ECB.code(today));
        refused("codes", "ECB, no code", () -> ECB.date("ABC15"));
        refused("codes", "ECB, no next code", () -> ECB.nextCode("MAR1"));
        refused("codes", "ECB, too late", () -> ECB.nextDate(new Date(1, Month.January, 2199)));
        final JSONObject cpp = cpp("codes");
        check.date("IMM, lower case", cpp.get("IMM, lower case"), () -> IMM.date("u6"));
        check.date("ASX, lower case", cpp.get("ASX, lower case"), () -> ASX.date("u6"));
        check.date("ECB, lower case", cpp.get("ECB, lower case"), () -> ECB.date("dec16"));
        check.same("IMM, next", cpp.get("IMM, next"), () -> IMM.nextCode("Z9", true, today));
        check.same("ECB, next", cpp.get("ECB, next"), () -> ECB.nextCode("Dec99"));
        check.assertNoDifference();
    }

    @Test
    public void periodsFromText() {
        for (final Object x : reference.getCase("periods").expectedArray()) {
            final JSONObject cpp = (JSONObject) x;
            final String text = cpp.getString("text");
            if (cpp.has("error")) {
                check.error(text, cpp.get("error"), () -> PeriodParser.parse(text));
            } else {
                check.same(text, cpp.getInt("length") + " " + cpp.getString("units"), () -> {
                    final Period p = PeriodParser.parse(text);
                    return p.length() + " " + p.units();
                });
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void conversionsOfPeriods() {
        final Period none = new Period();
        refused("conversions", "days to years", () -> none.years(period(3, TimeUnit.Days)));
        refused("conversions", "weeks to years", () -> none.years(period(3, TimeUnit.Weeks)));
        refused("conversions", "days to months", () -> none.months(period(3, TimeUnit.Days)));
        refused("conversions", "weeks to months", () -> none.months(period(3, TimeUnit.Weeks)));
        refused("conversions", "months to weeks", () -> none.weeks(period(3, TimeUnit.Months)));
        refused("conversions", "years to weeks", () -> none.weeks(period(3, TimeUnit.Years)));
        refused("conversions", "months to days", () -> none.days(period(3, TimeUnit.Months)));
        refused("conversions", "years to days", () -> none.days(period(3, TimeUnit.Years)));
        refused("conversions", "sum", () -> period(1, TimeUnit.Years).add(period(1, TimeUnit.Weeks)));
        refused("conversions", "ratio", () -> period(1, TimeUnit.Months).div(2));
        refused("conversions", "by zero", () -> period(1, TimeUnit.Months).div(0));
        refused("conversions", "comparison", () -> period(1, TimeUnit.Months).lt(period(30, TimeUnit.Days)));
        refused("conversions", "ISO", () -> DateParser.parseISO("2015/09/16"));
        refused("conversions", "ISO, month", () -> DateParser.parseISO("2015-13-16"));
        check.assertNoDifference();
    }

    @Test
    public void datesOutOfRange() {
        final Date first = new Date(1, Month.January, 1901);
        final Date last = new Date(31, Month.December, 2199);
        refused("dates", "early year", () -> new Date(1, Month.January, 1900));
        refused("dates", "late year", () -> new Date(1, Month.January, 2200));
        refused("dates", "month", () -> new Date(1, 13, 2015));
        refused("dates", "day", () -> new Date(31, Month.September, 2015));
        refused("dates", "no day", () -> new Date(0, Month.February, 2016));
        refused("dates", "serial number", () -> new Date(366));
        refused("dates", "days after", () -> last.add(1));
        refused("dates", "weeks after", () -> last.add(period(2, TimeUnit.Weeks)));
        refused("dates", "months after", () -> last.add(period(1, TimeUnit.Months)));
        refused("dates", "years after", () -> last.add(period(1, TimeUnit.Years)));
        refused("dates", "days before", () -> first.sub(1));
        refused("dates", "months before", () -> first.sub(period(1, TimeUnit.Months)));
        refused("dates", "years before", () -> first.sub(period(2, TimeUnit.Years)));
        refused("dates", "no date", () -> new Date().add(10));
        refused("dates", "zeroth", () -> Date.nthWeekday(0, Weekday.Friday, Month.September, 2015));
        refused("dates", "sixth", () -> Date.nthWeekday(6, Weekday.Friday, Month.September, 2015));
        refused("dates", "fifth", () -> Date.nthWeekday(5, Weekday.Friday, Month.September, 2015));
        check.assertNoDifference();
    }

    @Test
    public void ismaOfIrregularSchedules() {
        final Date[] firsts = {new Date(), new Date(15, Month.November, 2015), new Date(15, Month.February, 2016)};
        final Date[] lasts = {new Date(), new Date(15, Month.May, 2017), new Date(15, Month.August, 2017)};
        final JSONArray cpp = reference.getCase("isma").expectedArray();
        int row = 0;
        for (final Date first : firsts) {
            for (final Date last : lasts) {
                final JSONObject e = cpp.getJSONObject(row++);
                final Schedule schedule = new MakeSchedule().from(new Date(5, Month.July, 2015))
                        .to(new Date(5, Month.October, 2017)).withTenor(period(3, TimeUnit.Months))
                        .withCalendar(new Target()).withConvention(BusinessDayConvention.Unadjusted)
                        .withFirstDate(first).withNextToLastDate(last).forwards().schedule();
                final String at = first + " " + last + " ";
                check.dates(at + "dates", e.get("dates"), () -> schedule.dates());
                final DayCounter dc = new ActualActual(ActualActual.Convention.ISMA, schedule);
                for (final Object x : e.getJSONArray("rows")) {
                    final JSONObject r = (JSONObject) x;
                    final Date from = new Date(r.getLong("from"));
                    final Date to = new Date(r.getLong("to"));
                    if (r.has("error")) {
                        check.error(at + from, r.get("error"), () -> dc.yearFraction(from, to));
                    } else {
                        check.value(at + from, r.get("fraction"), () -> dc.yearFraction(from, to));
                        check.value(at + from + " half", r.get("half"),
                                () -> dc.yearFraction(from, from.add((int) (to.sub(from) / 2))));
                    }
                }
                check.error(at + "before", e.get("before"),
                        () -> dc.yearFraction(new Date(5, Month.January, 2010), today));
            }
        }
        final DayCounter plain = new ActualActual(ActualActual.Convention.ISMA);
        refused("isma without schedule", "no reference period", () -> plain.yearFraction(today, later, later, today));
        refused("isma without schedule", "late reference period",
                () -> plain.yearFraction(today, later, today.add(10), today.add(100)));
        check.assertNoDifference();
    }

    @Test
    public void isoFieldsHaveFixedByteOffsets() {
        assertEquals("invalid format", assertThrows(LibraryException.class,
                () -> DateParser.parseISO("2025-1é-01")).getMessage());
    }

    @Test
    public void periodLimitCountsUtf8Bytes() {
        assertEquals("period string length can be at most 50", assertThrows(LibraryException.class,
                () -> PeriodParser.parse(" ".repeat(47) + "é1D")).getMessage());
        assertEquals(new Period(1, TimeUnit.Days), PeriodParser.parse(" ".repeat(46) + "é1D"));
    }
}
