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
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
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

    private final Bootstrap< ? > bootstrap;
    private final Supplier< Date > baseDateFunction;
    private final InflationNodes.Calculation calculation;

    //
    // public constructors
    //

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, 1.0e-14);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments, final double accuracy) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, null, accuracy);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, seasonality, accuracy, null);
    }

    /**
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator) {
        this(classI, referenceDate, baseDate, null, frequency, dayCounter, instruments, seasonality, accuracy,
                interpolator, null);
    }

    /**
     * @param bootstrap finds the nodes, for example a {@link GlobalBootstrap}; the curve works with a copy. Null for
     *                  the usual one
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments, final double accuracy,
            final Bootstrap< ? > bootstrap) {
        this(classI, referenceDate, baseDate, frequency, dayCounter, instruments, null, accuracy, null, bootstrap);
    }

    /**
     * @param seasonality  null if there is none
     * @param interpolator null for the default one of the class
     * @param bootstrap    null for the usual one
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator,
            final Bootstrap< ? > bootstrap) {
        this(classI, referenceDate, baseDate, null, frequency, dayCounter, instruments, seasonality, accuracy,
                interpolator, bootstrap);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, 1.0e-14);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments, final double accuracy) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, null, accuracy);
    }

    /**
     * @param baseDateFunction gives the base date at every calculation, for one that is not known yet, such as the
     *                         last fixing date of an index
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, seasonality, accuracy,
                null);
    }

    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator) {
        this(classI, referenceDate, baseDateFunction, frequency, dayCounter, instruments, seasonality, accuracy,
                interpolator, null);
    }

    /**
     * @param bootstrap null for the usual one
     */
    public PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator,
            final Bootstrap< ? > bootstrap) {
        this(classI, referenceDate, new Date(), baseDateFunction, frequency, dayCounter, instruments, seasonality,
                accuracy, interpolator, bootstrap);
        QL.require(baseDateFunction != null, "null base date function");
    }

    //
    // private constructor
    //

    private PiecewiseZeroInflationCurve(final Class< I > classI, final Date referenceDate, final Date baseDate,
            final Supplier< Date > baseDateFunction, final Frequency frequency, final DayCounter dayCounter,
            final List< ? extends BootstrapHelper< ZeroInflationTermStructure > > instruments,
            final Seasonality seasonality, final double accuracy, final Interpolator interpolator,
            final Bootstrap< ? > bootstrap) {
        super(classI, referenceDate, baseDate, frequency, dayCounter, seasonality, interpolator);
        QL.require(instruments != null, "no bootstrap helpers given");
        this.baseDateFunction = baseDateFunction;
        this.bootstrap = bootstrap == null ? new IterativeBootstrap() : bootstrap.copy();
        this.calculation = new InflationNodes.Calculation(this::performCalculations, this::notifyObservers);
        final List< BootstrapHelper< ZeroInflationTermStructure > > helpers = new ArrayList<>(instruments);
        this.bootstrap.setup(new InflationNodes<>(this, helpers, new InflationTraits(), interpolator(), accuracy) {
            @Override
            public void setNodes(final Date[] dates, final double[] times, final double[] data, final Date maxDate) {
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
    }

    //
    // calculate-on-access
    //

    private void performCalculations() {
        if ( baseDateFunction != null ) {
            final Date supplied = baseDateFunction.get();
            QL.require(supplied != null, "the base date function gave no date");
            baseDate_ = supplied.clone();
        }
        bootstrap.calculate();
    }

    public void alwaysForwardNotifications() {
        calculation.alwaysForwardNotifications();
    }

    public void forwardFirstNotificationOnly() {
        calculation.forwardFirstNotificationOnly();
    }

    @Override
    public void update() {
        super.update();
        calculation.update();
    }

    @Override
    public Date baseDate() {
        if ( baseDateFunction != null ) {
            calculation.run();
        }
        return super.baseDate();
    }

    @Override
    public Date maxDate() {
        calculation.run();
        return super.maxDate();
    }

    @Override
    protected double zeroRateImpl(final double t) {
        calculation.run();
        return super.zeroRateImpl(t);
    }

    @Override
    public Date[] dates() {
        calculation.run();
        return super.dates();
    }

    @Override
    public double[] times() {
        calculation.run();
        return super.times();
    }

    @Override
    public double[] data() {
        calculation.run();
        return super.data();
    }

    @Override
    public double[] rates() {
        calculation.run();
        return super.rates();
    }

    @Override
    public List< Pair< Date, Double > > nodes() {
        calculation.run();
        return super.nodes();
    }
}
