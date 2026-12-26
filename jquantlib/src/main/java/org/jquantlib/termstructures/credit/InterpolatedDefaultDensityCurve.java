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
 Copyright (C) 2008 Chris Kenyon
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2008, 2009 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.credit;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.lang.reflect.ReflectConstants;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.InterpolatedCurve;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Default-probability term structure based on interpolation of default densities — Java port of QuantLib v1.42.1
 * {@code InterpolatedDefaultDensityCurve<Interpolator>}
 * ({@code ql/termstructures/credit/interpolateddefaultdensitycurve.hpp}).
 *
 * <p>{@code S(t) = max(1 - integral_0^t p(tau) dtau, 0)} via the
 * interpolator's {@code primitive(t)}. Density extrapolation past the last node is flat (mirrors C++).
 *
 * @param <I> interpolator type.
 */
@SuppressWarnings("deprecation")
public class InterpolatedDefaultDensityCurve< I extends Interpolator > extends DefaultDensityStructure {

    private final Class< I > classI;
    private final Interpolator interpolator;
    protected Date[] dates;
    protected /*@Time*/ double[] times;
    protected double[] data;
    protected Interpolation interpolation;

    public InterpolatedDefaultDensityCurve(final Class< I > classI, final Date[] dates, final double[] densities,
            final DayCounter dayCounter, final Calendar calendar) {
        this(classI, dates, densities, dayCounter, calendar, constructInterpolator(classI));
    }

    public InterpolatedDefaultDensityCurve(final Class< I > classI, final Date[] dates, final double[] densities,
            final DayCounter dayCounter) {
        this(classI, dates, densities, dayCounter, new Calendar(), constructInterpolator(classI));
    }

    public InterpolatedDefaultDensityCurve(final Class< I > classI, final Date[] dates, final double[] densities,
            final DayCounter dayCounter, final Calendar calendar, final Interpolator interpolator) {
        this(classI, dates, densities, dayCounter, calendar, List.of(), List.of(), interpolator);
    }

    public InterpolatedDefaultDensityCurve(final Class< I > classI, final Date[] dates, final double[] densities,
            final DayCounter dayCounter, final Calendar calendar, final List< Handle< Quote > > jumps,
            final List< Date > jumpDates) {
        this(classI, dates, densities, dayCounter, calendar, jumps, jumpDates, null);
    }

    /**
     * @param jumps        factors, not above 1, that multiply the survival probabilities after their dates
     * @param jumpDates    the dates of the jumps, in any order; if empty, the ends of the year of the first date and of
     *                     the years after it
     * @param interpolator null for the default one of the class
     */
    public InterpolatedDefaultDensityCurve(final Class< I > classI, final Date[] dates, final double[] densities,
            final DayCounter dayCounter, final Calendar calendar, final List< Handle< Quote > > jumps,
            final List< Date > jumpDates, final Interpolator interpolator) {
        super(InterpolatedCurve.firstOf(dates), (calendar != null) ? calendar : new Calendar(), dayCounter, jumps,
                jumpDates);
        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = (interpolator != null) ? interpolator : constructInterpolator(classI);
        this.dates = Dates.copy(dates);
        this.data = densities.clone();
        initialize(dayCounter);
    }

    protected InterpolatedDefaultDensityCurve(final Class< I > classI, final DayCounter dayCounter) {
        super(dayCounter);
        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = constructInterpolator(classI);
    }

    protected InterpolatedDefaultDensityCurve(final Class< I > classI, final Date referenceDate,
            final DayCounter dayCounter) {
        super(referenceDate, new Calendar(), dayCounter);
        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = constructInterpolator(classI);
    }

    protected InterpolatedDefaultDensityCurve(final Class< I > classI, final int settlementDays,
            final Calendar calendar, final DayCounter dayCounter) {
        super(settlementDays, calendar, dayCounter);
        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = constructInterpolator(classI);
    }

    static private Interpolator constructInterpolator(final Class< ? > klass) {
        if ( klass == null )
            throw new LibraryException("null interpolator");
        if ( !Interpolator.class.isAssignableFrom(klass) ) {
            throw new LibraryException(ReflectConstants.WRONG_ARGUMENT_TYPE);
        }
        try {
            return (Interpolator) klass.newInstance();
        } catch ( final Exception e ) {
            throw new LibraryException("cannot create Interpolator", e);
        }
    }

    private void initialize(final DayCounter dc) {
        QL.require(dates.length >= interpolator.requiredPoints(), "not enough input dates given");
        QL.require(data.length == dates.length, "dates/data count mismatch");
        for ( int i = 0; i < dates.length; ++i ) {
            QL.require(data[i] >= 0.0, "negative default density");
        }
        times = InterpolatedCurve.times(dates, dates[0], dc);
        setupInterpolation();
        interpolation.update();
    }

    @Override
    public Date maxDate() {
        return Dates.copy(dates[dates.length - 1]);
    }

    @Override
    protected double defaultDensityImpl(final @Time double t) {
        if ( t <= times[times.length - 1] ) {
            return interpolation.op(t, true);
        }
        return data[data.length - 1];
    }

    @Override
    protected double survivalProbabilityImpl(final @Time double t) {
        if ( t == 0.0 )
            return 1.0;
        double integral;
        final double tMax = times[times.length - 1];
        if ( t <= tMax ) {
            integral = interpolation.primitive(t, true);
        } else {
            integral = interpolation.primitive(tMax, true) + data[data.length - 1] * (t - tMax);
        }
        final double P = 1.0 - integral;
        return Math.max(P, 0.0);
    }

    public Date[] dates() {
        return Dates.copy(dates);
    }

    public /*@Time*/ double[] times() {
        return times;
    }

    public double[] data() {
        return data;
    }

    public double[] defaultDensities() {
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

    protected void setupInterpolation() {
        this.interpolation = this.interpolator.interpolate(new Array(times), new Array(data));
    }

    protected void setData(final double[] newData) {
        this.data = newData;
    }

    protected void setDates(final Date[] newDates) {
        this.dates = Dates.copy(newDates);
    }

    protected void setTimes(final double[] newTimes) {
        this.times = newTimes;
    }

    protected void setInterpolation(final Interpolation newInterpolation) {
        this.interpolation = newInterpolation;
    }
}
