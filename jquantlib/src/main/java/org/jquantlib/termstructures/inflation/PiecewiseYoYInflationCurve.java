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
import org.jquantlib.termstructures.Bootstrap;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Piecewise year-on-year inflation term structure, bootstrapped one helper after the other (or all together, with a
 * {@link GlobalBootstrap}) when it is first used and again after a change of what it observes.
 *
 * @param <I> interpolator type
 * @see YoYInflationTraits
 * @see YearOnYearInflationSwapHelper
 */
public class PiecewiseYoYInflationCurve< I extends Interpolator > extends InterpolatedYoYInflationCurve< I > {

    private final Bootstrap< ? > bootstrap;
    private boolean calculated = false;
    private boolean calculating = false;

    //
    // public constructors
    //

    public PiecewiseYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< YoYInflationTermStructure > > instruments) {
        this(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, instruments, 1.0e-12);
    }

    public PiecewiseYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< YoYInflationTermStructure > > instruments, final double accuracy) {
        this(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, instruments, null, accuracy);
    }

    public PiecewiseYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< YoYInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy) {
        this(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, instruments, seasonality, accuracy,
                null);
    }

    /**
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     */
    public PiecewiseYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< YoYInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator) {
        this(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, instruments, seasonality, accuracy,
                interpolator, null);
    }

    /**
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     * @param bootstrap    finds the nodes, for example a {@link GlobalBootstrap}; the curve works with a copy. Null for
     *                     the usual one
     */
    public PiecewiseYoYInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< YoYInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator,
            final Bootstrap< ? > bootstrap) {
        super(classI, referenceDate, baseDate, baseYoYRate, frequency, dayCounter, seasonality, interpolator);
        QL.require(instruments != null, "no bootstrap helpers given");
        this.bootstrap = bootstrap == null ? new IterativeBootstrap() : bootstrap.copy();
        final List< BootstrapHelper< YoYInflationTermStructure > > helpers = new ArrayList<>(instruments);
        this.bootstrap.setup(new InflationNodes<>(this, helpers, new YoYInflationTraits(), interpolator(), accuracy) {
            @Override
            public void setNodes(final Date[] dates, final double[] times, final double[] data, final Date maxDate) {
                setDates(dates);
                setTimes(times);
                setData(data);
                setMaxDate(maxDate);
            }

            @Override
            public void setInterpolation(final Interpolation interpolation) {
                PiecewiseYoYInflationCurve.this.setInterpolation(interpolation);
            }
        });
    }

    //
    // calculate-on-access
    //

    private void calculate() {
        if ( calculated || calculating )
            return;
        calculating = true;
        try {
            bootstrap.calculate();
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
    public Date maxDate() {
        calculate();
        return super.maxDate();
    }

    @Override
    protected double yoyRateImpl(final double t) {
        calculate();
        return super.yoyRateImpl(t);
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
}
