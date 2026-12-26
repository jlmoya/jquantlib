/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.commodities;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.experimental.commodities.DateInterval;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Dates in a {@link DateInterval} with and without its ends, intersections, and how it is written. Reference:
 * {@code migration-harness/cpp/probes/experimental/commodities/date_interval_probe.cpp}.
 */
public class DateIntervalTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/commodities/date_interval");
    private static final Date START = new Date(16, Month.September, 2015);
    private static final Date END = new Date(20, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DateInterval interval = new DateInterval(START, END);
    private final DateInterval nothing = new DateInterval();

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    /** In C++ the ends are never inside, whatever the arguments say. */
    @Test
    public void between() {
        final JSONObject cpp = expected("between");
        final DateInterval day = new DateInterval(START, START);
        for (int i = -1; i <= 5; ++i) {
            final Date d = START.add(i);
            final List<Boolean> java = List.of(interval.isDateBetween(d), interval.isDateBetween(d, true),
                    interval.isDateBetween(d, false), interval.isDateBetween(d, true, true),
                    interval.isDateBetween(d, true, false), interval.isDateBetween(d, false, true),
                    interval.isDateBetween(d, false, false), day.isDateBetween(d), nothing.isDateBetween(d));
            assertEquals("day " + i, cpp.getJSONArray(String.valueOf(i)).toList(), java);
        }
        assertEquals(cpp.getJSONArray("null").toList(), List.of(interval.isDateBetween(new Date()),
                nothing.isDateBetween(new Date()), nothing.isDateBetween(new Date(), false)));
    }

    @Test
    public void intersections() {
        final JSONObject cpp = expected("intersections");
        final int[][] others = {{-9, -1}, {-9, 0}, {-9, 2}, {1, 2}, {3, 9}, {4, 9}, {5, 9}, {-9, 9}, {0, 4}};
        for (final int[] o : others) {
            final DateInterval other = new DateInterval(START.add(o[0]), START.add(o[1]));
            final DateInterval both = interval.intersection(other);
            final String name = o[0] + " to " + o[1];
            assertEquals(name, cpp.getJSONArray(name).toList(), List.of(both.toString(),
                    other.intersection(interval).toString(), both.equals(interval), !both.equals(interval),
                    both.equals(new DateInterval())));
        }
        assertEquals(cpp.getJSONArray("nothing").toList(), List.of(interval.intersection(nothing).toString(),
                nothing.intersection(nothing).toString()));
    }

    private void made(final String name, final Date start, final Date end) {
        final String cpp = expected("constructor").getString(name);
        if (cpp.startsWith("error: ")) {
            check.error(name, cpp.substring(7), () -> new DateInterval(start, end));
        } else {
            check.same(name, cpp, () -> new DateInterval(start, end).toString());
        }
    }

    @Test
    public void constructor() {
        made("same day", START, START);
        made("wrong order", END, START);
        made("no start", new Date(), END);
        made("no end", START, new Date());
        made("neither", new Date(), new Date());
        check.assertNoDifference();
    }
}
