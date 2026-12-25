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
 * Saudi Arabian calendar.
 * <p>
 * Holidays for the Tadawul financial market
 * (data from http://www.tadawul.com.sa):
 * <ul>
 * <li>Thursdays (until June 28th, 2013)</li>
 * <li>Fridays</li>
 * <li>Saturdays (since June 29th, 2013)</li>
 * <li>National Day of Saudi Arabia, September 23rd</li>
 * </ul>
 * <p>
 * Other holidays for which no rule is given; the dates are in the code:
 * <ul>
 * <li>Eid Al-Adha</li>
 * <li>Eid Al-Fitr</li>
 * </ul>
 *
 * @author Richard Gomes
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )

public class SaudiArabia extends Calendar {

    public SaudiArabia() {
        this(Market.Tadawul);
    }

    //
    // public constructors
    //

    public SaudiArabia(final Market m) {
        switch ( m ) {
        case Tadawul:
            impl = new TadawulImpl();
            break;
        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    public enum Market {
        /**
         * Tadawul financial market
         */
        Tadawul
    }

    //
    // private final inner classes
    //

    private static final Date[] EID_AL_ADHA = {
            new Date(7, April, 1998),
            new Date(27, March, 1999),
            new Date(16, March, 2000),
            new Date(5, March, 2001),
            new Date(23, February, 2002),
            new Date(12, February, 2003),
            new Date(1, February, 2004),
            new Date(21, January, 2005),
            new Date(10, January, 2006),
            new Date(31, December, 2006),
            new Date(20, December, 2007),
            new Date(8, December, 2008),
            new Date(27, November, 2009),
            new Date(16, November, 2010),
            new Date(6, November, 2011),
            new Date(26, October, 2012),
            new Date(15, October, 2013),
            new Date(4, October, 2014),
            new Date(24, September, 2015),
            new Date(11, September, 2016),
            new Date(1, September, 2017),
            new Date(23, August, 2018),
            new Date(12, August, 2019),
            new Date(31, July, 2020),
            new Date(20, July, 2021),
            new Date(10, July, 2022)
    };

    private static final Date[] EID_AL_FITR = {
            new Date(16, December, 2001),
            new Date(5, December, 2002),
            new Date(25, November, 2003),
            new Date(13, November, 2004),
            new Date(3, November, 2005),
            new Date(23, October, 2006),
            new Date(12, October, 2007),
            new Date(30, September, 2008),
            new Date(20, September, 2009),
            new Date(10, September, 2010),
            new Date(30, August, 2011),
            new Date(19, August, 2012),
            new Date(8, August, 2013),
            new Date(28, July, 2014),
            new Date(17, July, 2015),
            new Date(6, July, 2016),
            new Date(25, June, 2017),
            new Date(15, June, 2018),
            new Date(4, June, 2019),
            new Date(24, May, 2020),
            new Date(13, May, 2021),
            new Date(2, May, 2022),
            new Date(21, April, 2023),
            new Date(10, April, 2024),
            new Date(30, March, 2025),
            new Date(20, March, 2026),
            new Date(9, March, 2027),
            new Date(26, February, 2028),
            new Date(14, February, 2029)
    };

    /** The Saudi weekend was changed from 29th June 2013. */
    private static boolean isTrueWeekend(final Date d) {
        final Weekday w = d.weekday();
        return d.lt(new Date(29, June, 2013))
                ? (w == Thursday || w == Friday)
                : (w == Friday || w == Saturday);
    }

    /** The exchange closes from the day before each Eid to four days after it. */
    private static boolean isEidHoliday(final Date d, final Date[] eids) {
        for ( final Date eid : eids ) {
            final long offset = d.serialNumber() - eid.serialNumber();
            if ( offset >= -1 && offset <= 4 ) {
                return true;
            }
        }
        return false;
    }

    private final class TadawulImpl extends Impl {
        @Override
        public String name() {
            return "Tadawul";
        }

        @Override
        public boolean isWeekend(final Weekday w) {
            return w == Friday || w == Saturday;
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();

            if (isTrueWeekend(date)
                || isEidHoliday(date, EID_AL_ADHA)
                || isEidHoliday(date, EID_AL_FITR)
                // National Day
                || (d == 23 && m == September)
                // other one-shot holidays
                || (d == 26 && m == February && y==2011)
                || (d == 19 && m == March && y==2011)
                )
                return false;
            return true;
        }
    }
}
