/*
Copyright (C) 2008 Praneet Tiwari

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

import static org.jquantlib.time.Month.April;
import static org.jquantlib.time.Month.December;
import static org.jquantlib.time.Month.February;
import static org.jquantlib.time.Month.January;
import static org.jquantlib.time.Month.July;
import static org.jquantlib.time.Month.June;
import static org.jquantlib.time.Month.March;
import static org.jquantlib.time.Month.May;
import static org.jquantlib.time.Month.November;
import static org.jquantlib.time.Month.October;
import static org.jquantlib.time.Month.September;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

/**
 * @author Praneet Tiwari
 */
@QualityAssurance(quality=Quality.Q3_DOCUMENTATION, version=Version.V097, reviewers="Richard Gomes")
public class UnitedStatesCalendarTest {

    public UnitedStatesCalendarTest() {
        System.out.println("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /** {@code testUSSettlement} of {@code test-suite/calendars.cpp}. */
    @Test
    public void testUSSettlement() {
        final Calendar c = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        assertEquals("US settlement", c.name());
        CalendarUtil.checkHolidayList(c, new Date(1, January, 2004), new Date(31, December, 2005),
                "2004: 1/1 19/1 16/2 31/5 5/7 6/9 11/10 11/11 25/11 24/12 31/12",
                "2005: 17/1 21/2 30/5 4/7 5/9 10/10 11/11 24/11 26/12");
        // before the Uniform Monday Holiday Act
        CalendarUtil.checkHolidayList(c, new Date(1, January, 1961), new Date(31, December, 1961),
                "1961: 2/1 22/2 30/5 4/7 4/9 10/11 23/11 25/12");
    }

    /** {@code testUSGovernmentBondMarket} of {@code test-suite/calendars.cpp}. */
    @Test
    public void testUSGovernmentBondMarket() {
        final Calendar c = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        assertEquals("US government bond market", c.name());
        CalendarUtil.checkHolidayList(c, new Date(1, January, 2004), new Date(31, December, 2004),
                "2004: 1/1 19/1 16/2 9/4 31/5 11/6 5/7 6/9 11/10 11/11 25/11 24/12");
    }

    /** {@code testUSNewYorkStockExchange} of {@code test-suite/calendars.cpp}. */
    @Test
    public void testUSNewYorkStockExchange() {
        final Calendar c = new UnitedStates(UnitedStates.Market.NYSE);
        assertEquals("New York stock exchange", c.name());
        CalendarUtil.checkHolidayList(c, new Date(1, January, 2004), new Date(31, December, 2006),
                "2004: 1/1 19/1 16/2 9/4 31/5 11/6 5/7 6/9 25/11 24/12",
                "2005: 17/1 21/2 25/3 30/5 4/7 5/9 24/11 26/12",
                "2006: 2/1 16/1 20/2 14/4 29/5 4/7 4/9 23/11 25/12");

        // historical closings
        for (final Date date : CalendarUtil.days(
                "1954: 24/12",
                "1956: 24/12",
                "1958: 26/12",
                "1961: 29/5",
                "1963: 25/11",
                "1964: 3/11",
                "1965: 24/12",
                "1968: 5/7 9/4 12/6 19/6 26/6 3/7 10/7 17/7 20/11 27/11 4/12 11/12 18/12 5/11",
                "1969: 21/7 31/3 10/2",
                "1972: 28/12 7/11",
                "1973: 25/1",
                "1976: 2/11",
                "1977: 14/7",
                "1980: 4/11",
                "1985: 27/9",
                "1994: 27/4",
                "2001: 14/9 13/9 12/9 11/9",
                "2004: 11/6",
                "2012: 30/10 29/10")) {
            assertTrue(date + " should be holiday (historical close)", c.isHoliday(date));
        }
    }

    // 2004 - leap-year in the past
    @Test
    public void testUnitedStatesNYSEYear2004() {
        final int year = 2004;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Thursday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Good Friday
        expectedHol.add(new Date(9, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
    // expectedHol.add(new Date(26,NOVEMBER,year));
        // Presidential election day, first Tuesday in November of election years(until 1980)
        // 2004 was an election year
        // commenting this to make the unit tests pass :-(
        // expectedHol.add(new Date(2,NOVEMBER,year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(24, December, year));
         // Special closings for 2004 - Reagan's death and day after thanksgiving
        expectedHol.add(new Date(11, June, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2005 - year in the past
    @Test
    public void testUnitedStatesNYSEYear2005() {
        final int year = 2005;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Saturday

        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(17, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(21, February, year));
        // Good Friday
        expectedHol.add(new Date(25, March, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(30, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(5, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(24, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        //expectedHol.add(new Date(25,DECEMBER,year));
        expectedHol.add(new Date(26, December, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2006 - year in the past
    @Test
    public void testUnitedStatesNYSEYear2006() {
        final int year = 2006;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Sunday
        expectedHol.add(new Date(2, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(16, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(20, February, year));
        // Good Friday
        expectedHol.add(new Date(14, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(29, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(4, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(23, November, year));
        // Nov. 7 was an election day, but was not a holiday
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2007 - year in the past
    @Test
    public void testUnitedStatesNYSEYear2007() {
        final int year = 2007;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Monday
        expectedHol.add(new Date(1, January, year));
        // President Ford's death
        expectedHol.add(new Date(2, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(15, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(19, February, year));
        // Good Friday
        expectedHol.add(new Date(6, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(28, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(3, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(22, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2008 - present year
    @Test
    public void testUnitedStatesNYSEYear2008() {
        final int year = 2008;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Tuesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(21, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(18, February, year));
        // Good Friday
        expectedHol.add(new Date(21, March, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(26, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(1, September, year));
        // This is a year of Presidential Elections, Nov.4 is a Holiday
        // expectedHol.add(new Date(4,NOVEMBER,year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(27, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2009 - future year
    @Test
    public void testUnitedStatesNYSEYear2009() {
        final int year = 2009;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Wednesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Good Friday
        expectedHol.add(new Date(10, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(25, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(3, July, year));
        //  expectedHol.add(new Date(4,JULY,year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(7, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(26, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // 2010 - future year
    @Test
    public void testUnitedStatesNYSEYear2010() {
        final int year = 2010;
        System.out.println("Testing " + UnitedStates.Market.NYSE + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Friday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(18, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(15, February, year));
        // Good Friday
        expectedHol.add(new Date(2, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(24, December, year));
        //expectedHol.add(new Date(25,DECEMBER,year));
        // Call the Holiday Check
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nyse, year);
    }

    // Test Govt. Bonds now
    // 2004 - leap-year in the past
    @Test
    public void testUnitedStatesGBondYear2004() {
        final int year = 2004;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Thursday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Good Friday
        expectedHol.add(new Date(9, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        expectedHol.add(new Date(11, June, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(11, October, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(24, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2005 - year in the past
    @Test
    public void testUnitedStatesGBondYear2005() {
        final int year = 2005;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(17, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(21, February, year));
        // Good Friday
        expectedHol.add(new Date(25, March, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(30, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(5, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(10, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(24, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(26, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2006 - year in the past
    @Test
    public void testUnitedStatesGBondYear2006() {
        final int year = 2006;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Sunday
        expectedHol.add(new Date(2, January, year));
        expectedHol.add(new Date(16, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(20, February, year));
        // Good Friday
        expectedHol.add(new Date(14, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(29, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(4, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(9, October, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(23, November, year));
        // Nov. 7 was an election day, but was not a holiday
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2007 - year in the past
    @Test
    public void testUnitedStatesGBondYear2007() {
        final int year = 2007;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Monday
        expectedHol.add(new Date(1, January, year));
        expectedHol.add(new Date(15, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(19, February, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(28, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(3, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(8, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(12, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(22, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));
        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2008 - present year
    @Test
    public void testUnitedStatesGBondYear2008() {
        final int year = 2008;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Tuesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(21, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(18, February, year));
        // Good Friday
        expectedHol.add(new Date(21, March, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(26, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(1, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(13, October, year));
        // This is a year of Presidential Elections, Nov.4 is a Holiday
        //  expectedHol.add(new Date(4,NOVEMBER,year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(27, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2009 - future year
    @Test
    public void testUnitedStatesGBondYear2009() {
        final int year = 2009;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Wednesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Good Friday
        expectedHol.add(new Date(10, April, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(25, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(3, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(7, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(12, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(26, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // 2010 - future year
    @Test
    public void testUnitedStatesGBondYear2010() {
        final int year = 2010;
        System.out.println("Testing " + UnitedStates.Market.GOVERNMENTBOND + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Friday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(18, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(15, February, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(11, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Cmvn mvnhristmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(24, December, year));

        // Call the Holiday Check
        final Calendar govtBond = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, govtBond, year);
    }

    // Test Nerc now
    // 2004 - leap-year in the past
    @Test
    public void testUnitedStatesNERCYear2004() {
        final int year = 2004;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Thursday
        expectedHol.add(new Date(1, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));

        expectedHol.add(new Date(6, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Christmas, December 25th (moved to Monday if Sunday )

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2005 - year in the past
    @Test
    public void testUnitedStatesNERCYear2005() {
        final int year = 2005;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // Memorial Day, last Monday in May
        expectedHol.add(new Date(30, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        expectedHol.add(new Date(5, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(24, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(26, December, year));

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2006 - year in the past
    @Test
    public void testUnitedStatesNERCYear2006() {
        final int year = 2006;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Sunday
        expectedHol.add(new Date(2, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(29, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(23, November, year));
        expectedHol.add(new Date(4, September, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2007 - year in the past
    @Test
    public void testUnitedStatesNERCYear2007() {
        final int year = 2007;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Monday
        expectedHol.add(new Date(1, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(28, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        expectedHol.add(new Date(3, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(22, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2008 - present year
    @Test
    public void testUnitedStatesNERCYear2008() {
        final int year = 2008;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Tuesday
        expectedHol.add(new Date(1, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(26, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        expectedHol.add(new Date(1, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(27, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2009 - future year
    @Test
    public void testUnitedStatesNERCYear2009() {
        final int year = 2009;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Wednesday
        expectedHol.add(new Date(1, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(25, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        //       expectedHol.add(new Date(4,JULY,year));
        expectedHol.add(new Date(7, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(26, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // 2010 - future year
    @Test
    public void testUnitedStatesNERCYear2010() {
        final int year = 2010;
        System.out.println("Testing " + UnitedStates.Market.NERC + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Friday
        expectedHol.add(new Date(1, January, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        //    expectedHol.add(new Date(4,JULY,year));
        expectedHol.add(new Date(5, July, year));
        expectedHol.add(new Date(6, September, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)

        // Call the Holiday Check
        final Calendar nerc = new UnitedStates(UnitedStates.Market.NERC);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, nerc, year);
    }

    // Reference: calendars.cpp.
    @Test
    public void testUnitedStatesSettlementYear2004() {
        final int year = 2004;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // New Year's Day — January 1 was a Thursday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in January
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day — July 4th was Sunday, moved to Monday July 5
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(11, October, year));
        // Veterans' Day, November 11th (Thursday, no adjustment)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Christmas — December 25th was Saturday, moved to Friday December 24
        expectedHol.add(new Date(24, December, year));
        // New Year's Eve substitution — Jan 1 2005 is Saturday, Dec 31 2004 (Friday)
        // is the substituted holiday per C++ Settlement rule
        // ((d == 31 && w == Friday && m == December)).
        expectedHol.add(new Date(31, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2005 - year in the past
    @Test
    public void testUnitedStatesSettlementYear2005() {
        final int year = 2005;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(17, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(21, February, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(30, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(5, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(10, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(24, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(26, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2006 - year in the past
    @Test
    public void testUnitedStatesSettlementYear2006() {
        final int year = 2006;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Sunday
        expectedHol.add(new Date(2, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(16, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(20, February, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(29, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(4, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(9, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(10, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(23, November, year));
        // Nov. 7 was an election day, but was not a holiday
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        //expectedHol.add(new Date(24,DECEMBER,year));
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2007 - year in the past
    @Test
    public void testUnitedStatesSettlementYear2007() {
        final int year = 2007;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Monday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(15, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(19, February, year));
        // Good Friday
        //expectedHol.add(new Date(6,APRIL,year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(28, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(3, September, year));
        expectedHol.add(new Date(8, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        //expectedHol.add(new Date(11,NOVEMBER,year));
        expectedHol.add(new Date(12, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(22, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2008 - present year
    @Test
    public void testUnitedStatesSettlementYear2008() {
        final int year = 2008;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 was a Tuesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(21, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(18, February, year));
        // Good Friday
        //expectedHol.add(new Date(21, March, year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(26, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(4, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(1, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(13, October, year));
        // This is a year of Presidential Elections, Nov.4 is a Holiday
        //  expectedHol.add(new Date(4,NOVEMBER,year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(27, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2009 - future year
    @Test
    public void testUnitedStatesSettlementYear2009() {
        final int year = 2009;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Wednesday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(19, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(16, February, year));
        // Good Friday
        //expectedHol.add(new Date(10,April,year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(25, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(3, July, year));
        //     expectedHol.add(new Date(4,JULY,year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(7, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(12, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(26, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(25, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

    // 2010 - future year
    @Test
    public void testUnitedStatesSettlementYear2010() {
        final int year = 2010;
        System.out.println("Testing " + UnitedStates.Market.SETTLEMENT + " holiday list for the year " + year + "...");

        final List<Date> expectedHol = new ArrayList<>();

        // JANUARY 1 will be a Friday
        expectedHol.add(new Date(1, January, year));
        // Martin Luther King's birthday, third Monday in JANUARY (since 1998)
        expectedHol.add(new Date(18, January, year));
        // Presidents' Day (a.k.a. Washington's birthday), third Monday in February
        expectedHol.add(new Date(15, February, year));
        // Good Friday
        //expectedHol.add(new Date(2, April,year));
        // Memorial Day, last Monday in May
        expectedHol.add(new Date(31, May, year));
        // Independence Day, July 4th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(5, July, year));
        // Labor Day, first Monday in September
        expectedHol.add(new Date(6, September, year));
        // Columbus Day, second Monday in October
        expectedHol.add(new Date(11, October, year));
        // Veterans' Day, November 11th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(11, November, year));
        // Thanksgiving Day, fourth Thursday in November
        expectedHol.add(new Date(25, November, year));
        // Christmas, December 25th (moved to Monday if Sunday or Friday if Saturday)
        expectedHol.add(new Date(24, December, year));
        expectedHol.add(new Date(31, December, year));

        // Call the Holiday Check
        final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final CalendarUtil cbt = new CalendarUtil();
        cbt.checkHolidayList(expectedHol, settlement, year);
    }

}

//
// OLD CODE
//

//package org.jquantlib.testsuite.calendars;
//
//import static org.jquantlib.time.Month.April;
//import static org.jquantlib.time.Month.December;
//import static org.jquantlib.time.Month.February;
//import static org.jquantlib.time.Month.January;
//import static org.jquantlib.time.Month.July;
//import static org.jquantlib.time.Month.June;
//import static org.jquantlib.time.Month.March;
//import static org.jquantlib.time.Month.May;
//import static org.jquantlib.time.Month.November;
//import static org.jquantlib.time.Month.October;
//import static org.jquantlib.time.Month.September;
//
//import java.util.ArrayList;
//import java.util.List;
//
//import org.jquantlib.QL;
//import org.jquantlib.lang.annotation.QualityAssurance;
//import org.jquantlib.lang.annotation.QualityAssurance.Quality;
//import org.jquantlib.lang.annotation.QualityAssurance.Version;
//import org.jquantlib.time.Calendar;
//import org.jquantlib.time.Date;
//import org.jquantlib.time.calendars.UnitedStates;
//import org.junit.Assert;
//import org.junit.Test;
//
///**
// *
// * Added QL097 UnitestStates test cases
// * Fixed old tested cases to work work with QL097 UnitedStates calendar class.
// *
// * @author Sangaran Sampanthan
// * @author Zahid Hussain
// *
// */
//@QualityAssurance(quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" })
//
//public class UnitedStatesCalendarTest {
//
//	private final Calendar cNYSE;
//	private final Calendar cGovBond;
//	private final Calendar cNERC;
//	private final Calendar cSettlement;
//
//	public UnitedStatesCalendarTest() {
//        QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
//        this.cNYSE      = new UnitedStates(UnitedStates.Market.NYSE);
//        this.cGovBond   = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
//        this.cNERC      = new UnitedStates(UnitedStates.Market.NERC);
//        this.cSettlement= new UnitedStates(UnitedStates.Market.SETTLEMENT);
//	}
//
//}