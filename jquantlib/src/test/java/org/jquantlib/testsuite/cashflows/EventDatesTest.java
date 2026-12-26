package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.Event;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.cashflow.FractionalDividend;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.SimpleEvent;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

/** An event has the date it was built with, as in C++ where a date is a value. */
public class EventDatesTest {

    private static Date day() {
        return new Date(16, Month.September, 2015);
    }

    private static List<Event> events(final Date d) {
        return List.of(new FixedDividend(1.0, d), new FractionalDividend(0.01, d), new SimpleCashFlow(1.0, d),
                new SimpleEvent(d),
                new Callability(new Callability.Price(100.0, Callability.Price.Type.Clean), Callability.Type.Call, d));
    }

    @Test
    public void theDateMovesOnAfterwards() {
        final Date d = day();
        final List<Event> events = events(d);
        d.addAssign(180);
        for (final Event event : events) {
            assertEquals(event.getClass().getSimpleName(), day(), event.date());
        }
    }

    @Test
    public void theDateOfAnEventIsACopy() {
        for (final Event event : events(day())) {
            event.date().addAssign(180);
            assertEquals(event.getClass().getSimpleName(), day(), event.date());
        }
    }
}
