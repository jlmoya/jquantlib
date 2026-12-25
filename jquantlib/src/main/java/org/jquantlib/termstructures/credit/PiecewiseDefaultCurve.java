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

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.solvers1D.FiniteDifferenceNewtonSafe;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Piecewise default-probability term structure, bootstrapped on a number of credit instruments. Their pillar dates mark
 * the boundaries of the interpolated segments; each segment is chosen so that the instrument at its end is repriced.
 *
 * <p>C++ ({@code ql/termstructures/credit/piecewisedefaultcurve.hpp}) derives the class from the interpolated curve its
 * traits name. Here the {@link Flavor} names it and the class holds one, which has neither jumps nor observers.
 *
 * <p>Not ported: the constructor of C++ for a deterministic hazard rate on top of an affine model.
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
    private final Config config;
    private final DefaultProbabilityTermStructure baseCurve;
    private final Bootstrap bootstrap = new Bootstrap();
    /** Observers are held weakly, so this one needs a field. */
    private final Observer forwarder = this::notifyObservers;

    // the state of the bootstrap
    private Date[] dates;
    private double[] times;
    private double[] data;
    private Date maxDate;
    private boolean initialized;
    private boolean validCurve;
    private boolean loopRequired;
    private int firstAliveHelper;
    private int alive;

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter) {
        this(flavor, classI, referenceDate, instruments, dayCounter, new Config());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final Config config) {
        this(flavor, classI, referenceDate, instruments, dayCounter, constructInterpolator(classI), config);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final Interpolator interpolator, final Config config) {
        this(flavor, classI, referenceDate, instruments, dayCounter, List.of(), List.of(), interpolator, config);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        this(flavor, classI, referenceDate, instruments, dayCounter, jumps, jumpDates, constructInterpolator(classI),
                new Config());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final Date referenceDate,
            final List< ? extends DefaultProbabilityHelper > instruments, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates, final Interpolator interpolator,
            final Config config) {
        super(referenceDate, new NullCalendar(), dayCounter, jumps, jumpDates);
        this.flavor = flavor;
        this.interpolator = interpolator;
        this.instruments = new ArrayList<>(instruments);
        this.traits = flavor.traits();
        this.config = config;
        this.baseCurve = constructBaseCurve(classI);
        setup();
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, new Config());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final Config config) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, constructInterpolator(classI), config);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final Interpolator interpolator, final Config config) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, List.of(), List.of(), interpolator,
                config);
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        this(flavor, classI, settlementDays, calendar, instruments, dayCounter, jumps, jumpDates,
                constructInterpolator(classI), new Config());
    }

    public PiecewiseDefaultCurve(final Flavor flavor, final Class< I > classI, final int settlementDays,
            final Calendar calendar, final List< ? extends DefaultProbabilityHelper > instruments,
            final DayCounter dayCounter, final List< Handle< Quote > > jumps, final List< Date > jumpDates,
            final Interpolator interpolator, final Config config) {
        super(settlementDays, calendar, dayCounter, jumps, jumpDates);
        this.flavor = flavor;
        this.interpolator = interpolator;
        this.instruments = new ArrayList<>(instruments);
        this.traits = flavor.traits();
        this.config = config;
        this.baseCurve = constructBaseCurve(classI);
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
        };
    }

    private void setup() {
        QL.require(!instruments.isEmpty(), "no bootstrap helpers given");
        for ( final DefaultProbabilityHelper helper : instruments ) {
            helper.addObserver(this);
        }
        bootstrap.addObserver(forwarder);
    }

    //
    // TermStructure and inspectors
    //

    @Override
    public Date maxDate() {
        bootstrap.run();
        return maxDate;
    }

    /** Which quantity is interpolated. */
    public Flavor flavor() {
        return flavor;
    }

    public Interpolator interpolator() {
        return interpolator;
    }

    public Date[] dates() {
        bootstrap.run();
        return dates;
    }

    public double[] times() {
        bootstrap.run();
        return times;
    }

    public double[] data() {
        bootstrap.run();
        return data;
    }

    public List< Pair< Date, Double > > nodes() {
        bootstrap.run();
        final List< Pair< Date, Double > > result = new ArrayList<>(dates.length);
        for ( int i = 0; i < dates.length; i++ ) {
            result.add(new Pair<>(dates[i], data[i]));
        }
        return result;
    }

    @Override
    protected double survivalProbabilityImpl(final double t) {
        bootstrap.run();
        return baseCurve.survivalProbability(t, true);
    }

    @Override
    protected double defaultDensityImpl(final double t) {
        bootstrap.run();
        return baseCurve.defaultDensity(t, true);
    }

    @Override
    protected double hazardRateImpl(final double t) {
        bootstrap.run();
        // the others derive it from the survival probability with the jumps, which only this curve knows
        return flavor == Flavor.HAZARD_RATE ? baseCurve.hazardRate(t, true) : super.hazardRateImpl(t);
    }

    //
    // Observer and LazyObject
    //

    /** As in C++, the jumps keep their times when the reference date moves. */
    @Override
    public void update() {
        bootstrap.update();
        invalidateReferenceDate();
    }

    public boolean isCalculated() {
        return bootstrap.isCalculated();
    }

    public void recalculate() {
        bootstrap.recalculate();
    }

    public void freeze() {
        bootstrap.freeze();
    }

    public void unfreeze() {
        bootstrap.unfreeze();
    }

    public void alwaysForwardNotifications() {
        bootstrap.alwaysForwardNotifications();
    }

    public void forwardFirstNotificationOnly() {
        bootstrap.forwardFirstNotificationOnly();
    }

    /** C++ derives the curve from LazyObject too. */
    private final class Bootstrap extends LazyObject {

        @Override
        protected void performCalculations() {
            calculateNodes();
        }

        void run() {
            calculate();
        }
    }

    //
    // the bootstrap, as in ql/termstructures/iterativebootstrap.hpp
    //

    private void initialize() {
        instruments.sort(Comparator.comparing(DefaultProbabilityHelper::pillarDate));
        final int n = instruments.size();
        // skip expired helpers
        final Date firstDate = referenceDate();
        QL.require(instruments.get(n - 1).pillarDate().gt(firstDate), "all instruments expired");
        firstAliveHelper = 0;
        while ( instruments.get(firstAliveHelper).pillarDate().le(firstDate) ) {
            ++firstAliveHelper;
        }
        alive = n - firstAliveHelper;
        final int required = interpolator.requiredPoints();
        QL.require(alive + 1 >= required,
                "not enough alive instruments: " + alive + " provided, " + (required - 1) + " required");

        dates = new Date[alive + 1];
        times = new double[alive + 1];
        dates[0] = firstDate;
        times[0] = timeFromReference(firstDate);
        loopRequired |= interpolator.global();
        Date latest = firstDate;
        for ( int i = 1, j = firstAliveHelper; j < n; ++i, ++j ) {
            final DefaultProbabilityHelper helper = instruments.get(j);
            dates[i] = helper.pillarDate();
            times[i] = timeFromReference(dates[i]);
            QL.require(!dates[i - 1].eq(dates[i]), "more than one instrument with pillar " + dates[i]);

            // pillar-sorted helpers must also be sorted by latestRelevantDate
            final Date latestRelevantDate = helper.latestRelevantDate();
            QL.require(latestRelevantDate.gt(latest),
                    ordinal(j + 1) + " instrument (pillar: " + dates[i] + ") has latestRelevantDate ("
                            + latestRelevantDate + ") before or equal to previous instrument's latestRelevantDate ("
                            + latest + ")");
            latest = Date.max(dates[i], latestRelevantDate);

            // a pillar before the last relevant date needs the loop even if the interpolator is local
            if ( dates[i].lt(latestRelevantDate) ) {
                loopRequired = true;
            }
        }
        maxDate = latest;

        // set initial guess only if the current curve cannot be used as guess
        if ( !validCurve || data.length != alive + 1 ) {
            data = new double[alive + 1];
            Arrays.fill(data, traits.initialValue());
            validCurve = false;
        }
        initialized = true;
    }

    private void calculateNodes() {
        // helpers might be date relative and change with the evaluation date
        if ( !initialized || isMoving() ) {
            initialize();
        }
        for ( int j = firstAliveHelper; j < instruments.size(); ++j ) {
            final DefaultProbabilityHelper helper = instruments.get(j);
            QL.require(helper.quoteIsValid(), ordinal(j + 1) + " instrument (maturity: " + helper.maturityDate()
                    + ", pillar: " + helper.pillarDate() + ") has an invalid quote");
            helper.setTermStructure(this);
        }

        final double accuracy = Double.isNaN(config.accuracy) ? ACCURACY : config.accuracy;
        final Brent firstSolver = new Brent();
        final FiniteDifferenceNewtonSafe solver = new FiniteDifferenceNewtonSafe();
        firstSolver.setMaxEvaluations(config.maxEvaluations);
        solver.setMaxEvaluations(config.maxEvaluations);

        // there might be a valid curve state to use as guess
        boolean validData = validCurve;
        if ( validData ) {
            interpolate(interpolator, alive + 1);
        }

        for ( int iteration = 0; ; ++iteration ) {
            final double[] previousData = data.clone();

            for ( int i = 1; i <= alive; ++i ) {
                final DefaultProbabilityHelper helper = instruments.get(firstAliveHelper + i - 1);
                double min = Double.isNaN(config.minValue) ? traits.minValueAfter(i, data, validData, times)
                        : config.minValue;
                double max = Double.isNaN(config.maxValue) ? traits.maxValueAfter(i, data, validData, times)
                        : config.maxValue;

                for ( int attempt = 1; ; ++attempt ) {
                    double guess = traits.guess(i, this, validData);
                    if ( guess >= max ) {
                        guess = max - (max - min) / 5.0;
                    } else if ( guess <= min ) {
                        guess = min + (max - min) / 5.0;
                    }

                    // extend the interpolation a point at a time, including the pillar to be bootstrapped
                    final int pillar = i;
                    final int points = validData ? alive + 1 : i + 1;
                    final Interpolator used = validData ? interpolator : usable(points);
                    final Ops.DoubleOp error = x -> {
                        traits.updateGuess(data, x, pillar);
                        interpolate(used, points);
                        return helper.quoteError();
                    };
                    try {
                        if ( validData ) {
                            solver.solve(error, accuracy, guess, min, max);
                        } else {
                            firstSolver.solve(error, accuracy, guess, min, max);
                        }
                        break;
                    } catch ( final RuntimeException e ) {
                        if ( validCurve ) {
                            // the previous curve state might have been a bad guess, so we retry without using it
                            validCurve = false;
                            initialized = false;
                            calculateNodes();
                            return;
                        }
                        if ( attempt < config.maxAttempts ) {
                            // a negative min is enlarged, a positive one is shrunk towards 0; the opposite for the max
                            min = min < 0.0 ? min * config.minFactor : min / config.minFactor;
                            max = max > 0.0 ? max * config.maxFactor : max / config.maxFactor;
                            continue;
                        }
                        if ( !config.dontThrow ) {
                            throw new LibraryException(ordinal(iteration + 1) + " iteration: failed at " + ordinal(i)
                                    + " alive instrument, pillar " + helper.pillarDate() + ", maturity "
                                    + helper.maturityDate() + ", reference date " + dates[0] + ": " + e.getMessage(),
                                    e);
                        }
                        data[i] = dontThrowFallback(error, min, max, config.dontThrowSteps);
                        interpolate(used, points);
                        break;
                    }
                }
            }

            if ( !loopRequired ) {
                break;
            }
            double change = 0.0;
            if ( validData ) {
                for ( int i = 1; i <= alive; ++i ) {
                    change = Math.max(change, Math.abs(data[i] - previousData[i]));
                }
                if ( change <= accuracy ) {
                    break;
                }
            }
            if ( iteration == traits.maxIterations() - 1 ) {
                if ( config.dontThrow ) {
                    break;
                }
                throw new LibraryException("convergence not reached after " + iteration
                        + " iterations; last improvement " + change + ", required accuracy " + accuracy);
            }
            validData = true;
        }
        validCurve = true;
    }

    /** Linear replaces a global interpolation as long as that has too few points. */
    private Interpolator usable(final int points) {
        try {
            interpolate(interpolator, points);
            return interpolator;
        } catch ( final RuntimeException e ) {
            if ( !interpolator.global() ) {
                throw e;
            }
            return new Linear();
        }
    }

    /** Gives the base curve the present nodes and an interpolation of the first ones. */
    private void interpolate(final Interpolator interpolator, final int points) {
        final Interpolation interpolation = interpolator.interpolate(new Array(Arrays.copyOf(times, points)),
                new Array(Arrays.copyOf(data, points)));
        interpolation.update();
        switch (baseCurve) {
            case InterpolatedHazardRateCurve< ? > c -> {
                c.setDates(dates);
                c.setTimes(times);
                c.setData(data);
                c.setInterpolation(interpolation);
            }
            case InterpolatedSurvivalProbabilityCurve< ? > c -> {
                c.setDates(dates);
                c.setTimes(times);
                c.setData(data);
                c.setInterpolation(interpolation);
            }
            case InterpolatedDefaultDensityCurve< ? > c -> {
                c.setDates(dates);
                c.setTimes(times);
                c.setData(data);
                c.setInterpolation(interpolation);
            }
            default -> throw new LibraryException("unknown curve");
        }
    }

    /** The value between the bounds, taken in the given number of steps, with the smallest error. */
    private static double dontThrowFallback(final Ops.DoubleOp error, double xMin, final double xMax, final int steps) {
        QL.require(xMin < xMax, "Expected xMin to be less than xMax");
        double result = xMin;
        double minError = Math.abs(error.op(xMin));
        final double stepSize = (xMax - xMin) / steps;
        for ( int i = 0; i < steps; ++i ) {
            xMin += stepSize;
            final double absError = Math.abs(error.op(xMin));
            if ( absError < minError ) {
                result = xMin;
                minError = absError;
            }
        }
        return result;
    }

    /** Which quantity is interpolated; the {@code Traits} of C++. */
    public enum Flavor {
        HAZARD_RATE, SURVIVAL_PROBABILITY, DEFAULT_DENSITY;

        ProbabilityTraits.Traits traits() {
            return switch (this) {
                case HAZARD_RATE -> new ProbabilityTraits.HazardRate();
                case SURVIVAL_PROBABILITY -> new ProbabilityTraits.SurvivalProbability();
                case DEFAULT_DENSITY -> new ProbabilityTraits.DefaultDensity();
            };
        }
    }

    /** The arguments of {@code IterativeBootstrap} in C++; {@link Double#NaN} is its {@code Null<Real>()}. */
    public static final class Config {
        public final double accuracy;
        public final double minValue;
        public final double maxValue;
        public final int maxAttempts;
        public final double maxFactor;
        public final double minFactor;
        public final boolean dontThrow;
        public final int dontThrowSteps;
        public final int maxEvaluations;

        public Config() {
            this(Double.NaN);
        }

        public Config(final double accuracy) {
            this(accuracy, Double.NaN, Double.NaN, 1, 2.0, 2.0, false, 10, 100);
        }

        /**
         * @param accuracy       of the solver and of the loop over all pillars, by default that of the curve
         * @param minValue       replaces the first minimum of the traits
         * @param maxValue       replaces the first maximum of the traits
         * @param maxAttempts    at each pillar; the bounds are widened after each
         * @param maxFactor      by which the maximum is widened
         * @param minFactor      by which the minimum is widened
         * @param dontThrow      whether a pillar without a solution takes the value with the smallest error
         * @param dontThrowSteps in which that value is looked for
         * @param maxEvaluations of the solver
         */
        public Config(final double accuracy, final double minValue, final double maxValue, final int maxAttempts,
                final double maxFactor, final double minFactor, final boolean dontThrow, final int dontThrowSteps,
                final int maxEvaluations) {
            QL.require(maxFactor >= 1.0, "Expected that maxFactor would be at least 1.0 but got " + maxFactor);
            QL.require(minFactor >= 1.0, "Expected that minFactor would be at least 1.0 but got " + minFactor);
            this.accuracy = accuracy;
            this.minValue = minValue;
            this.maxValue = maxValue;
            this.maxAttempts = maxAttempts;
            this.maxFactor = maxFactor;
            this.minFactor = minFactor;
            this.dontThrow = dontThrow;
            this.dontThrowSteps = dontThrowSteps;
            this.maxEvaluations = maxEvaluations;
        }
    }
}
