/*
 Copyright (C) 2008 Srinivas Hasti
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

package org.jquantlib.time.calendars;

import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;

import static org.jquantlib.time.Month.*;
import static org.jquantlib.time.Weekday.*;

/**
 * United Kingdom calendars.
 * <p>
 * Repeating Public holidays (data from https://www.gov.uk/bank-holidays):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Good Friday</li>
 * <li>Easter Monday</li>
 * <li>Early May Bank Holiday, first Monday of May</li>
 * <li>Spring Bank Holiday, last Monday of May</li>
 * <li>Summer Bank Holiday, last Monday of August</li>
 * <li>Christmas Day, December 25th (possibly moved to Monday or
 * Tuesday)</li>
 * <li>Boxing Day, December 26th (possibly moved to Monday or
 * Tuesday)</li>
 * </ul>
 * <p>
 * Holidays for the stock exchange:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Good Friday</li>
 * <li>Easter Monday</li>
 * <li>Early May Bank Holiday, first Monday of May</li>
 * <li>Spring Bank Holiday, last Monday of May</li>
 * <li>Summer Bank Holiday, last Monday of August</li>
 * <li>Christmas Day, December 25th (possibly moved to Monday or
 * Tuesday)</li>
 * <li>Boxing Day, December 26th (possibly moved to Monday or
 * Tuesday)</li>
 * </ul>
 * <p>
 * Holidays for the metals exchange:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Good Friday</li>
 * <li>Easter Monday</li>
 * <li>Early May Bank Holiday, first Monday of May</li>
 * <li>Spring Bank Holiday, last Monday of May</li>
 * <li>Summer Bank Holiday, last Monday of August</li>
 * <li>Christmas Day, December 25th (possibly moved to Monday or
 * Tuesday)</li>
 * <li>Boxing Day, December 26th (possibly moved to Monday or
 * Tuesday)</li>
 * </ul>
 * <p>
 * Note that there are some one-off holidays not listed above.
 * See the implementation for the complete list.
 * <p>
 * <p>
 * <p>
 * against a list of known holidays.
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 * @category calendars
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )
public class UnitedKingdom extends Calendar {
    public UnitedKingdom() {
        this(Market.Settlement);
    }

    //
    // public constructors
    //

    public UnitedKingdom(final Market market) {
        switch ( market ) {
        case Settlement:
            impl = new SettlementImpl();
            break;
        case Exchange:
            impl = new ExchangeImpl();
            break;
        case Metals:
            impl = new MetalsImpl();
            break;
        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    /** Bank holidays shared by all three markets. */
    private static boolean isBankHoliday(final int d, final Weekday w, final Month m, final int y) {
        return
            // first Monday of May (Early May Bank Holiday)
            // moved to May 8th in 1995 and 2020 for V.E. day
            (d <= 7 && w == Monday && m == May && y != 1995 && y != 2020)
            || (d == 8 && m == May && (y == 1995 || y == 2020))
            // last Monday of May (Spring Bank Holiday)
            // moved to in 2002, 2012 and 2022 for the Golden, Diamond and Platinum
            // Jubilee with an additional holiday
            || (d >= 25 && w == Monday && m == May && y != 2002 && y != 2012 && y != 2022)
            || ((d == 3 || d == 4) && m == June && y == 2002)
            || ((d == 4 || d == 5) && m == June && y == 2012)
            || ((d == 2 || d == 3) && m == June && y == 2022)
            // last Monday of August (Summer Bank Holiday)
            || (d >= 25 && w == Monday && m == August)
            // April 29th, 2011 only (Royal Wedding Bank Holiday)
            || (d == 29 && m == April && y == 2011)
            // September 19th, 2022 only (The Queen's Funeral Bank Holiday)
            || (d == 19 && m == September && y == 2022)
            // May 8th, 2023 (King Charles III Coronation Bank Holiday)
            || (d == 8 && m == May && y == 2023);
    }

    /**
     * UK calendars
     *
     */
    public enum Market {
        /**
         * Generic settlement calendar
         */
        Settlement,

        /**
         * London Stock Exchange calendar
         */
        Exchange,

        /**
         * London Metals Exchange calendar
         */
        Metals
    }

    //
    // private final inner classes
    //

    private final class SettlementImpl extends WesternImpl {

        @Override
        public String name() {
            return "UK settlement";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday)
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) &&
                    m == January)
                // Good Friday
                || (dd == em-3)
                // Easter Monday
                || (dd == em)
                || isBankHoliday(d, w, m, y)
                // Christmas (possibly moved to Monday or Tuesday)
                || ((d == 25 || (d == 27 && (w == Monday || w == Tuesday)))
                    && m == December)
                // Boxing Day (possibly moved to Monday or Tuesday)
                || ((d == 26 || (d == 28 && (w == Monday || w == Tuesday)))
                    && m == December)
                // December 31st, 1999 only
                || (d == 31 && m == December && y == 1999))
                return false;
            return true;
        }
    }

    private final class ExchangeImpl extends WesternImpl {
        @Override
        public String name() {
            return "London stock exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday)
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) &&
                    m == January)
                // Good Friday
                || (dd == em-3)
                // Easter Monday
                || (dd == em)
                || isBankHoliday(d, w, m, y)
                // Christmas (possibly moved to Monday or Tuesday)
                || ((d == 25 || (d == 27 && (w == Monday || w == Tuesday)))
                    && m == December)
                // Boxing Day (possibly moved to Monday or Tuesday)
                || ((d == 26 || (d == 28 && (w == Monday || w == Tuesday)))
                    && m == December)
                // December 31st, 1999 only
                || (d == 31 && m == December && y == 1999))
                return false;
            return true;
        }
    }

    private final class MetalsImpl extends WesternImpl {
        @Override
        public String name() {
            return "London metals exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday)
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) &&
                    m == January)
                // Good Friday
                || (dd == em-3)
                // Easter Monday
                || (dd == em)
                || isBankHoliday(d, w, m, y)
                // Christmas (possibly moved to Monday or Tuesday)
                || ((d == 25 || (d == 27 && (w == Monday || w == Tuesday)))
                    && m == December)
                // Boxing Day (possibly moved to Monday or Tuesday)
                || ((d == 26 || (d == 28 && (w == Monday || w == Tuesday)))
                    && m == December)
                // December 31st, 1999 only
                || (d == 31 && m == December && y == 1999))
                return false;
            return true;
        }
    }
}
