/*
 Copyright (C) 2008 Renjith Nair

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

package org.jquantlib.time.calendars;

import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;

import static org.jquantlib.time.Month.*;
import static org.jquantlib.time.Weekday.*;

/**
 * Taiwanese calendars.
 * <p>
 * Holidays for the Taiwan stock exchange
 * (data from https://www.twse.com.tw/en/trading/holiday.html):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st</li>
 * <li>Peace Memorial Day, February 28</li>
 * <li>Labor Day, May 1st</li>
 * <li>Double Tenth National Day, October 10th</li>
 * </ul>
 * <p>
 * Other holidays for which no rule is given
 * (data available for 2002-2024 only:)
 * <ul>
 * <li>Chinese Lunar New Year</li>
 * <li>Tomb Sweeping Day</li>
 * <li>Dragon Boat Festival</li>
 * <li>Moon Festival</li>
 * </ul>
 *
 * @author Renjith Nair
 * @author Jia Jia
 * @category calendars
 * @see <a href="http://www.tse.com.tw/en/trading/trading_days.php">Taiwan Stock Exchange</a>
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )

public class Taiwan extends Calendar {

    public Taiwan() {
        this(Market.TSEC);
    }

    //
    // public constructors
    //

    public Taiwan(final Market m) {
        impl = new TsecImpl();
    }

    public enum Market {
        /**
         * Taiwan Stock Exchange
         */
        TSEC
    }

    //
    // private final inner classes
    //

    private final class TsecImpl extends Impl {
        @Override
        public String name() {
            return "Taiwan stock exchange";
        }

        @Override
        public boolean isWeekend(final Weekday w) {
            return w == Saturday || w == Sunday;
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();

            if (isWeekend(w)
                // New Year's Day
                || (d == 1 && m == January)
                // Peace Memorial Day
                || (d == 28 && m == February)
                // Labor Day
                || (d == 1 && m == May)
                // Double Tenth
                || (d == 10 && m == October)
                )
                return false;

            if (y == 2002) {
                // Dragon Boat Festival and Moon Festival fall on Saturday
                if (// Chinese Lunar New Year
                    (d >= 9 && d <= 17 && m == February)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    )
                    return false;
            }

            if (y == 2003) {
                // Tomb Sweeping Day falls on Saturday
                if (// Chinese Lunar New Year
                    ((d >= 31 && m == January) || (d <= 5 && m == February))
                    // Dragon Boat Festival
                    || (d == 4 && m == June)
                    // Moon Festival
                    || (d == 11 && m == September)
                    )
                    return false;
            }

            if (y == 2004) {
                // Tomb Sweeping Day falls on Sunday
                if (// Chinese Lunar New Year
                    (d >= 21 && d <= 26 && m == January)
                    // Dragon Boat Festival
                    || (d == 22 && m == June)
                    // Moon Festival
                    || (d == 28 && m == September)
                    )
                    return false;
            }

            if (y == 2005) {
                // Dragon Boat and Moon Festival fall on Saturday or Sunday
                if (// Chinese Lunar New Year
                    (d >= 6 && d <= 13 && m == February)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // make up for Labor Day, not seen in other years
                    || (d == 2 && m == May)
                    )
                    return false;
            }

            if (y == 2006) {
                // Dragon Boat and Moon Festival fall on Saturday or Sunday
                if (// Chinese Lunar New Year
                    ((d >= 28 && m == January) || (d <= 5 && m == February))
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 31 && m == May)
                    // Moon Festival
                    || (d == 6 && m == October)
                    )
                    return false;
            }

            if (y == 2007) {
                if (// Chinese Lunar New Year
                    (d >= 17 && d <= 25 && m == February)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // adjusted holidays
                    || (d == 6 && m == April)
                    || (d == 18 && m == June)
                    // Dragon Boat Festival
                    || (d == 19 && m == June)
                    // adjusted holiday
                    || (d == 24 && m == September)
                    // Moon Festival
                    || (d == 25 && m == September)
                    )
                    return false;
            }

            if (y == 2008) {
                if (// Chinese Lunar New Year
                    (d >= 4 && d <= 11 && m == February)
                    // Tomb Sweeping Day
                    || (d == 4 && m == April)
                    )
                    return false;
            }

            if (y == 2009) {
                if (// Public holiday
                    (d == 2 && m == January)
                    // Chinese Lunar New Year
                    || (d >= 24 && m == January)
                    // Tomb Sweeping Day
                    || (d == 4 && m == April)
                    // Dragon Boat Festival
                    || ((d == 28 || d == 29) && m == May)
                    // Moon Festival
                    || (d == 3 && m == October)
                    )
                    return false;
            }

            if (y == 2010) {
                if (// Chinese Lunar New Year
                       (d >= 13 && d <= 21 && m == January)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 16 && m == May)
                    // Moon Festival
                    || (d == 22 && m == September)
                    )
                    return false;
            }

            if (y == 2011) {
                if (// Spring Festival
                       (d >= 2 && d <= 7 && m == February)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Labour Day
                    || (d == 2 && m == May)
                    // Dragon Boat Festival
                    || (d == 6 && m == June)
                    // Mid-Autumn Festival
                    || (d == 12 && m == September)
                    )
                    return false;
            }

            if (y == 2012) {
                if (// Spring Festival
                    (d >= 23 && d <= 27 && m == January)
                    // Peace Memorial Day
                    || (d == 27 && m == February)
                    // Children's Day
                    // Tomb Sweeping Day
                    || (d == 4 && m == April)
                    // Labour Day
                    || (d == 1 && m == May)
                    // Dragon Boat Festival
                    || (d == 23 && m == June)
                    // Mid-Autumn Festival
                    || (d == 30 && m == September)
                    // Memorial Day:
                    // Founding of the Republic of China
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2013) {
                if (// Spring Festival
                    (d >= 10 && d <= 15 && m == February)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Labour Day
                    || (d == 1 && m == May)
                    // Dragon Boat Festival
                    || (d == 12 && m == June)
                    // Mid-Autumn Festival
                    || (d >= 19 && d <= 20 && m == September)
                    )
                    return false;
            }

            if (y == 2014) {
                if (// Lunar New Year
                    (d >= 28 && d <= 30 && m == January)
                    // Spring Festival
                    || ((d == 31 && m == January) || (d <= 4 && m == February))
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 2 && m == June)
                    // Mid-Autumn Festival
                    || (d == 8 && m == September)
                    )
                    return false;
            }

            if (y == 2015) {
                if (// adjusted holidays
                    (d == 2 && m == January)
                    // Lunar New Year
                    || (d >= 18 && d <= 23 && m == February)
                    // adjusted holidays
                    || (d == 27 && m == February)
                    // adjusted holidays
                    || (d == 3 && m == April)
                    // adjusted holidays
                    || (d == 6 && m == April)
                    // adjusted holidays
                    || (d == 19 && m == June)
                    // adjusted holidays
                    || (d == 28 && m == September)
                    // adjusted holidays
                    || (d == 9 && m == October)
                    )
                    return false;
            }

            if (y == 2016) {
                if (// Lunar New Year
                    (d >= 8 && d <= 12 && m == February)
                    // adjusted holidays
                    || (d == 29 && m == February)
                    // Children's Day
                    || (d == 4 && m == April)
                    // adjusted holidays
                    || (d == 5 && m == April)
                    // adjusted holidays
                    || (d == 2 && m == May)
                    // Dragon Boat Festival
                    || (d == 9 && m == June)
                    // adjusted holidays
                    || (d == 10 && m == June)
                    // Mid-Autumn Festival
                    || (d == 15 && m == September)
                    // adjusted holidays
                    || (d == 16 && m == September)
                    )
                    return false;
            }

            if (y == 2017) {
                if (// adjusted holidays
                    (d == 2 && m == January)
                    // Lunar New Year
                    || ((d >= 27 && m == January) || (d == 1 && m == February))
                    // adjusted holidays
                    || (d == 27 && m == February)
                    // adjusted holidays
                    || (d == 3 && m == April)
                    // Children's Day
                    || (d == 4 && m == April)
                    // adjusted holidays
                    || (d == 29 && m == May)
                    // Dragon Boat Festival
                    || (d == 30 && m == May)
                    // Mid-Autumn Festival
                    || (d == 4 && m == October)
                    // adjusted holidays
                    || (d == 9 && m == October)
                    )
                    return false;
            }

            if (y == 2018) {
                if (// Lunar New Year
                    (d >= 15 && d <= 20 && m == February)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // adjusted holidays
                    || (d == 6 && m == April)
                    // Dragon Boat Festival
                    || (d == 18 && m == June)
                    // Mid-Autumn Festival
                    || (d == 24 && m == September)
                    // adjusted holidays
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2019) {
                if (// Lunar New Year
                    (d >= 4 && d <= 8 && m == February)
                    // adjusted holidays
                    || (d == 1 && m == March)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 7 && m == June)
                    // Mid-Autumn Festival
                    || (d == 13 && m == September)
                    // adjusted holidays
                    || (d == 11 && m == October)
                    )
                    return false;
            }

            if (y == 2020) {
                if (// adjusted holiday
                    (d == 23 && m == January)
                    // Lunar New Year
                    || (d >= 24 && d <= 29 && m == January)
                    // adjusted holiday
                    || (d == 2 && m == April)
                    // adjusted holiday
                    || (d == 3 && m == April)
                    // Dragon Boat Festival
                    || (d == 25 && m == June)
                    // adjusted holiday
                    || (d == 26 && m == June)
                    // Mid-Autumn Festival
                    || (d == 1 && m == October)
                    // adjusted holiday
                    || (d == 2 && m == October)
                    // adjusted holiday
                    || (d == 9 && m == October)
                    )
                    return false;
            }

            if (y == 2021) {
                // Tomb Sweeping Day falls on Sunday
                if (// adjusted holiday
                    (d == 10 && m == February)
                    // Lunar New Year
                    || (d >= 11 && d <= 16 && m == February)
                    // adjusted holiday
                    || (d == 1 && m == March)
                    // Children's Day
                    || (d == 2 && m == April)
                    // adjusted holiday
                    || (d == 5 && m == April)
                    // adjusted holiday
                    || (d == 30 && m == April)
                    // Dragon Boat Festival
                    || (d == 14 && m == June)
                    // adjusted holiday
                    || (d == 20 && m == September)
                    // Mid-Autumn Festival
                    || (d == 21 && m == September)
                    // adjusted holiday
                    || (d == 11 && m == October)
                    // adjusted holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2022) {
                // Mid-Autumn Festival falls on Saturday
                if ( // Lunar New Year
                    ((d == 31 && m == January) || (d <= 4 && m == February))
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // adjusted holiday
                    || (d == 2 && m == May)
                    // Dragon Boat Festival
                    || (d == 3 && m == June)
                    // adjusted holiday
                    || (d == 9 && m == September)
                    )
                    return false;
            }

            if (y == 2023) {
                if (// adjusted holiday
                    (d == 2 && m == January)
                    // adjusted holiday
                    || (d == 20 && m == January)
                    // Lunar New Year
                    || (d >= 21 && d <= 24 && m == January)
                    // adjusted holiday
                    || (d >= 25 && d <= 27 && m == January)
                    // adjusted holiday
                    || (d == 27 && m == February)
                    // adjusted holiday
                    || (d == 3 && m == April)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb Sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 22 && m == June)
                    // adjusted holiday
                    || (d == 23 && m == June)
                    // Mid-Autumn Festival
                    || (d == 29 && m == September)
                    // adjusted holiday
                    || (d == 9 && m == October)
                    )
                    return false;
            }

            if (y == 2024) {
                if ( // adjusted holiday
                    (d == 8 && m == February)
                    // Lunar New Year
                    || (d >= 9 && d <= 12 && m == February)
                    // adjusted holiday
                    || (d >= 13 && d <= 14 && m == February)
                    // Children's Day
                    || (d == 4 && m == April)
                    // Tomb-sweeping Day
                    || (d == 5 && m == April)
                    // Dragon Boat Festival
                    || (d == 10 && m == June)
                    // Mid-autumn/Moon Festival
                    || (d == 17 && m == September)
                )
                    return false;
            }

            if (y == 2025) {
                // Dragon Boat Festival falls on Saturday
                if (// adjusted holiday
                    (d >= 23 && d <= 24 && m == January)
                    // Lunar New Year
                    || (d >= 27 && d <= 31 && m == January)
                    // adjusted holiday
                    || (d == 3 && m == April)
                    // Children's Day & Tomb-sweeping Day
                    || (d == 4 && m == April)
                    // adjusted holiday
                    || (d == 30 && m == May)
                    // Mid-Autumn Festival
                    || (d == 6 && m == October)
                    )
                    return false;
            }

            if (y == 2026) {
                if (// adjusted holiday
                    (d >= 12 && d <= 13 && m == February)
                    // Lunar New Year
                    || (d >= 16 && d <= 20 && m == February)
                    // adjusted holiday (Peace Memorial Day falls on Saturday)
                    || (d == 27 && m == February)
                    // adjusted holiday
                    || (d == 3 && m == April)
                    // adjusted holiday (Tomb-sweeping Day falls on Sunday)
                    || (d == 6 && m == April)
                    // Dragon Boat Festival
                    || (d == 19 && m == June)
                    // Mid-Autumn Festival
                    || (d == 25 && m == September)
                    // adjusted holiday (National Day falls on Saturday)
                    || (d == 9 && m == October)
                    )
                    return false;
            }

            return true;
        }
    }
}
