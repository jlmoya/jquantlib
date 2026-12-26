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
 Copyright (C) 2004, 2005, 2006 Ferdinando Ametrano
 Copyright (C) 2006 Katiuscia Manzoni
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

package org.jquantlib.time;

import org.jquantlib.lang.exceptions.LibraryException;

/**
 * This class provides a {@link Period} (length + TimeUnit) class and implements a limited algebra.
 *
 * @author Srinivas Hasti
 * @author Richard Gomes
 * @author Mufaddal Karachiwala
 */
public class Period implements Cloneable {

    /**
     * Constant that can be used to represent one year period forward
     */
    public static final Period ONE_YEAR_FORWARD = new Period(1, TimeUnit.Years);
    /**
     * Constant that can be used to represent one year period in the past
     */
    public static final Period ONE_YEAR_BACKWARD = new Period(-1, TimeUnit.Years);
    /**
     * Constant that can be used to represent one year period forward
     */
    public static final Period ONE_MONTH_FORWARD = new Period(1, TimeUnit.Months);
    /**
     * Constant that can be used to represent one year period in the past
     */
    public static final Period ONE_MONTH_BACKWARD = new Period(-1, TimeUnit.Months);
    /**
     * Constant that can be used to represent one year period forward
     */
    public static final Period ONE_DAY_FORWARD = new Period(1, TimeUnit.Days);
    /**
     * Constant that can be used to represent one year period in the past
     */
    public static final Period ONE_DAY_BACKWARD = new Period(-1, TimeUnit.Days);
    private static final String UNKNOWN_FREQUENCY = "unknown frequency";
    /**
     * Length of the period
     */
    private int length;

    /**
     * Units representing the period
     */
    private TimeUnit units;

    //
    // public constructors
    //

    /**
     * Default constructor. Defaults to period of 0 days
     */
    public Period() {
        this.length = 0;
        this.units = TimeUnit.Days;
    }

    /**
     * To construct period representing the specified length and units
     *
     * @param length
     * @param units
     */
    public Period(final int length, final TimeUnit units) {
        this.length = length;
        this.units = units;
    }

    /**
     * To create a period by Frequency
     *
     * @param f
     */
    public Period(final Frequency f) {
        switch ( f ) {
        case NoFrequency:
            // same as Period()
            units = TimeUnit.Days;
            length = 0;
            break;
        case Once:
            // C++ v1.42.1 distinguishes Once (0 Years) from NoFrequency (0 Days)
            // so that frequency() can round-trip via the units sentinel.
            units = TimeUnit.Years;
            length = 0;
            break;
        case Annual:
            units = TimeUnit.Years;
            length = 1;
            break;
        case Semiannual:
        case EveryFourthMonth:
        case Quarterly:
        case Bimonthly:
        case Monthly:
            units = TimeUnit.Months;
            length = 12 / f.toInteger();
            break;
        case EveryFourthWeek:
        case Biweekly:
        case Weekly:
            units = TimeUnit.Weeks;
            length = 52 / f.toInteger();
            break;
        case Daily:
            units = TimeUnit.Days;
            length = 1;
            break;
        default:
            throw new LibraryException(UNKNOWN_FREQUENCY); // QA:[RG]::verified
        }
    }

    //
    // implements Cloneable
    //

    @Override
    protected Period clone() {
        return new Period(this.length, this.units);
    }

    //
    // unary operators
    //

    public Period negative() {
        return new Period(-this.length(), this.units());
    }

    //
    // binary operators
    //

    /**
     * Returns <code>this</code> Period added to <code>another</code> Period
     *
     * @param another
     * @return this
     */
    public Period addAssign(final Period another) {
        if ( length == 0 ) {
            length = another.length;
            units = another.units;
        } else if ( units == another.units ) {
            length += another.length;
        } else if ( units == TimeUnit.Years && another.units == TimeUnit.Months ) {
            units = TimeUnit.Months;
            length = length * 12 + another.length;
        } else if ( units == TimeUnit.Months && another.units == TimeUnit.Years ) {
            length += another.length * 12;
        } else if ( units == TimeUnit.Weeks && another.units == TimeUnit.Days ) {
            units = TimeUnit.Days;
            length = length * 7 + another.length;
        } else if ( units == TimeUnit.Days && another.units == TimeUnit.Weeks ) {
            length += another.length * 7;
        } else {
            requireDays(units);
            requireDays(another.units);
            if ( another.length != 0 ) {
                throw new LibraryException("impossible addition between " + this + " and " + another);
            }
        }
        return this;
    }

    /**
     * Returns <code>this</code> Period subtracted <code>another</code> Period
     *
     * @param another
     * @return this
     */
    public Period subAssign(final Period another) {
        return this.addAssign(another.clone().negative());
    }

    /**
     * Returns <code>this</code> Period divided by a scalar
     *
     * @param scalar
     * @return this
     */
    public Period divAssign(final int scalar) {
        if ( scalar == 0 )
            throw new LibraryException("cannot be divided by zero");

        if ( this.length % scalar == 0 ) {
            // keep the original units. If the user created a
            // 24-months period, he'll probably want a 12-months one
            // when he halves it.
            this.length /= scalar;
        } else {
            TimeUnit u = this.units;
            int l = this.length;
            switch ( u ) {
            case Years:
                l *= 12;
                u = TimeUnit.Months;
                break;
            case Weeks:
                l *= 7;
                u = TimeUnit.Days;
                break;
            default:
                break;
            }
            if ( l % scalar != 0 )
                throw new LibraryException(this + " cannot be divided by " + scalar);
            this.length = l / scalar;
            this.units = u;
        }

        return this;
    }

    /**
     * Returns <code>this</code> Period multiplied by a scalar
     *
     * @param scalar
     * @return a new instance
     */
    public Period mul(final int scalar) {
        return new Period(scalar * this.length, this.units);
    }

    /**
     * Returns <code>this</code> Period added <code>another</code> Period
     *
     * @param another
     * @return a new instance
     */
    public Period add(final Period another) {
        return this.clone().addAssign(another);
    }

    /**
     * Returns <code>this</code> Period subtracted <code>another</code> Period
     *
     * @param another
     * @return a new instance
     */
    public Period sub(final Period another) {
        return this.clone().subAssign(another);
    }

    /**
     * Returns <code>this</code> Period divided by a scalar
     *
     * @param another
     * @return a new instance
     */
    public Period div(final int scalar) {
        return this.clone().divAssign(scalar);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is equal to <code>another</code>, <code>false</code> otherwise
     */
    public boolean eq(final Period another) {
        return !this.lt(another) && !another.lt(this);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is not equal to <code>another</code>, <code>false</code> otherwise
     */
    public boolean neq(final Period another) {
        return !this.eq(another);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is greater than <code>another</code>, <code>false</code> otherwise
     */
    public boolean gt(final Period another) {
        return another.lt(this);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is less than or equal to <code>another</code>, <code>false</code>
     * otherwise
     */
    public boolean le(final Period another) {
        return !another.lt(this);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is greater or equal to <code>another</code>, <code>false</code>
     * otherwise
     */
    public boolean ge(final Period another) {
        return !this.lt(another);
    }

    /**
     * Compares <code>this</code> to <code>another</code> Period
     *
     * @param another
     * @return <code>true</code> if <code>this</code> is less than <code>another</code>, <code>false</code> otherwise
     */
    public boolean lt(final Period another) {
        if ( this.length == 0 )
            return (another.length > 0);
        if ( another.length == 0 )
            return (this.length < 0);

        // exact comparisons
        if ( this.units() == another.units() )
            return this.length() < another.length();
        if ( this.units() == TimeUnit.Months && another.units() == TimeUnit.Years )
            return this.length() < 12 * another.length();
        if ( this.units() == TimeUnit.Years && another.units() == TimeUnit.Months )
            return 12 * this.length() < another.length();
        if ( this.units() == TimeUnit.Days && another.units() == TimeUnit.Weeks )
            return this.length() < 7 * another.length();
        if ( this.units() == TimeUnit.Weeks && another.units() == TimeUnit.Days )
            return 7 * this.length() < another.length();

        // inexact comparisons (handled by converting to days and using limits)
        requireDays(units);
        requireDays(another.units);
        if ( getMaxDays() < another.getMinDays() )
            return true;
        else if ( getMinDays() > another.getMaxDays() )
            return false;
        else
            throw new LibraryException("undecidable comparison between " + this + " and " + another);
    }

    //
    // public methods
    //

    /**
     * @return length of the period
     */
    public final int length() {
        return this.length;
    }

    /**
     * Time units represented by the period
     *
     * @return time units of the period
     */
    public final TimeUnit units() {
        return this.units;
    }

    /**
     * To get at Frequency represented by the period
     *
     * @return
     */
    public final Frequency frequency() {
        // unsigned version
        final int length = Math.abs(this.length);

        if ( length == 0 ) {
            // C++ v1.42.1 distinguishes Once (length=0, units=Years) from
            // NoFrequency (length=0, units=Days/anything else) via units sentinel.
            return units == TimeUnit.Years ? Frequency.Once : Frequency.NoFrequency;
        }

        switch ( units ) {
        case Years:
            if ( length == 1 )
                return Frequency.Annual;
            else
                return Frequency.OtherFrequency;
        case Months:
            if ( 12 % length == 0 && length <= 12 )
                return Frequency.valueOf(12 / length);
            else
                return Frequency.OtherFrequency;
        case Weeks:
            if ( length == 1 )
                return Frequency.Weekly;
            else if ( length == 2 )
                return Frequency.Biweekly;
            else if ( length == 4 )
                return Frequency.EveryFourthWeek;
            else
                return Frequency.OtherFrequency;
        case Days:
            if ( length == 1 )
                return Frequency.Daily;
            else
                return Frequency.OtherFrequency;
        default:
            throw unknownTimeUnit(units);
        }
    }

    public double years(final Period p) {
        if ( p.length() == 0 )
            return 0.0;

        switch ( p.units() ) {
        case Days:
        case Weeks:
            throw new LibraryException("cannot convert " + p.units() + " into Years");
        case Months:
            return p.length() / 12.0;
        case Years:
            return p.length();
        default:
            throw unknownTimeUnit(p.units());
        }
    }

    public double months(final Period p) {
        if ( p.length() == 0 )
            return 0.0;

        switch ( p.units() ) {
        case Days:
        case Weeks:
            throw new LibraryException("cannot convert " + p.units() + " into Months");
        case Months:
            return p.length();
        case Years:
            return p.length() * 12.0;
        default:
            throw unknownTimeUnit(p.units());
        }
    }

    public double weeks(final Period p) {
        if ( p.length() == 0 )
            return 0.0;

        switch ( p.units() ) {
        case Days:
            return p.length() / 7.0;
        case Weeks:
            return p.length();
        case Months:
        case Years:
            throw new LibraryException("cannot convert " + p.units() + " into Weeks");
        default:
            throw unknownTimeUnit(p.units());
        }
    }

    public double days(final Period p) {
        if ( p.length() == 0 )
            return 0.0;

        switch ( p.units() ) {
        case Days:
            return p.length();
        case Weeks:
            return p.length() * 7.0;
        case Months:
        case Years:
            throw new LibraryException("cannot convert " + p.units() + " into Days");
        default:
            throw unknownTimeUnit(p.units());
        }
    }

    /** Equal periods have equal hashes: 60 months and 5 years, 7 days and 1 week, all periods of length zero. */
    @Override
    public int hashCode() {
        final TimeUnit scaled = length == 0 ? TimeUnit.Days : scaledUnits();
        return 31 * scaledLength() + (scaled == null ? 0 : scaled.ordinal());
    }

    /** As {@link #eq(Period)}, but two periods that cannot be compared are different instead of an error. */
    @Override
    public boolean equals(final Object obj) {
        return obj instanceof Period other && scaledLength() == other.scaledLength()
                && (length == 0 || scaledUnits() == other.scaledUnits());
    }

    //
    // private methods
    //

    /** The length in months for months and years, in days for days and weeks. */
    private int scaledLength() {
        return units == TimeUnit.Years ? 12 * length : units == TimeUnit.Weeks ? 7 * length : length;
    }

    private TimeUnit scaledUnits() {
        return units == TimeUnit.Years ? TimeUnit.Months : units == TimeUnit.Weeks ? TimeUnit.Days : units;
    }

    private static LibraryException unknownTimeUnit(final TimeUnit units) {
        return new LibraryException("unknown time unit (" + units.ordinal() + ")");
    }

    /** C++ converts, compares and adds no unit shorter than a day. */
    private static void requireDays(final TimeUnit units) {
        if ( units.compareTo(TimeUnit.Years) > 0 ) {
            throw unknownTimeUnit(units);
        }
    }

    // C++ parity: period.cpp:262-278 (v1.44.1). For negative lengths, the longer month or year gives the minimum.

    private int getMinDays() {
        return switch ( units ) {
            case Years -> length * (length >= 0 ? 365 : 366);
            case Months -> length * (length >= 0 ? 28 : 31);
            case Weeks -> length * 7;
            default -> length;
        };
    }

    private int getMaxDays() {
        return switch ( units ) {
            case Years -> length * (length >= 0 ? 366 : 365);
            case Months -> length * (length >= 0 ? 31 : 28);
            case Weeks -> length * 7;
            default -> length;
        };
    }

    /** The short format; C++ prints no unit shorter than a second. */
    @Override
    public String toString() {
        return units == null || units.compareTo(TimeUnit.Seconds) > 0 ? length + " " + units : getShortFormat();
    }

    /**
     * Returns the period in long format (e.g. "2 weeks")
     */
    public String getLongFormat() {
        requireDays(units);
        return length + " " + units.getLongFormat() + (length == 1 ? "" : "s");
    }

    /**
     * Returns the period in short format (e.g. "2W")
     */
    public String getShortFormat() {
        if ( units.compareTo(TimeUnit.Seconds) > 0 ) {
            throw unknownTimeUnit(units);
        }
        return length + units.getShortFormat();
    }

    /** A normalized copy of this period. */
    public Period normalized() {
        final Period p = clone();
        p.normalize();
        return p;
    }

    public void normalize() {
        if ( length == 0 ) {
            units = TimeUnit.Days;
            return;
        }
        switch ( units ) {
        case Days:
            if ( length % 7 == 0 ) {
                length /= 7;
                units = TimeUnit.Weeks;
            }
            break;
        case Months:
            if ( length % 12 == 0 ) {
                length /= 12;
                units = TimeUnit.Years;
            }
            break;
        case Weeks:
        case Years:
            break;
        default:
            throw unknownTimeUnit(units);
        }
    }

}
