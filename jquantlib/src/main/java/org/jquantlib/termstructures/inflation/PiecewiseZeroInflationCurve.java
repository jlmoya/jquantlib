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
 Copyright (C) 2007 Chris Kenyon
 Copyright (C) 2007, 2008 StatPro Italia srl
 Copyright (C) 2011 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Piecewise zero-inflation term structure, bootstrapped one helper after the other (or all together, with a
 * {@link GlobalBootstrap}) when it is first used and again after a change of what it observes.
 *
 * @param <I> interpolator type
 * @see InflationTraits
 * @see ZeroCouponInflationSwapHelper
 */
public class PiecewiseZeroInflationCurve< I extends Interpolator > extends InterpolatedZeroInflationCurve< I > {

    private final List< ZeroCouponInflationSwapHelper > instruments;
    /** Null if the curve is solved by the global bootstrap. */
    private final IterativeBootstrap bootstrap;
    private final GlobalBootstrap globalBootstrap;
    private final Supplier< Date > baseDateFunction;
    private boolean calculated = false;
    private boolean calculating = false;

    //
    // public constructors
    //

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, 1.0e-14);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final double accuracy) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, null, accuracy);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final Seasonality seasonality,
            final double accuracy) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, seasonality, accuracy, null);
    }

    /**
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final Seasonality seasonality,
            final double accuracy, final Interpolator interpolator) {
        this(classI, referenceDate, baseDate, null, frequency, dayCounter, instruments, seasonality, accuracy,
                interpolator, null);
    }

    /**
     * @param globalBootstrap solves all the nodes at the same time; null for the usual bootstrap
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final double accuracy,
            final GlobalBootstrap globalBootstrap) {
        this(classI, referenceDate, baseDate, null, frequency, dayCounter, instruments, null, accuracy,
                null, globalBootstrap);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, 1.0e-14);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final double accuracy) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, null, accuracy);
    }

    /**
     * @param baseDateFunction gives the base date at every calculation, for one that is not known yet, such as the
     *                         last fixing date of an index
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final Seasonality seasonality,
            final double accuracy) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, seasonality, accuracy,
                null);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final Seasonality seasonality,
            final double accuracy, final Interpolator interpolator) {
        this(classI, referenceDate, new Date(), baseDateFunction, frequency, dayCounter, instruments, seasonality,
                accuracy, interpolator, null);
        QL.require(baseDateFunction != null, "null base date function");
    }

    //
    // private constructor
    //

    private PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ZeroCouponInflationSwapHelper > instruments, final Seasonality seasonality,
            final double accuracy, final Interpolator interpolator, final GlobalBootstrap globalBootstrap) {
        super(classI, referenceDate, baseDate, frequency, dayCounter, seasonality, interpolator);
        QL.require(instruments != null, "no bootstrap helpers given");
        this.instruments = new ArrayList<>(instruments);
        this.baseDateFunction = baseDateFunction;
        this.globalBootstrap = globalBootstrap;
        if ( globalBootstrap == null ) {
            this.bootstrap = new IterativeBootstrap();
            this.bootstrap.setup(new InflationNodes<>(this, this.instruments, new InflationTraits(), interpolator(),
                    accuracy) {
                @Override
                public void setNodes(final Date[] dates, final double[] times, final double[] data,
                        final Date maxDate) {
                    setDates(dates);
                    setTimes(times);
                    setData(data);
                    setMaxDate(maxDate);
                }

                @Override
                public void setInterpolation(final Interpolation interpolation) {
                    PiecewiseZeroInflationCurve.this.setInterpolation(interpolation);
                }
            });
        } else {
            this.bootstrap = null;
            for ( final ZeroCouponInflationSwapHelper helper : this.instruments ) {
                helper.addObserver(this);
            }
        }
    }

    //
    // calculate-on-access
    //

    private void calculate() {
        if ( calculated || calculating )
            return;
        calculating = true;
        try {
            if ( baseDateFunction != null ) {
                final Date supplied = baseDateFunction.get();
                QL.require(supplied != null, "the base date function gave no date");
                baseDate_ = supplied.clone();
            }
            if ( globalBootstrap != null ) {
                globalBootstrap.calculate(this, instruments);
            } else {
                bootstrap.calculate();
            }
            calculated = true;
        } finally {
            calculating = false;
        }
    }

    /** The solution is kept: the next bootstrap starts from it. */
    @Override
    public void update() {
        if ( !calculating ) {
            calculated = false;
        }
        super.update();
    }

    @Override
    public Date baseDate() {
        if ( baseDateFunction != null ) {
            calculate();
        }
        return super.baseDate();
    }

    @Override
    public Date maxDate() {
        calculate();
        return super.maxDate();
    }

    @Override
    protected double zeroRateImpl(final double t) {
        calculate();
        return super.zeroRateImpl(t);
    }

    @Override
    public Date[] dates() {
        calculate();
        return super.dates();
    }

    @Override
    public double[] times() {
        calculate();
        return super.times();
    }

    @Override
    public double[] data() {
        calculate();
        return super.data();
    }

    @Override
    public double[] rates() {
        calculate();
        return super.rates();
    }

    @Override
    public List< Pair< Date, Double > > nodes() {
        calculate();
        return super.nodes();
    }

    //
    // for GlobalBootstrap
    //

    void installGlobalBootstrapState(final Date[] newDates, final double[] newTimes, final double[] newData,
            final Date maxDate) {
        setDates(newDates);
        setTimes(newTimes);
        setData(newData);
        setMaxDate(maxDate);
        refreshInterpolationForGlobalBootstrap();
    }

    void refreshInterpolationForGlobalBootstrap() {
        setInterpolation(interpolator().interpolate(new Array(times), new Array(data)));
    }
}
