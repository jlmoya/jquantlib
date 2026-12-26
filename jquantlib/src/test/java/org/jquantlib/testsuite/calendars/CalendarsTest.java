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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.Weekday;
import org.jquantlib.time.calendars.BespokeCalendar;
import org.jquantlib.time.calendars.Brazil;
import org.jquantlib.time.calendars.China;
import org.jquantlib.time.calendars.Denmark;
import org.jquantlib.time.calendars.Germany;
import org.jquantlib.time.calendars.India;
import org.jquantlib.time.calendars.Israel;
import org.jquantlib.time.calendars.Italy;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.JointCalendar.JointCalendarRule;
import org.jquantlib.time.calendars.Mexico;
import org.jquantlib.time.calendars.NewZealand;
import org.jquantlib.time.calendars.NorthMacedonia;
import org.jquantlib.time.calendars.Russia;
import org.jquantlib.time.calendars.SouthKorea;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.time.calendars.UnitedStates;
import org.jquantlib.time.calendars.Uzbekistan;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of {@code test-suite/calendars.cpp}. The holiday lists of some calendars are in classes of their own, such as
 * {@link UnitedStatesCalendarTest}, {@link NewV1441CalendarCasesTest} has the cases that v1.44.1 added, and {@link CalendarTest} has further cases for joint calendars.
 */
public class CalendarsTest {

    public CalendarsTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /**
     * Resets shared TARGET / UnitedStates(NYSE) holiday state before every
     * test in this class. Phase 5e.5b-CFC-d-305: with the static-shared
     * {@link Calendar.Impl} refactor every {@code addHoliday}/{@code
     * removeHoliday} now leaks across instances of the same concrete
     * calendar subclass (matching C++ v1.42.1). Without per-test cleanup,
     * one test's mutation can poison another test's "wrong assumption"
     * pre-conditions. {@link Calendar#resetAddedAndRemovedHolidays} mirrors
     * C++ {@code Calendar::resetAddedAndRemovedHolidays}
     * (ql/time/calendar.cpp:79-82).
     */
    @Before
    public void resetCalendarState() {
        new Target().resetAddedAndRemovedHolidays();
        new UnitedStates(UnitedStates.Market.NYSE).resetAddedAndRemovedHolidays();
    }

    @After
    public void resetCalendarStateAfter() {
        new Target().resetAddedAndRemovedHolidays();
        new UnitedStates(UnitedStates.Market.NYSE).resetAddedAndRemovedHolidays();
    }

    /**
     * Tests calendar modification: addHoliday / removeHoliday on a single
     * calendar instance and isolation from other calendar types. Mirrors
     * test-suite/calendars.cpp:73-131. With the Phase 5e.5b-CFC-d-305
     * shared-Impl refactor, the cross-instance assertions now exercise
     * static-shared state per concrete calendar subclass; see also
     * {@link #testModifiedCalendarsShared}.
     */
    @Test
    public void testModifiedCalendars() {
        QL.info("Testing calendar modification...");

        final Calendar c1 = new Target();
        final Calendar c2 = new UnitedStates(UnitedStates.Market.NYSE);
        final Date d1 = new Date(1, Month.May, 2004);    // holiday for both calendars
        final Date d2 = new Date(26, Month.April, 2004); // business day

        assertTrue("wrong assumption — c1.isHoliday(d1)", c1.isHoliday(d1));
        assertTrue("wrong assumption — c1.isBusinessDay(d2)", c1.isBusinessDay(d2));
        assertTrue("wrong assumption — c2.isHoliday(d1)", c2.isHoliday(d1));
        assertTrue("wrong assumption — c2.isBusinessDay(d2)", c2.isBusinessDay(d2));

        // modify the TARGET calendar
        c1.removeHoliday(d1);
        c1.addHoliday(d2);

        if (c1.isHoliday(d1)) {
            fail(d1 + " still a holiday for original TARGET instance");
        }
        if (c1.isBusinessDay(d2)) {
            fail(d2 + " still a business day for original TARGET instance");
        }

        // ...but not other calendars
        if (c2.isBusinessDay(d1)) {
            fail(d1 + " business day for New York");
        }
        if (c2.isHoliday(d2)) {
            fail(d2 + " holiday for New York");
        }

        // restore original holiday set — test the other way around
        c1.addHoliday(d1);
        c1.removeHoliday(d2);

        if (c1.isBusinessDay(d1)) {
            fail(d1 + " still a business day after re-add");
        }
        if (c1.isHoliday(d2)) {
            fail(d2 + " still a holiday after re-remove");
        }
    }

    /**
     * Tests {@link JointCalendar} consistency for the 4-calendar variant
     * (TARGET, UK, NYSE, Japan) over one year starting today, with both
     * JoinHolidays and JoinBusinessDays rules.
     *
     * The 2- and 3-calendar variants are covered by
     * {@link CalendarTest#testJointCalendars()}; this re-asserts the
     * 4-calendar variant in the v1.42.1 form. The variant with a
     * list of five calendars is {@link #testJointCalendars5()}.
     *
     * Reference: test-suite/calendars.cpp:133-205.
     */
    @Test
    public void testJointCalendars4() {
        QL.info("Testing 4-calendar JointCalendar consistency...");

        final Calendar c1 = new Target();
        final Calendar c2 = new UnitedKingdom();
        final Calendar c3 = new UnitedStates(UnitedStates.Market.NYSE);
        final Calendar c4 = new org.jquantlib.time.calendars.Japan();

        final Calendar c1234h = new JointCalendar(c1, c2, c3, c4, JointCalendarRule.JoinHolidays);
        final Calendar c1234b = new JointCalendar(c1, c2, c3, c4, JointCalendarRule.JoinBusinessDays);

        final Date firstDate = Date.todaysDate();
        final Date endDate = firstDate.add(new Period(1, TimeUnit.Years));

        for (Date d = firstDate.clone(); d.lt(endDate); d.inc()) {
            final boolean b1 = c1.isBusinessDay(d);
            final boolean b2 = c2.isBusinessDay(d);
            final boolean b3 = c3.isBusinessDay(d);
            final boolean b4 = c4.isBusinessDay(d);

            assertEquals("JoinHolidays inconsistency at " + d,
                    b1 && b2 && b3 && b4, c1234h.isBusinessDay(d));
            assertEquals("JoinBusinessDays inconsistency at " + d,
                    b1 || b2 || b3 || b4, c1234b.isBusinessDay(d));
        }
    }

    @Test
    public void testEndOfMonth() {
        QL.info("Testing end-of-month calculation...");

        final Calendar c = new Target();
        final Date last = Date.maxDate().sub(new Period(2, TimeUnit.Months));

        for (final Date counter = Date.minDate().clone(); counter.le(last); counter.inc()) {
            final Date eom = c.endOfMonth(counter);

            // check that eom is actually an end-of-month
            if (!c.isEndOfMonth(eom)) {
                fail(eom.weekday() + " " + eom + " is not the last business day in "
                        + eom.month() + " " + eom.year() + " according to " + c.name());
            }

            // check that eom is in the same month as counter
            assertEquals(eom + " is not in the same month as " + counter,
                    counter.month(), eom.month());

            // next business day should be in a different month
            final Date next = c.advance(eom, 1, TimeUnit.Days, BusinessDayConvention.Unadjusted, false);
            assertFalse(next + " is in the same month as " + eom,
                    next.month() == eom.month());
        }
    }

    /**
     * Tests Calendar.businessDaysBetween across the four
     * (includeFirst, includeLast) combinations on the Brazil calendar.
     * Reference: test-suite/calendars.cpp:3578-3651.
     */
    @Test
    public void testBusinessDaysBetween() {
        QL.info("Testing calculation of business days between dates...");

        final Date[] testDates = new Date[] {
                new Date(1, Month.February, 2002),
                new Date(4, Month.February, 2002),
                new Date(16, Month.May, 2003),
                new Date(17, Month.December, 2003),
                new Date(17, Month.December, 2004),
                new Date(19, Month.December, 2005),
                new Date(2, Month.January, 2006),
                new Date(13, Month.March, 2006),
                new Date(15, Month.May, 2006),
                new Date(17, Month.March, 2006),
                new Date(15, Month.May, 2006),
                new Date(26, Month.July, 2006),
                new Date(26, Month.July, 2006),
                new Date(27, Month.July, 2006),
                new Date(29, Month.July, 2006),
                new Date(29, Month.July, 2006),
        };

        // default params: from date included, to excluded
        final long[] expected =
                {1, 321, 152, 251, 252, 10, 48, 42, -38, 38, 51, 0, 1, 2, 0};

        // exclude from, include to
        final long[] expectedIncludeTo =
                {1, 321, 152, 251, 252, 10, 48, 42, -38, 38, 51, 0, 1, 1, 0};

        // include both from and to
        final long[] expectedIncludeAll =
                {2, 322, 153, 252, 253, 11, 49, 43, -39, 39, 52, 1, 2, 2, 0};

        // exclude both from and to
        final long[] expectedExcludeAll =
                {0, 320, 151, 250, 251, 9, 47, 41, -37, 37, 50, 0, 0, 1, 0};

        final Calendar calendar = new Brazil();

        for (int i = 1; i < testDates.length; i++) {
            long calculated = calendar.businessDaysBetween(testDates[i - 1], testDates[i], true, false);
            assertEquals("from " + testDates[i - 1] + " included to " + testDates[i] + " excluded",
                    expected[i - 1], calculated);

            calculated = calendar.businessDaysBetween(testDates[i - 1], testDates[i], false, true);
            assertEquals("from " + testDates[i - 1] + " excluded to " + testDates[i] + " included",
                    expectedIncludeTo[i - 1], calculated);

            calculated = calendar.businessDaysBetween(testDates[i - 1], testDates[i], true, true);
            assertEquals("from " + testDates[i - 1] + " included to " + testDates[i] + " included",
                    expectedIncludeAll[i - 1], calculated);

            calculated = calendar.businessDaysBetween(testDates[i - 1], testDates[i], false, false);
            assertEquals("from " + testDates[i - 1] + " excluded to " + testDates[i] + " excluded",
                    expectedExcludeAll[i - 1], calculated);
        }
    }

    /**
     * Tests Calendar.holidayList over a one-year window using the Germany
     * calendar (mirrors test-suite/calendars.cpp:3857-3890). The C++ test
     * also exercises {@code businessDayList} which is not present in the
     * Java {@link Calendar} API; here we compose the equivalent set manually.
     */
    @Test
    public void testDayLists() {
        QL.info("Testing holidayList...");

        final Calendar germany = new Germany();
        final Date firstDate = Date.todaysDate();
        final Date endDate = firstDate.add(new Period(1, TimeUnit.Years));

        // iterate; every date must be either a holiday or a business day
        // (Java has no businessDayList; check via isBusinessDay)
        final java.util.List<Date> holidays =
                Calendar.holidayList(germany, firstDate, endDate, true);

        // basic invariant: no date appears as both holiday and business day
        for (final Date h : holidays) {
            assertFalse("Date " + h + " is both holiday and business day",
                    germany.isBusinessDay(h));
        }

        // every date must be classifiable
        for (Date d = firstDate.clone(); d.le(endDate); d.inc()) {
            final boolean isHol = germany.isHoliday(d);
            final boolean isBiz = germany.isBusinessDay(d);
            assertTrue("Date " + d + " is neither holiday nor business day",
                    isHol || isBiz);
            assertFalse("Date " + d + " is both holiday and business day",
                    isHol && isBiz);
        }
    }

    @Test
    public void testStartOfMonth() {
        QL.info("Testing start-of-month calculation...");

        final Calendar c = new Target();
        final Date last = Date.maxDate();

        for (final Date counter = Date.minDate().add(new Period(2, TimeUnit.Months)); counter.lt(last); counter.inc()) {
            final Date som = c.startOfMonth(counter);

            // check that som is actually a start-of-month
            if (!c.isStartOfMonth(som)) {
                fail(som.weekday() + " " + som + " is not the first business day in "
                        + som.month() + " " + som.year() + " according to " + c.name());
            }

            // check that som is in the same month as counter
            assertEquals(som + " is not in the same month as " + counter,
                    counter.month(), som.month());

            // previous business day should be in a different month
            final Date prev = c.advance(som, -1, TimeUnit.Days, BusinessDayConvention.Unadjusted, false);
            assertFalse(prev + " is in the same month as " + som,
                    prev.month() == som.month());
        }
    }

    /**
     * Tests {@link BespokeCalendar} basic operations — addWeekend and
     * addHoliday — mirroring v1.42.1 test-suite/calendars.cpp:3653-3764.
     * <p>
     * The C++ test additionally exercises "linked instances" semantics
     * ({@code BespokeCalendar a2 = a1;} where {@code a2} shares state with
     * {@code a1} via {@code shared_ptr<Impl>}). Java has no copy constructor;
     * each {@code new BespokeCalendar(...)} carries its own {@code Impl}. To
     * mirror the shared-state assertions here we exercise weekend/holiday
     * additions against the same instance reference (passing the same object
     * around preserves identity, which is the realistic Java idiom — see
     * {@link BespokeCalendar} javadoc).
     */
    @Test
    public void testBespokeCalendars() {
        QL.info("Testing bespoke calendars...");

        final BespokeCalendar a1 = new BespokeCalendar();
        final BespokeCalendar b1 = new BespokeCalendar();

        final Date testDate1 = new Date(4, Month.October, 2008); // Saturday
        final Date testDate2 = new Date(5, Month.October, 2008); // Sunday
        final Date testDate3 = new Date(6, Month.October, 2008); // Monday
        final Date testDate4 = new Date(7, Month.October, 2008); // Tuesday

        // initial state: no weekends, no holidays — all four dates are business days
        assertTrue(testDate1 + " erroneously detected as holiday", a1.isBusinessDay(testDate1));
        assertTrue(testDate2 + " erroneously detected as holiday", a1.isBusinessDay(testDate2));
        assertTrue(testDate3 + " erroneously detected as holiday", a1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", a1.isBusinessDay(testDate4));

        assertTrue(testDate1 + " erroneously detected as holiday", b1.isBusinessDay(testDate1));
        assertTrue(testDate2 + " erroneously detected as holiday", b1.isBusinessDay(testDate2));
        assertTrue(testDate3 + " erroneously detected as holiday", b1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", b1.isBusinessDay(testDate4));

        // add Sunday as weekend on a1 only
        a1.addWeekend(Weekday.Sunday);

        assertTrue(testDate1 + " erroneously detected as holiday", a1.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a1.isBusinessDay(testDate2));
        assertTrue(testDate3 + " erroneously detected as holiday", a1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", a1.isBusinessDay(testDate4));

        // b1 unaffected
        assertTrue(testDate1 + " erroneously detected as holiday", b1.isBusinessDay(testDate1));
        assertTrue(testDate2 + " erroneously detected as holiday", b1.isBusinessDay(testDate2));
        assertTrue(testDate3 + " erroneously detected as holiday", b1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", b1.isBusinessDay(testDate4));

        // add Monday (testDate3) as a holiday on a1
        a1.addHoliday(testDate3);

        assertTrue(testDate1 + " erroneously detected as holiday", a1.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a1.isBusinessDay(testDate2));
        assertFalse(testDate3 + " (marked as holiday) not detected", a1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", a1.isBusinessDay(testDate4));

        assertTrue(testDate1 + " erroneously detected as holiday", b1.isBusinessDay(testDate1));
        assertTrue(testDate2 + " erroneously detected as holiday", b1.isBusinessDay(testDate2));
        assertTrue(testDate3 + " erroneously detected as holiday", b1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", b1.isBusinessDay(testDate4));

        // The C++ "BespokeCalendar a2 = a1;" branch tests shared_ptr linkage.
        // Java has no copy constructor — mirror the intent by aliasing the
        // same reference (a2 == a1), so addWeekend/addHoliday on a2 are
        // visible through a1 as well.
        final BespokeCalendar a2 = a1;

        a2.addWeekend(Weekday.Saturday);

        assertFalse(testDate1 + " (Saturday) not detected as weekend", a1.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a1.isBusinessDay(testDate2));
        assertFalse(testDate3 + " (marked as holiday) not detected", a1.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", a1.isBusinessDay(testDate4));

        assertFalse(testDate1 + " (Saturday) not detected as weekend", a2.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a2.isBusinessDay(testDate2));
        assertFalse(testDate3 + " (marked as holiday) not detected", a2.isBusinessDay(testDate3));
        assertTrue(testDate4 + " erroneously detected as holiday", a2.isBusinessDay(testDate4));

        a2.addHoliday(testDate4);

        assertFalse(testDate1 + " (Saturday) not detected as weekend", a1.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a1.isBusinessDay(testDate2));
        assertFalse(testDate3 + " (marked as holiday) not detected", a1.isBusinessDay(testDate3));
        assertFalse(testDate4 + " (marked as holiday) not detected", a1.isBusinessDay(testDate4));

        assertFalse(testDate1 + " (Saturday) not detected as weekend", a2.isBusinessDay(testDate1));
        assertFalse(testDate2 + " (Sunday) not detected as weekend", a2.isBusinessDay(testDate2));
        assertFalse(testDate3 + " (marked as holiday) not detected", a2.isBusinessDay(testDate3));
        assertFalse(testDate4 + " (marked as holiday) not detected", a2.isBusinessDay(testDate4));
    }

    /**
     * Mirrors C++ v1.42.1 test-suite/calendars.cpp:3766-3855
     * ({@code testIntradayAddHolidays}, guarded by
     * {@code #ifdef QL_HIGH_RESOLUTION_DATE}).
     *
     * <p>Phase 5e.5b-CFC-d-304: with the intraday-aware {@link Date}
     * constructor in place ({@code Date(d, m, y, h, m, s, ms, mus)}), this
     * test now runs. Day-level identity of {@code Date} (the
     * {@code equals}/{@code hashCode} based on {@code serialNumber} only —
     * see Date.java field-Javadoc on {@code timeOfDayNanos}) gives the
     * same behaviour as the C++ {@code Calendar::addHoliday} explicit
     * normalisation to {@code Date(d.dayOfMonth(), d.month(), d.year())}
     * at ql/time/calendar.cpp:48-52.
     */
    @Test
    public void testIntradayAddHolidays() {
        QL.info("Testing addHolidays with intraday-aware Date...");

        final Calendar c1 = new Target();
        final Calendar c2 = new UnitedStates(UnitedStates.Market.NYSE);

        final Date d1 = new Date(1, Month.May, 2004);                 // holiday for both
        final Date d2 = new Date(26, Month.April, 2004, 0, 0, 1, 1, 0); // business day, intraday

        final Date d1Mock = new Date(1, Month.May, 2004, 1, 1, 0, 0, 0);  // holiday, intraday
        final Date d2Mock = new Date(26, Month.April, 2004);              // business day

        // pre-conditions (mirror C++ lines 3782-3793)
        assertTrue("wrong assumption — c1.isHoliday(d1)", c1.isHoliday(d1));
        assertTrue("wrong assumption — c1.isBusinessDay(d2)", c1.isBusinessDay(d2));
        assertTrue("wrong assumption — c2.isHoliday(d1)", c2.isHoliday(d1));
        assertTrue("wrong assumption — c2.isBusinessDay(d2)", c2.isBusinessDay(d2));

        assertTrue("wrong assumption — c1.isHoliday(d1Mock)", c1.isHoliday(d1Mock));
        assertTrue("wrong assumption — c1.isBusinessDay(d2Mock)", c1.isBusinessDay(d2Mock));
        assertTrue("wrong assumption — c2.isHoliday(d1Mock)", c2.isHoliday(d1Mock));
        assertTrue("wrong assumption — c2.isBusinessDay(d2Mock)", c2.isBusinessDay(d2Mock));

        // modify TARGET — passes the intraday-decorated d2 in to addHoliday
        c1.removeHoliday(d1);
        c1.addHoliday(d2);

        // c1 should now treat d1 as a business day and d2 as a holiday, with
        // and without intraday metadata on the lookup key.
        assertFalse(d1 + " still a holiday for original TARGET instance",
                c1.isHoliday(d1));
        assertFalse(d2 + " still a business day for original TARGET instance",
                c1.isBusinessDay(d2));
        assertFalse(d1Mock + " still a holiday for original TARGET instance and different hours/min/secs",
                c1.isHoliday(d1Mock));
        assertFalse(d2Mock + " still a business day for original TARGET instance and different hours/min/secs",
                c1.isBusinessDay(d2Mock));

        // NYSE is untouched
        assertFalse(d1 + " business day for New York", c2.isBusinessDay(d1));
        assertFalse(d2 + " holiday for New York", c2.isHoliday(d2));
        assertFalse(d1Mock + " business day for New York and different hours/min/secs",
                c2.isBusinessDay(d1Mock));
        assertFalse(d2Mock + " holiday for New York and different hours/min/secs",
                c2.isHoliday(d2Mock));

        // restore — pass intraday-decorated dates for the reverse operation
        c1.addHoliday(d1Mock);
        c1.removeHoliday(d2Mock);

        assertFalse(d1 + " still a business day", c1.isBusinessDay(d1));
        assertFalse(d2 + " still a holiday", c1.isHoliday(d2));
        assertFalse(d1Mock + " still a business day and different hours/min/secs",
                c1.isBusinessDay(d1Mock));
        assertFalse(d2Mock + " still a holiday and different hours/min/secs",
                c1.isHoliday(d2Mock));
    }

    /**
     * Covers the {@code addedHolidays()} / {@code removedHolidays()}
     * std::set checks from test-suite/calendars.cpp:93-103 that were
     * skipped in {@link #testModifiedCalendars()}.
     */
    @Test
    public void testModifiedCalendarsAccessors() {
        QL.info("Testing calendar modification accessors...");

        final Calendar c1 = new Target();
        final Date d1 = new Date(1, Month.May, 2004);    // holiday for TARGET
        final Date d2 = new Date(26, Month.April, 2004); // business day

        assertTrue("wrong assumption — c1.isHoliday(d1)", c1.isHoliday(d1));
        assertTrue("wrong assumption — c1.isBusinessDay(d2)", c1.isBusinessDay(d2));

        c1.removeHoliday(d1);
        c1.addHoliday(d2);

        final java.util.Set<Date> added = c1.addedHolidays();
        final java.util.Set<Date> removed = c1.removedHolidays();

        assertFalse("did not expect to find " + d1 + " in addedHolidays", added.contains(d1));
        assertTrue("expected to find " + d2 + " in addedHolidays", added.contains(d2));
        assertTrue("expected to find " + d1 + " in removedHolidays", removed.contains(d1));
        assertFalse("did not expect to find " + d2 + " in removedHolidays", removed.contains(d2));
    }

    /**
     * Tests {@link JointCalendar} consistency for the 5-calendar variant
     * (TARGET, UK, NYSE, Japan, Germany) constructed from a {@link
     * java.util.List List&lt;Calendar&gt;}, mirroring v1.42.1
     * test-suite/calendars.cpp:140-205 (the {@code cvh} JoinHolidays branch).
     */
    @Test
    public void testJointCalendars5() {
        QL.info("Testing 5-calendar JointCalendar (list constructor)...");

        final Calendar c1 = new Target();
        final Calendar c2 = new UnitedKingdom();
        final Calendar c3 = new UnitedStates(UnitedStates.Market.NYSE);
        final Calendar c4 = new org.jquantlib.time.calendars.Japan();
        final Calendar c5 = new Germany();

        final java.util.List<Calendar> calendarList = new java.util.ArrayList<Calendar>(5);
        calendarList.add(c1);
        calendarList.add(c2);
        calendarList.add(c3);
        calendarList.add(c4);
        calendarList.add(c5);

        final Calendar cvh = new JointCalendar(calendarList, JointCalendarRule.JoinHolidays);

        final Date firstDate = Date.todaysDate();
        final Date endDate = firstDate.add(new Period(1, TimeUnit.Years));

        for (Date d = firstDate.clone(); d.lt(endDate); d.inc()) {
            final boolean b1 = c1.isBusinessDay(d);
            final boolean b2 = c2.isBusinessDay(d);
            final boolean b3 = c3.isBusinessDay(d);
            final boolean b4 = c4.isBusinessDay(d);
            final boolean b5 = c5.isBusinessDay(d);

            assertEquals("JoinHolidays inconsistency at " + d,
                    b1 && b2 && b3 && b4 && b5, cvh.isBusinessDay(d));
        }
    }

    /**
     * Tests cross-instance state sharing for concrete calendar subclasses,
     * mirroring v1.42.1 test-suite/calendars.cpp:111-130. In C++ each
     * concrete calendar constructor installs a {@code static
     * ext::shared_ptr<Impl>}, so a fresh {@code TARGET} reflects mutations
     * made through a sibling {@code TARGET} instance. The Phase
     * 5e.5b-CFC-d-305 Java refactor aligns by routing {@code
     * addedHolidays}/{@code removedHolidays} through static maps keyed by
     * {@code Impl.sharingKey()} (default: {@code getClass()}).
     */
    @Test
    public void testModifiedCalendarsShared() {
        QL.info("Testing cross-instance calendar modification sharing...");

        final Calendar c1 = new Target();
        final Calendar c2 = new UnitedStates(UnitedStates.Market.NYSE);
        final Date d1 = new Date(1, Month.May, 2004);    // holiday for both
        final Date d2 = new Date(26, Month.April, 2004); // business day

        assertTrue("wrong assumption — c1.isHoliday(d1)", c1.isHoliday(d1));
        assertTrue("wrong assumption — c1.isBusinessDay(d2)", c1.isBusinessDay(d2));
        assertTrue("wrong assumption — c2.isHoliday(d1)", c2.isHoliday(d1));
        assertTrue("wrong assumption — c2.isBusinessDay(d2)", c2.isBusinessDay(d2));

        // modify the TARGET calendar through c1
        c1.removeHoliday(d1);
        c1.addHoliday(d2);

        // accessors via c1 must reflect the change
        final java.util.Set<Date> added = c1.addedHolidays();
        final java.util.Set<Date> removed = c1.removedHolidays();
        assertFalse("did not expect to find " + d1 + " in addedHolidays", added.contains(d1));
        assertTrue("expected to find " + d2 + " in addedHolidays", added.contains(d2));
        assertTrue("expected to find " + d1 + " in removedHolidays", removed.contains(d1));
        assertFalse("did not expect to find " + d2 + " in removedHolidays", removed.contains(d2));

        if (c1.isHoliday(d1)) {
            fail(d1 + " still a holiday for original TARGET instance");
        }
        if (c1.isBusinessDay(d2)) {
            fail(d2 + " still a business day for original TARGET instance");
        }

        // C++ test-suite/calendars.cpp:111-115 — any fresh TARGET instance
        // should reflect the mutation made through c1 (shared static Impl).
        final Calendar c3 = new Target();
        if (c3.isHoliday(d1)) {
            fail(d1 + " still a holiday for generic TARGET instance");
        }
        if (c3.isBusinessDay(d2)) {
            fail(d2 + " still a business day for generic TARGET instance");
        }

        // ...but the unrelated NYSE calendar must remain untouched
        if (c2.isBusinessDay(d1)) {
            fail(d1 + " business day for New York");
        }
        if (c2.isHoliday(d2)) {
            fail(d2 + " holiday for New York");
        }

        // C++ test-suite/calendars.cpp:122-130 — restore the original
        // holiday set through c3 (sibling instance); c1 must observe the
        // restoration.
        c3.addHoliday(d1);
        c3.removeHoliday(d2);

        if (c1.isBusinessDay(d1)) {
            fail(d1 + " still a business day after c3 re-add");
        }
        if (c1.isHoliday(d2)) {
            fail(d2 + " still a holiday after c3 re-remove");
        }
    }

    //
    // ============================================================================
    // C++ v1.42.1 calendars.cpp test-case ports — Phase 1 D5-A Round 2
    // ============================================================================
    //

    /** Builds a List&lt;Date&gt; from a varargs Date[]; mirrors the C++ vector init. */
    private static List<Date> dateList(final Date... ds) {
        final List<Date> out = new ArrayList<>(ds.length);
        for (final Date d : ds) {
            out.add(d);
        }
        return out;
    }

    /**
     * Asserts that {@code computed} equals {@code expected} as ordered holiday
     * lists. Mirrors {@code checkHolidays} from test-suite/calendars.cpp
     * (which compares two {@code std::vector<Date>} item by item).
     */
    private static void checkHolidays(final List<Date> computed, final List<Date> expected) {
        // First check for unexpected (computed without expected match)
        for (final Date d : computed) {
            if (!expected.contains(d)) {
                fail("unexpected holiday found: " + d);
            }
        }
        // Then check for missing (expected without computed match)
        for (final Date d : expected) {
            if (!computed.contains(d)) {
                fail("expected holiday not found: " + d);
            }
        }
        // Ensure cardinality matches (covers duplicates)
        assertEquals("holiday list size mismatch", expected.size(), computed.size());
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:373} {@code BOOST_AUTO_TEST_CASE(testSOFR)}.
     *
     * <p>SOFR fixing calendar extends GovernmentBond with full Good Friday
     * closure (no NFP carve-out). Asserts Good Fridays 2017..2031 are
     * holidays for the SOFR calendar.
     */
    @Test
    public void testSOFR() {
        QL.info("Testing holidays for SOFR...");

        final Calendar sofr = new UnitedStates(UnitedStates.Market.SOFR);

        final Date[] goodFridays = {
                new Date(14, Month.April, 2017),
                new Date(30, Month.March, 2018),
                new Date(19, Month.April, 2019),
                new Date(10, Month.April, 2020),
                new Date(2, Month.April, 2021),
                new Date(15, Month.April, 2022),
                new Date(7, Month.April, 2023),
                new Date(29, Month.March, 2024),
                new Date(18, Month.April, 2025),
                new Date(3, Month.April, 2026),
                new Date(26, Month.March, 2027),
                new Date(14, Month.April, 2028),
                new Date(30, Month.March, 2029),
                new Date(19, Month.April, 2030),
                new Date(11, Month.April, 2031),
        };
        for (final Date gf : goodFridays) {
            assertTrue(gf + " should be a holiday for SOFR", sofr.isHoliday(gf));
        }
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:386}
     * {@code BOOST_AUTO_TEST_CASE(testUSFederalReserveJuneteenth)}.
     *
     * <p>Juneteenth observance for the US Federal Reserve calendar — observed
     * since 2022; moved to Monday if Sunday; <b>not</b> moved to Friday if
     * Saturday (unlike NYSE/Settlement/GovernmentBond).
     */
    @Test
    public void testUSFederalReserveJuneteenth() {
        QL.info("Testing holiday occurrence of Juneteenth for US Federal Reserve calendar...");

        final Calendar fedCalendar = new UnitedStates(UnitedStates.Market.FederalReserve);

        final List<Date> expectedHol = new ArrayList<>();
        // Sunday, moved to Monday 20th: (19, June, 2022) skipped
        expectedHol.add(new Date(20, Month.June, 2022));
        expectedHol.add(new Date(19, Month.June, 2023));
        expectedHol.add(new Date(19, Month.June, 2024));
        expectedHol.add(new Date(19, Month.June, 2025));
        // Saturday: (19, June, 2026) skipped
        expectedHol.add(new Date(19, Month.June, 2027));
        expectedHol.add(new Date(19, Month.June, 2028));
        expectedHol.add(new Date(19, Month.June, 2029));
        expectedHol.add(new Date(19, Month.June, 2030));
        expectedHol.add(new Date(19, Month.June, 2031));
        // Saturday: (19, June, 2032) skipped
        // Sunday, moved to Monday 20th: (19, June, 2033) skipped
        expectedHol.add(new Date(20, Month.June, 2033));

        for (final Date holiday : expectedHol) {
            assertTrue(holiday + " should be a holiday for " + fedCalendar.name(),
                    fedCalendar.isHoliday(holiday));
        }

        final Date notMovedToFriday = new Date(18, Month.June, 2027);
        assertFalse(notMovedToFriday + " should not be a holiday for " + fedCalendar.name(),
                fedCalendar.isHoliday(notMovedToFriday));
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:416}
     * {@code BOOST_AUTO_TEST_CASE(testTARGET)}.
     *
     * <p>TARGET holiday list for 1999-2006 (the C++ pre-Eurex era).
     */
    @Test
    public void testTARGET() {
        QL.info("Testing TARGET holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 1999),
                new Date(31, Month.December, 1999),

                new Date(21, Month.April, 2000),
                new Date(24, Month.April, 2000),
                new Date(1, Month.May, 2000),
                new Date(25, Month.December, 2000),
                new Date(26, Month.December, 2000),

                new Date(1, Month.January, 2001),
                new Date(13, Month.April, 2001),
                new Date(16, Month.April, 2001),
                new Date(1, Month.May, 2001),
                new Date(25, Month.December, 2001),
                new Date(26, Month.December, 2001),
                new Date(31, Month.December, 2001),

                new Date(1, Month.January, 2002),
                new Date(29, Month.March, 2002),
                new Date(1, Month.April, 2002),
                new Date(1, Month.May, 2002),
                new Date(25, Month.December, 2002),
                new Date(26, Month.December, 2002),

                new Date(1, Month.January, 2003),
                new Date(18, Month.April, 2003),
                new Date(21, Month.April, 2003),
                new Date(1, Month.May, 2003),
                new Date(25, Month.December, 2003),
                new Date(26, Month.December, 2003),

                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),

                new Date(25, Month.March, 2005),
                new Date(28, Month.March, 2005),
                new Date(26, Month.December, 2005),

                new Date(14, Month.April, 2006),
                new Date(17, Month.April, 2006),
                new Date(1, Month.May, 2006),
                new Date(25, Month.December, 2006),
                new Date(26, Month.December, 2006));

        final Calendar c = new Target();
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 1999), new Date(31, Month.December, 2006), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:471}
     * {@code BOOST_AUTO_TEST_CASE(testGermanyFrankfurt)}.
     *
     * <p>Frankfurt Stock Exchange holiday list for 2003-2004.
     */
    @Test
    public void testGermanyFrankfurt() {
        QL.info("Testing Frankfurt Stock Exchange holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 2003),
                new Date(18, Month.April, 2003),
                new Date(21, Month.April, 2003),
                new Date(1, Month.May, 2003),
                new Date(24, Month.December, 2003),
                new Date(25, Month.December, 2003),
                new Date(26, Month.December, 2003),

                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),
                new Date(24, Month.December, 2004));

        final Calendar c = new Germany(Germany.Market.FrankfurtStockExchange);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2003), new Date(31, Month.December, 2004), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:495}
     * {@code BOOST_AUTO_TEST_CASE(testGermanyEurex)}.
     *
     * <p>Eurex holiday list for 2003-2004. Eurex differs from FrankfurtStockExchange
     * by also closing on 31 December.
     */
    @Test
    public void testGermanyEurex() {
        QL.info("Testing Eurex holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 2003),
                new Date(18, Month.April, 2003),
                new Date(21, Month.April, 2003),
                new Date(1, Month.May, 2003),
                new Date(24, Month.December, 2003),
                new Date(25, Month.December, 2003),
                new Date(26, Month.December, 2003),
                new Date(31, Month.December, 2003),

                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),
                new Date(24, Month.December, 2004),
                new Date(31, Month.December, 2004));

        final Calendar c = new Germany(Germany.Market.Eurex);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2003), new Date(31, Month.December, 2004), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:521}
     * {@code BOOST_AUTO_TEST_CASE(testGermanyXetra)}.
     *
     * <p>Xetra holiday list for 2003-2004. Xetra differs from Eurex by
     * <b>not</b> closing on 31 December.
     */
    @Test
    public void testGermanyXetra() {
        QL.info("Testing Xetra holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 2003),
                new Date(18, Month.April, 2003),
                new Date(21, Month.April, 2003),
                new Date(1, Month.May, 2003),
                new Date(24, Month.December, 2003),
                new Date(25, Month.December, 2003),
                new Date(26, Month.December, 2003),

                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),
                new Date(24, Month.December, 2004));

        final Calendar c = new Germany(Germany.Market.Xetra);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2003), new Date(31, Month.December, 2004), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:545}
     * {@code BOOST_AUTO_TEST_CASE(testUKSettlement)}.
     *
     * <p>UK Settlement holiday list for 2004-2007.
     */
    @Test
    public void testUKSettlement() {
        QL.info("Testing UK settlement holiday list...");

        final List<Date> expectedHol = ukYearsList();
        final Calendar c = new UnitedKingdom(UnitedKingdom.Market.Settlement);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2004), new Date(31, Month.December, 2007), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:592}
     * {@code BOOST_AUTO_TEST_CASE(testUKExchange)}.
     *
     * <p>London Stock Exchange holiday list for 2004-2007 (identical to UK
     * Settlement for these years in v1.42.1).
     */
    @Test
    public void testUKExchange() {
        QL.info("Testing London Stock Exchange holiday list...");

        final List<Date> expectedHol = ukYearsList();
        final Calendar c = new UnitedKingdom(UnitedKingdom.Market.Exchange);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2004), new Date(31, Month.December, 2007), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:639}
     * {@code BOOST_AUTO_TEST_CASE(testUKMetals)}.
     *
     * <p>London Metals Exchange holiday list for 2004-2007 (identical to UK
     * Settlement for these years in v1.42.1).
     */
    @Test
    public void testUKMetals() {
        QL.info("Testing London Metals Exchange holiday list...");

        final List<Date> expectedHol = ukYearsList();
        final Calendar c = new UnitedKingdom(UnitedKingdom.Market.Metals);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2004), new Date(31, Month.December, 2007), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Shared expected-holiday list for testUKSettlement / testUKExchange /
     * testUKMetals — v1.42.1 calendars.cpp has identical lists for 2004-2007
     * across all three UK markets.
     */
    private static List<Date> ukYearsList() {
        return dateList(
                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),
                new Date(3, Month.May, 2004),
                new Date(31, Month.May, 2004),
                new Date(30, Month.August, 2004),
                new Date(27, Month.December, 2004),
                new Date(28, Month.December, 2004),

                new Date(3, Month.January, 2005),
                new Date(25, Month.March, 2005),
                new Date(28, Month.March, 2005),
                new Date(2, Month.May, 2005),
                new Date(30, Month.May, 2005),
                new Date(29, Month.August, 2005),
                new Date(26, Month.December, 2005),
                new Date(27, Month.December, 2005),

                new Date(2, Month.January, 2006),
                new Date(14, Month.April, 2006),
                new Date(17, Month.April, 2006),
                new Date(1, Month.May, 2006),
                new Date(29, Month.May, 2006),
                new Date(28, Month.August, 2006),
                new Date(25, Month.December, 2006),
                new Date(26, Month.December, 2006),

                new Date(1, Month.January, 2007),
                new Date(6, Month.April, 2007),
                new Date(9, Month.April, 2007),
                new Date(7, Month.May, 2007),
                new Date(28, Month.May, 2007),
                new Date(27, Month.August, 2007),
                new Date(25, Month.December, 2007),
                new Date(26, Month.December, 2007));
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:686}
     * {@code BOOST_AUTO_TEST_CASE(testItalyExchange)}, which
     * v1.44 removed when it deprecated the calendar.
     *
     * <p>Milan Stock Exchange holiday list for 2002-2004.
     */
    @Test
    @SuppressWarnings("deprecation")
    public void testItalyExchange() {
        QL.info("Testing Milan Stock Exchange holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 2002),
                new Date(29, Month.March, 2002),
                new Date(1, Month.April, 2002),
                new Date(1, Month.May, 2002),
                new Date(15, Month.August, 2002),
                new Date(24, Month.December, 2002),
                new Date(25, Month.December, 2002),
                new Date(26, Month.December, 2002),
                new Date(31, Month.December, 2002),

                new Date(1, Month.January, 2003),
                new Date(18, Month.April, 2003),
                new Date(21, Month.April, 2003),
                new Date(1, Month.May, 2003),
                new Date(15, Month.August, 2003),
                new Date(24, Month.December, 2003),
                new Date(25, Month.December, 2003),
                new Date(26, Month.December, 2003),
                new Date(31, Month.December, 2003),

                new Date(1, Month.January, 2004),
                new Date(9, Month.April, 2004),
                new Date(12, Month.April, 2004),
                new Date(24, Month.December, 2004),
                new Date(31, Month.December, 2004));

        final Calendar c = new Italy(Italy.Market.Exchange);
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2002), new Date(31, Month.December, 2004), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp} (v1.44.1)
     * {@code BOOST_AUTO_TEST_CASE(testBrazil)}.
     *
     * <p>Brazil settlement holiday list for 2005-2006, and a day on which only
     * the exchange is closed.
     */
    @Test
    public void testBrazil() {
        QL.info("Testing Brazil holiday list...");

        final List<Date> expectedHol = dateList(
                // (1, January, 2005) - Saturday
                new Date(7, Month.February, 2005),
                new Date(8, Month.February, 2005),
                new Date(25, Month.March, 2005),
                new Date(21, Month.April, 2005),
                // (1, May, 2005) - Sunday
                new Date(26, Month.May, 2005),
                new Date(7, Month.September, 2005),
                new Date(12, Month.October, 2005),
                new Date(2, Month.November, 2005),
                new Date(15, Month.November, 2005),
                // (25, December, 2005) - Sunday

                // (1, January, 2006) - Sunday
                new Date(27, Month.February, 2006),
                new Date(28, Month.February, 2006),
                new Date(14, Month.April, 2006),
                new Date(21, Month.April, 2006),
                new Date(1, Month.May, 2006),
                new Date(15, Month.June, 2006),
                new Date(7, Month.September, 2006),
                new Date(12, Month.October, 2006),
                new Date(2, Month.November, 2006),
                new Date(15, Month.November, 2006),
                new Date(25, Month.December, 2006));

        final Calendar settlement = new Brazil(Brazil.Market.SETTLEMENT);
        final List<Date> computed = Calendar.holidayList(settlement,
                new Date(1, Month.January, 2005), new Date(31, Month.December, 2006), false);
        checkHolidays(computed, expectedHol);

        final Calendar exchange = new Brazil(Brazil.Market.EXCHANGE);
        final Date christmasEve = new Date(24, Month.December, 2024);
        assertTrue(settlement.isBusinessDay(christmasEve));
        assertTrue(exchange.isHoliday(christmasEve));
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:1343}
     * {@code BOOST_AUTO_TEST_CASE(testDenmark)}.
     *
     * <p>Denmark holiday list for 2020-2022. Exercises (relative to the legacy
     * 2008-era JQuantLib Denmark rules):
     * <ul>
     *   <li>"Day after Ascension" (em+39) — observed since 2009.
     *       Visible at 22-May-2020, 14-May-2021, 27-May-2022.</li>
     *   <li>"General Prayer Day" (em+25) — still active for 2020-2022 (the
     *       2024+ removal does not affect this window).</li>
     *   <li>24-Dec / 31-Dec — always closed when a weekday. Visible at
     *       24-Dec-2020 (Thu), 31-Dec-2020 (Thu), 24-Dec-2021 (Fri),
     *       31-Dec-2021 (Fri).</li>
     * </ul>
     */
    @Test
    public void testDenmark() {
        QL.info("Testing Denmark holiday list...");

        final List<Date> expectedHol = dateList(
                new Date(1, Month.January, 2020),
                new Date(9, Month.April, 2020),
                new Date(10, Month.April, 2020),
                new Date(13, Month.April, 2020),
                new Date(8, Month.May, 2020),
                new Date(21, Month.May, 2020),
                new Date(22, Month.May, 2020),
                new Date(1, Month.June, 2020),
                new Date(5, Month.June, 2020),
                new Date(24, Month.December, 2020),
                new Date(25, Month.December, 2020),
                // Saturday: (26, December, 2020) skipped
                new Date(31, Month.December, 2020),

                new Date(1, Month.January, 2021),
                new Date(1, Month.April, 2021),
                new Date(2, Month.April, 2021),
                new Date(5, Month.April, 2021),
                new Date(30, Month.April, 2021),
                new Date(13, Month.May, 2021),
                new Date(14, Month.May, 2021),
                new Date(24, Month.May, 2021),
                // Saturday: (5, June, 2021) skipped
                new Date(24, Month.December, 2021),
                // Saturday: (25, December, 2021) skipped
                // Sunday: (26, December, 2021) skipped
                new Date(31, Month.December, 2021),

                // Saturday: (1, January, 2022) skipped
                new Date(14, Month.April, 2022),
                new Date(15, Month.April, 2022),
                new Date(18, Month.April, 2022),
                new Date(13, Month.May, 2022),
                new Date(26, Month.May, 2022),
                new Date(27, Month.May, 2022),
                // Sunday: (5, June, 2022) skipped
                new Date(6, Month.June, 2022),
                // Saturday: (24, December, 2022) skipped
                // Sunday: (25, December, 2022) skipped
                new Date(26, Month.December, 2022)
                // Saturday: (31, December, 2022) skipped
                );

        final Calendar c = new Denmark();
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2020), new Date(31, Month.December, 2022), false);
        checkHolidays(computed, expectedHol);
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:3287}
     * {@code BOOST_AUTO_TEST_CASE(testMexicoInaugurationDay)}.
     *
     * <p>Mexican Inauguration Day (1 October every 6 years starting 2024).
     * Exercises the v1.42.1 rule that was missing from the legacy 2008-era
     * Java {@link Mexico} table.
     */
    @Test
    public void testMexicoInaugurationDay() {
        QL.info("Testing Mexican Inauguration Day holiday...");

        // The first five Inauguration Days 2024 and later
        final Date[] inaugurations = {
                new Date(1, Month.October, 2024),
                new Date(1, Month.October, 2030),
                new Date(1, Month.October, 2036),
                new Date(1, Month.October, 2042),
                new Date(1, Month.October, 2048),
        };

        // Some years of non-Inaugurations
        final Date[] workingDays = {
                new Date(1, Month.October, 2018),
                new Date(1, Month.October, 2025),
                new Date(1, Month.October, 2026),
                new Date(1, Month.October, 2027),
                // 2028 falls on a weekend
                new Date(1, Month.October, 2029),
                new Date(1, Month.October, 2031),
                new Date(1, Month.October, 2032),
                // 2033 and 2034 fall on weekends
                new Date(1, Month.October, 2035),
        };

        final Calendar mexico = new Mexico();
        for (final Date holiday : inaugurations) {
            assertTrue("Expected an Inauguration Day holiday in the Mexican calendar for date " + holiday,
                    mexico.isHoliday(holiday));
        }
        for (final Date workingDay : workingDays) {
            assertTrue("Did not expect a holiday in the Mexican calendar for date " + workingDay,
                    mexico.isBusinessDay(workingDay));
        }
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:3326}
     * {@code BOOST_AUTO_TEST_CASE(testNewZealand)}.
     *
     * <p>Exercises the v1.42.1 NewZealand rules that were missing from the
     * legacy 2008-era Java {@link NewZealand}:
     * <ul>
     *   <li>{@link NewZealand.Market#Auckland}/{@link NewZealand.Market#Wellington} markets</li>
     *   <li>Post-2013 Waitangi / ANZAC Monday-move when on a weekend</li>
     *   <li>Different Anniversary Day for the two markets</li>
     * </ul>
     */
    @Test
    public void testNewZealand() {
        QL.info("Testing a few holiday rules for New Zealand...");

        final Calendar auckland = new NewZealand(NewZealand.Market.Auckland);
        final Calendar wellington = new NewZealand(NewZealand.Market.Wellington);

        for (final Calendar calendar : new Calendar[] { auckland, wellington }) {
            // mid-week New Year's day
            assertTrue(calendar.isHoliday(new Date(1, Month.January, 2025)));
            assertTrue(calendar.isHoliday(new Date(2, Month.January, 2025)));
            assertTrue(calendar.isBusinessDay(new Date(3, Month.January, 2025)));
            // New Year's day on Sunday
            assertTrue(calendar.isHoliday(new Date(1, Month.January, 2023)));
            assertTrue(calendar.isHoliday(new Date(2, Month.January, 2023)));
            assertTrue(calendar.isHoliday(new Date(3, Month.January, 2023)));
            assertTrue(calendar.isBusinessDay(new Date(4, Month.January, 2023)));
            // New Year's day on Saturday
            assertTrue(calendar.isHoliday(new Date(1, Month.January, 2022)));
            assertTrue(calendar.isHoliday(new Date(2, Month.January, 2022)));
            assertTrue(calendar.isHoliday(new Date(3, Month.January, 2022)));
            assertTrue(calendar.isHoliday(new Date(4, Month.January, 2022)));
            assertTrue(calendar.isBusinessDay(new Date(5, Month.January, 2022)));
            // New Year's day on Friday
            assertTrue(calendar.isHoliday(new Date(1, Month.January, 2027)));
            assertTrue(calendar.isHoliday(new Date(2, Month.January, 2027)));
            assertTrue(calendar.isHoliday(new Date(3, Month.January, 2027)));
            assertTrue(calendar.isHoliday(new Date(4, Month.January, 2027)));
            assertTrue(calendar.isBusinessDay(new Date(5, Month.January, 2027)));

            // mid-week Christmas day
            assertTrue(calendar.isHoliday(new Date(25, Month.December, 2024)));
            assertTrue(calendar.isHoliday(new Date(26, Month.December, 2024)));
            assertTrue(calendar.isBusinessDay(new Date(27, Month.December, 2024)));
            // Christmas day on Sunday
            assertTrue(calendar.isHoliday(new Date(25, Month.December, 2022)));
            assertTrue(calendar.isHoliday(new Date(26, Month.December, 2022)));
            assertTrue(calendar.isHoliday(new Date(27, Month.December, 2022)));
            assertTrue(calendar.isBusinessDay(new Date(28, Month.December, 2022)));
            // Christmas day on Saturday
            assertTrue(calendar.isHoliday(new Date(25, Month.December, 2021)));
            assertTrue(calendar.isHoliday(new Date(26, Month.December, 2021)));
            assertTrue(calendar.isHoliday(new Date(27, Month.December, 2021)));
            assertTrue(calendar.isHoliday(new Date(28, Month.December, 2021)));
            assertTrue(calendar.isBusinessDay(new Date(29, Month.December, 2021)));
            // Christmas day on Friday
            assertTrue(calendar.isHoliday(new Date(25, Month.December, 2026)));
            assertTrue(calendar.isHoliday(new Date(26, Month.December, 2026)));
            assertTrue(calendar.isHoliday(new Date(27, Month.December, 2026)));
            assertTrue(calendar.isHoliday(new Date(28, Month.December, 2026)));
            assertTrue(calendar.isBusinessDay(new Date(29, Month.December, 2026)));

            // Waitangi Day is moved to Monday but only since 2013
            assertTrue(calendar.isHoliday(new Date(8, Month.February, 2021)));
            assertTrue(calendar.isHoliday(new Date(7, Month.February, 2022)));
            assertTrue(calendar.isBusinessDay(new Date(8, Month.February, 2010)));
            assertTrue(calendar.isBusinessDay(new Date(7, Month.February, 2011)));

            // The same goes for ANZAC Day
            assertTrue(calendar.isHoliday(new Date(27, Month.April, 2020)));
            assertTrue(calendar.isHoliday(new Date(26, Month.April, 2021)));
            assertTrue(calendar.isBusinessDay(new Date(27, Month.April, 2009)));
            assertTrue(calendar.isBusinessDay(new Date(26, Month.April, 2010)));
        }

        // different Anniversary Day for the two calendars
        assertTrue(auckland.isBusinessDay(new Date(22, Month.January, 2024)));
        assertTrue(wellington.isHoliday(new Date(22, Month.January, 2024)));
        assertTrue(auckland.isHoliday(new Date(29, Month.January, 2024)));
        assertTrue(wellington.isBusinessDay(new Date(29, Month.January, 2024)));
        assertTrue(auckland.isBusinessDay(new Date(19, Month.January, 2026)));
        assertTrue(wellington.isHoliday(new Date(19, Month.January, 2026)));
        assertTrue(auckland.isHoliday(new Date(26, Month.January, 2026)));
        assertTrue(wellington.isBusinessDay(new Date(26, Month.January, 2026)));
        assertTrue(auckland.isBusinessDay(new Date(25, Month.January, 2027)));
        assertTrue(wellington.isHoliday(new Date(25, Month.January, 2027)));
        assertTrue(auckland.isHoliday(new Date(1, Month.February, 2027)));
        assertTrue(wellington.isBusinessDay(new Date(1, Month.February, 2027)));
    }

    @Test
    public void testRussia() {
        QL.info("Testing Russia holiday list...");

        final List<Date> expected = dates(
                "2012: 1/1 2/1 7/1 8/1 14/1 15/1 21/1 22/1 28/1 29/1 4/2 5/2 11/2 12/2 18/2 19/2 23/2 25/2 26/2",
                "2012: 3/3 4/3 8/3 9/3 10/3 17/3 18/3 24/3 25/3 31/3 1/4 7/4 8/4 14/4 15/4 21/4 22/4 29/4 30/4",
                "2012: 1/5 6/5 9/5 13/5 19/5 20/5 26/5 27/5 2/6 3/6 10/6 11/6 12/6 16/6 17/6 23/6 24/6 30/6 1/7",
                "2012: 7/7 8/7 14/7 15/7 21/7 22/7 28/7 29/7 4/8 5/8 11/8 12/8 18/8 19/8 25/8 26/8 1/9 2/9 8/9",
                "2012: 9/9 15/9 16/9 22/9 23/9 29/9 30/9 6/10 7/10 13/10 14/10 20/10 21/10 27/10 28/10 3/11 4/11",
                "2012: 5/11 10/11 11/11 17/11 18/11 24/11 25/11 1/12 2/12 8/12 9/12 15/12 16/12 22/12 23/12",
                "2012: 29/12 30/12 31/12",
                "2013: 1/1 2/1 3/1 4/1 5/1 6/1 7/1 12/1 13/1 19/1 20/1 26/1 27/1 2/2 3/2 9/2 10/2 16/2 17/2 23/2",
                "2013: 24/2 2/3 3/3 8/3 9/3 10/3 16/3 17/3 23/3 24/3 30/3 31/3 6/4 7/4 13/4 14/4 20/4 21/4 27/4",
                "2013: 28/4 1/5 4/5 5/5 9/5 11/5 12/5 18/5 19/5 25/5 26/5 1/6 2/6 8/6 9/6 12/6 15/6 16/6 22/6",
                "2013: 23/6 29/6 30/6 6/7 7/7 13/7 14/7 20/7 21/7 27/7 28/7 3/8 4/8 10/8 11/8 17/8 18/8 24/8",
                "2013: 25/8 31/8 1/9 7/9 8/9 14/9 15/9 21/9 22/9 28/9 29/9 5/10 6/10 12/10 13/10 19/10 20/10",
                "2013: 26/10 27/10 2/11 3/11 4/11 9/11 10/11 16/11 17/11 23/11 24/11 30/11 1/12 7/12 8/12 14/12",
                "2013: 15/12 21/12 22/12 28/12 29/12 31/12",
                "2014: 1/1 2/1 3/1 4/1 5/1 7/1 11/1 12/1 18/1 19/1 25/1 26/1 1/2 2/2 8/2 9/2 15/2 16/2 22/2 23/2",
                "2014: 1/3 2/3 8/3 9/3 10/3 15/3 16/3 22/3 23/3 29/3 30/3 5/4 6/4 12/4 13/4 19/4 20/4 26/4 27/4",
                "2014: 1/5 3/5 4/5 9/5 10/5 11/5 17/5 18/5 24/5 25/5 31/5 1/6 7/6 8/6 12/6 14/6 15/6 21/6 22/6",
                "2014: 28/6 29/6 5/7 6/7 12/7 13/7 19/7 20/7 26/7 27/7 2/8 3/8 9/8 10/8 16/8 17/8 23/8 24/8 30/8",
                "2014: 31/8 6/9 7/9 13/9 14/9 20/9 21/9 27/9 28/9 4/10 5/10 11/10 12/10 18/10 19/10 25/10 26/10",
                "2014: 1/11 2/11 4/11 8/11 9/11 15/11 16/11 22/11 23/11 29/11 30/11 6/12 7/12 13/12 14/12 20/12",
                "2014: 21/12 27/12 28/12 31/12",
                "2015: 1/1 2/1 3/1 4/1 7/1 10/1 11/1 17/1 18/1 24/1 25/1 31/1 1/2 7/2 8/2 14/2 15/2 21/2 22/2",
                "2015: 23/2 28/2 1/3 7/3 8/3 9/3 14/3 15/3 21/3 22/3 28/3 29/3 4/4 5/4 11/4 12/4 18/4 19/4 25/4",
                "2015: 26/4 1/5 2/5 3/5 9/5 10/5 11/5 16/5 17/5 23/5 24/5 30/5 31/5 6/6 7/6 12/6 13/6 14/6 20/6",
                "2015: 21/6 27/6 28/6 4/7 5/7 11/7 12/7 18/7 19/7 25/7 26/7 1/8 2/8 8/8 9/8 15/8 16/8 22/8 23/8",
                "2015: 29/8 30/8 5/9 6/9 12/9 13/9 19/9 20/9 26/9 27/9 3/10 4/10 10/10 11/10 17/10 18/10 24/10",
                "2015: 25/10 31/10 1/11 4/11 7/11 8/11 14/11 15/11 21/11 22/11 28/11 29/11 5/12 6/12 12/12 13/12",
                "2015: 19/12 20/12 26/12 27/12 31/12",
                "2016: 1/1 2/1 3/1 7/1 8/1 9/1 10/1 16/1 17/1 23/1 24/1 30/1 31/1 6/2 7/2 13/2 14/2 21/2 23/2",
                "2016: 27/2 28/2 5/3 6/3 8/3 12/3 13/3 19/3 20/3 26/3 27/3 2/4 3/4 9/4 10/4 16/4 17/4 23/4 24/4",
                "2016: 30/4 1/5 2/5 3/5 7/5 8/5 9/5 14/5 15/5 21/5 22/5 28/5 29/5 4/6 5/6 11/6 12/6 13/6 18/6",
                "2016: 19/6 25/6 26/6 2/7 3/7 9/7 10/7 16/7 17/7 23/7 24/7 30/7 31/7 6/8 7/8 13/8 14/8 20/8 21/8",
                "2016: 27/8 28/8 3/9 4/9 10/9 11/9 17/9 18/9 24/9 25/9 1/10 2/10 8/10 9/10 15/10 16/10 22/10",
                "2016: 23/10 29/10 30/10 4/11 5/11 6/11 12/11 13/11 19/11 20/11 26/11 27/11 3/12 4/12 10/12",
                "2016: 11/12 17/12 18/12 24/12 25/12 30/12 31/12");

        final Calendar c = new Russia(Russia.Market.MOEX);
        checkHolidays(Calendar.holidayList(c, new Date(1, Month.January, 2012), new Date(31, Month.December, 2016), true), expected);

        final Calendar settlement = new Russia(Russia.Market.Settlement);
        final Date holiday = new Date(6, Month.January, 2012);
        assertTrue(settlement.isHoliday(holiday));
        assertTrue(c.isBusinessDay(holiday));
    }

    /**
     * Faithful port of {@code test-suite/calendars.cpp:3406}
     * {@code BOOST_AUTO_TEST_CASE(testTASECalendar)}. Israeli stock exchange
     * (TASE) holiday list for 2013 — exercises the Jewish-calendar tables
     * (Purim, Passover, Memorial Day, Independence Day, Shavuot, Fast Day,
     * Jewish New Year, Yom Kippur, Sukkoth, Simchat Torah) ported from
     * v1.42.1 israel.cpp.
     */
    @Test
    public void testTASECalendar() {
        QL.info("Testing TASE calendar...");

        final List<Date> expected2013 = dateList(
                new Date(24, Month.February, 2013),
                new Date(25, Month.March, 2013),
                new Date(26, Month.March, 2013),
                new Date(31, Month.March, 2013),
                new Date(1, Month.April, 2013),
                new Date(15, Month.April, 2013),
                new Date(16, Month.April, 2013),
                new Date(14, Month.May, 2013),
                new Date(15, Month.May, 2013),
                new Date(16, Month.July, 2013),
                new Date(4, Month.September, 2013),
                new Date(5, Month.September, 2013),
                new Date(18, Month.September, 2013),
                new Date(19, Month.September, 2013),
                new Date(25, Month.September, 2013),
                new Date(26, Month.September, 2013)
        );

        // C++ QuantLib v1.43 moved the TASE weekend from Friday+Saturday to
        // Saturday+Sunday, pinned to 5-Jan-2026. TelAvivImpl::isWeekend now
        // reports the POST-switch weekend unconditionally, while isBusinessDay
        // applies the date-dependent rule. Consequently, for dates before the
        // switch a Friday is a non-business day that isWeekend() no longer
        // calls a weekend, so Calendar.holidayList(..., false) reports every
        // pre-2026 Friday as a holiday.
        //
        // This is upstream behaviour, not a port artifact: the v1.43-generated
        // reference (migration-harness references, time/calendars/all.json)
        // lists 53 Fridays among Israel's 64 holidays for 2021, versus 4 in
        // 2026. Expect them here so the test asserts v1.43 semantics.
        for (Date d = new Date(1, Month.January, 2013);
                d.le(new Date(31, Month.December, 2013));
                d = d.add(1)) {
            if (d.weekday() == Weekday.Friday) {
                expected2013.add(d);
            }
        }
        // ...and by the same token Sunday is now reported as a weekend, so a
        // pre-switch holiday falling on a Sunday is filtered OUT of the list.
        // The v1.43 reference confirms it: Israel's 2021 holidays break down as
        // Fri 53 / Wed 3 / Mon 3 / Tue 3 / Thu 2 — no Sunday entries at all.
        expected2013.removeIf(d -> d.weekday() == Weekday.Sunday);

        final Calendar c = new Israel();
        final List<Date> computed = Calendar.holidayList(c,
                new Date(1, Month.January, 2013),
                new Date(31, Month.December, 2013), false);
        checkHolidays(computed, expected2013);
    }

    @Test
    public void testSHIRCalendar() {
        QL.info("Testing SHIR calendar...");

        final List<Date> expected = dates(
                "2022: 5/5 3/6 26/9 27/9 4/10 5/10 10/10 17/10 1/11 26/12",
                "2023: 2/1 7/3 8/3 5/4 6/4 7/4 10/4 12/4 26/4 26/5 29/5 27/7 15/9 25/9 25/12 26/12",
                "2024: 1/1 27/2 25/3 29/3 22/4 23/4 29/4 14/5 27/5 12/6 13/8 2/10 3/10 4/10 11/10 17/10 24/10",
                "2024: 25/12 26/12",
                "2025: 1/1 14/3 18/4 1/5 26/5 2/6 22/9 23/9 24/9 1/10 2/10 7/10 14/10 25/12 26/12");

        final Calendar c = new Israel(Israel.Market.SHIR);
        checkHolidays(Calendar.holidayList(c, new Date(5, Month.May, 2022), new Date(31, Month.December, 2025), false), expected);
    }

    @Test
    public void testTelborCalendar() {
        QL.info("Testing Telbor calendar...");

        final List<Date> expected = dates(
                "2022: 5/5 30/5 26/9 27/9 5/10 10/10 17/10 26/12",
                "2023: 7/3 8/3 5/4 6/4 12/4 26/4 26/5 29/5 27/7 25/9 25/12 26/12",
                "2024: 1/1 25/3 22/4 23/4 29/4 14/5 27/5 12/6 13/8 3/10 4/10 17/10 24/10 25/12 26/12",
                "2025: 1/1 14/3 1/5 26/5 2/6 23/9 24/9 2/10 7/10 14/10 25/12 26/12");

        final Calendar c = new Israel(Israel.Market.Telbor);
        checkHolidays(Calendar.holidayList(c, new Date(5, Month.May, 2022), new Date(31, Month.December, 2025), false), expected);
    }

    @Test
    public void testChinaSSE() {
        QL.info("Testing China Shanghai Stock Exchange holiday list...");

        final List<Date> expected = dates(
                "2014: 1/1 31/1 3/2 4/2 5/2 6/2 7/4 1/5 2/5 2/6 8/9 1/10 2/10 3/10 6/10 7/10",
                "2015: 1/1 2/1 18/2 19/2 20/2 23/2 24/2 6/4 1/5 22/6 3/9 4/9 1/10 2/10 5/10 6/10 7/10",
                "2016: 1/1 8/2 9/2 10/2 11/2 12/2 4/4 2/5 9/6 10/6 15/9 16/9 3/10 4/10 5/10 6/10 7/10",
                "2017: 2/1 27/1 30/1 31/1 1/2 2/2 3/4 4/4 1/5 29/5 30/5 2/10 3/10 4/10 5/10 6/10",
                "2018: 1/1 15/2 16/2 19/2 20/2 21/2 5/4 6/4 30/4 1/5 18/6 24/9 1/10 2/10 3/10 4/10 5/10 31/12",
                "2019: 1/1 4/2 5/2 6/2 7/2 8/2 5/4 1/5 2/5 3/5 7/6 13/9 1/10 2/10 3/10 4/10 7/10",
                "2020: 1/1 24/1 27/1 28/1 29/1 30/1 31/1 6/4 1/5 4/5 5/5 25/6 26/6 1/10 2/10 5/10 6/10 7/10 8/10",
                "2021: 1/1 11/2 12/2 15/2 16/2 17/2 5/4 3/5 4/5 5/5 14/6 20/9 21/9 1/10 4/10 5/10 6/10 7/10",
                "2022: 3/1 31/1 1/2 2/2 3/2 4/2 4/4 5/4 2/5 3/5 4/5 3/6 12/9 3/10 4/10 5/10 6/10 7/10",
                "2023: 2/1 23/1 24/1 25/1 26/1 27/1 5/4 1/5 2/5 3/5 22/6 23/6 29/9 2/10 3/10 4/10 5/10 6/10",
                "2024: 1/1 9/2 12/2 13/2 14/2 15/2 16/2 4/4 5/4 1/5 2/5 3/5 10/6 16/9 17/9 1/10 2/10 3/10 4/10",
                "2024: 7/10",
                "2025: 1/1 28/1 29/1 30/1 31/1 3/2 4/2 4/4 1/5 2/5 5/5 2/6 1/10 2/10 3/10 6/10 7/10 8/10",
                "2026: 1/1 2/1 16/2 17/2 18/2 19/2 20/2 23/2 6/4 1/5 4/5 5/5 19/6 25/9 1/10 2/10 5/10 6/10 7/10");

        final Calendar c = new China(China.Market.SSE);
        checkHolidays(Calendar.holidayList(c, new Date(1, Month.January, 2014), new Date(31, Month.December, 2026), false), expected);
    }

    @Test
    public void testChinaIB() {
        QL.info("Testing China Inter Bank working weekends list...");

        final List<Date> expected = dates(
                "2014: 26/1 8/2 4/5 28/9 11/10",
                "2015: 4/1 15/2 28/2 6/9 10/10",
                "2016: 6/2 14/2 12/6 18/9 8/10 9/10",
                "2017: 22/1 4/2 1/4 27/5 30/9",
                "2018: 11/2 24/2 8/4 28/4 29/9 30/9 29/12",
                "2019: 2/2 3/2 28/4 5/5 29/9 12/10",
                "2020: 19/1 26/4 9/5 28/6 27/9 10/10",
                "2021: 7/2 20/2 25/4 8/5 18/9 26/9 9/10",
                "2022: 29/1 30/1 2/4 24/4 7/5 8/10 9/10",
                "2023: 28/1 29/1 23/4 6/5 25/6 7/10 8/10",
                "2024: 4/2 18/2 7/4 28/4 11/5 14/9 29/9 12/10",
                "2025: 26/1 8/2 27/4 28/9 11/10",
                "2026: 4/1 14/2 28/2 9/5 20/9 10/10");

        final Calendar c = new China(China.Market.IB);
        final List<Date> workingWeekends = new ArrayList<Date>();
        final Date end = new Date(31, Month.December, 2026);
        for (final Date d = new Date(1, Month.January, 2014); d.le(end); d.inc()) {
            if (c.isBusinessDay(d) && c.isWeekend(d.weekday())) {
                workingWeekends.add(d.clone());
            }
        }
        assertEquals("working weekends", expected, workingWeekends);
    }

    @Test
    public void testSouthKoreanSettlement() {
        QL.info("Testing South-Korean settlement holiday list...");

        final List<Date> expected = dates(
                "2004: 1/1 21/1 22/1 23/1 1/3 5/4 15/4 5/5 26/5 27/9 28/9 29/9",
                "2005: 8/2 9/2 10/2 1/3 5/4 5/5 6/6 15/8 19/9 3/10",
                "2006: 30/1 1/3 1/5 5/5 31/5 6/6 17/7 15/8 3/10 5/10 6/10 25/12",
                "2007: 1/1 19/2 1/3 1/5 24/5 6/6 17/7 15/8 24/9 25/9 26/9 3/10 19/12 25/12",
                "2008: 1/1 6/2 7/2 8/2 9/4 1/5 5/5 12/5 6/6 15/8 15/9 3/10 25/12",
                "2009: 1/1 26/1 27/1 1/5 5/5 2/10 25/12",
                "2010: 1/1 15/2 1/3 5/5 21/5 2/6 21/9 22/9 23/9",
                "2011: 2/2 3/2 4/2 1/3 5/5 10/5 6/6 15/8 12/9 13/9 3/10",
                "2012: 23/1 24/1 1/3 11/4 1/5 28/5 6/6 15/8 1/10 3/10 19/12 25/12",
                "2013: 1/1 11/2 1/3 1/5 17/5 6/6 15/8 18/9 19/9 20/9 3/10 9/10 25/12",
                "2014: 1/1 30/1 31/1 1/5 5/5 6/5 4/6 6/6 15/8 8/9 9/9 10/9 3/10 9/10 25/12",
                "2015: 1/1 18/2 19/2 20/2 1/5 5/5 25/5 14/8 28/9 29/9 9/10 25/12",
                "2016: 1/1 8/2 9/2 10/2 1/3 13/4 5/5 6/6 15/8 14/9 15/9 16/9 3/10",
                "2017: 27/1 30/1 1/3 1/5 3/5 5/5 9/5 6/6 15/8 3/10 4/10 5/10 6/10 9/10 25/12",
                "2018: 1/1 15/2 16/2 1/3 1/5 7/5 22/5 6/6 13/6 15/8 24/9 25/9 26/9 3/10 9/10 25/12",
                "2019: 1/1 4/2 5/2 6/2 1/3 1/5 6/5 6/6 15/8 12/9 13/9 3/10 9/10 25/12",
                "2020: 1/1 24/1 27/1 15/4 30/4 1/5 5/5 17/8 30/9 1/10 2/10 9/10 25/12",
                "2021: 1/1 11/2 12/2 1/3 5/5 19/5 16/8 20/9 21/9 22/9 4/10 11/10",
                "2022: 31/1 1/2 2/2 1/3 9/3 5/5 1/6 6/6 15/8 9/9 12/9 3/10 10/10",
                "2023: 23/1 24/1 1/3 1/5 5/5 29/5 6/6 15/8 28/9 29/9 2/10 3/10 9/10 25/12",
                "2024: 1/1 9/2 12/2 1/3 10/4 1/5 6/5 15/5 6/6 15/8 16/9 17/9 18/9 1/10 3/10 9/10 25/12",
                "2025: 1/1 27/1 28/1 29/1 30/1 3/3 1/5 5/5 6/5 6/6 15/8 3/10 6/10 7/10 8/10 9/10 25/12",
                "2026: 1/1 16/2 17/2 18/2 2/3 1/5 5/5 25/5 17/8 24/9 25/9 5/10 9/10 25/12",
                "2027: 1/1 8/2 9/2 1/3 5/5 13/5 16/8 14/9 15/9 16/9 4/10 11/10 27/12",
                "2028: 26/1 27/1 28/1 1/3 1/5 2/5 5/5 6/6 15/8 2/10 3/10 4/10 5/10 9/10 25/12",
                "2029: 1/1 12/2 13/2 14/2 1/3 1/5 7/5 21/5 6/6 15/8 21/9 24/9 3/10 9/10 25/12",
                "2030: 1/1 4/2 5/2 1/3 1/5 6/5 9/5 6/6 15/8 11/9 12/9 13/9 3/10 9/10 25/12",
                "2031: 1/1 22/1 23/1 24/1 3/3 1/5 5/5 28/5 6/6 15/8 30/9 1/10 2/10 3/10 9/10 25/12",
                "2032: 1/1 10/2 11/2 12/2 1/3 5/5 17/5 16/8 20/9 21/9 4/10 11/10 27/12",
                "2033: 31/1 1/2 2/2 1/3 5/5 6/5 6/6 15/8 7/9 8/9 9/9 3/10 10/10 26/12",
                "2034: 20/2 21/2 1/3 1/5 5/5 25/5 6/6 15/8 26/9 27/9 28/9 3/10 9/10 25/12",
                "2035: 1/1 7/2 8/2 9/2 1/3 1/5 7/5 15/5 6/6 15/8 17/9 18/9 3/10 9/10 25/12",
                "2036: 1/1 28/1 29/1 30/1 3/3 1/5 5/5 6/5 6/6 15/8 3/10 6/10 7/10 9/10 25/12",
                "2037: 1/1 16/2 17/2 2/3 1/5 5/5 22/5 17/8 23/9 24/9 25/9 5/10 9/10 25/12",
                "2038: 1/1 3/2 4/2 5/2 1/3 5/5 11/5 16/8 13/9 14/9 15/9 4/10 11/10 27/12",
                "2039: 24/1 25/1 26/1 1/3 2/5 5/5 6/6 15/8 3/10 4/10 5/10 10/10 26/12",
                "2040: 13/2 14/2 1/3 1/5 7/5 18/5 6/6 15/8 20/9 21/9 3/10 9/10 25/12",
                "2041: 1/1 31/1 1/2 1/3 1/5 6/5 7/5 6/6 15/8 9/9 10/9 11/9 3/10 9/10 25/12",
                "2042: 1/1 21/1 22/1 23/1 3/3 1/5 5/5 26/5 6/6 15/8 29/9 30/9 3/10 9/10 25/12",
                "2043: 1/1 9/2 10/2 11/2 2/3 1/5 5/5 18/5 17/8 16/9 17/9 18/9 5/10 9/10 25/12",
                "2044: 1/1 29/1 1/2 1/3 5/5 6/5 6/6 15/8 3/10 4/10 5/10 6/10 10/10 26/12",
                "2045: 16/2 17/2 1/3 1/5 5/5 24/5 6/6 15/8 25/9 26/9 27/9 3/10 9/10 25/12",
                "2046: 1/1 5/2 6/2 7/2 1/3 1/5 7/5 14/5 6/6 15/8 14/9 17/9 3/10 9/10 25/12",
                "2047: 1/1 25/1 28/1 1/3 1/5 2/5 6/5 6/6 15/8 3/10 4/10 7/10 9/10 25/12",
                "2048: 1/1 13/2 14/2 2/3 1/5 5/5 20/5 17/8 21/9 22/9 23/9 5/10 9/10 25/12",
                "2049: 1/1 1/2 2/2 3/2 1/3 5/5 10/5 16/8 10/9 13/9 4/10 11/10 27/12",
                "2050: 24/1 25/1 1/3 5/5 30/5 6/6 15/8 29/9 30/9 3/10 10/10 26/12");

        final Calendar c = new SouthKorea(SouthKorea.Market.Settlement);
        checkHolidays(Calendar.holidayList(c, new Date(1, Month.January, 2004), new Date(31, Month.December, 2050), false), expected);
    }

    @Test
    public void testKoreaStockExchange() {
        QL.info("Testing Korea Stock Exchange holiday list...");

        final List<Date> expected = dates(
                "2004: 1/1 21/1 22/1 23/1 1/3 5/4 15/4 5/5 26/5 27/9 28/9 29/9 31/12",
                "2005: 8/2 9/2 10/2 1/3 5/4 5/5 6/6 15/8 19/9 3/10 30/12",
                "2006: 30/1 1/3 1/5 5/5 31/5 6/6 17/7 15/8 3/10 5/10 6/10 25/12 29/12",
                "2007: 1/1 19/2 1/3 1/5 24/5 6/6 17/7 15/8 24/9 25/9 26/9 3/10 19/12 25/12 31/12",
                "2008: 1/1 6/2 7/2 8/2 9/4 1/5 5/5 12/5 6/6 15/8 15/9 3/10 25/12 31/12",
                "2009: 1/1 26/1 27/1 1/5 5/5 2/10 25/12 31/12",
                "2010: 1/1 15/2 1/3 5/5 21/5 2/6 21/9 22/9 23/9 31/12",
                "2011: 2/2 3/2 4/2 1/3 5/5 10/5 6/6 15/8 12/9 13/9 3/10 30/12",
                "2012: 23/1 24/1 1/3 11/4 1/5 28/5 6/6 15/8 1/10 3/10 19/12 25/12 31/12",
                "2013: 1/1 11/2 1/3 1/5 17/5 6/6 15/8 18/9 19/9 20/9 3/10 9/10 25/12 31/12",
                "2014: 1/1 30/1 31/1 1/5 5/5 6/5 4/6 6/6 15/8 8/9 9/9 10/9 3/10 9/10 25/12 31/12",
                "2015: 1/1 18/2 19/2 20/2 1/5 5/5 25/5 14/8 28/9 29/9 9/10 25/12 31/12",
                "2016: 1/1 8/2 9/2 10/2 1/3 13/4 5/5 6/5 6/6 15/8 14/9 15/9 16/9 3/10 30/12",
                "2017: 27/1 30/1 1/3 1/5 3/5 5/5 9/5 6/6 15/8 2/10 3/10 4/10 5/10 6/10 9/10 25/12 29/12",
                "2018: 1/1 15/2 16/2 1/3 1/5 7/5 22/5 6/6 13/6 15/8 24/9 25/9 26/9 3/10 9/10 25/12 31/12",
                "2019: 1/1 4/2 5/2 6/2 1/3 1/5 6/5 6/6 15/8 12/9 13/9 3/10 9/10 25/12 31/12",
                "2020: 1/1 24/1 27/1 15/4 30/4 1/5 5/5 17/8 30/9 1/10 2/10 9/10 25/12 31/12",
                "2021: 1/1 11/2 12/2 1/3 5/5 19/5 16/8 20/9 21/9 22/9 4/10 11/10 31/12",
                "2022: 31/1 1/2 2/2 1/3 9/3 5/5 1/6 6/6 15/8 9/9 12/9 3/10 10/10 30/12",
                "2023: 23/1 24/1 1/3 1/5 5/5 29/5 6/6 15/8 28/9 29/9 2/10 3/10 9/10 25/12 29/12",
                "2024: 1/1 9/2 12/2 1/3 10/4 1/5 6/5 15/5 6/6 15/8 16/9 17/9 18/9 1/10 3/10 9/10 25/12 31/12",
                "2025: 1/1 27/1 28/1 29/1 30/1 3/3 1/5 5/5 6/5 6/6 15/8 3/10 6/10 7/10 8/10 9/10 25/12 31/12",
                "2026: 1/1 16/2 17/2 18/2 2/3 1/5 5/5 25/5 17/8 24/9 25/9 5/10 9/10 25/12 31/12",
                "2027: 1/1 8/2 9/2 1/3 5/5 13/5 16/8 14/9 15/9 16/9 4/10 11/10 27/12 31/12",
                "2028: 26/1 27/1 28/1 1/3 1/5 2/5 5/5 6/6 15/8 2/10 3/10 4/10 5/10 9/10 25/12 29/12",
                "2029: 1/1 12/2 13/2 14/2 1/3 1/5 7/5 21/5 6/6 15/8 21/9 24/9 3/10 9/10 25/12 31/12",
                "2030: 1/1 4/2 5/2 1/3 1/5 6/5 9/5 6/6 15/8 11/9 12/9 13/9 3/10 9/10 25/12 31/12",
                "2031: 1/1 22/1 23/1 24/1 3/3 1/5 5/5 28/5 6/6 15/8 30/9 1/10 2/10 3/10 9/10 25/12 31/12",
                "2032: 1/1 10/2 11/2 12/2 1/3 5/5 17/5 16/8 20/9 21/9 4/10 11/10 27/12 31/12",
                "2033: 31/1 1/2 2/2 1/3 5/5 6/5 6/6 15/8 7/9 8/9 9/9 3/10 10/10 26/12 30/12",
                "2034: 20/2 21/2 1/3 1/5 5/5 25/5 6/6 15/8 26/9 27/9 28/9 3/10 9/10 25/12 29/12",
                "2035: 1/1 7/2 8/2 9/2 1/3 1/5 7/5 15/5 6/6 15/8 17/9 18/9 3/10 9/10 25/12 31/12",
                "2036: 1/1 28/1 29/1 30/1 3/3 1/5 5/5 6/5 6/6 15/8 3/10 6/10 7/10 9/10 25/12 31/12",
                "2037: 1/1 16/2 17/2 2/3 1/5 5/5 22/5 17/8 23/9 24/9 25/9 5/10 9/10 25/12 31/12",
                "2038: 1/1 3/2 4/2 5/2 1/3 5/5 11/5 16/8 13/9 14/9 15/9 4/10 11/10 27/12 31/12",
                "2039: 24/1 25/1 26/1 1/3 2/5 5/5 6/6 15/8 3/10 4/10 5/10 10/10 26/12 30/12",
                "2040: 13/2 14/2 1/3 1/5 7/5 18/5 6/6 15/8 20/9 21/9 3/10 9/10 25/12 31/12",
                "2041: 1/1 31/1 1/2 1/3 1/5 6/5 7/5 6/6 15/8 9/9 10/9 11/9 3/10 9/10 25/12 31/12",
                "2042: 1/1 21/1 22/1 23/1 3/3 1/5 5/5 26/5 6/6 15/8 29/9 30/9 3/10 9/10 25/12 31/12",
                "2043: 1/1 9/2 10/2 11/2 2/3 1/5 5/5 18/5 17/8 16/9 17/9 18/9 5/10 9/10 25/12 31/12",
                "2044: 1/1 29/1 1/2 1/3 5/5 6/5 6/6 15/8 3/10 4/10 5/10 6/10 10/10 26/12 30/12",
                "2045: 16/2 17/2 1/3 1/5 5/5 24/5 6/6 15/8 25/9 26/9 27/9 3/10 9/10 25/12 29/12",
                "2046: 1/1 5/2 6/2 7/2 1/3 1/5 7/5 14/5 6/6 15/8 14/9 17/9 3/10 9/10 25/12 31/12",
                "2047: 1/1 25/1 28/1 1/3 1/5 2/5 6/5 6/6 15/8 3/10 4/10 7/10 9/10 25/12 31/12",
                "2048: 1/1 13/2 14/2 2/3 1/5 5/5 20/5 17/8 21/9 22/9 23/9 5/10 9/10 25/12 31/12",
                "2049: 1/1 1/2 2/2 3/2 1/3 5/5 10/5 16/8 10/9 13/9 4/10 11/10 27/12 31/12",
                "2050: 24/1 25/1 1/3 5/5 30/5 6/6 15/8 29/9 30/9 3/10 10/10 26/12 30/12");

        final Calendar c = new SouthKorea(SouthKorea.Market.KRX);
        checkHolidays(Calendar.holidayList(c, new Date(1, Month.January, 2004), new Date(31, Month.December, 2050), false), expected);
    }

    @Test
    public void testNorthMacedoniaRamazanBajram() {
        QL.info("Testing North Macedonia Ramazan Bajram dates...");

        final Calendar c = new NorthMacedonia();
        for (final Date holiday : dates(
                "2026: 20/3",
                "2027: 10/3",
                "2028: 27/2",
                "2029: 15/2",
                "2030: 5/2",
                "2031: 25/1",
                "2032: 14/1",
                "2033: 2/1 23/12",
                "2034: 12/12",
                "2035: 1/12",
                "2036: 19/11")) {
            assertTrue(holiday + " is a business day", c.isHoliday(holiday));
        }
    }

    @Test
    public void testNorthMacedoniaKurbanBajram() {
        QL.info("Testing North Macedonia Kurban Bajram dates...");

        final Calendar c = new NorthMacedonia();
        for (final Date holiday : dates(
                "2026: 27/5",
                "2027: 17/5",
                "2028: 5/5",
                "2029: 24/4",
                "2030: 13/4",
                "2031: 3/4",
                "2032: 22/3",
                "2033: 11/3",
                "2034: 28/2",
                "2035: 18/2",
                "2036: 7/2",
                "2037: 27/1",
                "2038: 16/1",
                "2039: 5/1 26/12",
                "2040: 15/12")) {
            assertTrue(holiday + " is a business day", c.isHoliday(holiday));
        }
    }

    @Test
    public void testUzbekistanRamazonHayit() {
        QL.info("Testing Uzbekistan Ramazon Hayit dates...");

        final Calendar c = new Uzbekistan();
        for (final Date holiday : dates(
                "2026: 20/3",
                "2027: 10/3",
                "2028: 27/2",
                "2029: 15/2",
                "2030: 5/2",
                "2031: 25/1",
                "2032: 14/1",
                "2033: 2/1 23/12",
                "2034: 12/12",
                "2035: 1/12",
                "2036: 19/11")) {
            assertTrue(holiday + " is a business day", c.isHoliday(holiday));
        }
    }

    @Test
    public void testUzbekistanQurbonHayit() {
        QL.info("Testing Uzbekistan Qurbon Hayit dates...");

        final Calendar c = new Uzbekistan();
        for (final Date holiday : dates(
                "2026: 27/5",
                "2027: 17/5",
                "2028: 5/5",
                "2029: 24/4",
                "2030: 13/4",
                "2031: 3/4",
                "2032: 22/3",
                "2033: 11/3",
                "2034: 28/2",
                "2035: 18/2",
                "2036: 7/2",
                "2037: 27/1",
                "2038: 16/1",
                "2039: 5/1 26/12",
                "2040: 15/12")) {
            assertTrue(holiday + " is a business day", c.isHoliday(holiday));
        }
    }

    @Test
    public void testIndia() {
        QL.info("Testing India (NSE) clearing holiday list...");

        final List<Date> expected = dates(
                "2026: 15/1 26/1 19/2 3/3 19/3 26/3 31/3 1/4 3/4 14/4 1/5 28/5 26/6 26/8 14/9 2/10 20/10 10/11",
                "2026: 24/11 25/12");

        final Calendar c = new India();
        checkHolidays(Calendar.holidayList(c, new Date(1, Month.January, 2026), new Date(31, Month.December, 2026), false), expected);

        for (final Date holiday : dates(
                "2005: 21/1", "2006: 11/1", "2007: 1/1", "2008: 6/3", "2009: 8/1", "2010: 1/1", "2011: 2/3", "2012: 20/2",
                "2013: 27/3", "2014: 27/2", "2019: 19/2", "2020: 19/2", "2021: 19/2", "2022: 1/3", "2023: 7/3",
                "2024: 22/1", "2025: 19/2")) {
            assertTrue(holiday + " is a business day", c.isHoliday(holiday));
        }
    }

    /** The dates of one or more years, each given as {@code "year: day/month day/month ..."}. */
    private static List<Date> dates(final String... years) {
        final List<Date> dates = new ArrayList<Date>();
        for (final String year : years) {
            final String[] parts = year.split(" ");
            final int y = Integer.parseInt(parts[0].substring(0, 4));
            for (int i = 1; i < parts.length; i++) {
                final String[] dayMonth = parts[i].split("/");
                dates.add(new Date(Integer.parseInt(dayMonth[0]), Month.valueOf(Integer.parseInt(dayMonth[1])), y));
            }
        }
        return dates;
    }

}
