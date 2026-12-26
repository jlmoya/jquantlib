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
 * (data from https://www.saudiexchange.sa):
 * <ul>
 * <li>Thursdays and Fridays (until 28 June 2013)</li>
 * <li>Fridays and Saturdays (from 29 June 2013)</li>
 * <li>National Day of Saudi Arabia, September 23rd</li>
 * <li>Founding Day of Saudi Arabia, February 22nd (from 2022)</li>
 * </ul>
 * <p>
 * Other holidays for which no rule is given
 * (Eid Al-Adha and Eid Al-Fitr windows through 2022 use published Gregorian dates, with exchange-documented ranges for
 * 2012-2015; windows from 2023 through 2029 follow the Saudi Exchange holiday calendar):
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

    // First and last day of the closures. The windows for 2012-2015 are those documented by the exchange; other years
    // through 2022 use Eid-1 to Eid+4 around the published Gregorian dates. Those from 2023 through 2029 follow the
    // holiday calendar of the Saudi Exchange.

    private static final Date[][] EID_AL_ADHA = {
            { new Date(6, April, 1998), new Date(11, April, 1998) },
            { new Date(26, March, 1999), new Date(31, March, 1999) },
            { new Date(15, March, 2000), new Date(20, March, 2000) },
            { new Date(4, March, 2001), new Date(9, March, 2001) },
            { new Date(22, February, 2002), new Date(27, February, 2002) },
            { new Date(11, February, 2003), new Date(16, February, 2003) },
            { new Date(31, January, 2004), new Date(5, February, 2004) },
            { new Date(20, January, 2005), new Date(25, January, 2005) },
            { new Date(9, January, 2006), new Date(14, January, 2006) },
            { new Date(30, December, 2006), new Date(4, January, 2007) },
            { new Date(19, December, 2007), new Date(24, December, 2007) },
            { new Date(7, December, 2008), new Date(12, December, 2008) },
            { new Date(26, November, 2009), new Date(1, December, 2009) },
            { new Date(15, November, 2010), new Date(20, November, 2010) },
            { new Date(5, November, 2011), new Date(10, November, 2011) },
            { new Date(25, October, 2012), new Date(3, November, 2012) },
            { new Date(11, October, 2013), new Date(19, October, 2013) },
            { new Date(3, October, 2014), new Date(11, October, 2014) },
            { new Date(22, September, 2015), new Date(27, September, 2015) },
            { new Date(10, September, 2016), new Date(15, September, 2016) },
            { new Date(31, August, 2017), new Date(5, September, 2017) },
            { new Date(22, August, 2018), new Date(27, August, 2018) },
            { new Date(11, August, 2019), new Date(16, August, 2019) },
            { new Date(30, July, 2020), new Date(4, August, 2020) },
            { new Date(19, July, 2021), new Date(24, July, 2021) },
            { new Date(9, July, 2022), new Date(14, July, 2022) },
            { new Date(23, June, 2023), new Date(1, July, 2023) },
            { new Date(14, June, 2024), new Date(22, June, 2024) },
            { new Date(5, June, 2025), new Date(10, June, 2025) },
            { new Date(22, May, 2026), new Date(30, May, 2026) },
            { new Date(16, May, 2027), new Date(20, May, 2027) },
            { new Date(3, May, 2028), new Date(9, May, 2028) },
            { new Date(22, April, 2029), new Date(26, April, 2029) }
    };

    private static final Date[][] EID_AL_FITR = {
            { new Date(15, December, 2001), new Date(20, December, 2001) },
            { new Date(4, December, 2002), new Date(9, December, 2002) },
            { new Date(24, November, 2003), new Date(29, November, 2003) },
            { new Date(12, November, 2004), new Date(17, November, 2004) },
            { new Date(2, November, 2005), new Date(7, November, 2005) },
            { new Date(22, October, 2006), new Date(27, October, 2006) },
            { new Date(11, October, 2007), new Date(16, October, 2007) },
            { new Date(29, September, 2008), new Date(4, October, 2008) },
            { new Date(19, September, 2009), new Date(24, September, 2009) },
            { new Date(9, September, 2010), new Date(14, September, 2010) },
            { new Date(29, August, 2011), new Date(3, September, 2011) },
            { new Date(16, August, 2012), new Date(24, August, 2012) },
            { new Date(6, August, 2013), new Date(12, August, 2013) },
            { new Date(25, July, 2014), new Date(3, August, 2014) },
            { new Date(18, July, 2015), new Date(21, July, 2015) },
            { new Date(5, July, 2016), new Date(10, July, 2016) },
            { new Date(24, June, 2017), new Date(29, June, 2017) },
            { new Date(14, June, 2018), new Date(19, June, 2018) },
            { new Date(3, June, 2019), new Date(8, June, 2019) },
            { new Date(23, May, 2020), new Date(28, May, 2020) },
            { new Date(12, May, 2021), new Date(17, May, 2021) },
            { new Date(1, May, 2022), new Date(6, May, 2022) },
            { new Date(17, April, 2023), new Date(25, April, 2023) },
            { new Date(4, April, 2024), new Date(14, April, 2024) },
            { new Date(27, March, 2025), new Date(2, April, 2025) },
            { new Date(17, March, 2026), new Date(23, March, 2026) },
            { new Date(7, March, 2027), new Date(11, March, 2027) },
            { new Date(27, February, 2028), new Date(2, March, 2028) },
            { new Date(12, February, 2029), new Date(18, February, 2029) }
    };

    /** The Saudi weekend was changed from 29th June 2013. */
    private static boolean isTrueWeekend(final Date d) {
        final Weekday w = d.weekday();
        return d.lt(new Date(29, June, 2013))
                ? (w == Thursday || w == Friday)
                : (w == Friday || w == Saturday);
    }

    private static boolean isEidHoliday(final Date d, final Date[][] windows) {
        for ( final Date[] window : windows ) {
            if ( d.ge(window[0]) && d.le(window[1]) ) {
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
            final Weekday w = date.weekday();

            if (isTrueWeekend(date)
                || isEidHoliday(date, EID_AL_ADHA)
                || isEidHoliday(date, EID_AL_FITR)
                // National Day
                || (d == 23 && m == September)
                // Founding Day (from 2022; rolls to the following Sunday when on Fri/Sat)
                || ((d == 22 || ((d == 23 || d == 24) && w == Sunday))
                    && m == February && y >= 2022)
                // other one-shot holidays
                || (d == 26 && m == February && y==2011)
                || (d == 19 && m == March && y==2011)
                )
                return false;
            return true;
        }
    }
}
