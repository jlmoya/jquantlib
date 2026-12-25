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
 * United States calendars.
 * <p>
 * Public holidays (see https://www.opm.gov/policy-data-oversight/pay-leave/federal-holidays):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday if
 * actually on Sunday, or to Friday if on Saturday)</li>
 * <li>Martin Luther King's birthday, third Monday in January (since
 * 1983)</li>
 * <li>Presidents' Day (a.k.a. Washington's birthday),
 * third Monday in February</li>
 * <li>Memorial Day, last Monday in May</li>
 * <li>Juneteenth, June 19th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Independence Day, July 4th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Labor Day, first Monday in September</li>
 * <li>Columbus Day, second Monday in October</li>
 * <li>Veterans' Day, November 11th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Thanksgiving Day, fourth Thursday in November</li>
 * <li>Christmas, December 25th (moved to Monday if Sunday or Friday
 * if Saturday)</li>
 * </ul>
 * <p>
 * Note that since 2015 Independence Day only impacts Libor if it
 * falls on a  weekday (see https://www.theice.com/iba/libor,
 * https://www.theice.com/marketdata/reports/170 and
 * https://www.theice.com/publicdocs/LIBOR_Holiday_Calendar_2015.pdf
 * for the fixing and value date calendars).
 * <p>
 * Holidays for the stock exchange (data from http://www.nyse.com):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday if
 * actually on Sunday)</li>
 * <li>Martin Luther King's birthday, third Monday in January (since
 * 1998)</li>
 * <li>Presidents' Day (a.k.a. Washington's birthday),
 * third Monday in February</li>
 * <li>Good Friday</li>
 * <li>Memorial Day, last Monday in May</li>
 * <li>Independence Day, July 4th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Labor Day, first Monday in September</li>
 * <li>Thanksgiving Day, fourth Thursday in November</li>
 * <li>Presidential election day, first Tuesday in November of election
 * years (until 1980)</li>
 * <li>Christmas, December 25th (moved to Monday if Sunday or Friday
 * if Saturday)</li>
 * <li>Special historic closings (see
 * http://www.nyse.com/pdfs/closings.pdf)</li>
 * </ul>
 * <p>
 * Holidays for the government bond market (data from
 * http://www.bondmarkets.com):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday if
 * actually on Sunday)</li>
 * <li>Martin Luther King's birthday, third Monday in January (since
 * 1983)</li>
 * <li>Presidents' Day (a.k.a. Washington's birthday),
 * third Monday in February</li>
 * <li>Good Friday</li>
 * <li>Memorial Day, last Monday in May</li>
 * <li>Independence Day, July 4th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Labor Day, first Monday in September</li>
 * <li>Columbus Day, second Monday in October</li>
 * <li>Veterans' Day, November 11th (moved to Monday if Sunday or
 * Friday if Saturday)</li>
 * <li>Thanksgiving Day, fourth Thursday in November</li>
 * <li>Christmas, December 25th (moved to Monday if Sunday or Friday
 * if Saturday)</li>
 * </ul>
 * <p>
 * Holidays for the North American Energy Reliability Council
 * (data from http://www.nerc.com/~oc/offpeaks.html):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday if
 * actually on Sunday)</li>
 * <li>Memorial Day, last Monday in May</li>
 * <li>Independence Day, July 4th (moved to Monday if Sunday)</li>
 * <li>Labor Day, first Monday in September</li>
 * <li>Thanksgiving Day, fourth Thursday in November</li>
 * <li>Christmas, December 25th (moved to Monday if Sunday)</li>
 * </ul>
 * <p>
 * Holidays for the Federal Reserve Bankwire System
 * (data from https://www.federalreserve.gov/aboutthefed/k8.htm
 * and https://www.frbservices.org/about/holiday-schedules):
 * <ul>
 * <li>Saturdays</li>
 * <li>Sundays</li>
 * <li>New Year's Day, January 1st (possibly moved to Monday if
 * actually on Sunday)</li>
 * <li>Martin Luther King's birthday, third Monday in January (since
 * 1983)</li>
 * <li>Presidents' Day (a.k.a. Washington's birthday),
 * third Monday in February</li>
 * <li>Memorial Day, last Monday in May</li>
 * <li>Juneteenth, June 19th (moved to Monday if Sunday)</li>
 * <li>Independence Day, July 4th (moved to Monday if Sunday)</li>
 * <li>Labor Day, first Monday in September</li>
 * <li>Columbus Day, second Monday in October</li>
 * <li>Veterans' Day, November 11th (moved to Monday if Sunday)</li>
 * <li>Thanksgiving Day, fourth Thursday in November</li>
 * <li>Christmas, December 25th (moved to Monday if Sunday)</li>
 * </ul>
 * <p>
 * <p>
 * against a list of known holidays.
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 * @category calendars
 */

@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain" } )

public class UnitedStates extends Calendar {

    public UnitedStates() {
        this(Market.SETTLEMENT);
    }

    //
    // public constructors
    //

    public UnitedStates(final Market market) {
        switch ( market ) {
        case SETTLEMENT:
            impl = new SettlementImpl();
            break;
        case NYSE:
            impl = new NyseImpl();
            break;
        case GOVERNMENTBOND:
            impl = new GovernmentBondImpl();
            break;
        case NERC:
            impl = new NercImpl();
            break;
        case FederalReserve:
            impl = new FederalReserveImpl();
            break;
        case LiborImpact:
            impl = new LiborImpactImpl();
            break;
        case SOFR:
            impl = new SofrImpl();
            break;
        default:
            throw new LibraryException(UNKNOWN_MARKET);
        }
    }

    private static boolean isWashingtonBirthday(final int d, final Month m, final int y, final Weekday w) {
        if ( y >= 1971 ) {
            // third Monday in February
            return (d >= 15 && d <= 21) && w == Weekday.Monday && m == Month.February;
        } else {
            // February 22nd, possibly adjusted
            return (d == 22 || (d == 23 && w == Weekday.Monday) || (d == 21 && w == Weekday.Friday))
                    && m == Month.February;
        }
    }

    //
    // private final inner classes
    //

    private static boolean isMemorialDay(final int d, final Month m, final int y, final Weekday w) {
        if ( y >= 1971 ) {
            // last Monday in May
            return d >= 25 && w == Weekday.Monday && m == Month.May;
        } else {
            // May 30th, possibly adjusted
            return (d == 30 || (d == 31 && w == Weekday.Monday) || (d == 29 && w == Weekday.Friday)) && m == Month.May;
        }
    }

    private static boolean isVeteransDayNoSaturday(final int d, final Month m, final int y, final Weekday w) {
        if ( y <= 1970 || y >= 1978 ) {
            // November 11th, adjusted, but no Saturday->Friday
            return (d == 11 || (d == 12 && w == Weekday.Monday)) && m == Month.November;
        } else {
            // fourth Monday in October (1971-1977)
            return (d >= 22 && d <= 28) && w == Weekday.Monday && m == Month.October;
        }
    }

    /**
     * Veterans Day, with Saturday->Friday rollback (used by Settlement / GovBond).
     * Mirrors C++ v1.42.1 unitedstates.cpp:68-77 {@code isVeteransDay}.
     */
    private static boolean isVeteransDay(final int d, final Month m, final int y, final Weekday w) {
        if ( y <= 1970 || y >= 1978 ) {
            // November 11th, adjusted (Sat->Fri, Sun->Mon)
            return (d == 11 || (d == 12 && w == Weekday.Monday) || (d == 10 && w == Weekday.Friday))
                    && m == Month.November;
        } else {
            // fourth Monday in October (1971-1977)
            return (d >= 22 && d <= 28) && w == Weekday.Monday && m == Month.October;
        }
    }

    /**
     * Labor Day — first Monday in September. Mirrors C++ v1.42.1 unitedstates.cpp:57-60.
     */
    private static boolean isLaborDay(final int d, final Month m, final int y, final Weekday w) {
        return d <= 7 && w == Weekday.Monday && m == Month.September;
    }

    /**
     * Columbus Day — second Monday in October, since 1971. Mirrors C++ v1.42.1 unitedstates.cpp:62-66.
     */
    private static boolean isColumbusDay(final int d, final Month m, final int y, final Weekday w) {
        return (d >= 8 && d <= 14) && w == Weekday.Monday && m == Month.October && y >= 1971;
    }

    /**
     * Juneteenth, declared 2021 and observed by exchanges from 2022 onward.
     *
     * @param moveToFriday when true (default), Saturday->Friday rollback is honored (matches C++ default param).
     *                     Federal Reserve passes false.
     */
    private static boolean isJuneteenth(final int d, final Month m, final int y, final Weekday w,
            final boolean moveToFriday) {
        return (d == 19 || (d == 20 && w == Weekday.Monday) || ((d == 18 && w == Weekday.Friday) && moveToFriday))
                && m == Month.June && y >= 2022;
    }

    /**
     * US calendars
     */
    public enum Market {
        SETTLEMENT,     // generic settlement calendar
        NYSE,           // New York stock exchange calendar
        GOVERNMENTBOND, // government-bond calendar
        NERC,           // off-peak days for NERC
        FederalReserve, // Federal Reserve Bankwire System (Phase 5g.5d)
        LiborImpact,    // Libor impact calendar (Phase Bug-Fix-5)
        SOFR            // SOFR fixing calendar (extends GovernmentBond with Good Friday closure; Phase 5e.5b-CFC-d)
    }

    private final class SettlementImpl extends WesternImpl {

        @Override
        public String name() {
            return "US settlement";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();
            // Mirrors C++ v1.42.1 ql/time/calendars/unitedstates.cpp:134-169
            // UnitedStates::SettlementImpl::isBusinessDay. Bug-Fix Phase 1.3:
            // previously diverged in MLK y>=1983 guard, Washington/Memorial
            // /Veterans/Columbus pre-1971 forms, and was missing helper-based
            // 1971-1977 Veterans-Day (fourth Monday in October) rule.
            if ( isWeekend(w)
                    // New Year's Day (possibly moved to Monday if on Sunday)
                    || ((d == 1 || (d == 2 && w == Weekday.Monday)) && m == Month.January)
                    // (or to Friday if on Saturday)
                    || (d == 31 && w == Weekday.Friday && m == Month.December)
                    // Martin Luther King's birthday (third Monday in January, since 1983)
                    || ((d >= 15 && d <= 21) && w == Weekday.Monday && m == Month.January && y >= 1983)
                    // Washington's birthday (third Monday in February since 1971; Feb 22 adjusted otherwise)
                    || isWashingtonBirthday(d, m, y, w)
                    // Memorial Day (last Monday in May since 1971; May 30 adjusted otherwise)
                    || isMemorialDay(d, m, y, w)
                    // Juneteenth (Monday if Sunday or Friday if Saturday) — observed since 2022
                    || isJuneteenth(d, m, y, w, true)
                    // Independence Day (Monday if Sunday or Friday if Saturday)
                    || ((d == 4 || (d == 5 && w == Weekday.Monday) || (d == 3 && w == Weekday.Friday))
                        && m == Month.July)
                    // Labor Day (first Monday in September)
                    || isLaborDay(d, m, y, w)
                    // Columbus Day (second Monday in October, since 1971)
                    || isColumbusDay(d, m, y, w)
                    // Veteran's Day (Nov 11 with Sat->Fri / Sun->Mon for y<=1970 or y>=1978; fourth Monday of October 1971-1977)
                    || isVeteransDay(d, m, y, w)
                    // Thanksgiving Day (fourth Thursday in November)
                    || ((d >= 22 && d <= 28) && w == Weekday.Thursday && m == Month.November)
                    // Christmas (Monday if Sunday or Friday if Saturday)
                    || ((d == 25 || (d == 26 && w == Weekday.Monday) || (d == 24 && w == Weekday.Friday))
                        && m == Month.December) ) {
                return false;
            }
            return true;
        }
    }

    /**
     * US calendar with the Independence Day "Libor impact" exemption.
     *
     * <p>Mirrors C++ v1.42.1 ql/time/calendars/unitedstates.cpp
     * {@code UnitedStates::LiborImpactImpl::isBusinessDay}.
     *
     * <p>Per ICE LIBOR holiday calendars
     * (<https://www.theice.com/iba/libor>, <https://www.theice.com/marketdata/reports/170>), since 2015 a July 4
     * (Independence Day) observance falls back to the regular settlement rule only when it lands on a weekday. When it
     * would have been moved to Monday (Jul 5) or Friday (Jul 3), the day remains a Libor business day.
     *
     * <p>Phase Bug-Fix-5.
     */
    private final class LiborImpactImpl extends WesternImpl {

        private final SettlementImpl settlement = new SettlementImpl();

        @Override
        public String name() {
            return "US with Libor impact";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();
            // Since 2015 Independence Day only impacts Libor if it falls
            // on a weekday — i.e. the Saturday->Friday and Sunday->Monday
            // moves are NOT observed. Return true (business day) for those
            // moved-observance dates.
            if ( ((d == 5 && w == Weekday.Monday) || (d == 3 && w == Weekday.Friday)) && m == Month.July
                    && y >= 2015 ) {
                return true;
            }
            return settlement.isBusinessDay(date);
        }
    }

    private final class NyseImpl extends WesternImpl {

        @Override
        public String name() {
            return "New York stock exchange";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday if on Sunday)
                || ((d == 1 || (d == 2 && w == Monday)) && m == January)
                // Washington's birthday (third Monday in February)
                || isWashingtonBirthday(d, m, y, w)
                // Good Friday
                || (dd == em-3)
                // Memorial Day (last Monday in May)
                || isMemorialDay(d, m, y, w)
                // Juneteenth (Monday if Sunday or Friday if Saturday)
                || isJuneteenth(d, m, y, w, true)
                // Independence Day (Monday if Sunday or Friday if Saturday)
                || ((d == 4 || (d == 5 && w == Monday) ||
                     (d == 3 && w == Friday)) && m == July)
                // Labor Day (first Monday in September)
                || isLaborDay(d, m, y, w)
                // Thanksgiving Day (fourth Thursday in November)
                || ((d >= 22 && d <= 28) && w == Thursday && m == November)
                // Christmas (Monday if Sunday or Friday if Saturday)
                || ((d == 25 || (d == 26 && w == Monday) ||
                     (d == 24 && w == Friday)) && m == December)
                ) return false;

            if (y >= 1998 && (d >= 15 && d <= 21) && w == Monday && m == January)
                // Martin Luther King's birthday (third Monday in January)
                return false;

            if ((y <= 1968 || (y <= 1980 && y % 4 == 0)) && m == November
                && d <= 7 && w == Tuesday)
                // Presidential election days
                return false;

            // Special closings
            if (// President Carter's Funeral
                (y == 2025 && m == January && d == 9)
                // President Bush's Funeral
                || (y == 2018 && m == December && d == 5)
                // Hurricane Sandy
                || (y == 2012 && m == October && (d == 29 || d == 30))
                // President Ford's funeral
                || (y == 2007 && m == January && d == 2)
                // President Reagan's funeral
                || (y == 2004 && m == June && d == 11)
                // September 11-14, 2001
                || (y == 2001 && m == September && (11 <= d && d <= 14))
                // President Nixon's funeral
                || (y == 1994 && m == April && d == 27)
                // Hurricane Gloria
                || (y == 1985 && m == September && d == 27)
                // 1977 Blackout
                || (y == 1977 && m == July && d == 14)
                // Funeral of former President Lyndon B. Johnson.
                || (y == 1973 && m == January && d == 25)
                // Funeral of former President Harry S. Truman
                || (y == 1972 && m == December && d == 28)
                // National Day of Participation for the lunar exploration.
                || (y == 1969 && m == July && d == 21)
                // Funeral of former President Eisenhower.
                || (y == 1969 && m == March && d == 31)
                // Closed all day - heavy snow.
                || (y == 1969 && m == February && d == 10)
                // Day after Independence Day.
                || (y == 1968 && m == July && d == 5)
                // June 12-Dec. 31, 1968
                // Four day week (closed on Wednesdays) - Paperwork Crisis
                || (y == 1968 && dd >= 163 && w == Wednesday)
                // Day of mourning for Martin Luther King Jr.
                || (y == 1968 && m == April && d == 9)
                // Funeral of President Kennedy
                || (y == 1963 && m == November && d == 25)
                // Day before Decoration Day
                || (y == 1961 && m == May && d == 29)
                // Day after Christmas
                || (y == 1958 && m == December && d == 26)
                // Christmas Eve
                || ((y == 1954 || y == 1956 || y == 1965)
                    && m == December && d == 24)
                ) return false;

            return true;
        }
    }

    //
    // private helpers — shared rules used by the FederalReserve calendar.
    //
    // Mirrors the anonymous-namespace helpers in C++ v1.42.1
    // ql/time/calendars/unitedstates.cpp.
    //

    private class GovernmentBondImpl extends WesternImpl {

        @Override
        public String name() {
            return "US government bond market";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth(), dd = date.dayOfYear();
            final Month m = date.month();
            final int y = date.year();
            final int em = easterMonday(y);
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday if on Sunday)
                || ((d == 1 || (d == 2 && w == Monday)) && m == January)
                // Martin Luther King's birthday (third Monday in January)
                || ((d >= 15 && d <= 21) && w == Monday && m == January
                    && y >= 1983)
                // Washington's birthday (third Monday in February)
                || isWashingtonBirthday(d, m, y, w)
                // Good Friday. Since 1996 it's an early close and not a full market
                // close when it coincides with the NFP release date, which is the
                // first Friday of the month(*).
                // See <https://www.sifma.org/resources/general/holiday-schedule/>
                //
                // (*) The full rule is "the third Friday after the conclusion of the
                // week which includes the 12th of the month". This is usually the
                // first Friday of the next month, but can be the second Friday if the
                // month has fewer than 31 days. Since Good Friday is always between
                // March 20th and April 23rd, it can only coincide with the April NFP,
                // which is always on the first Friday, because March has 31 days.
                || (dd == em-3 && (y < 1996 || d > 7))
                // Memorial Day (last Monday in May)
                || isMemorialDay(d, m, y, w)
                // Juneteenth (Monday if Sunday or Friday if Saturday)
                || isJuneteenth(d, m, y, w, true)
                // Independence Day (Monday if Sunday or Friday if Saturday)
                || ((d == 4 || (d == 5 && w == Monday) ||
                     (d == 3 && w == Friday)) && m == July)
                // Labor Day (first Monday in September)
                || isLaborDay(d, m, y, w)
                // Columbus Day (second Monday in October)
                || isColumbusDay(d, m, y, w)
                // Veteran's Day (Monday if Sunday)
                || isVeteransDayNoSaturday(d, m, y, w)
                // Thanksgiving Day (fourth Thursday in November)
                || ((d >= 22 && d <= 28) && w == Thursday && m == November)
                // Christmas (Monday if Sunday or Friday if Saturday)
                || ((d == 25 || (d == 26 && w == Monday) ||
                     (d == 24 && w == Friday)) && m == December))
                return false;

            // Special closings
            if (// President Bush's Funeral
                (y == 2018 && m == December && d == 5)
                // Hurricane Sandy
                || (y == 2012 && m == October && d == 30)
                // President Reagan's funeral
                || (y == 2004 && m == June && d == 11)
                ) return false;

            return true;
        }
    }

    /**
     * SOFR fixing calendar — extends {@link GovernmentBondImpl} with full Good Friday closure (no NFP exception).
     * Mirrors C++ v1.42.1 {@code UnitedStates::SofrImpl::isBusinessDay} (unitedstates.cpp:332-344).
     *
     * <p>From the C++ comment block: "so far (that is, up to 2023 at the
     * time of this change) SOFR never fixed on Good Friday. We're extrapolating that pattern. This might change if a
     * fixing on Good Friday occurs in future years."
     *
     * <p>Phase 5e.5b-CFC-d.
     */
    private final class SofrImpl extends GovernmentBondImpl {

        @Override
        public String name() {
            return "SOFR fixing calendar";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final int dY = date.dayOfYear();
            final int y = date.year();
            // Good Friday — full closure (no NFP exception); GovernmentBond's
            // NFP carve-out doesn't apply for SOFR fixings.
            if ( dY == easterMonday(y) - 3 ) {
                return false;
            }
            return super.isBusinessDay(date);
        }
    }

    private final class NercImpl extends WesternImpl {

        @Override
        public String name() {
            return "North American Energy Reliability Council";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();
            if (isWeekend(w)
                // New Year's Day (possibly moved to Monday if on Sunday)
                || ((d == 1 || (d == 2 && w == Monday)) && m == January)
                // Memorial Day (last Monday in May)
                || isMemorialDay(d, m, y, w)
                // Independence Day (Monday if Sunday)
                || ((d == 4 || (d == 5 && w == Monday)) && m == July)
                // Labor Day (first Monday in September)
                || isLaborDay(d, m, y, w)
                // Thanksgiving Day (fourth Thursday in November)
                || ((d >= 22 && d <= 28) && w == Thursday && m == November)
                // Christmas (Monday if Sunday)
                || ((d == 25 || (d == 26 && w == Monday)) && m == December))
                return false;
            return true;
        }
    }

    /**
     * Federal Reserve Bankwire System holidays.
     *
     * <p>Mirrors C++ v1.42.1 ql/time/calendars/unitedstates.cpp
     * {@code UnitedStates::FederalReserveImpl::isBusinessDay}. Holiday set per
     * <https://www.frbservices.org/about/holiday-schedules>:
     * <ul>
     *   <li>Saturdays</li>
     *   <li>Sundays</li>
     *   <li>New Year's Day, January 1st (moved to Monday if Sunday)</li>
     *   <li>Martin Luther King's birthday, third Monday in January (since 1983)</li>
     *   <li>Washington's birthday (third Monday in February since 1971; Feb 22nd otherwise)</li>
     *   <li>Memorial Day (last Monday in May since 1971; May 30th otherwise)</li>
     *   <li>Juneteenth (Monday if Sunday) — observed since 2022, no Saturday->Friday move</li>
     *   <li>Independence Day, July 4th (moved to Monday if Sunday only — no Saturday->Friday)</li>
     *   <li>Labor Day, first Monday in September</li>
     *   <li>Columbus Day, second Monday in October (since 1971)</li>
     *   <li>Veterans' Day (Monday if Sunday only — no Saturday->Friday)</li>
     *   <li>Thanksgiving, fourth Thursday in November</li>
     *   <li>Christmas, December 25th (moved to Monday if Sunday only)</li>
     * </ul>
     *
     * <p>Phase 5g.5d.
     */
    private final class FederalReserveImpl extends WesternImpl {

        @Override
        public String name() {
            return "Federal Reserve Bankwire System";
        }

        @Override
        public boolean isBusinessDay(final Date date) {
            final Weekday w = date.weekday();
            final int d = date.dayOfMonth();
            final Month m = date.month();
            final int y = date.year();
            return !isWeekend(w)
                    // New Year's Day (possibly moved to Monday if on Sunday)
                    && ((d != 1 && (d != 2 || w != Weekday.Monday)) || m != Month.January)
                    // Martin Luther King's birthday (third Monday in January, since 1983)
                    && ((d < 15 || d > 21) || w != Weekday.Monday || m != Month.January || y < 1983)
                    // Washington's birthday (third Monday in February since 1971; Feb 22 adjusted otherwise)
                    && !isWashingtonBirthday(d, m, y, w)
                    // Memorial Day (last Monday in May since 1971; May 30 adjusted otherwise)
                    && !isMemorialDay(d, m, y, w)
                    // Juneteenth (Monday if Sunday) — moveToFriday=false for Federal Reserve
                    && !isJuneteenth(d, m, y, w, false)
                    // Independence Day (Monday if Sunday) — no Saturday->Friday move
                    && ((d != 4 && (d != 5 || w != Weekday.Monday)) || m != Month.July)
                    // Labor Day (first Monday in September)
                    && (d > 7 || w != Weekday.Monday || m != Month.September)
                    // Columbus Day (second Monday in October, since 1971)
                    && ((d < 8 || d > 14) || w != Weekday.Monday || m != Month.October || y < 1971)
                    // Veterans' Day (Monday if Sunday) — no Saturday->Friday move
                    && !isVeteransDayNoSaturday(d, m, y, w)
                    // Thanksgiving Day (fourth Thursday in November)
                    && ((d < 22 || d > 28) || w != Weekday.Thursday || m != Month.November)
                    // Christmas (Monday if Sunday) — no Saturday->Friday move
                    && ((d != 25 && (d != 26 || w != Weekday.Monday)) || m != Month.December);
        }
    }
}
