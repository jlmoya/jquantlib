/*
 Copyright (C) 2007 Richard Gomes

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
 Copyright (C) 2003, 2004, 2005, 2006, 2007 StatPro Italia srl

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

package org.jquantlib.daycounters;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;

/**
 * This interface provides methods for determining the length of a time period according to given market convention,
 * both as a number of days and as a year fraction.
 *
 * @author Richard Gomes
 * @author Srinivas Hasti
 * @see <a href="http://en.wikipedia.org/wiki/Day_count_convention">Day count convention</a>
 */
@QualityAssurance( quality = Quality.Q4_UNIT, version = Version.V097, reviewers = "Richard Gomes" )
public class DayCounter {

    private static final String NO_IMPLEMENTATION_PROVIDED = "no day counter implementation provided";

    //
    // protected fields
    //

    protected Impl impl;

    //
    // public constructors
    //

    public DayCounter() {
        // nothing
    }

    //
    // public methods
    //

    /**
     * Returns whether or not the day counter is initialized
     */
    public boolean empty() /* @ReadOnly */ {
        return impl == null;
    }

    /**
     * @return the name of this DayCounter
     */
    public String name() /* @ReadOnly */ {
        QL.require(impl != null, NO_IMPLEMENTATION_PROVIDED);
        return impl.name();
    }

    /**
     * Returns the number of days between two dates
     *
     * @param dateStart is the starting Date
     * @param dateEnd   is the ending Date
     * @return the number of days between two dates.
     */
    public long dayCount(final Date dateStart, final Date dateEnd) /* @ReadOnly */ {
        QL.require(impl != null, NO_IMPLEMENTATION_PROVIDED);
        return impl.dayCount(dateStart, dateEnd);
    }

    /**
     * Returns the period between two dates as a fraction of year
     *
     * @param dateStart
     * @param dateEnd
     * @return the period between two dates as a fraction of year
     */
    public /*@Time*/ double yearFraction(final Date dateStart, final Date dateEnd) /* @ReadOnly */ {
        return yearFraction(dateStart, dateEnd, new Date(), new Date());
    }

    /**
     * Returns the period between two dates as a fraction of year, considering referencing dates for both.
     *
     * @param dateStart
     * @param dateEnd
     * @param refPeriodStart
     * @param refPeriodEnd
     * @return the period between two dates as a fraction of year, considering referencing dates for both.
     */
    public /*@Time*/ double yearFraction(final Date dateStart, final Date dateEnd, final Date refPeriodStart,
            final Date refPeriodEnd) /* @ReadOnly */ {
        QL.require(impl != null, NO_IMPLEMENTATION_PROVIDED);
        return impl.yearFraction(dateStart, dateEnd, refPeriodStart, refPeriodEnd);
    }

    /**
     * Returns <tt>true</tt> if <code>this</code> and <code>other</code> belong to the same derived class.
     */
    public boolean eq(final DayCounter another) {
        return equals(another);
    }

    /**
     * @return the negation of {@link DayCounter#eq(DayCounter)}
     */
    public boolean ne(final DayCounter another) {
        return !equals(another);
    }

    //
    // overrides Object
    //

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((impl == null) ? 0 : impl.hashCode());
        result = prime * result + ((impl == null) ? 0 : name().hashCode());
        return result;
    }

    //    @Override
    //    public boolean equals(final Object obj) {
    //        if (this == obj)
    //            return true;
    //        if (obj == null || !(obj instanceof DayCounter))
    //            return false;
    //
    //        final DayCounter other = (DayCounter) obj;
    //        if (this.empty() && other.empty())
    //            return true;
    //        if (this.name().equals(other.name()))
    //            return true;
    //        return false;
    //    }

    @Override
    public boolean equals(final Object obj) {
        if ( this == obj )
            return true;
        if ( obj == null )
            return false;

        return obj instanceof DayCounter dayCounter && dayCounter.fEquals(this);

    }

    @Override
    public String toString() {
        return name();
    }

    /**
     * Inverse of a day counter: find the {@link Date} {@code D} such that
     * {@code dayCounter.yearFraction(referenceDate, D) == t} (or as close as
     * possible to it given day-resolution dates).
     *
     * <p>The search starts from {@code t} times 365.25 days, goes on by years, months and days while the time of the date
     * is before a time 500 epsilons further than {@code t}, and takes the nearer of the last two dates.
     */
    // C++ parity: ql/time/daycounters/yearfractiontodate.cpp:38-99 (v1.44.1), without QL_HIGH_RESOLUTION_DATE
    public static Date yearFractionToDate(
            final DayCounter dayCounter, final Date referenceDate, final double t) {
        Date guessDate = referenceDate.add(new Period(roundToInt(t * 365.25), TimeUnit.Days));
        double guessTime = dayCounter.yearFraction(referenceDate, guessDate);

        guessDate = guessDate.add(new Period(roundToInt((t - guessTime) * 365.25), TimeUnit.Days));
        guessTime = dayCounter.yearFraction(referenceDate, guessDate);

        if (Closeness.isCloseEnough(guessTime, t)) {
            return guessDate;
        }

        final int searchDirection = (int) Math.copySign(1.0, t - guessTime);

        final double compT = t + searchDirection * 500 * Constants.QL_EPSILON;

        for (final TimeUnit u : new TimeUnit[] { TimeUnit.Years, TimeUnit.Months, TimeUnit.Days }) {
            Date nextDate = guessDate.add(new Period(searchDirection, u));
            while (searchDirection * (dayCounter.yearFraction(referenceDate, nextDate) - compT) < 0.0) {
                guessDate = nextDate;
                nextDate = guessDate.add(new Period(searchDirection, u));
            }
        }

        guessTime = dayCounter.yearFraction(referenceDate, guessDate);
        if (Closeness.isCloseEnough(guessTime, t)) {
            return guessDate;
        }
        final Date nextDay = guessDate.add(new Period(searchDirection, TimeUnit.Days));
        return Math.abs(dayCounter.yearFraction(referenceDate, nextDay) - compT) > Math.abs(guessTime - compT)
                ? guessDate : nextDay;
    }

    /** The midnight that is nearest to a date with a time of day; a date without one stays as it is. */
    // C++ parity: ql/time/daycounters/yearfractiontodate.cpp:101-112 (v1.44.1)
    public static Date roundToDayStart(final Date d) {
        if (d.timeOfDayNanos() == 0L) {
            return d.clone();
        }
        final Date midnight = new Date(d.serialNumber());
        return d.fractionOfDay() >= 0.5 ? midnight.add(1) : midnight;
    }

    /** As {@code boost::numeric_cast<Integer>(std::round(x))}: half away from zero. */
    private static int roundToInt(final double x) {
        final double size = Math.floor(Math.abs(x));
        final double rounded = Math.copySign(Math.abs(x) - size >= 0.5 ? size + 1.0 : size, x);
        if (rounded > Integer.MAX_VALUE) {
            throw new LibraryException("bad numeric conversion: positive overflow");
        }
        if (rounded < Integer.MIN_VALUE) {
            throw new LibraryException("bad numeric conversion: negative overflow");
        }
        return (int) rounded;
    }

    //
    // protected methods
    //

    protected boolean fEquals(DayCounter other) {
        if ( this.empty() || other.empty() )
            return this.empty() && other.empty();
        return this.name().equals(other.name());
    }

    //
    // protected inner classes
    //

    /**
     * Base class for day counter implementations.
     */
    protected abstract class Impl {

        //
        // protected abstract methods
        //

        protected abstract String name() /* @ReadOnly */;

        protected abstract /*@Time*/ double yearFraction(final Date dateStart, final Date dateEnd,
                final Date refPeriodStart, final Date refPeriodEnd) /* @ReadOnly */;

        //
        // protected methods
        //

        /**
         * To be overloaded by more complex day counters
         *
         * @param dateStart is the starting Date
         * @param dateEnd   is the ending Date
         * @return the period between two dates as a fraction of year
         */
        protected long dayCount(final Date dateStart, final Date dateEnd) /* @ReadOnly */ {
            return dateEnd.sub(dateStart);
        }

    }

}
