/*
 Copyright (C) 2008 Richard Gomes
 Copyright (C) 2009 John Nichol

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

package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.DataFormatters;

import static org.jquantlib.util.DataFormatters.number;

/**
 * This class encapsulate the interest rate compounding algebra. It manages day-counting conventions, compounding
 * conventions, conversion between different conventions, discount/compound factor calculations, and implied/equivalent
 * rate calculations.
 *
 * @author Richard Gomes
 */
public class InterestRate {

    //
    // private fields
    //

    private final /* @Rate */ double rate;
    private DayCounter dc;
    private Compounding compound;
    private boolean freqMakesSense;
    private int freq;

    //
    // public constructors
    //

    /**
     * Default constructor returning a null interest rate.
     *
     * @category constructors
     */
    public InterestRate() {
        this.rate = Constants.NULL_RATE;
        this.dc = new DayCounter();
    }

    /**
     * Standard constructor. Assumes a {@link Frequency}.Annual
     *
     * @param r  represents the rate
     * @param dc is a {@link DayCounter}
     * @category constructors
     */
    public InterestRate(final/* @Rate */double r, final DayCounter dc) {
        this(r, dc, Compounding.Continuous);
    }

    /**
     * Standard constructor. Assumes a {@link Frequency}.Annual
     *
     * @param r    represents the rate
     * @param dc   is a {@link DayCounter}
     * @param comp is a {@link Compounding}
     * @category constructors
     */
    public InterestRate(final/* @Rate */double r, final DayCounter dc, final Compounding comp) {
        this(r, dc, comp, Frequency.Annual);
    }

    /**
     * Standard constructor.
     *
     * @param r    represents the rate
     * @param dc   is a {@link DayCounter}
     * @param comp is a {@link Compounding}
     * @param freq represents a {@link Frequency}
     * @category constructors
     */
    public InterestRate(final/* @Rate */double r, final DayCounter dc, final Compounding comp, final Frequency freq) {
        this.rate = r;
        this.dc = dc;
        this.compound = comp;
        this.freqMakesSense = false;

        if ( comp == Compounding.Compounded || comp == Compounding.SimpleThenCompounded
                || comp == Compounding.CompoundedThenSimple ) {
            freqMakesSense = true;
            QL.require(freq != Frequency.Once && freq != Frequency.NoFrequency,
                    "frequency not allowed for this interest rate");
            this.freq = freq.toInteger();
        }
    }

    //
    // public methods
    //

    /**
     * The rate which gives a compound factor after a time. The time must be measured with the given day counter, which
     * the resulting rate has.
     */
    static public InterestRate impliedRate(final/* @CompoundFactor */double c, final DayCounter resultDC,
            final Compounding comp, final Frequency freq, final/* @Time */double t) {

        QL.require(c > 0.0, "positive compound factor required");

        final double f = freq.toInteger();
        // no compounding is a rate of zero, also in no time
        if ( c == 1.0 ) {
            if ( !(t >= 0.0) ) {
                throw new LibraryException("non negative time (" + number(t) + ") required");
            }
            return new InterestRate(0.0, resultDC, comp, freq);
        }
        if ( !(t > 0.0) ) {
            throw new LibraryException("positive time (" + number(t) + ") required");
        }

        double rate;
        switch ( comp ) {
        case Simple:
            // rate = (compound - 1)/time
            rate = (c - 1) / t;
            break;
        case Compounded:
            // rate = (compound^(1/(f*t))-1)*f
            rate = (JQuantMath.pow(c, (1 / (f * t))) - 1) * f;
            break;
        case Continuous:
            // rate = log(compound)/t
            rate = JQuantMath.log(c) / t;
            break;
        case SimpleThenCompounded:
            if ( t <= (1 / f) ) {
                // rate = (compound - 1)/time
                rate = (c - 1) / t;
            } else {
                // rate = (compound^(1/(f*t))-1)*f
                rate = (JQuantMath.pow(c, (1 / (f * t))) - 1) * f;
            }
            break;
        case CompoundedThenSimple:
            if ( t > (1 / f) ) {
                rate = (c - 1) / t;
            } else {
                rate = (JQuantMath.pow(c, (1 / (f * t))) - 1) * f;
            }
            break;
        default:
            throw new LibraryException("unknown compounding convention");
        }
        return new InterestRate(rate, resultDC, comp, freq);
    }

    /** The rate which gives a compound factor between two dates, with the given day counter. */
    static public InterestRate impliedRate(final/* @CompoundFactor */double compound, final DayCounter resultDC,
            final Compounding comp, final Frequency freq, final Date d1, final Date d2) {
        return impliedRate(compound, resultDC, comp, freq, d1, d2, new Date(), new Date());
    }

    /** The rate which gives a compound factor between two dates, with the given day counter. */
    static public InterestRate impliedRate(final/* @CompoundFactor */double compound, final DayCounter resultDC,
            final Compounding comp, final Frequency freq, final Date d1, final Date d2, final Date refStart,
            final Date refEnd) {
        requireOrder(d1, d2);
        final double t = resultDC.yearFraction(d1, d2, refStart, refEnd);
        return impliedRate(compound, resultDC, comp, freq, t);
    }

    /** @deprecated the arguments are {@code (compound, resultDC, comp, freq, t)} in C++ */
    @Deprecated
    static public InterestRate impliedRate(final/* @CompoundFactor */double compound, final/* @Time */double t,
            final DayCounter resultDC, final Compounding comp) {
        return impliedRate(compound, resultDC, comp, Frequency.Annual, t);
    }

    /** @deprecated the arguments are {@code (compound, resultDC, comp, freq, d1, d2)} in C++ */
    @Deprecated
    static public InterestRate impliedRate(final/* @CompoundFactor */double compound, final Date d1, final Date d2,
            final DayCounter resultDC, final Compounding comp, final Frequency freq) {
        return impliedRate(compound, resultDC, comp, freq, d1, d2);
    }

    private static void requireOrder(final Date d1, final Date d2) {
        QL.require(d2.ge(d1), "d1 (" + d1 + ") later than d2 (" + d2 + ")");
    }

    // --- inspectors

    /**
     * @return the compound (a.k.a capitalization) factor implied by the rate compounded at time t.
     * @note Time must be measured using InterestRate's own day counter.
     * @category inspectors
     */
    public final/* @CompoundFactor */double compoundFactor(final/* @Time */double time) {
        final double t = time;
        if ( !(t >= 0.0) ) {
            throw new LibraryException("negative time (" + number(t) + ") not allowed");
        }
        QL.require(rate != Constants.NULL_RATE, "null interest rate");

        final double r = rate;

        if ( compound == Compounding.Simple ) {
            // 1+r*t
            return 1.0 + r * t;
        } else if ( compound == Compounding.Compounded ) {
            // (1+r/f)^(f*t)
            return JQuantMath.pow((1 + r / freq), (freq * t));
        } else if ( compound == Compounding.Continuous ) {
            // e^(r*t)
            return JQuantMath.exp((r * t));
        } else if ( compound == Compounding.SimpleThenCompounded ) {
            if ( t <= (1 / (double) freq) ) {
                // 1+r*t
                return 1.0 + r * t;
            } else {
                // (1+(r/f))^(f*t)
                return JQuantMath.pow((1 + r / freq), (freq * t));
            }
        } else if ( compound == Compounding.CompoundedThenSimple ) {
            return t > 1 / (double) freq ? 1.0 + r * t : JQuantMath.pow(1 + r / freq, freq * t);
        } else {
            throw new LibraryException("unknown compounding convention");
        }
    }

    public final double compoundFactor(final Date d1, final Date d2) {
        return compoundFactor(d1, d2, new Date(), new Date());
    }

    // --- discount/compound factor calculations

    public final double compoundFactor(final Date d1, final Date d2, final Date refStart, final Date refEnd) {
        requireOrder(d1, d2);
        final double t = dc.yearFraction(d1, d2, refStart, refEnd);
        return compoundFactor(t);
    }

    /**
     * @return the {@link DayCounter}
     * @category inspectors
     */
    public final DayCounter dayCounter() {
        return this.dc;
    }

    /**
     * @return the {@link Compounding}
     * @category inspectors
     */
    public final Compounding compounding() {
        return this.compound;
    }

    /**
     * @return the {@link Frequency}
     * @category inspectors
     */
    public final Frequency frequency() {
        return freqMakesSense ? Frequency.valueOf(this.freq) : Frequency.NoFrequency;
    }

    /**
     * @param t time must be measured using InterestRate's own day counter.
     * @return discount factor implied by the rate compounded at time t.
     * @category discount/compound factor calculations
     */
    public final/* @DiscountFactor */double discountFactor(final/* @Time */double t) {
        /* @DiscountFactor */
        final double factor = compoundFactor(t);
        return 1.0d / factor;
    }

    /**
     * @param d1 is the start date
     * @param d2 is the end date
     * @return discount factor implied by the rate compounded between two dates
     * @category discount/compound factor calculations
     */
    public final/* @DiscountFactor */double discountFactor(final Date d1, final Date d2) {
        return discountFactor(d1, d2, new Date());
    }

    /**
     * @param d1       is the start date
     * @param d2       is the end date
     * @param refStart
     * @return compound factor implied by the rate compounded between two dates
     * @category discount/compound factor calculations
     */
    public final/* @DiscountFactor */double discountFactor(final Date d1, final Date d2, final Date refStart) {
        return discountFactor(d1, d2, refStart, new Date());
    }

    /**
     * @return the compound (a.k.a capitalization) factor implied by the rate compounded between two dates.
     * @category discount/compound factor calculations
     */
    public final/* @DiscountFactor */double discountFactor(final Date d1, final Date d2, final Date refStart,
            final Date refEnd) {
        requireOrder(d1, d2);
        final double t = this.dc.yearFraction(d1, d2, refStart, refEnd);
        return discountFactor(t);
    }

    /**
     * The rate with another compounding which gives the same factor after a time. The time must be measured with the day
     * counter of this rate, which the resulting rate has too.
     */
    public final InterestRate equivalentRate(final Compounding comp, final Frequency freq,
            final/* @Time */double t) {
        return impliedRate(compoundFactor(t), this.dc, comp, freq, t);
    }

    /** The rate with another day counter and compounding which gives the same factor between two dates. */
    public final InterestRate equivalentRate(final DayCounter resultDC, final Compounding comp, final Frequency freq,
            final Date d1, final Date d2) {
        return equivalentRate(resultDC, comp, freq, d1, d2, new Date(), new Date());
    }

    /** The rate with another day counter and compounding which gives the same factor between two dates. */
    public final InterestRate equivalentRate(final DayCounter resultDC, final Compounding comp, final Frequency freq,
            final Date d1, final Date d2, final Date refStart, final Date refEnd) {
        requireOrder(d1, d2);
        final double t1 = this.dc.yearFraction(d1, d2, refStart, refEnd);
        final double t2 = resultDC.yearFraction(d1, d2, refStart, refEnd);
        return impliedRate(compoundFactor(t1), resultDC, comp, freq, t2);
    }

    /** @deprecated the arguments are {@code (resultDC, comp, freq, d1, d2)} in C++ */
    @Deprecated
    public final InterestRate equivalentRate(final Date d1, final Date d2, final DayCounter resultDC,
            final Compounding comp, final Frequency freq) {
        return equivalentRate(resultDC, comp, freq, d1, d2);
    }

    @Override
    public String toString() {
        if ( rate == Constants.NULL_RATE ) {
            return "null interest rate";
        }

        final StringBuilder sb = new StringBuilder();
        sb.append(DataFormatters.rate(rate)).append(' ').append(dc.name()).append(' ');
        switch ( compound ) {
        case Simple:
            sb.append("simple compounding");
            break;
        case Compounded:
            sb.append(frequency()).append(" compounding");
            break;
        case Continuous:
            sb.append("continuous compounding");
            break;
        case SimpleThenCompounded:
            sb.append("simple compounding up to ").append(12 / freq).append(" months, then ").append(frequency())
                    .append(" compounding");
            break;
        case CompoundedThenSimple:
            sb.append("compounding up to ").append(12 / freq).append(" months, then ").append(frequency())
                    .append(" simple compounding");
            break;
        default:
            throw new LibraryException("unknown compounding convention");
        }
        return sb.toString();
    }

    public final/* @Rate */double rate() {
        return rate;
    }

}
