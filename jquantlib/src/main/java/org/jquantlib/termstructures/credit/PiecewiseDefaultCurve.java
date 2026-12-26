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
 Copyright (C) 2008, 2016 Jose Aparicio
 Copyright (C) 2008 Chris Kenyon
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2008 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.credit;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.credit.InterpolatedAffineHazardRateCurve;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorAffineModel;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.Bootstrap;
import org.jquantlib.termstructures.BootstrapCurve;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Piecewise default-probability term structure, bootstrapped on a number of credit instruments. Their pillar dates mark
 * the boundaries of the interpolated segments; each segment is chosen so that the instrument at its end is repriced.
 *
 * <p>C++ ({@code ql/termstructures/credit/piecewisedefaultcurve.hpp}) derives the class from the interpolated curve its
 * traits name. Here the {@link Flavor} names it and the class holds one, which has neither jumps nor observers.
 *
 * <p>With an affine model the curve is the deterministic hazard rate to add to the model so that the instruments are
 * repriced; the hazard rate of the curve is that part alone, the probabilities are those of the sum.
 *
 * @param <I> interpolator type (e.g. BackwardFlat, Linear, LogLinear).
 */
@SuppressWarnings("deprecation")
public class PiecewiseDefaultCurve< I extends Interpolator > extends DefaultProbabilityTermStructure {

    private static final double ACCURACY = 1.0e-12;

    private final Flavor flavor;
    private final Interpolator interpolator;
    private final List< DefaultProbabilityHelper > instruments;
    private final ProbabilityTraits.Traits traits;
    private final DefaultProbabilityTermStructure baseCurve;
    private final Bootstrap< ? > bootstrap;
    private final Calculation calculation = new Calculation();
    /** Observers are held weakly, so this one needs a field. */
    private final Observer forwarder = this::notifyObservers;

    private Date[] dates;
    private double[] times;
    private double[] data;
    private Date maxDate;

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter) {
        this(flavor, classI, referenceDate, instruments, dayCounter, new IterativeBootstrap());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final Bootstrap< ? > bootstrap) {
        this(flavor, classI, referenceDate, instruments, dayCounter, constructInterpolator(classI), bootstrap);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final Interpolator interpolator, final Bootstrap< ? > bootstrap) {
        this(flavor, classI, referenceDate, instruments, dayCounter, List.of(), List.of(), interpolator, bootstrap);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        this(flavor, classI, referenceDate, instruments, dayCounter, jumps, jumpDates, constructInterpolator(classI),
                new IterativeBootstrap());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates, final Interpolator interpolator,
            final Bootstrap< ? > bootstrap) {
        super(referenceDate, new Calendar(), dayCounter, jumps, jumpDates);
        this.flavor = flavor;
        this.interpolator = interpolator;
        this.instruments = new ArrayList<>(instruments);
        this.traits = flavor.traits();
        this.bootstrap = bootstrap.copy();
        this.baseCurve = constructBaseCurve(classI);
        setup();
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, new IterativeBootstrap());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final Bootstrap< ? > bootstrap) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, constructInterpolator(classI), bootstrap);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final Interpolator interpolator, final Bootstrap< ? > bootstrap) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, List.of(), List.of(), interpolator,
                bootstrap);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, jumps, jumpDates,
                constructInterpolator(classI), new IterativeBootstrap());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final List< Handle< Quote > > jumps, final List< Date > jumpDates,
            final Interpolator interpolator, final Bootstrap< ? > bootstrap) {
        super(settlementDays, calendar, dayCounter, jumps, jumpDates);
        this.flavor = flavor;
        this.interpolator = interpolator;
        this.instruments = new ArrayList<>(instruments);
        this.traits = flavor.traits();
        this.bootstrap = bootstrap.copy();
        this.baseCurve = constructBaseCurve(classI);
        setup();
    }

    public PiecewiseDefaultCurve(final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final OneFactorAffineModel model) {
        this(classI, referenceDate, instruments, dayCounter, model, constructInterpolator(classI));
    }

    public PiecewiseDefaultCurve(final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final OneFactorAffineModel model, final Interpolator interpolator) {
        this(classI, referenceDate, instruments, dayCounter, model, interpolator, new IterativeBootstrap());
    }

    /** A deterministic hazard rate on top of an affine model, piecewisedefaultcurve.hpp:155-171. */
    public PiecewiseDefaultCurve(final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final OneFactorAffineModel model, final Interpolator interpolator, final Bootstrap< ? > bootstrap) {
        super(referenceDate, new Calendar(), dayCounter);
        this.flavor = Flavor.AFFINE_HAZARD_RATE;
        this.interpolator = interpolator;
        this.instruments = new ArrayList<>(instruments);
        this.traits = flavor.traits();
        this.bootstrap = bootstrap.copy();
        this.baseCurve = new AffineCurve<>(classI, dayCounter(), model);
        setup();
    }

    private static Interpolator constructInterpolator(final Class< ? > klass) {
        try {
            return (Interpolator) klass.newInstance();
        } catch ( final Exception e ) {
            throw new LibraryException("cannot create Interpolator", e);
        }
    }

    private DefaultProbabilityTermStructure constructBaseCurve(final Class< I > classI) {
        return switch (flavor) {
            case HAZARD_RATE -> new InterpolatedHazardRateCurve<>(classI, dayCounter());
            case SURVIVAL_PROBABILITY -> new InterpolatedSurvivalProbabilityCurve<>(classI, dayCounter());
            case DEFAULT_DENSITY -> new InterpolatedDefaultDensityCurve<>(classI, dayCounter());
            case AFFINE_HAZARD_RATE -> throw new LibraryException("affine model needed");
        };
    }

    private void setup() {
        bootstrap.setup(new Nodes());
        calculation.addObserver(forwarder);
    }

    //
    // TermStructure and inspectors
    //

    @Override
    public Date maxDate() {
        calculation.run();
        return Dates.copy(maxDate);
    }

    /** Which quantity is interpolated. */
    public Flavor flavor() {
        return flavor;
    }

    public Interpolator interpolator() {
        return interpolator;
    }

    public Date[] dates() {
        calculation.run();
        return Dates.copy(dates);
    }

    public double[] times() {
        calculation.run();
        return times;
    }

    public double[] data() {
        calculation.run();
        return data;
    }

    public List< Pair< Date, Double > > nodes() {
        calculation.run();
        final List< Pair< Date, Double > > result = new ArrayList<>(dates.length);
        for ( int i = 0; i < dates.length; i++ ) {
            result.add(new Pair<>(dates[i].clone(), data[i]));
        }
        return result;
    }

    public double conditionalSurvivalProbability(final Date dFwd, final Date dTgt, final double yVal) {
        return conditionalSurvivalProbability(dFwd, dTgt, yVal, false);
    }

    public double conditionalSurvivalProbability(final Date dFwd, final Date dTgt, final double yVal,
            final boolean extrapolate) {
        return conditionalSurvivalProbability(timeFromReference(dFwd), timeFromReference(dTgt), yVal, extrapolate);
    }

    public double conditionalSurvivalProbability(final double tFwd, final double tgt, final double yVal) {
        return conditionalSurvivalProbability(tFwd, tgt, yVal, false);
    }

    /**
     * The probability to survive until a time, given survival until an earlier one and the value of the stochastic part
     * of the hazard rate then. Only a curve on top of an affine model has it.
     *
     * <p>The first call bootstraps the curve even with extrapolation enabled. In QuantLib v1.44.1 extrapolation can
     * bypass the calculation in maxTime(), leaving the hazard-rate integral to read the last time of an empty
     * vector for positive, distinct times (interpolatedaffinehazardratecurve.hpp:333). That has undefined behavior.
     */
    public double conditionalSurvivalProbability(final double tFwd, final double tgt, final double yVal,
            final boolean extrapolate) {
        if ( baseCurve instanceof final AffineCurve< ? > affine ) {
            calculation.run();
            checkRange(tFwd, extrapolate);
            checkRange(tgt, extrapolate);
            return affine.conditionalSurvivalProbability(tFwd, tgt, yVal, true);
        }
        throw new LibraryException("affine model needed");
    }

    @Override
    protected double survivalProbabilityImpl(final double t) {
        calculation.run();
        return baseCurve.survivalProbability(t, true);
    }

    @Override
    protected double defaultDensityImpl(final double t) {
        calculation.run();
        return baseCurve.defaultDensity(t, true);
    }

    @Override
    protected double hazardRateImpl(final double t) {
        calculation.run();
        return switch (flavor) {
            case HAZARD_RATE, AFFINE_HAZARD_RATE -> baseCurve.hazardRate(t, true);
            // they derive it from the survival probability with the jumps, which only this curve knows
            case SURVIVAL_PROBABILITY, DEFAULT_DENSITY -> super.hazardRateImpl(t);
        };
    }

    //
    // Observer and LazyObject
    //

    /** As in C++, the jumps keep their times when the reference date moves. */
    @Override
    public void update() {
        calculation.update();
        invalidateReferenceDate();
    }

    public boolean isCalculated() {
        return calculation.isCalculated();
    }

    public void recalculate() {
        calculation.recalculate();
    }

    public void freeze() {
        calculation.freeze();
    }

    public void unfreeze() {
        calculation.unfreeze();
    }

    public void alwaysForwardNotifications() {
        calculation.alwaysForwardNotifications();
    }

    public void forwardFirstNotificationOnly() {
        calculation.forwardFirstNotificationOnly();
    }

    /** C++ derives the curve from LazyObject too. */
    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            bootstrap.calculate();
        }

        void run() {
            calculate();
        }
    }

    private final class Nodes implements BootstrapCurve< DefaultProbabilityHelper > {

        @Override
        public List< DefaultProbabilityHelper > instruments() {
            return instruments;
        }

        @Override
        public Interpolator interpolator() {
            return interpolator;
        }

        @Override
        public double accuracy() {
            return ACCURACY;
        }

        @Override
        public boolean isMoving() {
            return PiecewiseDefaultCurve.this.isMoving();
        }

        @Override
        public double timeFromReference(final Date date) {
            return PiecewiseDefaultCurve.this.timeFromReference(date);
        }

        @Override
        public void observe(final DefaultProbabilityHelper helper) {
            PiecewiseDefaultCurve.this.registerWithObservables(helper);
        }

        @Override
        public void link(final DefaultProbabilityHelper helper) {
            helper.setTermStructure(PiecewiseDefaultCurve.this);
        }

        @Override
        public void setNodes(final Date[] newDates, final double[] newTimes, final double[] newData,
                final Date newMaxDate) {
            dates = Dates.copy(newDates);
            times = newTimes;
            data = newData;
            maxDate = Dates.copy(newMaxDate);
            switch (baseCurve) {
                case InterpolatedHazardRateCurve< ? > c -> {
                    c.setDates(newDates);
                    c.setTimes(newTimes);
                    c.setData(newData);
                }
                case InterpolatedSurvivalProbabilityCurve< ? > c -> {
                    c.setDates(newDates);
                    c.setTimes(newTimes);
                    c.setData(newData);
                }
                case InterpolatedDefaultDensityCurve< ? > c -> {
                    c.setDates(newDates);
                    c.setTimes(newTimes);
                    c.setData(newData);
                }
                case AffineCurve< ? > c -> c.setNodes(newDates, newTimes, newData);
                default -> throw new LibraryException("unknown curve");
            }
        }

        @Override
        public void setInterpolation(final Interpolation interpolation) {
            switch (baseCurve) {
                case InterpolatedHazardRateCurve< ? > c -> c.setInterpolation(interpolation);
                case InterpolatedSurvivalProbabilityCurve< ? > c -> c.setInterpolation(interpolation);
                case InterpolatedDefaultDensityCurve< ? > c -> c.setInterpolation(interpolation);
                case AffineCurve< ? > c -> c.setInterpolation(interpolation);
                default -> throw new LibraryException("unknown curve");
            }
        }

        @Override
        public Date initialDate() {
            return referenceDate();
        }

        @Override
        public double initialValue() {
            return traits.initialValue();
        }

        @Override
        public double guess(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.guess(i, PiecewiseDefaultCurve.this, validData);
        }

        @Override
        public double minValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.minValueAfter(i, data, validData, times);
        }

        @Override
        public double maxValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
            return traits.maxValueAfter(i, data, validData, times);
        }

        @Override
        public void updateGuess(final double[] data, final double value, final int i) {
            traits.updateGuess(data, value, i);
        }

        @Override
        public int maxIterations() {
            return traits.maxIterations();
        }
    }

    /** The affine curve is in another package, so its nodes are set from a derived class. */
    private static final class AffineCurve< I extends Interpolator > extends InterpolatedAffineHazardRateCurve< I > {

        AffineCurve(final Class< I > classI, final DayCounter dayCounter, final OneFactorAffineModel model) {
            super(classI, dayCounter, model);
        }

        void setNodes(final Date[] newDates, final double[] newTimes, final double[] newData) {
            dates = Dates.copy(newDates);
            times = newTimes;
            data = newData;
        }

        void setInterpolation(final Interpolation newInterpolation) {
            interpolation = newInterpolation;
        }
    }

    /** Which quantity is interpolated; the {@code Traits} of C++. The last one needs the constructor with a model. */
    public enum Flavor {
        HAZARD_RATE, SURVIVAL_PROBABILITY, DEFAULT_DENSITY, AFFINE_HAZARD_RATE;

        ProbabilityTraits.Traits traits() {
            return switch (this) {
                case HAZARD_RATE -> new ProbabilityTraits.HazardRate();
                case SURVIVAL_PROBABILITY -> new ProbabilityTraits.SurvivalProbability();
                case DEFAULT_DENSITY -> new ProbabilityTraits.DefaultDensity();
                case AFFINE_HAZARD_RATE -> new ProbabilityTraits.AffineHazardRate();
            };
        }
    }
}
