/*
 Copyright (C) 2008 Dominik Holenstein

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

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Assert;

/**
 * This is the general test base class for Calendars including generic methods.
 *
 * @author Dominik Holenstein
 */

public class CalendarUtil {

    protected void checkHolidayList(final List<Date> expected, final Calendar calendar, final int year) {

        final List<Date> calculated = Calendar.holidayList(
                calendar,
                new Date(1, Month.January, year),
                new Date(31, Month.December, year),
                false);

        int error = 0;

        final StringBuilder sb = new StringBuilder();
        sb.append("Holidays do not match\n");

        for (final Date date : expected)
            if (!calculated.contains(date)) {
                sb.append("  >> Holiday expected but not calculated: ").append(date.weekday()).append(", ").append(date).append('\n');
                error++;
            }

        for (final Date date : calculated)
            if (!expected.contains(date)) {
                sb.append("  >> Holiday calculated but not expected: ").append(date.weekday()).append(", ").append(date).append('\n');
                error++;
            }

        if (error>0)
            Assert.fail(sb.toString());
    }

    /** Dates written as {@code "year: day/month day/month"}. */
    static List<Date> days(final String... years) {
        final List<Date> result = new ArrayList<>();
        for (final String text : years) {
            final String[] parts = text.split(": ");
            for (final String day : parts[1].split(" ")) {
                final String[] numbers = day.split("/");
                result.add(new Date(Integer.parseInt(numbers[0]), Month.valueOf(Integer.parseInt(numbers[1])),
                        Integer.parseInt(parts[0])));
            }
        }
        return result;
    }

    /** The holidays that are not weekends are the {@link #days(String...)} that are given, and no others. */
    static void checkHolidayList(final Calendar calendar, final Date from, final Date to, final String... expected) {
        assertEquals(new TreeSet<>(days(expected)), new TreeSet<>(Calendar.holidayList(calendar, from, to, false)));
    }
}
