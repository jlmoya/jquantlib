/*
 Copyright (C) 2026 JQuantLib migration contributors.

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
 Copyright (C) 2007, 2008, 2009 Chris Kenyon
 Copyright (C) 2009 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.lang.reflect.ReflectConstants;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.InterpolatedCurve;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Inflation term structure based on the interpolation of year-on-year rates.
 * <p>
 * The rates are not quotes of year-on-year inflation swaps: those go to a {@link PiecewiseYoYInflationCurve}.
 *
 * @param <I> interpolator type, e.g. {@link Linear}
 */
@SuppressWarnings("deprecation")
public class InterpolatedYoYInflationCurve< I extends Interpolator > extends YoYInflationTermStructure {

    //
    // protected fields (mutable, accessible to subclasses for bootstrap)
    //

    private final Class< I > classI;
    private final Interpolator interpolator;
    protected Date[] dates;
    protected /*@Time*/ double[] times;
    protected double[] data;

    //
    // private final fields
    //
    protected Interpolation interpolation;
    protected Date maxDateOverride;

    //
    // public constructors
    //

    public InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date[] dates,
            final double[] rates, final Frequency frequency, final DayCounter dayCounter) {
        this(classI, referenceDate, dates, rates, frequency, dayCounter, null, null);
    }

    public InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date[] dates,
            final double[] rates, final Frequency frequency, final DayCounter dayCounter,
            final Interpolator interpolator) {
        this(classI, referenceDate, dates, rates, frequency, dayCounter, null, interpolator);
    }

    public InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date[] dates,
            final double[] rates, final Frequency frequency, final DayCounter dayCounter,
            final Seasonality seasonality) {
        this(classI, referenceDate, dates, rates, frequency, dayCounter, seasonality, null);
    }

    /**
     * @param dates        the nodes; the first one is the base date of the curve
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     */
    public InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date[] dates,
            final double[] rates, final Frequency frequency, final DayCounter dayCounter,
            final Seasonality seasonality, final Interpolator interpolator) {
        super(referenceDate, firstOf(dates), firstOf(rates), frequency, dayCounter, seasonality);
        QL.require(classI != null, "Generic type for Interpolation is null");
        if ( !(dates.length > 1) ) {
            throw new LibraryException("too few dates: " + dates.length);
        }
        if ( !(rates.length == dates.length) ) {
            throw new LibraryException("indices/dates count mismatch: " + rates.length + " vs " + dates.length);
        }
        for ( int i = 1; i < dates.length; ++i ) {
            QL.require(rates[i] > -1.0, "year-on-year inflation data < -100 %");
        }
        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
        this.dates = Dates.copy(dates);
        this.data = rates.clone();
        this.times = InterpolatedCurve.times(dates, referenceDate, dayCounter);
        setupInterpolation();
        this.interpolation.update();
    }

    //
    // protected constructors, for descendants that get their nodes later
    //

    protected InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter) {
        this(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, null, null);
    }

    protected InterpolatedYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final Seasonality seasonality, final Interpolator interpolator) {
        super(referenceDate, baseDate, baseYoYRate, frequency, dayCounter, seasonality);
        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
        this.dates = new Date[0];
        this.times = new double[0];
        this.data = new double[0];
    }

    //
    // factories
    //

    private static Date firstOf(final Date[] dates) {
        QL.require(dates.length > 0, "too few dates: 0");
        return dates[0];
    }

    private static double firstOf(final double[] rates) {
        QL.require(rates.length > 0, "no rates given");
        return rates[0];
    }

    static private Interpolator constructInterpolator(final Class< ? > klass) {
        if ( klass == null ) {
            throw new LibraryException("null interpolator");
        }
        if ( !Interpolator.class.isAssignableFrom(klass) ) {
            throw new LibraryException(ReflectConstants.WRONG_ARGUMENT_TYPE);
        }
        try {
            return (Interpolator) klass.newInstance();
        } catch ( final Exception e ) {
            throw new LibraryException("cannot create Interpolator", e);
        }
    }

    //
    // YoYInflationTermStructure / InflationTermStructure overrides
    //

    @Override
    public Date maxDate() {
        if ( maxDateOverride != null ) {
            return Dates.copy(maxDateOverride);
        }
        return Dates.copy(dates[dates.length - 1]);
    }

    @Override
    protected /*@Rate*/ double yoyRateImpl(final /*@Time*/ double t) {
        return interpolation.op(t, true);
    }

    //
    // Inspectors (mirroring C++ template inline accessors)
    //

    public Date[] dates() {
        return Dates.copy(dates);
    }

    public /*@Time*/ double[] times() {
        return times;
    }

    public double[] data() {
        return data;
    }

    public double[] rates() {
        return data;
    }

    public List< Pair< Date, Double > > nodes() {
        final List< Pair< Date, Double > > result = new ArrayList<>(dates.length);
        for ( int i = 0; i < dates.length; ++i ) {
            result.add(new Pair<>(dates[i].clone(), data[i]));
        }
        return result;
    }

    public Interpolator interpolator() {
        return interpolator;
    }

    public Interpolation interpolation() {
        return interpolation;
    }

    public Class< I > interpolatorClass() {
        return classI;
    }

    //
    // Protected setup helpers (for piecewise bootstrap path)
    //

    /** Mirrors C++ {@code InterpolatedCurve::setupInterpolation}. */
    protected void setupInterpolation() {
        this.interpolation = this.interpolator.interpolate(new Array(times), new Array(data));
    }

    /** Setter used by the bootstrap loop to install bootstrapped data. */
    protected void setData(final double[] newData) {
        this.data = newData;
    }

    /** Setter used by the bootstrap loop to extend the date grid. */
    protected void setDates(final Date[] newDates) {
        this.dates = Dates.copy(newDates);
    }

    /** Setter used by the bootstrap loop to extend the time grid. */
    protected void setTimes(final double[] newTimes) {
        this.times = newTimes;
    }

    /** Setter for the running interpolation during bootstrap. */
    protected void setInterpolation(final Interpolation newInterpolation) {
        this.interpolation = newInterpolation;
    }

    /** For bootstrap: optionally override the maxDate to a value beyond dates[end]. */
    protected void setMaxDate(final Date d) {
        this.maxDateOverride = Dates.copy(d);
    }
}
