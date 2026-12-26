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

import org.jquantlib.math.IntervalPrice;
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
    public void knownEcbDatesAreLiveButTheirElementsAreCopies() {
        final var known = ECB.knownDates();
        final Date extra = known.last().add(10);
        ECB.addDate(extra);
        try {
            assertEquals(extra, known.last());
            known.last().inc();
            known.tailSet(extra).iterator().next().inc();
            assertEquals(extra, known.last());
        } finally {
            ECB.removeDate(ECB.knownDates().last());
        }
    }

    @Test
    public void intervalPricesOwnTheirDates() {
        final Date d = day();
        final double[] prices = {1.0};
        final var series = IntervalPrice.makeSeries(Date.class, new Date[] {d}, prices, prices, prices, prices);
        d.inc();
        assertEquals(day(), series.firstKey());
        series.firstKey().inc();
        assertEquals(day(), series.firstKey());
    }

    @Test
    public void timeSeriesKeysAreValues() {
        final TimeSeries<Double> series = new TimeSeries<>(Double.class);
        series.put(day(), 1.0);
        series.firstKey().inc();
        series.lastEntry().getKey().inc();
        series.keySet().iterator().next().inc();
        series.descendingKeySet().first().inc();
        series.entrySet().iterator().next().getKey().inc();
        assertEquals(day(), series.firstDate());
    }

    @Test
    public void timeSeriesViewsKeepKeysAndWriteThrough() {
        final TimeSeries<Double> series = new TimeSeries<>(Double.class);
        final Date lower = day();
        final Date upper = day().add(5);
        final var range = series.subMap(lower, true, upper, false).descendingMap();
        final Date d = day().add(2);
        range.put(d, 2.0);
        d.inc();
        assertEquals(Double.valueOf(2.0), series.get(day().add(2)));
        lower.addAssign(4);
        upper.subAssign(4);
        final var entry = range.entrySet().iterator().next();
        entry.getKey().inc();
        entry.setValue(3.0);
        assertEquals(Double.valueOf(3.0), series.get(day().add(2)));
        final var keys = range.navigableKeySet().descendingSet().tailSet(day(), true);
        keys.ceiling(day()).inc();
        final var it = keys.iterator();
        assertEquals(day().add(2), it.next());
        it.remove();
        assertTrue(series.isEmpty());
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

    @Test
    public void scheduleOwnsTenorAndRegularity() {
        final Date start = new Date(3, Month.January, 2025);
        final Date end = new Date(3, Month.July, 2025);
        final Period month = new Period(1, TimeUnit.Months);
        final Period supplied = new Period(1, TimeUnit.Months);
        final MakeSchedule builder = new MakeSchedule().from(start).to(end).withTenor(supplied);
        supplied.addAssign(month);
        final Schedule schedule = builder.schedule();
        schedule.tenor().addAssign(month);
        schedule.isRegular().clear();
        assertEquals(7, schedule.size());
        assertEquals(month, schedule.tenor());
        assertTrue(schedule.hasIsRegular());
        assertEquals(6, schedule.isRegular().size());
    }

    @Test
    public void scheduleConstructorsCopyTheSuppliedTenor() {
        final Date start = new Date(3, Month.January, 2025);
        final Date end = new Date(3, Month.July, 2025);
        final Period tenor = new Period(1, TimeUnit.Months);
        final Calendar calendar = new NullCalendar();
        final BusinessDayConvention convention = BusinessDayConvention.Unadjusted;
        final MakeSchedule builder = new MakeSchedule(start, end, tenor, calendar, convention);
        final Schedule generated = new Schedule(start, end, tenor, calendar, convention, convention,
                DateGeneration.Rule.Backward, false);
        final Schedule explicit = new Schedule(generated.dates(), calendar, convention, convention, tenor);
        tenor.addAssign(new Period(1, TimeUnit.Months));
        assertEquals(7, builder.schedule().size());
        assertEquals(new Period(1, TimeUnit.Months), generated.tenor());
        assertEquals(new Period(1, TimeUnit.Months), explicit.tenor());
    }
}
