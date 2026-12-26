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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2007, 2008 StatPro Italia srl
*/

package org.jquantlib.pricingengines.asian;

import org.jquantlib.QL;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.TimeGrid;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for Monte Carlo discrete-averaging Asian engines.
 *
 * <p>Java port of {@code QuantLib v1.42.1
 * ql/pricingengines/asian/mcdiscreteasianenginebase.hpp} {@code MCDiscreteAveragingAsianEngineBase} (Phase
 * 5e.5b-CFC-d-114).
 *
 * @param <PathType> {@code Path} for single-variate MC, {@code MultiPath} for multi-variate (Heston) MC.
 * @author JQuantLib
 */
public abstract class MCDiscreteAveragingAsianEngineBase< PathType > extends DiscreteAveragingAsianOption.EngineImpl {

    protected final StochasticProcess process_;
    protected final int requiredSamples_;
    protected final int maxSamples_;
    protected final int timeSteps_;
    protected final int timeStepsPerYear_;
    protected final double requiredTolerance_;
    protected final boolean brownianBridge_;
    protected final boolean antitheticVariate_;
    protected final boolean controlVariate_;
    protected final long seed_;
    protected final boolean includeExerciseDate_;
    protected final boolean lowDiscrepancy_;

    protected McSimulation< PathType > simulation_;

    protected MCDiscreteAveragingAsianEngineBase(final StochasticProcess process, final boolean brownianBridge,
            final boolean antitheticVariate, final boolean controlVariate, final int requiredSamples,
            final double requiredTolerance, final int maxSamples, final long seed, final int timeSteps,
            final int timeStepsPerYear, final boolean includeExerciseDate, final boolean lowDiscrepancy) {
        super();
        QL.require(process != null, "null stochastic process");
        this.process_ = process;
        this.brownianBridge_ = brownianBridge;
        this.antitheticVariate_ = antitheticVariate;
        this.controlVariate_ = controlVariate;
        this.requiredSamples_ = requiredSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.maxSamples_ = maxSamples;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.seed_ = seed;
        this.includeExerciseDate_ = includeExerciseDate;
        this.lowDiscrepancy_ = lowDiscrepancy;
        this.process_.addObserver(this);
    }

    /** Mirrors C++ {@code MCDiscreteAveragingAsianEngineBase::timeGrid()}. */
    protected TimeGrid timeGrid() {
        final DiscreteAveragingAsianOption.ArgumentsImpl a = (DiscreteAveragingAsianOption.ArgumentsImpl) arguments_;
        final List< Double > fixingTimes = new ArrayList<>();
        for ( int i = 0; i < a.fixingDates.size(); i++ ) {
            final double t = process_.time(a.fixingDates.get(i));
            if ( t >= 0 ) {
                fixingTimes.add(Double.valueOf(t));
            }
        }
        if ( fixingTimes.isEmpty() || (fixingTimes.size() == 1 && fixingTimes.get(0) == 0.0) ) {
            throw new PastFixingsOnly();
        }

        final Date lastExerciseDate = a.exercise.lastDate();
        final double t = process_.time(lastExerciseDate);

        if ( includeExerciseDate_ && t > fixingTimes.get(fixingTimes.size() - 1) ) {
            fixingTimes.add(Double.valueOf(t));
        }

        if ( timeSteps_ != McSimulation.NULL_SAMPLES ) {
            return new TimeGrid(fixingTimes, timeSteps_);
        } else if ( timeStepsPerYear_ != McSimulation.NULL_SAMPLES ) {
            return new TimeGrid(fixingTimes, (int) (timeStepsPerYear_ * t));
        }
        // the fixing times only: the path pricers count on it
        return new TimeGrid(fixingTimes);
    }

    /**
     * The random sequence for the grid, C++'s {@code RNG::make_sequence_generator}: a Sobol sequence or pseudo-random
     * numbers.
     */
    protected RandomSequenceGeneratorIntf sequenceGenerator(final TimeGrid grid) {
        final int dimensions = process_.factors() * (grid.size() - 1);
        return lowDiscrepancy_ ? LowDiscrepancy.makeSequenceGenerator(dimensions, seed_)
                : PseudoRandom.makeSequenceGenerator(dimensions, seed_);
    }

    /** The payoff of the option; all these engines require a plain vanilla payoff and a European exercise. */
    protected PlainVanillaPayoff plainVanillaPayoff() {
        final DiscreteAveragingAsianOption.ArgumentsImpl a = (DiscreteAveragingAsianOption.ArgumentsImpl) arguments_;
        QL.require(a.payoff instanceof PlainVanillaPayoff, "non-plain payoff given");
        QL.require(a.exercise instanceof EuropeanExercise, "wrong exercise given");
        return (PlainVanillaPayoff) a.payoff;
    }

    protected abstract org.jquantlib.methods.montecarlo.PathPricer< PathType > pathPricer();

    protected abstract org.jquantlib.methods.montecarlo.MonteCarloModel.PathGeneratorAdapter< PathType > pathGenerator();

    protected org.jquantlib.methods.montecarlo.PathPricer< PathType > controlPathPricer() {
        return null;
    }

    protected PricingEngine controlPricingEngine() {
        return null;
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final DiscreteAveragingAsianOption.ResultsImpl r = (DiscreteAveragingAsianOption.ResultsImpl) results_;

        this.simulation_ = new McSimulation< PathType >(antitheticVariate_, controlVariate_) {
            @Override
            protected org.jquantlib.methods.montecarlo.PathPricer< PathType > pathPricer() {
                return MCDiscreteAveragingAsianEngineBase.this.pathPricer();
            }

            @Override
            protected org.jquantlib.methods.montecarlo.MonteCarloModel.PathGeneratorAdapter< PathType > pathGenerator() {
                return MCDiscreteAveragingAsianEngineBase.this.pathGenerator();
            }

            @Override
            protected TimeGrid timeGrid() {
                return MCDiscreteAveragingAsianEngineBase.this.timeGrid();
            }

            @Override
            protected org.jquantlib.methods.montecarlo.PathPricer< PathType > controlPathPricer() {
                return MCDiscreteAveragingAsianEngineBase.this.controlPathPricer();
            }

            @Override
            protected double controlVariateValue() {
                final PricingEngine controlPE = MCDiscreteAveragingAsianEngineBase.this.controlPricingEngine();
                if ( controlPE == null ) {
                    return Constants.NULL_REAL;
                }
                final DiscreteAveragingAsianOption.ArgumentsImpl controlArgs = (DiscreteAveragingAsianOption.ArgumentsImpl) controlPE.getArguments();
                final DiscreteAveragingAsianOption.ArgumentsImpl srcArgs = (DiscreteAveragingAsianOption.ArgumentsImpl) MCDiscreteAveragingAsianEngineBase.this.arguments_;
                controlArgs.payoff = srcArgs.payoff;
                controlArgs.exercise = srcArgs.exercise;
                controlArgs.averageType = srcArgs.averageType;
                controlArgs.runningAccumulator = srcArgs.runningAccumulator;
                controlArgs.pastFixings = srcArgs.pastFixings;
                controlArgs.fixingDates = Dates.copy(srcArgs.fixingDates);
                controlPE.calculate();
                final DiscreteAveragingAsianOption.ResultsImpl controlRes = (DiscreteAveragingAsianOption.ResultsImpl) controlPE.getResults();
                return controlRes.value;
            }
        };
        this.simulation_.calculate(requiredTolerance_, requiredSamples_, maxSamples_);
        r.value = this.simulation_.sampleAccumulator().mean();
        if ( controlVariate_ ) {
            r.value = CppMath.max(0.0, r.value);
        }
        if ( !lowDiscrepancy_ ) {
            r.errorEstimate = this.simulation_.errorEstimate();
        }
        r.additionalResults().put("TimeGrid", timeGrid());
    }
}
