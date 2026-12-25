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
/*
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.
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
 * Swedish calendar.
 * <p>
 * Holidays:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st</li>
 * <li>Epiphany, January 6th</li>
 * <li>Good Friday</li>
 * <li>Easter Monday</li>
 * <li>Ascension</li>
 * <li>Whit(Pentecost) Monday (until 2004)</li>
 * <li>May Day, May 1st</li>
 * <li>National Day, June 6th</li>
 * <li>Midsummer Eve (Friday between June 19-25)</li>
 * <li>Christmas Eve, December 24th</li>
 * <li>Christmas Day, December 25th</li>
 * <li>Boxing Day, December 26th</li>
 * <li>New Year's Eve, December 31th</li>
 * </ul>
 *
 * @author Renjith Nair
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )

public class Sweden extends Calendar {

    //
    // public constructors
    //

    public Sweden() {
        impl = new Impl();
    }

    //
    // private final inner classes
    //

    private final class Impl extends WesternImpl {
        @Override
        public String name() {
            return "Sweden";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // Good Friday
                || (dd == em-3)
                // Easter Monday
                || (dd == em)
                // Ascension Thursday
                || (dd == em+38)
                // Whit Monday (till 2004)
                || (dd == em+49 && y < 2005)
                // New Year's Day
                || (d == 1  && m == January)
                // Epiphany
                || (d == 6  && m == January)
                // May Day
                || (d == 1  && m == May)
                // National Day
                // Only a holiday since 2005
                || (d == 6 && m == June && y >= 2005)
                // Midsummer Eve (Friday between June 19-25)
                || (w == Friday && (d >= 19 && d <= 25) && m == June)
                // Christmas Eve
                || (d == 24 && m == December)
                // Christmas Day
                || (d == 25 && m == December)
                // Boxing Day
                || (d == 26 && m == December)
                // New Year's Eve
                || (d == 31 && m == December))
                return false;
            return true;
        }
    }
}
