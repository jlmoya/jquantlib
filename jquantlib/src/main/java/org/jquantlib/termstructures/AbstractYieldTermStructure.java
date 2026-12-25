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
 Copyright (C) 2004, 2005, 2006 StatPro Italia srl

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

package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.CppMath;
import org.jquantlib.time.*;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Target;

import static org.jquantlib.util.DataFormatters.number;

/**
 * This abstract class defines the interface of concrete rate structures which will be derived from this one.
 * <p>
 * Rates are assumed to be annual continuous compounding.
 *
 * @author Richard Gomes
 */
abstract public class AbstractYieldTermStructure extends AbstractTermStructure implements YieldTermStructure {

    private Handle< Quote >[] jumps = noJumps();
    private Date[] jumpDates = new Date[0];
    private /*@Time*/ double[] jumpTimes = new double[0];
    private Date latestReference;
    private boolean jumpTimesFixed;


    //
    // protected constructors
    //

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @category constructors
     * @see TermStructure#TermStructure() documentation for issues regarding constructors.
     */
    protected AbstractYieldTermStructure() {
        this(new Actual365Fixed());
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     * <p>
     * Initialize with a {@link DayCounter} with <b>no explicit reference date</b>.
     *
     * @category constructors
     * @note Term structures initialized by means of this constructor must manage their own reference date by overriding
     * the getReferenceDate() method.
     * @see TermStructure#TermStructure() documentation for issues regarding constructors.
     */
    protected AbstractYieldTermStructure(final DayCounter dc) {
        super(dc);
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     * <p>
     * Initialize with a fixed reference date
     *
     * @category constructors
     * @note TermStructure#TermStructure() documentation for issues regarding constructors.
     */
    protected AbstractYieldTermStructure(final Date referenceDate, final Calendar cal, final DayCounter dc) {
        super(referenceDate, cal, dc);
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param referenceDate
     * @param cal
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(Date, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final Date referenceDate, final Calendar cal) {
        super(referenceDate, cal, new Actual365Fixed());
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param referenceDate
     * @param dc
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(Date, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final Date referenceDate, final DayCounter dc) {
        super(referenceDate, new Target(), dc);
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param referenceDate
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(Date, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final Date referenceDate) {
        super(referenceDate, new Target(), new Actual365Fixed());
    }

    /**
     * Calculate the reference date based on the global evaluation date
     *
     * @category constructors
     * @note TermStructure#TermStructure() documentation for issues regarding constructors.
     */
    protected AbstractYieldTermStructure(final int settlementDays, final Calendar cal, final DayCounter dc) {
        super(settlementDays, cal, dc);
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param settlementDays
     * @param cal
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(int, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final int settlementDays, final Calendar cal) {
        super(settlementDays, cal, new Actual365Fixed());
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param settlementDays
     * @param dc
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(int, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final int settlementDays, final DayCounter dc) {
        super(settlementDays, new Target(), dc);
    }

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @param settlementDays
     * @category constructors
     * @see YieldTermStructure#YieldTermStructure(int, Calendar, DayCounter)
     */
    protected AbstractYieldTermStructure(final int settlementDays) {
        super(settlementDays, new Target(), new Actual365Fixed());
    }

    /**
     * @param jumps factors that multiply the discount factors after their dates
     * @param jumpDates the dates of the jumps; if empty, the ends of the year of the reference date and of the years
     * after it
     */
    protected AbstractYieldTermStructure(final Date referenceDate, final Calendar cal, final DayCounter dc,
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        super(referenceDate, cal, dc);
        initializeJumps(jumps, jumpDates);
    }

    /** See {@link #AbstractYieldTermStructure(Date, Calendar, DayCounter, Handle[], Date[])}. */
    protected AbstractYieldTermStructure(final int settlementDays, final Calendar cal, final DayCounter dc,
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        super(settlementDays, cal, dc);
        initializeJumps(jumps, jumpDates);
    }

    @SuppressWarnings( "unchecked" )
    private static Handle< Quote >[] noJumps() {
        return new Handle[0];
    }

    private void initializeJumps(final Handle< Quote >[] jumps, final Date[] jumpDates) {
        if ( jumps != null ) {
            this.jumps = jumps.clone();
        }
        if ( jumpDates != null ) {
            this.jumpDates = jumpDates.clone();
        }
        if ( this.jumps.length == 0 && this.jumpDates.length == 0 ) {
            return;
        }
        setJumps(referenceDate());
        for ( final Handle< Quote > jump : this.jumps ) {
            jump.addObserver(this);
        }
    }

    private void setJumps(final Date referenceDate) {
        if ( jumpDates.length == 0 && jumps.length != 0 ) { // turn of year dates
            jumpDates = new Date[jumps.length];
            for ( int i = 0; i < jumps.length; ++i ) {
                jumpDates[i] = new Date(31, Month.December, referenceDate.year() + i);
            }
        } else { // fixed dates
            QL.require(jumpDates.length == jumps.length, "mismatch between number of jumps (" + jumps.length
                    + ") and jump dates (" + jumpDates.length + ")");
        }
        jumpTimes = new double[jumps.length];
        for ( int i = 0; i < jumps.length; ++i ) {
            jumpTimes[i] = timeFromReference(jumpDates[i]);
        }
        latestReference = referenceDate.clone();
    }

    public Date[] jumpDates() {
        return jumpDates.clone();
    }

    public /*@Time*/ double[] jumpTimes() {
        return jumpTimes.clone();
    }

    /**
     * Keeps the jump times as they are now, also when the reference date moves. This is what happens in C++ to a
     * bootstrapped curve, whose update() does not call the one of the yield term structure.
     */
    public void fixJumpTimes() {
        jumpTimesFixed = true;
    }

    @Override
    public void update() {
        super.update();
        if ( jumps.length > 0 && !jumpTimesFixed ) {
            final Date newReference;
            try {
                newReference = referenceDate();
            } catch ( final LibraryException e ) {
                // most of the times a handle below the curve is not set; the jumps follow when it is
                return;
            }
            if ( !newReference.equals(latestReference) ) {
                setJumps(newReference);
            }
        }
    }

    //
    // abstract methods
    //

    /**
     * See the TermStructure documentation for issues regarding constructors.
     *
     * @category calculations
     */
    abstract protected /*DiscountFactor*/ double discountImpl(final /*@Time*/ double t);

    //
    // implements YieldTermStructure
    //

    // ----- public methods ::: zero yield rates -----

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#zeroRate(org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding)
     */
    @Override
    public final InterestRate zeroRate(final Date d, final DayCounter resultDayCounter, final Compounding comp) {
        return zeroRate(d, resultDayCounter, comp, Frequency.Annual);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#zeroRate(org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency)
     */
    @Override
    public final InterestRate zeroRate(final Date d, final DayCounter resultDayCounter, final Compounding comp,
            final Frequency freq) {
        return zeroRate(d, resultDayCounter, comp, freq, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#zeroRate(org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public final InterestRate zeroRate(final Date d, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        // v1.42.1 yieldtermstructure.cpp:98 — branch on timeFromReference(d)
        // == 0 rather than d == referenceDate(). The two are NOT equivalent:
        // under day-counters whose yearFraction returns 0 for non-equal
        // adjacent dates (e.g. Aug 30 -> Aug 31 under Thirty360 BondBasis),
        // the legacy Java test (`d == referenceDate()`) routed through the
        // d-based impliedRate path which calls timeFromReference internally
        // and ended up with t=0, blowing up impliedRate to 0.0. The C++
        // implementation falls back to the small-time epsilon dt = 0.0001
        // whenever t collapses to zero, regardless of which dates produced
        // it.
        /*@Time*/
        final double t = timeFromReference(d);
        if ( t == 0.0 ) {
            /*@Time*/
            final double dt = 0.0001;
            /*@CompoundFactor*/
            final double compound = 1 / discount(dt, extrapolate);
            // t has been calculated with a possibly different daycounter
            // but the difference should not matter for very small times
            return InterestRate.impliedRate(compound, dayCounter, comp, freq, dt);
        }
        /*@CompoundFactor*/
        final double compound = 1 / discount(d, extrapolate); // 1/discount(d,extrapolate)
        return InterestRate.impliedRate(compound, dayCounter, comp, freq, referenceDate(), d);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#zeroRate(double, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public InterestRate zeroRate(final /*@Time*/ double time, final Compounding comp, final Frequency freq,
            final boolean extrapolate) {
        /*@Time*/
        double t = time;
        if ( t == 0.0 ) {
            t = 0.0001;
        }
        /*@CompoundFactor*/
        final double compound = 1 / discount(t, extrapolate);
        return InterestRate.impliedRate(compound, dayCounter(), comp, freq, t);
    }

    // ----- public methods ::: forward rates -----

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(org.jquantlib.util.Date, org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding)
     */
    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter resultDayCounter,
            final Compounding comp) {
        return forwardRate(d1, d2, resultDayCounter, comp, Frequency.Annual);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(org.jquantlib.util.Date, org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency)
     */
    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter resultDayCounter,
            final Compounding comp, final Frequency freq) {
        return forwardRate(d1, d2, resultDayCounter, comp, freq, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(org.jquantlib.util.Date, org.jquantlib.util.Date, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        if ( d1.equals(d2) ) {
            checkRange(d1, extrapolate);
            // Align to C++ v1.42.1: instantaneous forward rate uses a centered
            // finite difference over [t - dt/2, t + dt/2] with dt = 1e-4.
            /*@Time*/
            final double dt = 1.0e-4;
            /*@Time*/
            final double t1 = CppMath.max(timeFromReference(d1) - dt / 2.0, 0.0);
            /*@Time*/
            final double t2 = t1 + dt;
            /*@DiscountFactor*/
            final double factor1 = discount(t1, true);
            /*@DiscountFactor*/
            final double factor2 = discount(t2, true);
            /*@CompoundFactor*/
            final double compound = factor1 / factor2;
            return InterestRate.impliedRate(compound, dayCounter, comp, freq, dt);
        } else if ( d1.lt(d2) ) {
            /*@DiscountFactor*/
            final double discount1 = discount(d1, extrapolate);
            /*@DiscountFactor*/
            final double discount2 = discount(d2, extrapolate);
            /*@CompoundFactor*/
            final double compound = discount1 / discount2;
            return InterestRate.impliedRate(compound, dayCounter, comp, freq, d1, d2);
        } else
            throw new LibraryException(d1 + " later than " + d2);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(double, double, org.jquantlib.termstructures.Compounding)
     */
    @Override
    public InterestRate forwardRate(final /*@Time*/ double t1, final /*@Time*/ double t2, final Compounding comp) {
        return forwardRate(t1, t2, comp, Frequency.Annual);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(double, double, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency)
     */
    @Override
    public InterestRate forwardRate(final /*@Time*/ double t1, final /*@Time*/ double t2, final Compounding comp,
            final Frequency freq) {
        return forwardRate(t1, t2, comp, freq, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(double, double, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public InterestRate forwardRate(final /*@Time*/ double time1, final /*@Time*/ double time2, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        // Align to C++ v1.42.1: when t1 == t2, use a centered finite difference
        // over [t1 - dt/2, t1 + dt/2] with dt = 1e-4 (matches QuantLib's
        // YieldTermStructure::forwardRate(Time,Time,...)). For t2 > t1 the
        // forward rate is computed directly from the discount ratio.
        /*@Time*/
        double t1 = time1;
        /*@Time*/
        double t2 = time2;
        /*@CompoundFactor*/
        final double compound;
        if ( t1 == t2 ) {
            checkRange(t1, extrapolate);
            final double dt = 1.0e-4;
            t1 = CppMath.max(t1 - dt / 2.0, 0.0);
            t2 = t1 + dt;
            compound = discount(t1, true) / discount(t2, true);
        } else {
            if ( !(t2 > t1) ) {
                throw new LibraryException("t1 (" + number(t1) + ") >= t2 (" + number(t2) + ")");
            }
            compound = discount(t1, extrapolate) / discount(t2, extrapolate);
        }
        return InterestRate.impliedRate(compound, dayCounter(), comp, freq, t2 - t1);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(org.jquantlib.util.Date, org.jquantlib.time.Period, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency)
     */
    @Override
    public InterestRate forwardRate(final Date d, final Period p, final DayCounter resultDayCounter,
            final Compounding comp, final Frequency freq) {
        return forwardRate(d, p, resultDayCounter, comp, freq, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#forwardRate(org.jquantlib.util.Date, org.jquantlib.time.Period, org.jquantlib.daycounters.DayCounter, org.jquantlib.termstructures.Compounding, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public InterestRate forwardRate(final Date d, final Period p, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        return forwardRate(d, d.add(p), dayCounter, comp, freq, extrapolate);
    }

    // ----- public methods ::: discount factors -----

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#discount(org.jquantlib.util.Date)
     */
    @Override
    public /*@DiscountFactor*/ double discount(final Date d) {
        return discount(d, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#discount(org.jquantlib.util.Date, boolean)
     */
    @Override
    public /*@DiscountFactor*/ double discount(final Date d, final boolean extrapolate) {
        return discount(timeFromReference(d), extrapolate);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#discount(double)
     */
    @Override
    public /*@DiscountFactor*/ double discount(final /*@Time*/ double t) {
        return discount(t, false);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#discount(double, boolean)
     */
    @Override
    public /*@DiscountFactor*/ double discount(final /*@Time*/ double t, final boolean extrapolate) {
        checkRange(t, extrapolate);

        /*@DiscountFactor*/
        double jumpEffect = 1.0;
        for ( int i = 0; i < jumps.length; ++i ) {
            if ( jumpTimes[i] > 0 && jumpTimes[i] < t ) {
                final Quote jump = jumps[i].currentLink();
                QL.require(jump.isValid(), "invalid jump quote #" + (i + 1));
                if ( !(jump.value() > 0.0) ) {
                    throw new LibraryException("invalid jump value #" + (i + 1) + ": " + number(jump.value()));
                }
                jumpEffect *= jump.value();
            }
        }
        return jumpEffect * discountImpl(t);
    }

    // ----- public methods ::: par rates -----

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#parRate(int, org.jquantlib.util.Date, org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public /*@Rate*/ double parRate(final int tenor, final Date startDate, final Frequency freq,
            final boolean extrapolate) {
        final Date[] dates = new Date[tenor + 1];
        dates[0] = startDate;
        for ( int i = 1; i <= tenor; i++ ) {
            dates[i] = startDate.add(new Period(i, TimeUnit.Years));
        }
        return parRate(dates, freq, extrapolate);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#parRate(org.jquantlib.util.Date[], org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public /*@Rate*/ double parRate(final Date[] dates, final Frequency freq, final boolean extrapolate) {
        /*@Time*/
        final double[] times = new /*@Time*/ double[dates.length];
        for ( int i = 0; i < dates.length; i++ ) {
            times[i] = timeFromReference(dates[i]);
        }
        return parRate(times, freq, extrapolate);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.IYieldTermStructure#parRate(double[], org.jquantlib.time.Frequency, boolean)
     */
    @Override
    public /*@Rate*/ double parRate(final /*@Time*/ double[] times, final Frequency frequency,
            final boolean extrapolate) {
        QL.require(times.length >= 2, "at least two times are required");
        /*@Time*/
        final double last = times[times.length - 1];
        checkRange(last, extrapolate);
        /*@DiscountFactor*/
        double sum = 0.0;
        for ( int i = 1; i < times.length; i++ ) {
            sum += discount(times[i], extrapolate);
        }
        /*@Rate*/
        double result = discount(times[0], extrapolate) - discount(last, extrapolate);
        final int freq = frequency.toInteger();
        result *= freq / sum;
        return result;
    }

}
