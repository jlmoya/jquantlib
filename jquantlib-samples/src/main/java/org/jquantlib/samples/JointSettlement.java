package org.jquantlib.samples;

import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.Malaysia;
import org.jquantlib.time.calendars.Philippines;

/** Find T+2 when both Kuala Lumpur and Manila must be open. */
public final class JointSettlement implements Runnable {
    public record Dates(Date klse, Date pse, Date joint) {}

    public static Dates compute(final Date trade) {
        final var klse = new Malaysia();
        final var pse = new Philippines();
        final var both = new JointCalendar(klse, pse, JointCalendar.JointCalendarRule.JoinHolidays);
        return new Dates(klse.advance(trade, 2, TimeUnit.Days), pse.advance(trade, 2, TimeUnit.Days),
                both.advance(trade, 2, TimeUnit.Days));
    }

    @Override
    public void run() {
        System.out.println("T+2 business days. Count a joint day only when both markets open.");
        System.out.println("Trade       KLSE        PSE         Joint");
        // Philippine Independence Day (June 12) and Malaysia Day (September 16).
        for (final Date trade : new Date[] {new Date(10, Month.June, 2026), new Date(14, Month.September, 2026)}) {
            final Dates dates = compute(trade);
            System.out.printf("%s  %s  %s  %s%n", trade.isoDate(), dates.klse().isoDate(),
                    dates.pse().isoDate(), dates.joint().isoDate());
        }
    }

    public static void main(final String[] args) {
        new JointSettlement().run();
    }
}
