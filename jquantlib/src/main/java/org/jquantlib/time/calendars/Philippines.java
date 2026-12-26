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
import static org.jquantlib.time.Weekday.Monday;

import java.util.Arrays;

import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Weekday;

/**
 * Philippine calendar.
 * <p>
 * Holidays for the Philippine Stock Exchange.
 * <p>
 * The exchange is closed on both classes of holiday defined by the
 * Labor Code, the regular holidays and the special (non-working) days,
 * which are also the days on which banks supervised by the Bangko
 * Sentral ng Pilipinas are closed. The list additionally contains a few
 * dates on which the exchange alone suspended trading, so it is not a
 * banking calendar.
 * <p>
 * Holidays with a fixed date or a computable rule:
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st</li>
 * <li>Maundy Thursday</li>
 * <li>Good Friday</li>
 * <li>Araw ng Kagitingan (Day of Valor), April 9th</li>
 * <li>Labor Day, May 1st</li>
 * <li>Independence Day, June 12th</li>
 * <li>Ninoy Aquino Day, August 21st (a special non-working day since
 * RA 9256 of 2004)</li>
 * <li>National Heroes Day, the last Monday of August</li>
 * <li>All Saints' Day, November 1st</li>
 * <li>Bonifacio Day, November 30th</li>
 * <li>Feast of the Immaculate Conception, December 8th (a special
 * non-working day since RA 10966 of 2017)</li>
 * <li>Christmas Day, December 25th</li>
 * <li>Rizal Day, December 30th</li>
 * <li>Last Day of the Year, December 31st</li>
 * </ul>
 * <p>
 * Black Saturday is proclaimed a special (non-working) day every year,
 * but by construction it always falls on a Saturday and so is already
 * covered by the weekend rule.
 * <p>
 * Holidays with no fixed rule, tabulated for 2020 to 2027:
 * <ul>
 * <li>Eid'l Fitr</li>
 * <li>Eid'l Adha</li>
 * <li>Chinese New Year (a special non-working day since 2012)</li>
 * <li>All Souls' Day and Christmas Eve, which are proclaimed in most
 * but not all years</li>
 * <li>EDSA People Power Revolution Anniversary, a special non-working
 * day up to 2023 and a special working day from 2025</li>
 * <li>Election days</li>
 * <li>One-off additional special non-working days, and the two days on
 * which the exchange was closed by the COVID-19 trading suspension
 * of March 2020</li>
 * </ul>
 * <p>
 * A handful of the rule-based holidays above were transferred to another
 * date by proclamation (Bonifacio Day in 2023, Ninoy Aquino Day in 2024)
 * or downgraded to a special working day (the Last Day of the Year in
 * 2021); those years are handled as explicit exceptions.
 * <p>
 * The Islamic festivals, Chinese New Year and the additional special
 * days are set each year by presidential proclamation rather than by
 * rule, so they are tabulated from the published proclamations rather
 * than computed. Outside the tabulated range only the rule-based
 * holidays above are returned. The 2027 proclamation had not been
 * issued when this calendar was written, so the 2027 entries cover only
 * the festivals whose dates can be predicted (Chinese New Year and the
 * two Islamic festivals, the latter still subject to moon sighting);
 * any additional special (non-working) day declared for that year is
 * missing. The rules also predate the
 * "holiday economics" transfers of RA 9492, so years before 2011 are
 * not reliable.
 * <p>
 * Holiday dates compiled from the presidential proclamations published
 * by the Official Gazette and the Presidential Communications Office
 * (Proclamations 845 s.2019, 986 and 1107 s.2021, 1236 s.2021, 1357
 * s.2022, 42 and 90 s.2022, 167 and 425 s.2023, 368 and 665 s.2024,
 * 727 s.2024 and 1006 s.2025), cross-checked against
 * <a href="https://www.officeholidays.com/countries/philippines">officeholidays.com/countries/philippines</a>. They should
 * be verified against the trading calendar published by the Philippine
 * Stock Exchange at <a href="https://www.pse.com.ph/">pse.com.ph</a> before being relied upon.
 *
 * @author Jose Moya
 * @category calendars
 */
// C++ parity: ql/time/calendars/philippines.{hpp,cpp} (v1.44.1)
public class Philippines extends Calendar {

    public Philippines() {
        this(Market.PSE);
    }

    public Philippines(final Market market) {
        impl = switch (market) {
            case PSE -> new PseImpl();
        };
    }

    public enum Market {
        /**
         * Philippine Stock Exchange
         */
        PSE
    }

    // Holidays that cannot be derived from a rule: the Islamic and Chinese festivals, the additional special
    // (non-working) days proclaimed in a given year only, election days, and the days on which the exchange itself was
    // closed. In ascending order.
    private static final long[] TABULATED_HOLIDAYS = serialNumbers(
            // 2020
            new Date(25, January, 2020), // Chinese New Year
            new Date(25, February, 2020), // EDSA People Power Revolution Anniversary
            new Date(17, March, 2020), // COVID-19 trading suspension
            new Date(18, March, 2020), // Market Holiday
            new Date(25, May, 2020), // Eid'l Fitr
            new Date(31, July, 2020), // Eid'l Adha
            new Date(2, November, 2020), // All Souls' Day
            new Date(12, November, 2020), // No Trading
            new Date(24, December, 2020), // Christmas Eve
            // 2021
            new Date(12, February, 2021), // Chinese New Year
            new Date(25, February, 2021), // EDSA People Power Revolution Anniversary
            new Date(13, May, 2021), // Eid'l Fitr
            new Date(20, July, 2021), // Eid'l Adha
            // 2022
            new Date(1, February, 2022), // Chinese New Year
            new Date(25, February, 2022), // EDSA People Power Revolution Anniversary
            new Date(3, May, 2022), // Eid'l Fitr
            new Date(9, May, 2022), // National and local elections
            new Date(10, July, 2022), // Eid'l Adha
            new Date(26, September, 2022), // No Trading
            new Date(31, October, 2022), // Additional special (non-working) day
            new Date(26, December, 2022), // Additional special (non-working) day
            // 2023
            new Date(2, January, 2023), // Additional special (non-working) day
            new Date(24, February, 2023), // EDSA anniversary, in lieu of February 25th
            new Date(10, April, 2023), // Araw ng Kagitingan, in lieu of April 9th
            new Date(21, April, 2023), // Eid'l Fitr
            new Date(28, June, 2023), // Eid'l Adha
            new Date(30, October, 2023), // Barangay and Sangguniang Kabataan elections
            new Date(2, November, 2023), // All Souls' Day
            new Date(27, November, 2023), // Bonifacio Day, in lieu of November 30th
            new Date(26, December, 2023), // Additional special (non-working) day
            // 2024
            new Date(9, February, 2024), // Additional special (non-working) day
            new Date(10, February, 2024), // Chinese New Year
            new Date(10, April, 2024), // Eid'l Fitr
            new Date(17, June, 2024), // Eid'l Adha
            new Date(24, July, 2024), // Closed - Typhoon
            new Date(23, August, 2024), // Ninoy Aquino Day, in lieu of August 21st
            new Date(2, November, 2024), // All Souls' Day
            new Date(24, December, 2024), // Christmas Eve
            // 2025
            new Date(29, January, 2025), // Chinese New Year
            new Date(1, April, 2025), // Eid'l Fitr
            new Date(12, May, 2025), // National and local elections
            new Date(6, June, 2025), // Eid'l Adha
            new Date(27, July, 2025), // Founding anniversary of the Iglesia ni Cristo
            new Date(31, October, 2025), // Additional special (non-working) day
            new Date(24, December, 2025), // Christmas Eve
            // 2026
            new Date(17, February, 2026), // Chinese New Year
            new Date(20, March, 2026), // Eid'l Fitr
            new Date(27, May, 2026), // Eid'l Adha
            new Date(2, November, 2026), // All Souls' Day
            new Date(24, December, 2026), // Christmas Eve
            // 2027
            new Date(6, February, 2027), // Chinese New Year
            new Date(10, March, 2027), // Eid'l Fitr
            new Date(17, May, 2027) // Eid'l Adha
    );

    // Rule-based holidays that a proclamation moved to another date or turned into a special working day for one year
    // only. In ascending order.
    private static final long[] WITHDRAWN_HOLIDAYS = serialNumbers(
            new Date(31, December, 2021), // declared a special working day
            new Date(30, November, 2023), // Bonifacio Day moved to November 27th
            new Date(21, August, 2024) // Ninoy Aquino Day moved to August 23rd
    );

    private static long[] serialNumbers(final Date... dates) {
        return Arrays.stream(dates).mapToLong(Date::serialNumber).toArray();
    }

    private final class PseImpl extends WesternImpl {

        @Override
        public String name() {
            return "Philippine stock exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);

            if (isWeekend(w)) {
                return false;
            }

            if (Arrays.binarySearch(WITHDRAWN_HOLIDAYS, date.serialNumber()) >= 0) {
                return true;
            }

            if (// New Year's Day
                (d == 1 && m == January)
                // Maundy Thursday
                || (dd == em - 4)
                // Good Friday
                || (dd == em - 3)
                // Araw ng Kagitingan (Day of Valor)
                || (d == 9 && m == April)
                // Labor Day
                || (d == 1 && m == May)
                // Independence Day
                || (d == 12 && m == June)
                // Ninoy Aquino Day (a special non-working day since RA 9256)
                || (d == 21 && m == August && y >= 2004)
                // National Heroes Day (the last Monday of August)
                || (d >= 25 && m == August && w == Monday)
                // All Saints' Day
                || (d == 1 && m == November)
                // Bonifacio Day
                || (d == 30 && m == November)
                // Feast of the Immaculate Conception (since RA 10966)
                || (d == 8 && m == December && y >= 2018)
                // Christmas Day
                || (d == 25 && m == December)
                // Rizal Day
                || (d == 30 && m == December)
                // Last Day of the Year
                || (d == 31 && m == December))
                return false;

            return Arrays.binarySearch(TABULATED_HOLIDAYS, date.serialNumber()) < 0;
        }
    }
}
