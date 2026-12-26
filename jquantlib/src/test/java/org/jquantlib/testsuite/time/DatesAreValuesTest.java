/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.ECB;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.BespokeCalendar;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/** A date is a value in C++: whoever gets one has a copy of it. */
public class DatesAreValuesTest {

    private static final Period HALF_YEAR = new Period(6, TimeUnit.Months);

    private static Schedule schedule(final Given given, final DateGeneration.Rule rule) {
        return new Schedule(given.day(0), given.day(1800), HALF_YEAR, new NullCalendar(),
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, rule, false, given.day(100),
                given.day(1700));
    }

    private static Date day() {
        return new Date(16, Month.September, 2015);
    }

    @Test
    public void schedules() {
        final DateCopies copies = new DateCopies();
        copies.check("dates", given -> new Schedule(List.of(given.day(0), given.day(200), given.day(400))));
        copies.check("backward", given -> schedule(given, DateGeneration.Rule.Backward));
        copies.check("forward", given -> schedule(given, DateGeneration.Rule.Forward));
        copies.check("until", given -> schedule(new Given(), DateGeneration.Rule.Forward).until(given.day(1000)));
        copies.check("after", given -> schedule(new Given(), DateGeneration.Rule.Forward).after(given.day(1000)));
        copies.check("MakeSchedule", given -> new MakeSchedule().from(given.day(0)).to(given.day(1800))
                .withTenor(HALF_YEAR).withFirstDate(given.day(100)).withNextToLastDate(given.day(1700)));
        copies.check("MakeSchedule with arguments", given -> new MakeSchedule(given.day(0), given.day(1800), HALF_YEAR,
                new NullCalendar(), BusinessDayConvention.Unadjusted));
        copies.assertAllOwned();

        final Schedule s = schedule(new Given(), DateGeneration.Rule.Forward);
        s.at(0).addAssign(1000);
        s.date(0).addAssign(1000);
        assertEquals(day(), s.date(0));
    }

    @Test
    public void holidays() {
        final Calendar calendar = new BespokeCalendar("dates are values");
        final Date d = day();
        calendar.addHoliday(d);
        d.addAssign(1);
        assertTrue(calendar.isHoliday(day()));
        assertFalse(calendar.isHoliday(d));
        calendar.addedHolidays().iterator().next().addAssign(1);
        assertTrue(calendar.isHoliday(day()));
    }

    @Test
    public void datesOfTheEcb() {
        // the maintenance period after this day starts on 28 October 2015
        final Date next = ECB.nextDate(day());
        final String known = ECB.knownDates().toString();
        next.addAssign(1);
        ECB.nextDates(day()).get(0).addAssign(1);
        assertEquals(known, ECB.knownDates().toString());

        final Date d = day();
        ECB.addDate(d);
        d.addAssign(1);
        try {
            assertTrue(ECB.isECBdate(day()));
        } finally {
            ECB.removeDate(day());
        }
        assertEquals(known, ECB.knownDates().toString());
    }

    @Test
    public void timeSeries() {
        final TimeSeries<Double> series = new TimeSeries<>(Double.class);
        final Date d = day();
        for (int i = 0; i < 3; ++i) {
            series.put(d, 1.0 + i);
            d.addAssign(1);
        }
        assertEquals(3, series.size());
        for (int i = 0; i < 3; ++i) {
            assertEquals(Double.valueOf(1.0 + i), series.get(day().add(i)));
        }
        series.firstDate().addAssign(10);
        series.lastDate().addAssign(10);
        assertEquals(day(), series.firstDate());
        assertEquals(day().add(2), series.lastDate());
    }
}
