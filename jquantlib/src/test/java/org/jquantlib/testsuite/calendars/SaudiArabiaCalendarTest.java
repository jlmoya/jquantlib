/*
 Copyright (C) 2008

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

import java.util.stream.Collectors;

import org.jquantlib.QL;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;
import org.jquantlib.time.calendars.SaudiArabia;
import org.junit.Test;

/**
 * @author Joon Tiang
 * @author Renjith Nair
 */
public class SaudiArabiaCalendarTest {

    private final Calendar exchange = new SaudiArabia(SaudiArabia.Market.Tadawul);

    public SaudiArabiaCalendarTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /** Eid, National Day and one-off closures from C++ (time/calendars/full). Weekends and Thursdays are left out. */
    @Test
    public void testSaudiArabiaHolidays() {
        check(2004, "02-01 02-02 02-03 02-04 11-14 11-15 11-16 11-17");
        check(2005, "01-23 01-24 01-25 11-02 11-06 11-07");
        check(2006, "01-09 01-10 01-11 10-22 10-23 10-24 10-25 12-31");
        check(2007, "01-01 01-02 01-03 09-23 10-14 10-15 10-16 12-19 12-23 12-24");
        check(2008, "09-23 09-29 09-30 10-01 12-07 12-08 12-09 12-10");
        check(2009, "09-20 09-21 09-22 09-23 11-29 11-30 12-01");
        check(2010, "09-12 09-13 09-14 11-15 11-16 11-17");
        check(2011, "08-29 08-30 08-31 11-06 11-07 11-08 11-09");
        check(2012, "08-19 08-20 08-21 08-22 09-23 10-28 10-29 10-30 10-31");
    }

    /** Thursday and Friday were the weekend until 28 June 2013, Friday and Saturday since. */
    @Test
    public void testWeekendChange() {
        assertTrue("Saturday 22 June 2013", exchange.isBusinessDay(new Date(22, Month.June, 2013)));
        assertFalse("Thursday 27 June 2013", exchange.isBusinessDay(new Date(27, Month.June, 2013)));
        assertFalse("Friday 28 June 2013", exchange.isBusinessDay(new Date(28, Month.June, 2013)));
        assertFalse("Saturday 29 June 2013", exchange.isBusinessDay(new Date(29, Month.June, 2013)));
        assertTrue("Thursday 4 July 2013", exchange.isBusinessDay(new Date(4, Month.July, 2013)));
    }

    private void check(final int year, final String expected) {
        final String calculated = Calendar.holidayList(exchange,
                        new Date(1, Month.January, year), new Date(31, Month.December, year), false).stream()
                .filter(d -> d.weekday() != Weekday.Thursday)
                .map(d -> String.format("%02d-%02d", d.month().value(), d.dayOfMonth()))
                .collect(Collectors.joining(" "));
        assertEquals("Saudi Arabia " + year, expected, calculated);
    }
}
