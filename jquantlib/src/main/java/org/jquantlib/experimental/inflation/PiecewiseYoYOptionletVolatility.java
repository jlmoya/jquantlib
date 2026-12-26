/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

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
 Copyright (C) 2009 Chris Kenyon
 Copyright (C) 2011 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/
package org.jquantlib.experimental.inflation;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.termstructures.BootstrapCurve;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Year-on-year caplet volatilities at one strike, found from the prices of caps or floors: C++
 * {@code PiecewiseYoYOptionletVolatilityCurve} ({@code ql/experimental/inflation/piecewiseyoyoptionletvolatility.hpp}).
 * <p>
 * The start of the curve usually has no quotes, only an assumption: the volatility at the base date.
 *
 * @param <I> interpolator type
 */
public class PiecewiseYoYOptionletVolatility< I extends Interpolator >
        extends InterpolatedYoYOptionletVolatilityCurve< I > {

    /** The accuracy C++ uses by default. */
    public static final double DEFAULT_ACCURACY = 1.0e-12;

    private final List< YoYOptionletHelper > instruments;
    private final double accuracy;
    private final IterativeBootstrap bootstrap = new IterativeBootstrap();
    private final Calculation calculation = new Calculation();
    /** Observers are held weakly, so this one needs a field. */
    private final Observer forwarder = this::notifyObservers;

    public PiecewiseYoYOptionletVolatility(final Class< I > classI, final int settlementDays, final Calendar cal,
            final BusinessDayConvention bdc, final DayCounter dc, final Period lag, final Frequency frequency,
            final boolean indexIsInterpolated, final double minStrike, final double maxStrike,
            final double baseYoYVolatility, final List< YoYOptionletHelper > instruments) {
        this(classI, settlementDays, cal, bdc, dc, lag, frequency, indexIsInterpolated, minStrike, maxStrike,
                baseYoYVolatility, instruments, DEFAULT_ACCURACY, null);
    }

    public PiecewiseYoYOptionletVolatility(final Class< I > classI, final int settlementDays, final Calendar cal,
            final BusinessDayConvention bdc, final DayCounter dc, final Period lag, final Frequency frequency,
            final boolean indexIsInterpolated, final double minStrike, final double maxStrike,
            final double baseYoYVolatility, final List< YoYOptionletHelper > instruments, final double accuracy,
            final Interpolator interpolator) {
        super(classI, settlementDays, cal, bdc, dc, lag, frequency, indexIsInterpolated, minStrike, maxStrike,
                baseYoYVolatility, interpolator);
        QL.require(instruments != null, "no bootstrap helpers given");
        this.instruments = new ArrayList<>(instruments);
        this.accuracy = accuracy;
        bootstrap.setup(new Nodes());
        calculation.addObserver(forwarder);
    }

    /** Solves the curve again even if nothing has changed. */
    public void recalculate() {
        calculation.recalculate();
    }

    @Override
    public void update() {
        super.update();
        calculation.update();
    }

    @Override
    public Date baseDate() {
        calculation.run();
        return super.baseDate();
    }

    @Override
    public Date maxDate() {
        calculation.run();
        return super.maxDate();
    }

    @Override
    public double[] times() {
        calculation.run();
        return super.times();
    }

    @Override
    public Date[] dates() {
        calculation.run();
        return super.dates();
    }

    @Override
    public double[] data() {
        calculation.run();
        return super.data();
    }

    @Override
    public List< Pair< Date, Double > > nodes() {
        calculation.run();
        return super.nodes();
    }

    /** C++ gets here through {@code maxDate()}, which every volatility checks. */
    @Override
    protected double volatilityImpl(final double t, final double strike) {
        calculation.run();
        return super.volatilityImpl(t, strike);
    }

    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            bootstrap.calculate();
        }

        private void run() {
            calculate();
        }
    }

    /** The curve for the bootstrap, with C++'s {@code YoYInflationVolatilityTraits}. */
    private final class Nodes implements BootstrapCurve< YoYOptionletHelper > {

        @Override
        public List< YoYOptionletHelper > instruments() {
            return instruments;
        }

        @Override
        public Interpolator interpolator() {
            return PiecewiseYoYOptionletVolatility.this.interpolator();
        }

        @Override
        public double accuracy() {
            return accuracy;
        }

        @Override
        public boolean isMoving() {
            return PiecewiseYoYOptionletVolatility.this.isMoving();
        }

        @Override
        public double timeFromReference(final Date date) {
            return PiecewiseYoYOptionletVolatility.this.timeFromReference(date);
        }

        @Override
        public void observe(final YoYOptionletHelper helper) {
            helper.addObserver(PiecewiseYoYOptionletVolatility.this);
        }

        @Override
        public void link(final YoYOptionletHelper helper) {
            helper.setTermStructure(PiecewiseYoYOptionletVolatility.this);
        }

        /** The last date of the curve follows from the times. */
        @Override
        public void setNodes(final Date[] dates, final double[] times, final double[] data, final Date maxDate) {
            dates_ = Dates.copy(dates);
            times_ = times;
            data_ = data;
        }

        @Override
        public void setInterpolation(final Interpolation interpolation) {
            interpolation_ = interpolation;
        }

        @Override
        public Date initialDate() {
            return baseDate();
        }

        @Override
        public double initialValue() {
            return baseLevel();
        }

        @Override
        public double guess(final int i, final double[] data, final double[] times, final boolean validData) {
            if ( validData ) {
                return data[i];
            }
            return i == 1 ? 0.005 : 0.002;
        }

        @Override
        public double minValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return CppMath.max(0.0, data[i - 1] - 0.02);
        }

        @Override
        public double maxValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return data[i - 1] + 0.02;
        }

        @Override
        public void updateGuess(final double[] data, final double value, final int i) {
            data[i] = value;
        }

        @Override
        public int maxIterations() {
            return 25;
        }
    }
}
