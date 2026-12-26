/*
Copyright (C) 2011 Richard Gomes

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
 Copyright (C) 2002, 2003 Decillion Pty(Ltd)
 Copyright (C) 2005, 2006, 2008 StatPro Italia srl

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.lang.reflect.ReflectConstants;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.InterpolatedCurve;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Term structure based on interpolation of discount factors.
 * <p>
 * Log-linear interpolation guarantees piecewise-constant forward rates.
 *
 * @param <I> Interpolator
 * @author Richard Gomes
 * @category yieldtermstructures
 */
@SuppressWarnings("deprecation")
public class InterpolatedDiscountCurve< I extends Interpolator > extends AbstractYieldTermStructure
        implements Traits.Curve {

    //
    // private fields
    //

    private final Class< I > classI;
    private final Interpolator interpolator;
    private Date[] dates;
    /**
     * Optional override of the curve's max date, normally the last node. Set by the bootstrap when an instrument's
     * latest relevant date falls after its pillar, so the curve is allowed to extrapolate that far.
     * <p>
     * Mirrors C++ v1.43 {@code InterpolatedCurve<T>::maxDate_} ({@code ql/termstructures/interpolatedcurve.hpp:137}).
     */
    private Date maxDate;
    private /*@Time*/ double[] times;

    //
    // private final fields
    //
    private Interpolation interpolation;
    private double[] data;

    //
    // public constructors
    //

    public InterpolatedDiscountCurve(final Class< I > classI, final Date[] dates, final double[] discounts,
            final DayCounter dc) {
        this(classI, dates, discounts, dc, null, null);
    }

    public InterpolatedDiscountCurve(final Class< I > classI, final Date[] dates, final double[] discounts,
            final DayCounter dc, final Calendar calendar) {
        this(classI, dates, discounts, dc, calendar, null);
    }

    public InterpolatedDiscountCurve(final Class< I > classI, final Date[] dates, final double[] discounts,
            final DayCounter dc, final Calendar calendar, final Interpolator interpolator) {
        this(classI, dates, discounts, dc, calendar, null, null, interpolator);
    }

    public InterpolatedDiscountCurve(final Class< I > classI, final Date[] dates, final double[] discounts,
            final DayCounter dc, final Calendar calendar, final Handle< Quote >[] jumps, final Date[] jumpDates) {
        this(classI, dates, discounts, dc, calendar, jumps, jumpDates, null);
    }

    public InterpolatedDiscountCurve(final Class< I > classI, final Date[] dates, final double[] discounts,
            final DayCounter dc, final Calendar calendar, final Handle< Quote >[] jumps, final Date[] jumpDates,
            final Interpolator interpolator) {
        super(InterpolatedCurve.firstOf(dates), calendar == null ? new Calendar() : calendar, dc, jumps, jumpDates);

        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;

        QL.require(dates.length >= this.interpolator.requiredPoints(), "not enough input dates given");
        QL.require(discounts.length == dates.length, "dates/data count mismatch");
        QL.require(discounts[0] == 1.0,
                "the first discount must be == 1.0 to flag the corresponding date as reference date");
        for ( int i = 1; i < discounts.length; ++i ) {
            QL.require(discounts[i] > 0.0, "negative discount");
        }
        this.dates = Dates.copy(dates);
        this.data = discounts.clone();
        this.times = InterpolatedCurve.times(dates, dates[0], dc);
        this.interpolation = this.interpolator.interpolate(new Array(times), new Array(data));
        this.interpolation.update();
    }

    //
    // protected constructors
    //

    protected InterpolatedDiscountCurve(final Class< I > classI, final DayCounter dc) {
        this(classI, dc, null);
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final DayCounter dc, final Interpolator interpolator) {
        super(dc);

        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final Date referenceDate, final DayCounter dc) {
        this(classI, referenceDate, dc, null);
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final Date referenceDate, final DayCounter dc,
            final Interpolator interpolator) {
        this(classI, referenceDate, dc, null, null, interpolator);
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final Date referenceDate, final DayCounter dc,
            final Handle< Quote >[] jumps, final Date[] jumpDates, final Interpolator interpolator) {
        super(referenceDate, new Calendar(), dc, jumps, jumpDates);

        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final /*@Natural*/ int settlementDays,
            final Calendar calendar, final DayCounter dc) {
        this(classI, settlementDays, calendar, dc, null);
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final /*@Natural*/ int settlementDays,
            final Calendar calendar, final DayCounter dc, final Interpolator interpolator) {
        this(classI, settlementDays, calendar, dc, null, null, interpolator);
    }

    protected InterpolatedDiscountCurve(final Class< I > classI, final /*@Natural*/ int settlementDays,
            final Calendar calendar, final DayCounter dc, final Handle< Quote >[] jumps, final Date[] jumpDates,
            final Interpolator interpolator) {
        // Phase 3e: align to v1.42.1 — C++ passes the supplied Calendar to the
        // base curve so AbstractTermStructure.advance(...) works. Earlier
        // Java port passed `new Calendar()` (impl == null), causing NPE in
        // any callsite that uses settlementDays+calendar instead of an
        // explicit referenceDate.
        super(settlementDays, calendar, dc, jumps, jumpDates);

        QL.require(classI != null, "Generic type for Interpolation is null");
        this.classI = classI;
        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
    }

    //
    // static private methods
    //

    static private Interpolator constructInterpolator(final Class< ? > klass) {
        if ( klass == null )
            throw new LibraryException("null interpolator");
        if ( !Interpolator.class.isAssignableFrom(klass) )
            throw new LibraryException(ReflectConstants.WRONG_ARGUMENT_TYPE);

        try {
            return (Interpolator) klass.newInstance();
        } catch ( final Exception e ) {
            throw new LibraryException("cannot create Interpolator", e);
        }
    }

    //
    // implement Traits.Curve
    //

    @Override
    public Date maxDate() {
        // C++ v1.43 discountcurve.hpp:111-115:
        //   if (this->maxDate_ != Date()) return this->maxDate_;
        //   return dates_.back();
        if ( maxDate != null && !maxDate.isNull() )
            return Dates.copy(maxDate);
        final int last = dates.length - 1;
        return Dates.copy(dates[last]);
    }

    @Override
    public void setMaxDate(final Date maxDate) {
        this.maxDate = Dates.copy(maxDate);
    }

    @Override
    public Date[] dates() {
        return Dates.copy(dates);
    }

    @Override
    public double[] times() {
        return times;
    }

    @Override
    public List< Pair< Date, Double > > nodes() {
        final List< Pair< Date, Double > > nodes = new ArrayList<>();
        for ( int i = 0; i < dates.length; ++i ) {
            nodes.add(new Pair< Date, Double >(dates[i].clone(), data[i]));
        }
        return nodes;
    }

    @Override
    public double[] data() {
        return data;
    }

    /** A copy of the discount factors of the nodes. */
    public double[] discounts() {
        return data.clone();
    }

    @Override
    public Interpolator interpolator() {
        return interpolator;
    }

    @Override
    public Interpolation interpolation() {
        return interpolation;
    }

    @Override
    public void setInterpolation(final Interpolation interpolation) {
        this.interpolation = interpolation;
    }

    @Override
    public void setDates(final Date[] dates) {
        this.dates = Dates.copy(dates);
    }

    @Override
    public void setTimes(final double[] times) {
        this.times = times;
    }

    @Override
    public void setData(final double[] data) {
        this.data = data;
    }

    /**
     * Trait-interface accessor. Discount curves do not expose the
     * instantaneous forward as a primitive — use the parent's
     * {@code forwardRate(...)} family which derives it numerically from
     * {@link #discount(double)}.
     */
    @Override
    public double forward(final double t) {
        throw new UnsupportedOperationException(
                "InterpolatedDiscountCurve.forward(t): not a primitive of a discount curve — "
                        + "use forwardRate(d1,d2,...) on the parent YieldTermStructure");
    }

    /**
     * Trait-interface accessor. Discount curves do not expose the zero
     * yield as a primitive — use the parent's {@code zeroRate(...)}
     * family which derives it from {@link #discount(double)}.
     */
    @Override
    public double zeroYield(final double t) {
        throw new UnsupportedOperationException(
                "InterpolatedDiscountCurve.zeroYield(t): not a primitive of a discount curve — "
                        + "use zeroRate(d,...) on the parent YieldTermStructure");
    }

    //
    // overrides AbstractYieldTermStructure
    //

    @Override
    protected double discountImpl(final double t) {
        final double tMax = times[times.length - 1];
        if ( t <= tMax ) {
            return interpolation.op(t, true);
        }
        // flat forward extrapolation
        final double dMax = data[data.length - 1];
        final double instFwdMax = -interpolation.derivative(tMax) / dMax;
        return dMax * JQuantMath.exp(-instFwdMax * (t - tMax));
    }

}
