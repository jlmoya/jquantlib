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

/*
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006 StatPro Italia srl
 Copyright (C) 2004 Jeff Yu

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.time;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.lang.exceptions.LibraryException;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This class provides methods for determining whether a date is a business day or a holiday for a given market, and for
 * incrementing/decrementing a date of a given number of business days.
 * <p>
 * A calendar should be defined for specific exchange holiday schedule or for general country holiday schedule. Legacy
 * city holiday schedule calendars will be moved to the exchange/country convention.
 *
 * @author Richard Gomes
 */
@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = { "Zahid Hussain",
        "Richard Gomes" } )
public class Calendar {

    //
    // public static fields
    //

    public static final String UNKNOWN_MARKET = "Unknown market";
    public static final String UKNOWN_BUSINESS_DAY_CONVENTION = "Unknown business day convention";

    //
    // private static fields — shared holiday state keyed by Impl.sharingKey()
    //
    // Mirrors C++ v1.42.1 ql/time/calendars/*.cpp which install per-subclass
    // function-local statics (e.g. {@code TARGET::TARGET} stores a
    // {@code static ext::shared_ptr<Calendar::Impl>}). All instances of the
    // same concrete calendar share one Impl — including {@code addedHolidays}
    // and {@code removedHolidays} sets. The Java port keeps {@code Impl} as
    // a per-instance field but routes the mutable holiday sets through these
    // static maps so that {@code new Target().addHoliday(d)} is visible to
    // any subsequent {@code new Target()} instance, matching the C++ test
    // {@code testModifiedCalendarsShared}.
    //
    // The sharing key defaults to {@code Impl.getClass()} (per-Impl-subclass
    // sharing). BespokeCalendar and JointCalendar override
    // {@link Impl#sharingKey()} to return a per-instance object so their
    // per-instance state is not aliased across siblings (mirrors C++:
    // {@code bespokeImpl_ = ext::make_shared<...>(name)} and
    // {@code impl_ = ext::shared_ptr<...>(new JointCalendar::Impl(...))} —
    // both per-instance).
    //
    private static final Map< Object, Set< Date > > sharedAddedHolidays =
            new ConcurrentHashMap<>();
    private static final Map< Object, Set< Date > > sharedRemovedHolidays =
            new ConcurrentHashMap<>();

    //
    // protected fields
    //

    /**
     * All extended classes *must* initialize this field.
     *
     * @see <a href="http://www.boost.org/doc/libs/1_40_0/libs/smart_ptr/sp_techniques.html#pimpl">"Pimpl" idiom</a>
     */
    protected Impl impl;

    //
    // public constructors
    //

    public Calendar() {
        // empty!
    }

    private void requireImplementation() {
        QL.require(impl != null, "no calendar implementation provided");
    }

    //
    // package-private helpers — resolve shared holiday sets for an Impl
    //

    /**
     * Returns the shared added-holiday {@link Set} for the given {@link Impl},
     * keyed by {@link Impl#sharingKey()}. Lazily initialized; thread-safe.
     */
    static Set< Date > addedHolidaysFor(final Impl impl) {
        final Object key = impl.sharingKey();
        Set< Date > s = sharedAddedHolidays.get(key);
        if ( s == null ) {
            // Use a synchronized HashSet so concurrent add/remove from
            // multiple threads (the JVM-side equivalent of C++'s
            // single-threaded shared_ptr Impl semantics) are safe.
            final Set< Date > created = Collections.synchronizedSet(new HashSet<>());
            s = sharedAddedHolidays.putIfAbsent(key, created);
            if ( s == null ) {
                s = created;
            }
        }
        return s;
    }

    /**
     * Returns the shared removed-holiday {@link Set} for the given {@link Impl},
     * keyed by {@link Impl#sharingKey()}. Lazily initialized; thread-safe.
     */
    static Set< Date > removedHolidaysFor(final Impl impl) {
        final Object key = impl.sharingKey();
        Set< Date > s = sharedRemovedHolidays.get(key);
        if ( s == null ) {
            final Set< Date > created = Collections.synchronizedSet(new HashSet<>());
            s = sharedRemovedHolidays.putIfAbsent(key, created);
            if ( s == null ) {
                s = created;
            }
        }
        return s;
    }

    //
    // public methods
    //

    /**
     * Returns the holidays between two dates
     */
    public static List< Date > holidayList(final Calendar c, final Date from, final Date to,
            final boolean includeWeekEnds) {
        return c.holidayList(from, to, includeWeekEnds);
    }

    /** The holidays from one date to the other, both included. */
    public List< Date > holidayList(final Date from, final Date to, final boolean includeWeekEnds) /* @ReadOnly */ {
        final List< Date > result = new ArrayList<>();
        for ( Date d = from.clone(); d.le(to); d = d.add(1) ) {
            if ( isHoliday(d) && (includeWeekEnds || !isWeekend(d.weekday())) ) {
                result.add(d);
            }
        }
        return result;
    }

    public List< Date > holidayList(final Date from, final Date to) {
        return holidayList(from, to, false);
    }

    /** The business days from one date to the other, both included. */
    public List< Date > businessDayList(final Date from, final Date to) /* @ReadOnly */ {
        final List< Date > result = new ArrayList<>();
        for ( Date d = from.clone(); d.le(to); d = d.add(1) ) {
            if ( isBusinessDay(d) ) {
                result.add(d);
            }
        }
        return result;
    }

    public static boolean eq(final Calendar c1, final Calendar c2) {
        return (c1.empty() && c2.empty()) || (!c1.empty() && !c2.empty() && c1.name().equals(c2.name()));
    }

    public static boolean ne(final Calendar c1, final Calendar c2) {
        return !eq(c1, c2);
    }

    /**
     * Returns whether or not the calendar is initialized
     */
    public boolean empty() /* @ReadOnly */ {
        return impl == null;
    }

    /**
     * Returns the name of the calendar. warning This method is used for output and comparison between calendars. It is
     * <b>not</b> meant to be used for writing switch-on-type code.
     *
     * @return String - name of calendar
     */
    public String name() /* @ReadOnly */ {
        requireImplementation();
        return impl.name();
    }

    @Override
    public String toString() {
        return name();
    }

    /**
     * Returns <tt>true</tt> if the date is a business day for the given market.
     */
    public boolean isBusinessDay(final Date d) /* @ReadOnly */ {
        requireImplementation();
        if ( addedHolidaysFor(impl).contains(d) )
            return false;
        if ( removedHolidaysFor(impl).contains(d) )
            return true;
        return impl.isBusinessDay(d);
    }

    /**
     * Returns <tt>true</tt> if the date is a holiday for the given market.
     */
    public boolean isHoliday(final Date d) /* @ReadOnly */ {
        return !isBusinessDay(d);
    }

    /**
     * Returns <tt>true</tt> iff the weekday is part of the weekend for the given market.
     */
    public boolean isWeekend(final Weekday w) /* @ReadOnly */ {
        requireImplementation();
        return impl.isWeekend(w);
    }

    /**
     * Returns <tt>true</tt> if the date is last business day for the month in given market.
     */
    public boolean isEndOfMonth(final Date d) /* @ReadOnly */ {
        return d.ge(endOfMonth(d));
    }

    /**
     * Returns last business day of the month to which the given date belongs
     *
     * @param d
     * @return last business Date based on passed date
     */
    public Date endOfMonth(final Date d) /* @ReadOnly */ {
        return adjust(Date.endOfMonth(d), BusinessDayConvention.Preceding);
    }

    /**
     * Returns <tt>true</tt> iff in the given market, the date is on or before the first business day for that month.
     * <p>
     * Mirrors C++ v1.42.1 ql/time/calendar.hpp:249-251.
     */
    public boolean isStartOfMonth(final Date d) /* @ReadOnly */ {
        return d.le(startOfMonth(d));
    }

    /**
     * Returns first business day of the month to which the given date belongs.
     * <p>
     * Mirrors C++ v1.42.1 ql/time/calendar.hpp:253-255.
     *
     * @param d
     * @return first business Date based on passed date
     */
    public Date startOfMonth(final Date d) /* @ReadOnly */ {
        return adjust(Date.startOfMonth(d), BusinessDayConvention.Following);
    }

    /**
     * Adds a date to the set of holidays for the given calendar.
     * <p>
     * <b>NOTE</b>: This method does not affect <i>pre-defined</i> calendars, returning
     * silently.
     *
     */
    public void addHoliday(final Date d) {
        requireImplementation();
        final Set< Date > added = addedHolidaysFor(impl);
        final Set< Date > removed = removedHolidaysFor(impl);
        // if d was a genuine holiday previously removed, revert the change
        removed.remove(d);
        // if it's already a holiday, leave the calendar alone.
        // Otherwise, add it.
        if ( impl.isBusinessDay(d) ) {
            added.add(d.clone());
        }
    }

    /**
     * Removes a date from the set of holidays for the given calendar.
     * <p>
     * <b>NOTE</b>: This method does not affect <i>pre-defined</i> calendars, returning
     * silently.
     */
    public void removeHoliday(final Date d) {
        requireImplementation();
        final Set< Date > added = addedHolidaysFor(impl);
        final Set< Date > removed = removedHolidaysFor(impl);
        // if d was an artificially-added holiday, revert the change
        added.remove(d);
        // if it's already a business day, leave the calendar alone.
        // Otherwise, add it.
        if ( !impl.isBusinessDay(d) ) {
            removed.add(d.clone());
        }
    }

    /**
     * Returns the set of dates artificially added to the calendar as holidays via {@link #addHoliday(Date)}. The
     * returned set is sorted (ascending) and unmodifiable.
     * <p>
     * Mirrors C++ v1.42.1 ql/time/calendar.hpp:94 / 217-221.
     */
    public Set< Date > addedHolidays() /* @ReadOnly */ {
        requireImplementation();
        final Set< Date > shared = addedHolidaysFor(impl);
        // Synchronize on the shared set during the snapshot copy to avoid
        // ConcurrentModificationException if another thread is mutating it
        // concurrently. Collections.synchronizedSet documents external
        // synchronization for compound operations such as iteration.
        synchronized ( shared ) {
            return copy(shared);
        }
    }

    /**
     * Returns the set of dates artificially removed from the calendar's holiday set via {@link #removeHoliday(Date)}.
     * The returned set is sorted (ascending) and unmodifiable.
     * <p>
     * Mirrors C++ v1.42.1 ql/time/calendar.hpp:97 / 223-227.
     */
    public Set< Date > removedHolidays() /* @ReadOnly */ {
        requireImplementation();
        final Set< Date > shared = removedHolidaysFor(impl);
        synchronized ( shared ) {
            return copy(shared);
        }
    }

    private static Set< Date > copy(final Set< Date > dates) {
        final Set< Date > copy = new TreeSet<>();
        dates.forEach(d -> copy.add(d.clone()));
        return Collections.unmodifiableSet(copy);
    }

    /**
     * Clears all dates artificially added or removed from the calendar.
     * <p>
     * Mirrors C++ v1.42.1 ql/time/calendar.cpp:79-82
     * ({@code Calendar::resetAddedAndRemovedHolidays}). Useful in tests that
     * mutate shared per-class state and need to restore a known-clean
     * baseline before subsequent tests run.
     */
    public void resetAddedAndRemovedHolidays() {
        requireImplementation();
        final Set< Date > added = addedHolidaysFor(impl);
        final Set< Date > removed = removedHolidaysFor(impl);
        synchronized ( added ) {
            added.clear();
        }
        synchronized ( removed ) {
            removed.clear();
        }
    }

    /**
     * Adjusts a non-business day to the appropriate near business day with respect to the given convention.
     * <p>
     * Assumes convention BusinessDayConvention.Following
     *
     * @note The input date is not modified
     */
    public Date adjust(final Date date) /* @ReadOnly */ {
        return adjust(date, BusinessDayConvention.Following);
    }

    /**
     * Adjusts a non-business day to the appropriate near business day with respect to the given convention.
     *
     * @note The input date is not modified
     */
    public Date adjust(final Date d, final BusinessDayConvention c) /* @ReadOnly */ {
        QL.require(d != null && !d.isNull(), "null date");

        if ( c == BusinessDayConvention.Unadjusted )
            return d.clone();
        final Date d1 = d.clone();
        if ( c == BusinessDayConvention.Following || c == BusinessDayConvention.ModifiedFollowing
                || c == BusinessDayConvention.HalfMonthModifiedFollowing ) {
            while ( isHoliday(d1) ) {
                d1.inc();
            }
            if ( c == BusinessDayConvention.ModifiedFollowing
                    || c == BusinessDayConvention.HalfMonthModifiedFollowing ) {
                if ( d1.month() != d.month() ) {
                    return adjust(d, BusinessDayConvention.Preceding);
                }
                if ( c == BusinessDayConvention.HalfMonthModifiedFollowing ) {
                    // Phase 5e.5b-CFC-d-14: mirrors C++ v1.42.1
                    // ql/time/calendar.cpp:101-105.
                    if ( d.dayOfMonth() <= 15 && d1.dayOfMonth() > 15 ) {
                        return adjust(d, BusinessDayConvention.Preceding);
                    }
                }
            }
        } else if ( c == BusinessDayConvention.Preceding || c == BusinessDayConvention.ModifiedPreceding ) {
            while ( isHoliday(d1) ) {
                d1.dec();
            }
            if ( c == BusinessDayConvention.ModifiedPreceding && d1.month() != d.month() )
                return adjust(d, BusinessDayConvention.Following);
        } else if ( c == BusinessDayConvention.Nearest ) {
            // Phase 5e.5b-CFC-d-14: mirrors C++ v1.42.1
            // ql/time/calendar.cpp:113-123. Walks +1/-1 in lockstep until one
            // side lands on a business day; if both are still holidays the
            // Following branch wins by tie-break.
            final Date d2 = d.clone();
            while ( isHoliday(d1) && isHoliday(d2) ) {
                d1.inc();
                d2.dec();
            }
            if ( isHoliday(d1) ) {
                return d2;
            }
            return d1;
        } else {
            throw new LibraryException(UKNOWN_BUSINESS_DAY_CONVENTION);
        }
        return d1;
    }

    /**
     * Advances the given date as specified by the given period and returns the result.
     *
     * @note The input date is not modified.
     */

    public Date advance(final Date date, final Period period, final BusinessDayConvention convention) /* @ReadOnly */ {
        return advance(date, period, convention, false);
    }

    /**
     * Advances the given date as specified by the given period and returns the result.
     *
     * @note The input date is not modified.
     */
    public Date advance(final Date date, final Period period, final BusinessDayConvention convention,
            final boolean endOfMonth) /* @ReadOnly */ {
        return advance(date, period.length(), period.units(), convention, endOfMonth);
    }

    /**
     * Advances the given date of the given number of business days and returns the result.
     *
     * @note The input date is not modified.
     */
    public Date advance(final Date date, final int n, final TimeUnit unit) /* @ReadOnly */ {
        return advance(date, n, unit, BusinessDayConvention.Following, false);
    }

    /**
     * Advances the given date as specified by the given period and returns the result.
     *
     * @note The input date is not modified.
     */
    public Date advance(final Date date, final Period period) /* @ReadOnly */ {
        return advance(date, period, BusinessDayConvention.Following, false);
    }

    /**
     * Advances the given date of the given number of business days and returns the result.
     *
     * @note The input date is not modified.
     */
    public Date advance(final Date d, int n, final TimeUnit unit, final BusinessDayConvention c,
            final boolean endOfMonth) /* @ReadOnly */ {
        QL.require(d != null && !d.isNull(), "null date");
        if ( n == 0 )
            return adjust(d, c);
        else if ( unit == TimeUnit.Days ) {
            final Date d1 = d.clone();
            if ( n > 0 ) {
                while ( n > 0 ) {
                    d1.inc();
                    while ( isHoliday(d1) ) {
                        d1.inc();
                    }
                    n--;
                }
            } else {
                while ( n < 0 ) {
                    d1.dec();
                    while ( isHoliday(d1) ) {
                        d1.dec();
                    }
                    n++;
                }
            }
            return d1;
        } else if ( unit == TimeUnit.Weeks ) {
            final Date d1 = d.add(new Period(n, unit));
            return adjust(d1, c);
        } else {
            final Date d1 = d.add(new Period(n, unit));

            // we are sure the unit is Months or Years
            if ( endOfMonth ) {
                if ( c == BusinessDayConvention.Unadjusted ) {
                    // move to the last calendar day if d is the last calendar day
                    if ( Date.isEndOfMonth(d) )
                        return Date.endOfMonth(d1);
                } else {
                    // move to the last business day if d is the last business day
                    if ( isEndOfMonth(d) )
                        return endOfMonth(d1);
                }
            }

            return adjust(d1, c);
        }
    }

    public Date advance(final Date d, int n, final TimeUnit unit, final BusinessDayConvention c) {
        return advance(d, n, unit, c, false);
    }

    //
    // public static methods
    //

    /**
     * Calculates the number of business days between two given dates and returns the result.
     */
    public int businessDaysBetween(final Date from, final Date to) /* @ReadOnly */ {
        return businessDaysBetween(from, to, true, false);
    }

    public int businessDaysBetween(final Date from, final Date to, final boolean includeFirst,
            final boolean includeLast) /* @ReadOnly */ {
        int wd = 0;
        if ( from.ne(to) ) {
            if ( from.lt(to) ) {
                // the last one is treated separately to avoid
                // incrementing Date::maxDate()
                for ( Date d = from.clone(); d.lt(to); d = d.add(1) ) {
                    if ( isBusinessDay(d) ) {
                        ++wd;
                    }
                }
                if ( isBusinessDay(to) ) {
                    ++wd;
                }
            } else if ( from.gt(to) ) {
                for ( Date d = to.clone(); d.lt(from); d = d.add(1) ) {
                    if ( isBusinessDay(d) ) {
                        ++wd;
                    }
                }
                if ( isBusinessDay(from) ) {
                    ++wd;
                }
            }

            if ( isBusinessDay(from) && !includeFirst ) {
                wd--;
            }
            if ( isBusinessDay(to) && !includeLast ) {
                wd--;
            }

            if ( from.gt(to) ) {
                wd = -wd;
            }
        } else {
            // Phase 5c align: C++ v1.42.1 ql/time/calendar.cpp:188 returns
            // 1 when from == to and both endpoints are included on a
            // business day; previously Java fell through to 0.
            if ( includeFirst && includeLast && isBusinessDay(from) ) {
                wd = 1;
            }
        }

        return wd;
    }

    public int businessDaysBetween(final Date from, final Date to, final boolean includeFirst) {
        return businessDaysBetween(from, to, includeFirst, false);
    }

    //
    // protected inner classes
    //

    protected abstract class Impl {

        protected Impl() {
            // only extended classes can instantiate
        }

        public abstract String name();

        public abstract boolean isBusinessDay(final Date d);

        public abstract boolean isWeekend(Weekday w);

        /**
         * Returns the key used to look up shared added/removed-holiday sets in
         * the {@link Calendar}-level static cache. Default: {@code getClass()}
         * — all instances of the same concrete {@link Impl} subclass share
         * one pair of holiday sets, mirroring C++ v1.42.1's per-subclass
         * function-local static {@code ext::shared_ptr<Impl>} pattern
         * (e.g. {@code TARGET::TARGET}, {@code UnitedStates::UnitedStates}).
         * <p>
         * Subclasses that need per-instance (non-shared) semantics should
         * override this method to return {@code this} (or any per-instance
         * object). Used by {@link org.jquantlib.time.calendars.BespokeCalendar}
         * and {@link org.jquantlib.time.calendars.JointCalendar}, whose C++
         * counterparts use {@code make_shared<Impl>(args)} /
         * {@code new ::Impl(args)} per construction (per-instance Impl, no
         * static sharing).
         */
        public Object sharingKey() {
            return getClass();
        }

    }

    protected abstract class WesternImpl extends Impl {

        private final short[] easterMonday = { 98, 90, 103, 95, 114, 106, 91, 111, 102,   // 1901-1909
                87, 107, 99, 83, 103, 95, 115, 99, 91, 111,   // 1910-1919
                96, 87, 107, 92, 112, 103, 95, 108, 100, 91,   // 1920-1929
                111, 96, 88, 107, 92, 112, 104, 88, 108, 100,   // 1930-1939
                85, 104, 96, 116, 101, 92, 112, 97, 89, 108,   // 1940-1949
                100, 85, 105, 96, 109, 101, 93, 112, 97, 89,   // 1950-1959
                109, 93, 113, 105, 90, 109, 101, 86, 106, 97,   // 1960-1969
                89, 102, 94, 113, 105, 90, 110, 101, 86, 106,   // 1970-1979
                98, 110, 102, 94, 114, 98, 90, 110, 95, 86,   // 1980-1989
                106, 91, 111, 102, 94, 107, 99, 90, 103, 95,   // 1990-1999
                115, 106, 91, 111, 103, 87, 107, 99, 84, 103,   // 2000-2009
                95, 115, 100, 91, 111, 96, 88, 107, 92, 112,   // 2010-2019
                104, 95, 108, 100, 92, 111, 96, 88, 108, 92,   // 2020-2029
                112, 104, 89, 108, 100, 85, 105, 96, 116, 101,   // 2030-2039
                93, 112, 97, 89, 109, 100, 85, 105, 97, 109,   // 2040-2049
                101, 93, 113, 97, 89, 109, 94, 113, 105, 90,   // 2050-2059
                110, 101, 86, 106, 98, 89, 102, 94, 114, 105,   // 2060-2069
                90, 110, 102, 86, 106, 98, 111, 102, 94, 114,   // 2070-2079
                99, 90, 110, 95, 87, 106, 91, 111, 103, 94,   // 2080-2089
                107, 99, 91, 103, 95, 115, 107, 91, 111, 103,   // 2090-2099
                88, 108, 100, 85, 105, 96, 109, 101, 93, 112,   // 2100-2109
                97, 89, 109, 93, 113, 105, 90, 109, 101, 86,   // 2110-2119
                106, 97, 89, 102, 94, 113, 105, 90, 110, 101,   // 2120-2129
                86, 106, 98, 110, 102, 94, 114, 98, 90, 110,   // 2130-2139
                95, 86, 106, 91, 111, 102, 94, 107, 99, 90,   // 2140-2149
                103, 95, 115, 106, 91, 111, 103, 87, 107, 99,   // 2150-2159
                84, 103, 95, 115, 100, 91, 111, 96, 88, 107,   // 2160-2169
                92, 112, 104, 95, 108, 100, 92, 111, 96, 88,   // 2170-2179
                108, 92, 112, 104, 89, 108, 100, 85, 105, 96,   // 2180-2189
                116, 101, 93, 112, 97, 89, 109, 100, 85, 105    // 2190-2199
        };

        @Override
        public boolean isWeekend(final Weekday w) {
            return w == Weekday.Saturday || w == Weekday.Sunday;
        }

        /**
         * expressed relative to first day of year
         *
         * @param y - year
         * @return
         */
        protected int easterMonday(final int y) {
            return easterMonday[y - 1901];
        }
    }

    protected abstract class OrthodoxImpl extends Impl {

        private final short[] easterMonday = { 105, 118, 110, 102, 121, 106, 126, 118, 102,   // 1901-1909
                122, 114, 99, 118, 110, 95, 115, 106, 126, 111,   // 1910-1919
                103, 122, 107, 99, 119, 110, 123, 115, 107, 126,   // 1920-1929
                111, 103, 123, 107, 99, 119, 104, 123, 115, 100,   // 1930-1939
                120, 111, 96, 116, 108, 127, 112, 104, 124, 115,   // 1940-1949
                100, 120, 112, 96, 116, 108, 128, 112, 104, 124,   // 1950-1959
                109, 100, 120, 105, 125, 116, 101, 121, 113, 104,   // 1960-1969
                117, 109, 101, 120, 105, 125, 117, 101, 121, 113,   // 1970-1979
                98, 117, 109, 129, 114, 105, 125, 110, 102, 121,   // 1980-1989
                106, 98, 118, 109, 122, 114, 106, 118, 110, 102,   // 1990-1999
                122, 106, 126, 118, 103, 122, 114, 99, 119, 110,   // 2000-2009
                95, 115, 107, 126, 111, 103, 123, 107, 99, 119,   // 2010-2019
                111, 123, 115, 107, 127, 111, 103, 123, 108, 99,   // 2020-2029
                119, 104, 124, 115, 100, 120, 112, 96, 116, 108,   // 2030-2039
                128, 112, 104, 124, 116, 100, 120, 112, 97, 116,   // 2040-2049
                108, 128, 113, 104, 124, 109, 101, 120, 105, 125,   // 2050-2059
                117, 101, 121, 113, 105, 117, 109, 101, 121, 105,   // 2060-2069
                125, 110, 102, 121, 113, 98, 118, 109, 129, 114,   // 2070-2079
                106, 125, 110, 102, 122, 106, 98, 118, 110, 122,   // 2080-2089
                114, 99, 119, 110, 102, 115, 107, 126, 118, 103,   // 2090-2099
                123, 115, 100, 120, 112, 96, 116, 108, 128, 112,   // 2100-2109
                104, 124, 109, 100, 120, 105, 125, 116, 108, 121,   // 2110-2119
                113, 104, 124, 109, 101, 120, 105, 125, 117, 101,   // 2120-2129
                121, 113, 98, 117, 109, 129, 114, 105, 125, 110,   // 2130-2139
                102, 121, 113, 98, 118, 109, 129, 114, 106, 125,   // 2140-2149
                110, 102, 122, 106, 126, 118, 103, 122, 114, 99,   // 2150-2159
                119, 110, 102, 115, 107, 126, 111, 103, 123, 114,   // 2160-2169
                99, 119, 111, 130, 115, 107, 127, 111, 103, 123,   // 2170-2179
                108, 99, 119, 104, 124, 115, 100, 120, 112, 103,   // 2180-2189
                116, 108, 128, 119, 104, 124, 116, 100, 120, 112    // 2190-2199
        };

        @Override
        public boolean isWeekend(final Weekday w) {
            return w == Weekday.Saturday || w == Weekday.Sunday;
        }

        /**
         * @return the offset of the Easter Monday relative to the first day of the year
         */
        protected final int easterMonday(final int year) {
            return easterMonday[year - 1901];
        }

    }

}
