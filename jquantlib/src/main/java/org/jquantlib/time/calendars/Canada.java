/*
 Copyright (C) 2008 Srinivas Hasti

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
 * Canadian calendar.
 * <p>
 * Banking holidays
 * (data from http://www.bankofcanada.ca/en/about/holiday.html):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Family Day, third Monday of February (since 2008)</li>
 * <li>Good Friday</li>
 * <li>Victoria Day, the Monday on or preceding May 24th</li>
 * <li>Canada Day, July 1st (possibly moved to Monday)</li>
 * <li>Provincial Holiday, first Monday of August</li>
 * <li>Labour Day, first Monday of September</li>
 * <li>National Day for Truth and Reconciliation, September 30th (possibly moved to Monday)</li>
 * <li>Thanksgiving Day, second Monday of October</li>
 * <li>Remembrance Day, November 11th (possibly moved to Monday)</li>
 * <li>Christmas, December 25th (possibly moved to Monday or Tuesday)</li>
 * <li>Boxing Day, December 26th (possibly moved to Monday or
 * Tuesday)</li>
 * </ul>
 * <p>
 * Holidays for the Toronto stock exchange
 * (data from http://www.tsx.com/en/about_tsx/market_hours.html):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Family Day, third Monday of February (since 2008)</li>
 * <li>Good Friday</li>
 * <li>Victoria Day, the Monday on or preceding May 24th</li>
 * <li>Canada Day, July 1st (possibly moved to Monday)</li>
 * <li>Provincial Holiday, first Monday of August</li>
 * <li>Labour Day, first Monday of September</li>
 * <li>Thanksgiving Day, second Monday of October</li>
 * <li>Christmas, December 25th (possibly moved to Monday or Tuesday)</li>
 * <li>Boxing Day, December 26th (possibly moved to Monday or
 * Tuesday)</li>
 * </ul>
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )

public class Canada extends Calendar {

    public Canada() {
        this(Market.SETTLEMENT);
    }

    //
    // public constructors
    //

    public Canada(final Market market) {
        switch ( market ) {
        case SETTLEMENT:
            impl = new SettlementImpl();
            break;
        case TSX:
            impl = new TsxImpl();
            break;
        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    public enum Market {
        /**
         * Generic settlement calendar
         */
        SETTLEMENT,

        /**
         * Toronto stock exchange calendar
         */
        TSX
    }

    //
    // private final inner classes
    //

    private final class SettlementImpl extends WesternImpl {

        @Override
        public String name() {
            return "Canada";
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
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) && m == January)
                // Family Day (third Monday in February, since 2008)
                || ((d >= 15 && d <= 21) && w == Monday && m == February
                    && y >= 2008)
                // Good Friday
                || (dd == em-3)
                // The Monday on or preceding 24 May (Victoria Day)
                || (d > 17 && d <= 24 && w == Monday && m == May)
                // July 1st, possibly moved to Monday (Canada Day)
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) && m==July)
                // first Monday of August (Provincial Holiday)
                || (d <= 7 && w == Monday && m == August)
                // first Monday of September (Labor Day)
                || (d <= 7 && w == Monday && m == September)
                // September 30th, possibly moved to Monday
                // (National Day for Truth and Reconciliation, since 2021)
                || (((d == 30 && m == September) || (d <= 2 && m == October && w == Monday)) && y >= 2021)
                // second Monday of October (Thanksgiving Day)
                || (d > 7 && d <= 14 && w == Monday && m == October)
                // November 11th (possibly moved to Monday)
                || ((d == 11 || ((d == 12 || d == 13) && w == Monday))
                    && m == November)
                // Christmas (possibly moved to Monday or Tuesday)
                || ((d == 25 || (d == 27 && (w == Monday || w == Tuesday)))
                    && m == December)
                // Boxing Day (possibly moved to Monday or Tuesday)
                || ((d == 26 || (d == 28 && (w == Monday || w == Tuesday)))
                    && m == December)
                )
                return false;
            return true;
        }
    }

    private final class TsxImpl extends WesternImpl {

        @Override
        public String name() {
            return "TSX";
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
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) && m == January)
                // Family Day (third Monday in February, since 2008)
                || ((d >= 15 && d <= 21) && w == Monday && m == February
                    && y >= 2008)
                // Good Friday
                || (dd == em-3)
                // The Monday on or preceding 24 May (Victoria Day)
                || (d > 17 && d <= 24 && w == Monday && m == May)
                // July 1st, possibly moved to Monday (Canada Day)
                || ((d == 1 || ((d == 2 || d == 3) && w == Monday)) && m==July)
                // first Monday of August (Provincial Holiday)
                || (d <= 7 && w == Monday && m == August)
                // first Monday of September (Labor Day)
                || (d <= 7 && w == Monday && m == September)
                // second Monday of October (Thanksgiving Day)
                || (d > 7 && d <= 14 && w == Monday && m == October)
                // Christmas (possibly moved to Monday or Tuesday)
                || ((d == 25 || (d == 27 && (w == Monday || w == Tuesday)))
                    && m == December)
                // Boxing Day (possibly moved to Monday or Tuesday)
                || ((d == 26 || (d == 28 && (w == Monday || w == Tuesday)))
                    && m == December)
                )
                return false;
            return true;
        }
    }

}
