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

/**
 * %Indonesian calendars.
 * <p>
 * Holidays for the Indonesia stock exchange
 * (data from http://www.idx.co.id/):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st</li>
 * <li>Good Friday</li>
 * <li>Ascension of Jesus Christ</li>
 * <li>Independence Day, August 17th</li>
 * <li>Christmas, December 25th</li>
 * </ul>
 * <p>
 * Other holidays for which no rule is given
 * (data available for 2005-2014 only:)
 * <ul>
 * <li>Idul Adha</li>
 * <li>Ied Adha</li>
 * <li>Imlek</li>
 * <li>Moslem's New Year Day</li>
 * <li>Chinese New Year</li>
 * <li>Nyepi (Saka's New Year)</li>
 * <li>Birthday of Prophet Muhammad SAW</li>
 * <li>Waisak</li>
 * <li>Ascension of Prophet Muhammad SAW</li>
 * <li>Idul Fitri</li>
 * <li>Ied Fitri</li>
 * <li>Other national leaves</li>
 * </ul>
 *
 * @author Joon Tiang
 * @author Jia Jia
 * @author Zahid Hussain
 * @category calendars
 * @see <a href="http://www.idx.co.id/">Indonesia Stock Exchange</a>
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )
public class Indonesia extends Calendar {

    public Indonesia() {
        this(Market.IDX);
    }

    //
    // public constructors
    //

    public Indonesia(final Market market) {
        switch ( market ) {
        case BEJ:
        case JSX:
        case IDX:
            impl = new BejImpl();
            break;
        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    public enum Market {
        /**
         * Jakarta stock exchange (merged into IDX)
         */
        BEJ,

        /**
         * Jakarta stock exchange (merged into IDX)
         */
        JSX,

        /**
         * Indonesia stock exchange
         */
        IDX
    }

    //
    // private final inner classes
    //

    private final class BejImpl extends WesternImpl {

        @Override
        public String name() {
            return "Jakarta stock exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();
            final int dd = date.dayOfYear();
            final int em = easterMonday(y);

            if (isWeekend(w)
                // New Year's Day
                || (d == 1 && m == January)
                // Good Friday
                || (dd == em-3)
                // Ascension Thursday
                || (dd == em+38)
                // Independence Day
                || (d == 17 && m == August)
                // Christmas
                || (d == 25 && m == December)
                )
                return false;

            if (y == 2005) {
                if (// Idul Adha
                    (d == 21 && m == January)
                    // Imlek
                    || (d == 9 && m == February)
                    // Moslem's New Year Day
                    || (d == 10 && m == February)
                    // Nyepi
                    || (d == 11 && m == March)
                    // Birthday of Prophet Muhammad SAW
                    || (d == 22 && m == April)
                    // Waisak
                    || (d == 24 && m == May)
                    // Ascension of Prophet Muhammad SAW
                    || (d == 2 && m == September)
                    // Idul Fitri
                    || ((d == 3 || d == 4) && m == November)
                    // National leaves
                    || ((d == 2 || d == 7 || d == 8) && m == November)
                    || (d == 26 && m == December)
                    )
                    return false;
            }

            if (y == 2006) {
                if (// Idul Adha
                    (d == 10 && m == January)
                    // Moslem's New Year Day
                    || (d == 31 && m == January)
                    // Nyepi
                    || (d == 30 && m == March)
                    // Birthday of Prophet Muhammad SAW
                    || (d == 10 && m == April)
                    // Ascension of Prophet Muhammad SAW
                    || (d == 21 && m == August)
                    // Idul Fitri
                    || ((d == 24 || d == 25) && m == October)
                    // National leaves
                    || ((d == 23 || d == 26 || d == 27) && m == October)
                    )
                    return false;
            }

            if (y == 2007) {
                if (// Nyepi
                    (d == 19 && m == March)
                    // Waisak
                    || (d == 1 && m == June)
                    // Ied Adha
                    || (d == 20 && m == December)
                    // National leaves
                    || (d == 18 && m == May)
                    || ((d == 12 || d == 15 || d == 16) && m == October)
                    || ((d == 21 || d == 24) && m == October)
                    )
                    return false;
            }

            if (y == 2008) {
                if (// Islamic New Year
                    ((d == 10 || d == 11) && m == January)
                    // Chinese New Year
                    || ((d == 7 || d == 8) && m == February)
                    // Saka's New Year
                    || (d == 7 && m == March)
                    // Birthday of the prophet Muhammad SAW
                    || (d == 20 && m == March)
                    // Vesak Day
                    || (d == 20 && m == May)
                    // Isra' Mi'raj of the prophet Muhammad SAW
                    || (d == 30 && m == July)
                    // National leave
                    || (d == 18 && m == August)
                    // Ied Fitr
                    || (d == 30 && m == September)
                    || ((d == 1 || d == 2 || d == 3) && m == October)
                    // Ied Adha
                    || (d == 8 && m == December)
                    // Islamic New Year
                    || (d == 29 && m == December)
                    // New Year's Eve
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2009) {
                if (// Public holiday
                    (d == 2 && m == January)
                    // Chinese New Year
                    || (d == 26 && m == January)
                    // Birthday of the prophet Muhammad SAW
                    || (d == 9 && m == March)
                    // Saka's New Year
                    || (d == 26 && m == March)
                    // National leave
                    || (d == 9 && m == April)
                    // Isra' Mi'raj of the prophet Muhammad SAW
                    || (d == 20 && m == July)
                    // Ied Fitr
                    || (d >= 18 && d <= 23 && m == September)
                    // Ied Adha
                    || (d == 27 && m == November)
                    // Islamic New Year
                    || (d == 18 && m == December)
                    // Public Holiday
                    || (d == 24 && m == December)
                    // Trading holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2010) {
                if (// Birthday of the prophet Muhammad SAW
                       (d == 26 && m == February)
                    // Saka's New Year
                    || (d == 16 && m == March)
                    // Birth of Buddha
                    || (d == 28 && m == May)
                    // Ied Fitr
                    || (d >= 8 && d <= 14 && m == September)
                    // Ied Adha
                    || (d == 17 && m == November)
                    // Islamic New Year
                    || (d == 7 && m == December)
                    // Public Holiday
                    || (d == 24 && m == December)
                    // Trading holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2011) {
                if (// Chinese New Year
                       (d == 3 && m == February)
                    // Birthday of the prophet Muhammad SAW
                    || (d == 15 && m == February)
                    // Birth of Buddha
                    || (d == 17 && m == May)
                    // Isra' Mi'raj of the prophet Muhammad SAW
                    || (d == 29 && m == June)
                    // Ied Fitr
                    || (d >= 29 && m == August)
                    || (d <= 2 && m == September)
                    // Public Holiday
                    || (d == 26 && m == December)
                    )
                    return false;
            }

            if (y == 2012) {
                if (// Chinese New Year
                    (d == 23 && m == January)
                    // Saka New Year
                    || (d == 23 && m == March)
                    // Ied ul-Fitr
                    || (d >= 20 && d <= 22 && m == August)
                    // Eid ul-Adha
                    || (d == 26 && m == October)
                    // Islamic New Year
                    || (d >= 15 && d <= 16 && m == November)
                    // Public Holiday
                    || (d == 24 && m == December)
                    // Trading Holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2013) {
                if (// Birthday of the prophet Muhammad SAW
                    (d == 24 && m == January)
                    // Saka New Year
                    || (d == 12 && m == March)
                    // Isra' Mi'raj of the prophet Muhammad SAW
                    || (d == 6 && m == June)
                    // Ied ul-Fitr
                    || (d >= 5 && d <= 9 && m == August)
                    // Eid ul-Adha
                    || (d >= 14 && d <= 15 && m == October)
                    // Islamic New Year
                    || (d == 5 && m == November)
                    // Public Holiday
                    || (d == 26 && m == December)
                    // Trading Holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            if (y == 2014) {
                if (// Birthday of the prophet Muhammad SAW
                    (d == 14 && m == January)
                    // Chinese New Year
                    || (d == 31 && m == January)
                    // Saka New Year
                    || (d == 31 && m == March)
                    // Labour Day
                    || (d == 1 && m == May)
                    // Birth of Buddha
                    || (d == 15 && m == May)
                    // Isra' Mi'raj of the prophet Muhammad SAW
                    || (d == 27 && m == May)
                    // Ascension Day of Jesus Christ
                    || (d == 29 && m == May)
                    // Ied ul-Fitr
                    || ((d >= 28 && m == July) || (d == 1 && m == August))
                    // Public Holiday
                    || (d == 26 && m == December)
                    // Trading Holiday
                    || (d == 31 && m == December)
                    )
                    return false;
            }

            return true;
        }
    }
}
