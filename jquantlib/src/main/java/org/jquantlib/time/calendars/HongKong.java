/*
 Copyright (C) 2008 Richard Gomes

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
 * Hong Kong calendars.
 * <p>
 * Holidays:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday)</li>
 * <li>Good Friday</li>
 * <li>Easter Monday</li>
 * <li>Labor Day, May 1st (possibly moved to Monday)</li>
 * <li>SAR Establishment Day, July 1st (possibly moved to Monday)</li>
 * <li>National Day, October 1st (possibly moved to Monday)</li>
 * <li>Christmas, December 25th</li>
 * <li>Boxing Day, December 26th</li>
 * </ul>
 * <p>
 * Other holidays for which no rule is given
 * (data available for 2004-2015 only:)
 * <ul>
 * <li>Lunar New Year</li>
 * <li>Chinese New Year</li>
 * <li>Ching Ming Festival</li>
 * <li>Buddha's birthday</li>
 * <li>Tuen NG Festival</li>
 * <li>Mid-autumn Festival</li>
 * <li>Chung Yeung Festival</li>
 * </ul>
 * <p>
 * Data from http://www.hkex.com.hk
 *
 * @author Richard Gomes
 * @author Zahid Hussain
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )
public class HongKong extends Calendar {

    public HongKong() {
        this(Market.HKEx);
    }

    //
    // public constructor
    //

    public HongKong(final Market m) {
        switch ( m ) {
        case HKEx:
            impl = new HkexImpl();
            break;

        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    public enum Market {
        /**
         * Hong Kong stock exchange
         */
        HKEx
    }

    //
    // private final inner classes
    //

    private final class HkexImpl extends WesternImpl {
        @Override
        public String name() {
            return "Hong Kong stock exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);

            if (isWeekend(w)
                // New Year's Day
                || ((d == 1 || ((d == 2) && w == Monday))
                    && m == January)
                // Good Friday
                || (dd == em-3)
                // Easter Monday
                || (dd == em)
                // Labor Day
                || ((d == 1 || ((d == 2) && w == Monday)) && m == May)
                // SAR Establishment Day
                || ((d == 1 || ((d == 2) && w == Monday)) && m == July)
                // National Day
                || ((d == 1 || ((d == 2) && w == Monday))
                    && m == October)
                // Christmas Day
                || (d == 25 && m == December)
                // Boxing Day
                || (d == 26 && m == December)
                )
                return false;

            if (y == 2004) {
                if (// Lunar New Year
                    ((d==22 || d==23 || d==24) && m == January)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 26 && m == May)
                    // Tuen Ng festival
                    || (d == 22 && m == June)
                    // Mid-autumn festival
                    || (d == 29 && m == September)
                    // Chung Yeung
                    || (d == 22 && m == October))
                    return false;
            }

            if (y == 2005) {
                if (// Lunar New Year
                    ((d==9 || d==10 || d==11) && m == February)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 16 && m == May)
                    // Tuen Ng festival
                    || (d == 11 && m == June)
                    // Mid-autumn festival
                    || (d == 19 && m == September)
                    // Chung Yeung festival
                    || (d == 11 && m == October))
                return false;
            }

            if (y == 2006) {
                if (// Lunar New Year
                    ((d >= 28 && d <= 31) && m == January)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 5 && m == May)
                    // Tuen Ng festival
                    || (d == 31 && m == May)
                    // Mid-autumn festival
                    || (d == 7 && m == October)
                    // Chung Yeung festival
                    || (d == 30 && m == October))
                return false;
            }

            if (y == 2007) {
                if (// Lunar New Year
                    ((d >= 17 && d <= 20) && m == February)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 24 && m == May)
                    // Tuen Ng festival
                    || (d == 19 && m == June)
                    // Mid-autumn festival
                    || (d == 26 && m == September)
                    // Chung Yeung festival
                    || (d == 19 && m == October))
                return false;
            }

            if (y == 2008) {
                if (// Lunar New Year
                    ((d >= 7 && d <= 9) && m == February)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 12 && m == May)
                    // Tuen Ng festival
                    || (d == 9 && m == June)
                    // Mid-autumn festival
                    || (d == 15 && m == September)
                    // Chung Yeung festival
                    || (d == 7 && m == October))
                return false;
            }

            if (y == 2009) {
                if (// Lunar New Year
                    ((d >= 26 && d <= 28) && m == January)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 2 && m == May)
                    // Tuen Ng festival
                    || (d == 28 && m == May)
                    // Mid-autumn festival
                    || (d == 3 && m == October)
                    // Chung Yeung festival
                    || (d == 26 && m == October))
                return false;
            }

            if (y == 2010) {
                if (// Lunar New Year
                    ((d == 15 || d == 16) && m == February)
                    // Ching Ming Festival
                    || (d == 6 && m == April)
                    // Buddha's birthday
                    || (d == 21 && m == May)
                    // Tuen Ng festival
                    || (d == 16 && m == June)
                    // Mid-autumn festival
                    || (d == 23 && m == September))
                return false;
            }

            if (y == 2011) {
                if (// Lunar New Year
                    ((d == 3 || d == 4) && m == February)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 10 && m == May)
                    // Tuen Ng festival
                    || (d == 6 && m == June)
                    // Mid-autumn festival
                    || (d == 13 && m == September)
                    // Chung Yeung festival
                    || (d == 5 && m == October)
                    // Second day after Christmas
                    || (d == 27 && m == December))
                return false;
            }

            if (y == 2012) {
                if (// Lunar New Year
                    (d >= 23 && d <= 25 && m == January)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 10 && m == May)
                    // Mid-autumn festival
                    || (d == 1 && m == October)
                    // Chung Yeung festival
                    || (d == 23 && m == October))
                return false;
            }

            if (y == 2013) {
                if (// Lunar New Year
                    (d >= 11 && d <= 13 && m == February)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 17 && m == May)
                    // Tuen Ng festival
                    || (d == 12 && m == June)
                    // Mid-autumn festival
                    || (d == 20 && m == September)
                    // Chung Yeung festival
                    || (d == 14 && m == October))
                return false;
            }

            if (y == 2014) {
                if (// Lunar New Year
                    ((d == 31 && m == January) || (d <= 3 && m == February))
                    // Buddha's birthday
                    || (d == 6 && m == May)
                    // Tuen Ng festival
                    || (d == 2 && m == June)
                    // Mid-autumn festival
                    || (d == 9 && m == September)
                    // Chung Yeung festival
                    || (d == 2 && m == October))
                return false;
            }

            if (y == 2015) {
                if (// Lunar New Year
                    ((d == 19 && m == February) || (d == 20 && m == February))
                    // The day following Easter Monday
                    || (d == 7 && m == April)
                    // Buddha's birthday
                    || (d == 25 && m == May)
                    // Tuen Ng festival
                    || (d == 20 && m == June)
                    // The 70th anniversary day of the victory of the Chinese
                    // people's war of resistance against Japanese aggression
                    || (d == 3 && m == September)
                    // Mid-autumn festival
                    || (d == 28 && m == September)
                    // Chung Yeung festival
                    || (d == 21 && m == October))
                    return false;
            }

            if (y == 2016) {
                if (// Lunar New Year
                    ((d >= 8 && d <= 10) && m == February)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Tuen Ng festival
                    || (d == 9 && m == June)
                    // Mid-autumn festival
                    || (d == 16 && m == September)
                    // Chung Yeung festival
                    || (d == 10 && m == October)
                    // Second day after Christmas
                    || (d == 27 && m == December))
                    return false;
            }

            if (y == 2017) {
                if (// Lunar New Year
                    ((d == 30 || d == 31) && m == January)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 3 && m == May)
                    // Tuen Ng festival
                    || (d == 30 && m == May)
                    // Mid-autumn festival
                    || (d == 5 && m == October))
                    return false;
            }

            if (y == 2018) {
                if (// Lunar New Year
                    ((d == 16 && m == February) || (d == 19 && m == February))
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 22 && m == May)
                    // Tuen Ng festival
                    || (d == 18 && m == June)
                    // Mid-autumn festival
                    || (d == 25 && m == September)
                    // Chung Yeung festival
                    || (d == 17 && m == October))
                    return false;
            }

            if (y == 2019) {
               if (// Lunar New Year
                   ((d >= 5 && d <= 7) && m == February)
                   // Ching Ming Festival
                   || (d == 5 && m == April)
                   // Tuen Ng festival
                   || (d == 7 && m == June)
                   // Chung Yeung festival
                   || (d == 7 && m == October))
                   return false;
            }

            if (y == 2020) {
               if (// Lunar New Year
                   ((d == 27 || d == 28) && m == January)
                   // Ching Ming Festival
                   || (d == 4 && m == April)
                   // Buddha's birthday
                   || (d == 30 && m == April)
                   // Tuen Ng festival
                   || (d == 25 && m == June)
                   // Mid-autumn festival
                   || (d == 2 && m == October)
                   // Chung Yeung festival
                   || (d == 26 && m == October))
                   return false;
            }

            // data from https://www.hkex.com.hk/-/media/hkex-market/services/circulars-and-notices/participant-and-members-circulars/sehk/2020/ce_sehk_ct_038_2020.pdf
            if (y == 2021)
            {
                if (// Lunar New Year
                    ((d == 12 || d == 15) && m == February)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 19 && m == May)
                    // Tuen Ng festival
                    || (d == 14 && m == June)
                    // Mid-autumn festival
                    || (d == 22 && m == September)
                    // Chung Yeung festival
                    || (d == 14 && m == October))
                    return false;
            }

            // data from https://www.hkex.com.hk/-/media/HKEX-Market/Services/Circulars-and-Notices/Participant-and-Members-Circulars/SEHK/2021/ce_SEHK_CT_082_2021.pdf
            if (y == 2022)
            {
                if (// Lunar New Year
                    ((d >= 1 && d <= 3) && m == February)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 9 && m == May)
                    // Tuen Ng festival
                    || (d == 3 && m == June)
                    // Mid-autumn festival
                    || (d == 12 && m == September)
                    // Chung Yeung festival
                    || (d == 4 && m == October))
                    return false;
            }

            // data from https://www.hkex.com.hk/-/media/HKEX-Market/Services/Circulars-and-Notices/Participant-and-Members-Circulars/SEHK/2022/ce_SEHK_CT_058_2022.pdf
            if (y == 2023)
            {
                if (// Lunar New Year
                    ((d >= 23 && d <= 25) && m == January)
                    // Ching Ming Festival
                    || (d == 5 && m == April)
                    // Buddha's birthday
                    || (d == 26 && m == May)
                    // Tuen Ng festival
                    || (d == 22 && m == June)
                    // Chung Yeung festival
                    || (d == 23 && m == October))
                    return false;
            }

            // data from https://www.hkex.com.hk/-/media/HKEX-Market/Services/Circulars-and-Notices/Participant-and-Members-Circulars/SEHK/2023/ce_SEHK_CT_079_2023.pdf
            if (y == 2024) {
                if (// Lunar New Year
                    ((d == 12 || d == 13) && m == February)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 15 && m == May)
                    // Tuen Ng festival
                    || (d == 10 && m == June)
                    // Mid-autumn festival
                    || (d == 18 && m == September)
                    // Chung Yeung festival
                    || (d == 11 && m == October))
                    return false;
            }

            // data from https://www.hkex.com.hk/-/media/HKEX-Market/Services/Circulars-and-Notices/Participant-and-Members-Circulars/SEHK/2024/ce_SEHK_CT_063_2024.pdf
            if (y == 2025) {
                if (// Lunar New Year
                    ((d >= 29 && d <= 31) && m == January)
                    // Ching Ming Festival
                    || (d == 4 && m == April)
                    // Buddha's birthday
                    || (d == 5 && m == May)
                    // Mid-autumn festival
                    || (d == 7 && m == October)
                    // Chung Yeung festival
                    || (d == 29 && m == October))
                    return false;
            }

            // data from https://www.gov.hk/en/about/abouthk/holiday/2026.htm
            if (y == 2026) {
                if (// Lunar New Year
                    ((d >= 17 && d <= 19) && m == February)
                    // The day following Easter Monday
                    || (d == 7 && m == April)
                    // Buddha's birthday
                    || (d == 25 && m == May)
                    // Tuen Ng festival
                    || (d == 19 && m == June)
                    // Chung Yeung festival
                    || (d == 19 && m == October))
                    return false;
            }

            return true;
        }
    }
}
