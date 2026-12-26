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
import static org.junit.Assert.assertTrue;
import static org.jquantlib.time.Month.December;
import static org.jquantlib.time.Month.January;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Argentina;
import org.jquantlib.time.calendars.Australia;
import org.jquantlib.time.calendars.Austria;
import org.jquantlib.time.calendars.Botswana;
import org.jquantlib.time.calendars.Canada;
import org.jquantlib.time.calendars.Chile;
import org.jquantlib.time.calendars.CzechRepublic;
import org.jquantlib.time.calendars.Finland;
import org.jquantlib.time.calendars.France;
import org.jquantlib.time.calendars.Germany;
import org.jquantlib.time.calendars.HongKong;
import org.jquantlib.time.calendars.Hungary;
import org.jquantlib.time.calendars.Iceland;
import org.jquantlib.time.calendars.Indonesia;
import org.jquantlib.time.calendars.Italy;
import org.jquantlib.time.calendars.Malaysia;
import org.jquantlib.time.calendars.Norway;
import org.jquantlib.time.calendars.Philippines;
import org.jquantlib.time.calendars.Poland;
import org.jquantlib.time.calendars.Romania;
import org.jquantlib.time.calendars.SaudiArabia;
import org.jquantlib.time.calendars.Singapore;
import org.jquantlib.time.calendars.Slovakia;
import org.jquantlib.time.calendars.SouthAfrica;
import org.jquantlib.time.calendars.Sweden;
import org.jquantlib.time.calendars.Switzerland;
import org.jquantlib.time.calendars.Taiwan;
import org.jquantlib.time.calendars.Thailand;
import org.jquantlib.time.calendars.Turkey;
import org.jquantlib.time.calendars.Ukraine;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

/**
 * The cases that v1.44.1 added to {@code test-suite/calendars.cpp}, under their C++ names. {@link CalendarsTest} has the
 * older ones.
 * <p>
 * The expected days are written {@code "year: day/month day/month"}.
 */
public class NewV1441CalendarCasesTest {

    private static List<Date> days(final String... years) {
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

    private static void checkHolidayList(final Calendar calendar, final Date from, final Date to, final String... expected) {
        assertEquals(new TreeSet<>(days(expected)), new TreeSet<>(Calendar.holidayList(calendar, from, to, false)));
    }

    private static void checkHolidays(final Calendar calendar, final String... expected) {
        for (final Date date : days(expected)) {
            assertTrue(date + " is a business day", calendar.isHoliday(date));
        }
    }

    private static void checkBusinessDays(final Calendar calendar, final String... expected) {
        for (final Date date : days(expected)) {
            assertTrue(date + " is a holiday", calendar.isBusinessDay(date));
        }
    }

    @Test
    public void testUSLiborImpactCalendar() {
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final Calendar liborImpact = new UnitedStates(UnitedStates.Market.LiborImpact);
        assertEquals("US with Libor impact", liborImpact.name());
        checkHolidays(settlement, "2020: 3/7");
        checkBusinessDays(liborImpact, "2020: 3/7");
    }

    @Test
    public void testUSNercCalendar() {
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        assertEquals("North American Energy Reliability Council", nerc.name());
        checkHolidays(settlement, "2024: 19/6");
        checkBusinessDays(nerc, "2024: 19/6");
    }

    @Test
    public void testGermanySettlementCalendar() {
        final Calendar settlement = new Germany(Germany.Market.Settlement);
        final Calendar frankfurt = new Germany(Germany.Market.FrankfurtStockExchange);
        assertEquals("German settlement", settlement.name());
        checkHolidays(settlement, "2024: 30/5");
        checkBusinessDays(frankfurt, "2024: 30/5");
    }

    @Test
    public void testGermanyEuwaxCalendar() {
        final Calendar euwax = new Germany(Germany.Market.Euwax);
        final Calendar xetra = new Germany(Germany.Market.Xetra);
        assertEquals("Euwax", euwax.name());
        checkHolidays(euwax, "2024: 20/5");
        checkBusinessDays(xetra, "2024: 20/5");
    }

    @Test
    @SuppressWarnings("deprecation")
    public void testItaly() {
        final Calendar c = new Italy(Italy.Market.Settlement);
        checkHolidayList(c, new Date(1, January, 2002), new Date(31, December, 2004),
                "2002: 1/1 1/4 25/4 1/5 15/8 1/11 25/12 26/12",
                "2003: 1/1 6/1 21/4 25/4 1/5 2/6 15/8 8/12 25/12 26/12", "2004: 1/1 6/1 12/4 2/6 1/11 8/12");
        checkHolidayList(c, new Date(1, January, 1999), new Date(31, December, 1999),
                "1999: 1/1 6/1 5/4 1/11 8/12 31/12");
        checkHolidayList(c, new Date(1, January, 2028), new Date(31, December, 2028),
                "2028: 6/1 17/4 25/4 1/5 2/6 15/8 4/10 1/11 8/12 25/12 26/12");
        final Calendar exchange = new Italy(Italy.Market.Exchange);
        checkHolidays(c, "2025: 2/6");
        checkBusinessDays(exchange, "2025: 2/6");
    }

    @Test
    public void testHongKong() {
        final Calendar calendar = new HongKong(HongKong.Market.HKEx);
        assertEquals("Hong Kong stock exchange", calendar.name());
        checkHolidays(calendar, "2024: 6/1 7/1 1/1 29/3 1/4 1/5 1/7 1/10 25/12 26/12");
        checkBusinessDays(calendar, "2024: 2/1");
        checkHolidays(calendar, "2004: 22/1 5/4", "2006: 2/1");
        checkHolidayList(calendar, new Date(1, January, 2026), new Date(31, December, 2026),
                "2026: 1/1 17/2 18/2 19/2 3/4 6/4 7/4 1/5 25/5 19/6 1/7 1/10 19/10 25/12");
        checkHolidays(calendar,
                "2004: 23/1 26/5", "2005: 9/2", "2006: 5/5", "2007: 17/2", "2008: 12/5", "2009: 4/4", "2010: 21/5",
                "2011: 3/2", "2012: 10/5", "2013: 17/5", "2014: 31/1", "2015: 19/2", "2016: 8/2", "2017: 3/5",
                "2018: 16/2", "2019: 5/2", "2020: 30/4", "2021: 12/2", "2022: 1/2", "2023: 5/4", "2024: 15/5",
                "2025: 5/5");
    }

    @Test
    public void testArgentinaCalendar() {
        final Calendar calendar = new Argentina();
        checkHolidays(calendar, "2024: 1/1 28/3 29/3 17/6 19/8 24/12");
        checkBusinessDays(calendar, "2024: 2/1");
    }

    @Test
    public void testIndonesiaCalendar() {
        final Calendar calendar = new Indonesia(Indonesia.Market.IDX);
        checkHolidays(calendar, "2024: 1/1 29/3 1/5 1/6 17/8 25/12", "2005: 21/1");
        checkBusinessDays(calendar, "2024: 2/1");
        checkHolidays(calendar,
                "2005: 9/2 11/3 24/5", "2006: 10/1 30/3 24/10", "2007: 19/3 20/12", "2008: 7/2 30/9",
                "2009: 26/1 18/9", "2011: 3/2", "2012: 23/1", "2013: 24/1", "2014: 14/1", "2015: 19/2", "2016: 8/2",
                "2017: 2/1", "2018: 16/2", "2019: 5/2", "2020: 25/3", "2021: 12/2", "2022: 1/2", "2023: 23/1",
                "2024: 8/2", "2025: 27/1", "2026: 16/1");
    }

    @Test
    public void testTaiwanCalendar() {
        final Calendar calendar = new Taiwan(Taiwan.Market.TSEC);
        checkHolidays(calendar, "2024: 1/1 28/2 1/5 10/10 9/2", "2002: 9/2");
        checkBusinessDays(calendar, "2024: 2/1");
        checkHolidays(calendar,
                "2003: 4/6", "2004: 21/1", "2005: 9/2", "2006: 5/4", "2007: 19/2", "2008: 7/2", "2009: 26/1",
                "2010: 13/1", "2011: 2/2", "2012: 23/1", "2013: 11/2", "2014: 31/1", "2015: 18/2", "2016: 8/2",
                "2017: 27/1", "2018: 16/2", "2019: 5/2", "2020: 27/1", "2021: 12/2", "2022: 1/2", "2023: 23/1",
                "2025: 27/1", "2026: 16/2");
    }

    @Test
    public void testThailandCalendar() {
        final Calendar calendar = new Thailand();
        checkHolidays(calendar, "2024: 1/1", "2019: 15/4");
        checkBusinessDays(calendar, "2020: 15/4");
        checkHolidays(calendar, "2020: 4/5", "2024: 3/6 29/7 14/10");
        checkBusinessDays(calendar, "2024: 2/1");
        checkHolidays(calendar,
                "2001: 5/5", "2005: 23/2 23/5 22/7", "2006: 13/2 12/6 11/7", "2007: 5/3 31/5 24/12",
                "2008: 21/2 19/5 17/7", "2009: 9/2", "2010: 1/3", "2011: 18/2", "2012: 2/1 7/5 4/6",
                "2013: 6/5 23/10", "2014: 14/2", "2015: 4/3", "2016: 22/2", "2017: 13/2", "2018: 1/3",
                "2019: 4/5 3/6", "2021: 12/2", "2022: 16/2", "2023: 6/3");
    }

    @Test
    public void testTurkeyCalendar() {
        final Calendar calendar = new Turkey();
        assertEquals("Turkey", calendar.name());
        checkHolidays(calendar, "2024: 1/1 23/4 1/5 19/5 15/7 30/8 29/10");
        checkBusinessDays(calendar, "2024: 2/1");
        checkHolidays(calendar,
                "2004: 1/2", "2005: 19/1", "2006: 10/1", "2007: 2/1", "2008: 30/9", "2009: 20/9", "2010: 9/9",
                "2011: 9/11", "2012: 18/8", "2013: 7/8", "2014: 27/7", "2015: 17/7", "2016: 5/7", "2017: 25/6",
                "2018: 15/6", "2019: 4/6", "2020: 24/5", "2021: 13/5", "2022: 2/5", "2023: 21/4", "2024: 10/4",
                "2025: 31/3", "2026: 20/3");
    }

    @Test
    public void testBotswanaCalendar() {
        final Calendar calendar = new Botswana();
        checkHolidays(calendar, "2024: 1/5");
        checkBusinessDays(calendar, "2024: 2/5");
    }

    @Test
    public void testCzechRepublicCalendar() {
        final Calendar calendar = new CzechRepublic(CzechRepublic.Market.PSE);
        checkHolidays(calendar, "2024: 28/10");
        checkBusinessDays(calendar, "2024: 29/10");
    }

    @Test
    public void testFinlandCalendar() {
        final Calendar calendar = new Finland();
        checkHolidays(calendar, "2024: 6/12");
        checkBusinessDays(calendar, "2024: 5/12");
    }

    @Test
    public void testHungaryCalendar() {
        final Calendar calendar = new Hungary();
        checkHolidays(calendar, "2024: 15/3");
        checkBusinessDays(calendar, "2024: 14/3");
    }

    @Test
    public void testIcelandCalendar() {
        final Calendar calendar = new Iceland(Iceland.Market.ICEX);
        checkHolidays(calendar, "2024: 17/6");
        checkBusinessDays(calendar, "2024: 18/6");
    }

    @Test
    public void testNorwayCalendar() {
        final Calendar calendar = new Norway();
        checkHolidays(calendar, "2024: 17/5");
        checkBusinessDays(calendar, "2024: 16/5");
    }

    @Test
    public void testPolandCalendars() {
        final Calendar settlement = new Poland(Poland.Market.Settlement);
        final Calendar exchange = new Poland(Poland.Market.WSE);
        checkHolidays(settlement, "2025: 6/1");
        checkHolidays(exchange, "2025: 6/1");
        checkBusinessDays(settlement, "2025: 7/1");
        checkBusinessDays(exchange, "2025: 7/1");
    }

    @Test
    public void testSlovakiaCalendar() {
        final Calendar calendar = new Slovakia(Slovakia.Market.BSSE);
        checkHolidays(calendar, "2025: 1/9");
        checkBusinessDays(calendar, "2025: 2/9");
    }

    @Test
    public void testSouthAfricaCalendar() {
        final Calendar calendar = new SouthAfrica();
        checkHolidays(calendar, "2024: 16/12");
        checkBusinessDays(calendar, "2024: 17/12");
    }

    @Test
    public void testSwedenCalendar() {
        final Calendar calendar = new Sweden();
        checkHolidays(calendar, "2024: 6/6");
        checkBusinessDays(calendar, "2024: 7/6");
    }

    @Test
    public void testUkraineCalendar() {
        final Calendar calendar = new Ukraine(Ukraine.Market.USE);
        checkHolidays(calendar, "2024: 14/10");
        checkBusinessDays(calendar, "2024: 15/10");
    }

    @Test
    public void testSingaporeCalendar() {
        final Calendar calendar = new Singapore();
        checkHolidays(calendar, "2024: 1/1 29/3 1/5 9/8 25/12");
        checkBusinessDays(calendar, "2024: 2/1");
    }

    @Test
    public void testAustriaCalendars() {
        final Calendar settlement = new Austria(Austria.Market.Settlement);
        final Calendar exchange = new Austria(Austria.Market.Exchange);
        checkHolidays(settlement, "2024: 1/1 1/5 26/10");
        checkHolidays(exchange, "2024: 29/3 24/12");
        checkBusinessDays(exchange, "2024: 2/1");
    }

    @Test
    public void testFranceCalendars() {
        final Calendar settlement = new France(France.Market.Settlement);
        final Calendar exchange = new France(France.Market.Exchange);
        checkHolidays(settlement, "2024: 1/1 1/5 14/7");
        checkHolidays(exchange, "2024: 29/3 24/12");
        checkBusinessDays(exchange, "2024: 2/1");
    }

    @Test
    public void testRomaniaCalendars() {
        final Calendar publicCalendar = new Romania(Romania.Market.Public);
        final Calendar exchange = new Romania(Romania.Market.BVB);
        checkHolidays(publicCalendar, "2024: 1/1 24/1 1/5 1/6");
        checkHolidays(exchange, "2014: 1/1");
        checkBusinessDays(exchange, "2024: 3/1");
    }

    @Test
    public void testAustraliaCalendars() {
        final Calendar settlement = new Australia(Australia.Market.Settlement);
        final Calendar exchange = new Australia(Australia.Market.ASX);
        checkHolidays(settlement, "2024: 1/1 26/1 25/4");
        checkHolidays(exchange, "2024: 29/3 10/6");
        checkBusinessDays(exchange, "2024: 2/1");
    }

    @Test
    public void testCanadaCalendars() {
        final Calendar settlement = new Canada(Canada.Market.SETTLEMENT);
        final Calendar exchange = new Canada(Canada.Market.TSX);
        checkHolidays(settlement, "2024: 1/1 19/2 1/7");
        checkHolidays(exchange, "2024: 29/3");
        checkBusinessDays(exchange, "2024: 11/11 2/1");
    }

    @Test
    public void testChileCalendar() {
        final Calendar calendar = new Chile();
        checkHolidays(calendar, "2024: 1/1 29/3 21/5 18/9 19/9");
        checkBusinessDays(calendar, "2024: 2/1");
    }

    @Test
    public void testSwitzerlandCalendar() {
        final Calendar calendar = new Switzerland();
        checkHolidays(calendar, "2024: 1/1 2/1 29/3 1/5 1/8");
        checkBusinessDays(calendar, "2024: 3/1");
    }

    @Test
    public void testSaudiArabiaFoundingDayAndEidHolidays() {
        final Calendar saudi = new SaudiArabia();
        checkHolidays(saudi, "2025: 23/2", "2026: 22/2");
        checkBusinessDays(saudi, "2026: 19/2");
        checkHolidays(saudi, "2015: 21/7");
        checkBusinessDays(saudi, "2015: 16/7 22/7");
        checkHolidays(saudi, "2015: 22/9");
        checkBusinessDays(saudi, "2015: 21/9 28/9");
        checkHolidays(saudi, "2025: 5/6 10/6");
        checkBusinessDays(saudi, "2025: 4/6 11/6");
        checkHolidays(saudi, "2026: 20/3");
        checkBusinessDays(saudi, "2026: 16/3 24/3");
        checkHolidays(saudi, "2026: 25/5");
        checkBusinessDays(saudi, "2026: 21/5 31/5");
    }

    @Test
    public void testMalaysia() {
        final Calendar c = new Malaysia();
        checkHolidayList(c, new Date(1, January, 2024), new Date(31, December, 2025),
                "2024: 1/1 25/1 1/2 12/2 28/3 10/4 11/4 1/5 22/5 3/6 17/6 8/7 16/9 31/10 25/12",
                "2025: 1/1 29/1 30/1 11/2 18/3 31/3 1/4 1/5 12/5 2/6 27/6 1/9 5/9 15/9 16/9 20/10 25/12");
    }

    @Test
    public void testMalaysiaVariableHolidays() {
        final Calendar c = new Malaysia();
        checkHolidays(c,
                "2015: 3/2 19/2", "2016: 24/1 8/2", "2017: 9/2 28/1", "2018: 31/1 16/2", "2019: 21/1 5/2",
                "2020: 9/2 25/1", "2021: 28/1 12/2", "2022: 18/1 1/2", "2023: 5/2 22/1", "2024: 25/1 10/2",
                "2025: 11/2 29/1", "2027: 22/1 6/2", "2026: 17/2");
    }

    @Test
    public void testMalaysiaFixedHolidaysOutsideTabulatedRange() {
        final Calendar c = new Malaysia();
        checkHolidays(c, "2035: 1/1 1/2 1/5 31/8 25/12 16/9");
        checkBusinessDays(c, "2009: 16/9");
    }

    @Test
    public void testPhilippines() {
        final Calendar c = new Philippines();
        checkHolidayList(c, new Date(1, January, 2024), new Date(31, December, 2026),
                "2024: 1/1 9/2 28/3 29/3 9/4 10/4 1/5 12/6 17/6 24/7 23/8 26/8 1/11 24/12 25/12 30/12 31/12",
                "2025: 1/1 29/1 1/4 9/4 17/4 18/4 1/5 12/5 6/6 12/6 21/8 25/8 31/10 8/12 24/12 25/12 30/12",
                "2025: 31/12",
                "2026: 1/1 17/2 20/3 2/4 3/4 9/4 1/5 27/5 12/6 21/8 31/8 2/11 30/11 8/12 24/12 25/12 30/12",
                "2026: 31/12");
    }

    @Test
    public void testPhilippinesTransferredHolidays() {
        final Calendar c = new Philippines();
        checkHolidays(c, "2023: 10/4");
        checkBusinessDays(c, "2023: 30/11");
        checkHolidays(c, "2023: 27/11");
        checkBusinessDays(c, "2024: 21/8");
        checkHolidays(c, "2024: 23/8");
        checkBusinessDays(c, "2021: 31/12");
        checkHolidays(c, "2020: 31/12", "2022: 25/2", "2023: 24/2");
        checkBusinessDays(c, "2025: 25/2");
        checkHolidays(c, "2020: 17/3 18/3");
        checkBusinessDays(c, "2020: 19/3");
    }

    @Test
    public void testPhilippinesFixedHolidaysOutsideTabulatedRange() {
        final Calendar c = new Philippines();
        checkHolidays(c, "2035: 1/1 9/4 1/5 12/6 21/8 27/8 1/11 30/11 25/12 31/12");
        checkBusinessDays(c, "2035: 20/8", "2003: 21/8", "2015: 8/12");
    }
}
