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

/*
 Copyright (C) 2026 Lawrenz Law

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.time.calendars;

import static org.jquantlib.time.Month.April;
import static org.jquantlib.time.Month.August;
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

import java.util.Arrays;

import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;

/**
 * Malaysian calendar.
 * <p>
 * Holidays for the Kuala Lumpur stock exchange (Bursa Malaysia).
 * <p>
 * Bursa Malaysia observes the federal public holidays gazetted for the
 * Federal Territory of Kuala Lumpur, so state-only holidays (for example
 * Good Friday in Sabah and Sarawak, or the Harvest Festival in Sabah and
 * Labuan) are deliberately not included.
 * <p>
 * Holidays with a fixed date:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st</li>
 * <li>Federal Territory Day, February 1st</li>
 * <li>Labour Day, May 1st</li>
 * <li>National Day (Hari Merdeka), August 31st</li>
 * <li>Malaysia Day, September 16th (a federal holiday since 2010)</li>
 * <li>Christmas Day, December 25th</li>
 * </ul>
 * <p>
 * Holidays with no fixed rule, tabulated for 2015 to 2027:
 * <ul>
 * <li>Chinese New Year (two days)</li>
 * <li>Thaipusam</li>
 * <li>Wesak Day</li>
 * <li>Deepavali</li>
 * <li>Nuzul Al-Quran</li>
 * <li>Hari Raya Aidilfitri (two days)</li>
 * <li>Hari Raya Haji</li>
 * <li>Awal Muharram</li>
 * <li>Maulidur Rasul</li>
 * <li>Birthday of the Yang di-Pertuan Agong</li>
 * <li>Substitute days granted when a gazetted holiday falls on a Sunday</li>
 * <li>One-off federal holidays (royal installations, the 2018 general
 * election, the 2017 SEA Games)</li>
 * </ul>
 * <p>
 * The Islamic, Chinese and Hindu festivals are set each year by
 * proclamation rather than by calculation, so they are tabulated from the
 * published holiday lists rather than computed. Outside the tabulated
 * range only the fixed-date holidays above are returned.
 * <p>
 * Holiday dates compiled from the gazetted Malaysian public holiday
 * lists published at
 * <a href="https://www.officeholidays.com/countries/malaysia">officeholidays.com/countries/malaysia</a>, cross-checked for
 * 2021-2026 against Google's public Malaysia holiday calendar. They
 * should be verified against the trading calendar published by Bursa
 * Malaysia at <a href="https://www.bursamalaysia.com/">bursamalaysia.com</a> before being relied upon.
 *
 * @author Jose Moya
 * @category calendars
 */
// C++ parity: ql/time/calendars/malaysia.{hpp,cpp} (v1.44.1)
public class Malaysia extends Calendar {

    public Malaysia() {
        this(Market.KLSE);
    }

    public Malaysia(final Market market) {
        impl = switch (market) {
            case KLSE -> new KlseImpl();
        };
    }

    public enum Market {
        /**
         * Kuala Lumpur stock exchange (Bursa Malaysia)
         */
        KLSE
    }

    // Holidays that cannot be derived from a rule: the lunar (Chinese and Hindu) and Islamic festivals, the substitute
    // days granted when a gazetted holiday falls on a Sunday, and one-off federal closures. In ascending order.
    private static final long[] TABULATED_HOLIDAYS = serialNumbers(
            // 2015
            new Date(3, January, 2015), // Maulidur Rasul
            new Date(2, February, 2015), // Federal Territory Day
            new Date(3, February, 2015), // Thaipusam
            new Date(19, February, 2015), // Chinese New Year
            new Date(20, February, 2015), // Chinese New Year
            new Date(4, May, 2015), // Wesak Day
            new Date(6, June, 2015), // Agong's Birthday
            new Date(4, July, 2015), // Nuzul Al-Quran
            new Date(17, July, 2015), // Hari Raya Aidilfitri
            new Date(18, July, 2015), // Hari Raya Aidilfitri
            new Date(24, September, 2015), // Hari Raya Haji
            new Date(14, October, 2015), // Awal Muharram
            new Date(10, November, 2015), // Deepavali
            new Date(24, December, 2015), // Maulidur Rasul
            // 2016
            new Date(24, January, 2016), // Thaipusam
            new Date(25, January, 2016), // Thaipusam
            new Date(8, February, 2016), // Chinese New Year
            new Date(9, February, 2016), // Chinese New Year
            new Date(2, May, 2016), // Labour Day
            new Date(21, May, 2016), // Wesak Day
            new Date(4, June, 2016), // Agong's Birthday
            new Date(22, June, 2016), // Nuzul Al-Quran
            new Date(6, July, 2016), // Hari Raya Aidilfitri
            new Date(7, July, 2016), // Hari Raya Aidilfitri
            new Date(12, September, 2016), // Hari Raya Haji
            new Date(2, October, 2016), // Awal Muharram
            new Date(3, October, 2016), // Awal Muharram
            new Date(29, October, 2016), // Deepavali
            new Date(12, December, 2016), // Maulidur Rasul
            new Date(26, December, 2016), // Christmas Day (in lieu)
            // 2017
            new Date(2, January, 2017), // New Year's Day (in lieu)
            new Date(28, January, 2017), // Chinese New Year
            new Date(29, January, 2017), // Chinese New Year
            new Date(30, January, 2017), // Chinese New Year
            new Date(9, February, 2017), // Thaipusam
            new Date(11, February, 2017), // Thaipusam
            new Date(24, April, 2017), // Installation of the 15th Yang di-Pertuan Agong
            new Date(10, May, 2017), // Wesak Day
            new Date(3, June, 2017), // Agong's Birthday
            new Date(11, June, 2017), // Nuzul Al-Quran
            new Date(12, June, 2017), // Nuzul Al-Quran
            new Date(25, June, 2017), // Hari Raya Aidilfitri
            new Date(26, June, 2017), // Hari Raya Aidilfitri
            new Date(27, June, 2017), // Hari Raya Aidilfitri
            new Date(1, September, 2017), // Hari Raya Haji
            new Date(4, September, 2017), // Special holiday, 29th SEA Games
            new Date(22, September, 2017), // Awal Muharram
            new Date(18, October, 2017), // Deepavali
            new Date(1, December, 2017), // Maulidur Rasul
            // 2018
            new Date(31, January, 2018), // Thaipusam
            new Date(16, February, 2018), // Chinese New Year
            new Date(17, February, 2018), // Chinese New Year
            new Date(9, May, 2018), // GE14 polling day
            new Date(10, May, 2018), // Special Holiday
            new Date(11, May, 2018), // Special Holiday
            new Date(29, May, 2018), // Wesak Day
            new Date(2, June, 2018), // Nuzul Al-Quran
            new Date(15, June, 2018), // Hari Raya Aidilfitri
            new Date(16, June, 2018), // Hari Raya Aidilfitri
            new Date(22, August, 2018), // Hari Raya Haji
            new Date(10, September, 2018), // Agong's Birthday
            new Date(11, September, 2018), // Awal Muharram
            new Date(17, September, 2018), // Malaysia Day (in lieu)
            new Date(6, November, 2018), // Deepavali
            new Date(20, November, 2018), // Maulidur Rasul
            // 2019
            new Date(21, January, 2019), // Thaipusam
            new Date(5, February, 2019), // Chinese New Year
            new Date(6, February, 2019), // Chinese New Year
            new Date(20, May, 2019), // Wesak Day
            new Date(22, May, 2019), // Nuzul Al-Quran
            new Date(5, June, 2019), // Hari Raya Aidilfitri
            new Date(6, June, 2019), // Hari Raya Aidilfitri (in lieu)
            new Date(30, July, 2019), // Installation of the 16th Yang di-Pertuan Agong
            new Date(11, August, 2019), // Hari Raya Haji
            new Date(12, August, 2019), // Hari Raya Haji (in lieu)
            new Date(1, September, 2019), // Awal Muharram
            new Date(2, September, 2019), // Awal Muharram (in lieu)
            new Date(9, September, 2019), // Agong's Birthday
            new Date(27, October, 2019), // Deepavali
            new Date(28, October, 2019), // Deepavali (in lieu)
            new Date(9, November, 2019), // Maulidur Rasul
            // 2020
            new Date(25, January, 2020), // Chinese New Year
            new Date(26, January, 2020), // Chinese New Year
            new Date(27, January, 2020), // Chinese New Year
            new Date(9, February, 2020), // Thaipusam
            new Date(7, May, 2020), // Wesak Day
            new Date(10, May, 2020), // Nuzul Al-Quran
            new Date(11, May, 2020), // Nuzul Al-Quran (in lieu)
            new Date(24, May, 2020), // Hari Raya Aidilfitri
            new Date(25, May, 2020), // Hari Raya Aidilfitri (in lieu)
            new Date(26, May, 2020), // Hari Raya Aidilfitri (in lieu)
            new Date(8, June, 2020), // Agong's Birthday
            new Date(31, July, 2020), // Hari Raya Haji
            new Date(20, August, 2020), // Awal Muharram
            new Date(29, October, 2020), // Maulidur Rasul
            new Date(14, November, 2020), // Deepavali
            // 2021
            new Date(28, January, 2021), // Thaipusam
            new Date(12, February, 2021), // Chinese New Year
            new Date(13, February, 2021), // Chinese New Year
            new Date(29, April, 2021), // Nuzul Al-Quran
            new Date(13, May, 2021), // Hari Raya Aidilfitri
            new Date(14, May, 2021), // Hari Raya Aidilfitri (in lieu)
            new Date(26, May, 2021), // Wesak Day
            new Date(7, June, 2021), // Agong's Birthday
            new Date(20, July, 2021), // Hari Raya Haji
            new Date(10, August, 2021), // Awal Muharram
            new Date(19, October, 2021), // Maulidur Rasul
            new Date(4, November, 2021), // Deepavali
            new Date(3, December, 2021), // Special Holiday (Federal Territories)
            // 2022
            new Date(18, January, 2022), // Thaipusam
            new Date(1, February, 2022), // Chinese New Year
            new Date(2, February, 2022), // Chinese New Year
            new Date(3, February, 2022), // Federal Territory Day (in lieu)
            new Date(19, April, 2022), // Nuzul Al-Quran
            new Date(2, May, 2022), // Hari Raya Aidilfitri
            new Date(3, May, 2022), // Hari Raya Aidilfitri (in lieu)
            new Date(4, May, 2022), // Labour Day (in lieu)
            new Date(15, May, 2022), // Wesak Day
            new Date(16, May, 2022), // Wesak Day (in lieu)
            new Date(6, June, 2022), // Agong's Birthday
            new Date(10, July, 2022), // Hari Raya Haji
            new Date(11, July, 2022), // Hari Raya Haji (in lieu)
            new Date(30, July, 2022), // Awal Muharram
            new Date(9, October, 2022), // Maulidur Rasul
            new Date(10, October, 2022), // Maulidur Rasul (in lieu)
            new Date(24, October, 2022), // Deepavali
            new Date(18, November, 2022), // Special days
            new Date(28, November, 2022), // Special Bank Holiday
            new Date(26, December, 2022), // Christmas Day (in lieu)
            // 2023
            new Date(2, January, 2023), // New Year's Day (in lieu)
            new Date(22, January, 2023), // Chinese New Year
            new Date(23, January, 2023), // Chinese New Year
            new Date(24, January, 2023), // Chinese New Year
            new Date(5, February, 2023), // Thaipusam
            new Date(6, February, 2023), // Thaipusam (in lieu)
            new Date(8, April, 2023), // Nuzul Al-Quran
            new Date(21, April, 2023), // Hari Raya Aidilfitri (in lieu)
            new Date(22, April, 2023), // Hari Raya Aidilfitri
            new Date(23, April, 2023), // Hari Raya Aidilfitri (in lieu)
            new Date(24, April, 2023), // Hari Raya Aidilfitri (in lieu)
            new Date(4, May, 2023), // Wesak Day
            new Date(5, June, 2023), // Agong's Birthday
            new Date(29, June, 2023), // Hari Raya Haji
            new Date(19, July, 2023), // Awal Muharram
            new Date(28, September, 2023), // Maulidur Rasul
            new Date(12, November, 2023), // Deepavali
            new Date(13, November, 2023), // Deepavali (in lieu)
            // 2024
            new Date(25, January, 2024), // Thaipusam
            new Date(10, February, 2024), // Chinese New Year
            new Date(11, February, 2024), // Chinese New Year
            new Date(12, February, 2024), // Chinese New Year
            new Date(28, March, 2024), // Nuzul Al-Quran
            new Date(10, April, 2024), // Hari Raya Aidilfitri
            new Date(11, April, 2024), // Hari Raya Aidilfitri
            new Date(22, May, 2024), // Wesak Day
            new Date(3, June, 2024), // Agong's Birthday
            new Date(17, June, 2024), // Hari Raya Haji
            new Date(7, July, 2024), // Awal Muharram
            new Date(8, July, 2024), // Awal Muharram
            new Date(16, September, 2024), // Maulidur Rasul
            new Date(31, October, 2024), // Deepavali
            // 2025
            new Date(29, January, 2025), // Chinese New Year
            new Date(30, January, 2025), // Chinese New Year
            new Date(11, February, 2025), // Thaipusam
            new Date(18, March, 2025), // Nuzul Al-Quran
            new Date(30, March, 2025), // Hari Raya Aidilfitri (in lieu)
            new Date(31, March, 2025), // Hari Raya Aidilfitri
            new Date(1, April, 2025), // Hari Raya Aidilfitri (in lieu)
            new Date(12, May, 2025), // Wesak Day
            new Date(2, June, 2025), // Agong's Birthday
            new Date(7, June, 2025), // Hari Raya Haji
            new Date(27, June, 2025), // Awal Muharram
            new Date(1, September, 2025), // National Day (in lieu)
            new Date(5, September, 2025), // Maulidur Rasul
            new Date(15, September, 2025), // Malaysia Day (in lieu)
            new Date(20, October, 2025), // Deepavali
            // 2026
            new Date(1, February, 2026), // Thaipusam
            new Date(2, February, 2026), // Thaipusam (in lieu)
            new Date(17, February, 2026), // Chinese New Year
            new Date(18, February, 2026), // Chinese New Year
            new Date(7, March, 2026), // Nuzul Al-Quran
            new Date(20, March, 2026), // Hari Raya Aidilfitri (in lieu)
            new Date(21, March, 2026), // Hari Raya Aidilfitri
            new Date(22, March, 2026), // Hari Raya Aidilfitri (in lieu)
            new Date(23, March, 2026), // Hari Raya Aidilfitri (in lieu)
            new Date(27, May, 2026), // Hari Raya Haji
            new Date(31, May, 2026), // Wesak Day
            new Date(1, June, 2026), // Agong's Birthday
            new Date(17, June, 2026), // Awal Muharram
            new Date(25, August, 2026), // Maulidur Rasul
            new Date(8, November, 2026), // Deepavali
            new Date(9, November, 2026), // Deepavali (in lieu)
            // 2027
            new Date(22, January, 2027), // Thaipusam
            new Date(6, February, 2027), // Chinese New Year
            new Date(7, February, 2027), // Chinese New Year
            new Date(24, February, 2027), // Nuzul Al-Quran
            new Date(10, March, 2027), // Hari Raya Aidilfitri
            new Date(11, March, 2027), // Hari Raya Aidilfitri (in lieu)
            new Date(17, May, 2027), // Hari Raya Haji (in lieu)
            new Date(20, May, 2027), // Wesak Day
            new Date(5, June, 2027), // Agong's Birthday
            new Date(6, June, 2027), // Awal Muharram
            new Date(15, August, 2027), // Maulidur Rasul
            new Date(30, October, 2027) // Deepavali
    );

    private static long[] serialNumbers(final Date... dates) {
        return Arrays.stream(dates).mapToLong(Date::serialNumber).toArray();
    }

    private final class KlseImpl extends WesternImpl {

        @Override
        public String name() {
            return "Kuala Lumpur stock exchange";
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
                // Federal Territory Day
                || (d == 1 && m == February)
                // Labour Day
                || (d == 1 && m == May)
                // National Day
                || (d == 31 && m == August)
                // Malaysia Day (a federal holiday since 2010)
                || (d == 16 && m == September && y >= 2010)
                // Christmas Day
                || (d == 25 && m == December))
                return false;

            return Arrays.binarySearch(TABULATED_HOLIDAYS, date.serialNumber()) < 0;
        }
    }
}
