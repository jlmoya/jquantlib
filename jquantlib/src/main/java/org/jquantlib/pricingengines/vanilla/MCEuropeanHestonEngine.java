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
 Copyright (C) 2005 Klaus Spanderen
 Copyright (C) 2007 StatPro Italia srl
*/
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.methods.montecarlo.*;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;

/**
 * Monte Carlo engine for European options in the Heston model, driven by pseudo-random numbers.
 *
 * <p>C++ takes the random numbers and the process as template arguments. Here
 * {@link MCEuropeanHestonEngineLowDiscrepancy} is the engine with low-discrepancy numbers, and a constructor each accepts
 * a {@link HestonProcess} and a {@link HestonStochasticLocalVolProcess}.
 *
 * @see MakeMCEuropeanHestonEngine
 */
public class MCEuropeanHestonEngine extends OneAssetOption.EngineImpl {

    protected final StochasticProcess process_;
    protected final int timeSteps_;
    protected final int timeStepsPerYear_;
    protected final int requiredSamples_;
    protected final int maxSamples_;
    protected final double requiredTolerance_;
    protected final boolean antitheticVariate_;
    protected final long seed_;

    protected McSimulation< MultiPath > simulation_;

    /**
     * Pass {@link McSimulation#NULL_SAMPLES} or {@link McSimulation#NULL_TOLERANCE} for what is not specified.
     */
    public MCEuropeanHestonEngine(final HestonProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed) {
        this((StochasticProcess) process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed);
    }

    public MCEuropeanHestonEngine(final HestonStochasticLocalVolProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean antitheticVariate, final int requiredSamples,
            final double requiredTolerance, final int maxSamples, final long seed) {
        this((StochasticProcess) process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples,
                requiredTolerance, maxSamples, seed);
    }

    MCEuropeanHestonEngine(final StochasticProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean antitheticVariate, final int requiredSamples, final double requiredTolerance,
            final int maxSamples, final long seed) {
        super();
        QL.require(process != null, "null Heston-like process");
        QL.require(process instanceof HestonProcess || process instanceof HestonStochasticLocalVolProcess,
                "process must be a HestonProcess (or subclass) or a " + "HestonStochasticLocalVolProcess");
        QL.require(timeSteps != McSimulation.NULL_SAMPLES || timeStepsPerYear != McSimulation.NULL_SAMPLES,
                "no time steps provided");
        QL.require(timeSteps == McSimulation.NULL_SAMPLES || timeStepsPerYear == McSimulation.NULL_SAMPLES,
                "both time steps and time steps per year were provided");
        QL.require(timeSteps != 0, "timeSteps must be positive, " + timeSteps + " not allowed");
        QL.require(timeStepsPerYear != 0, "timeStepsPerYear must be positive, " + timeStepsPerYear + " not allowed");

        this.process_ = process;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.antitheticVariate_ = antitheticVariate;
        this.requiredSamples_ = requiredSamples;
        this.maxSamples_ = maxSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.seed_ = seed;
        this.process_.addObserver(this);
    }

    protected Handle< YieldTermStructure > riskFreeRate() {
        if (process_ instanceof HestonProcess hp) {
            return hp.riskFreeRate();
        }
        if (process_ instanceof HestonStochasticLocalVolProcess hslvp) {
            return hslvp.riskFreeRate();
        }
        throw new LibraryException("unsupported process type: " + process_.getClass().getName());
    }

    protected TimeGrid timeGrid() {
        final OneAssetOption.ArgumentsImpl a = (OneAssetOption.ArgumentsImpl) arguments_;
        final Date lastExerciseDate = a.exercise.lastDate();
        final double t = process_.time(lastExerciseDate);
        if ( timeSteps_ != McSimulation.NULL_SAMPLES ) {
            return new TimeGrid(t, timeSteps_);
        } else if ( timeStepsPerYear_ != McSimulation.NULL_SAMPLES ) {
            final int steps = (int) (timeStepsPerYear_ * t);
            return new TimeGrid(t, Math.max(steps, 1));
        } else {
            throw new LibraryException("time steps not specified");
        }
    }

    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator() {
        final TimeGrid grid = timeGrid();
        final int dimensions = process_.factors() * (grid.size() - 1);
        final RandomSequenceGenerator< MersenneTwisterUniformRng > uniformRsg = new RandomSequenceGenerator< MersenneTwisterUniformRng >(
                MersenneTwisterUniformRng.class, dimensions, seed_);
        final InverseCumulativeRsg< RandomSequenceGenerator< MersenneTwisterUniformRng >, InverseCumulativeNormal > gsg = new InverseCumulativeRsg< RandomSequenceGenerator< MersenneTwisterUniformRng >, InverseCumulativeNormal >(
                uniformRsg, new InverseCumulativeNormal());
        final MultiPathGenerator< InverseCumulativeRsg< RandomSequenceGenerator< MersenneTwisterUniformRng >, InverseCumulativeNormal > > gen = new MultiPathGenerator< InverseCumulativeRsg< RandomSequenceGenerator< MersenneTwisterUniformRng >, InverseCumulativeNormal > >(
                process_, grid, gsg, /* brownianBridge */ false);
        return new MonteCarloModel.MultiPathGeneratorAdapterImpl(gen);
    }

    protected PathPricer< MultiPath > pathPricer() {
        final OneAssetOption.ArgumentsImpl a = (OneAssetOption.ArgumentsImpl) arguments_;
        final PlainVanillaPayoff payoff;
        try {
            payoff = (PlainVanillaPayoff) a.payoff;
        } catch ( final ClassCastException e ) {
            throw new LibraryException("non-plain payoff given");
        }
        QL.require(payoff != null, "non-plain payoff given");

        final double discount = riskFreeRate().currentLink().discount(timeGrid().back());
        return new EuropeanHestonPathPricer(payoff.optionType(), payoff.strike(), discount);
    }

    /** Whether the random numbers allow an estimate of the error. */
    protected boolean allowsErrorEstimate() {
        return true;
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;

        this.simulation_ = new McSimulation< MultiPath >(antitheticVariate_, /* controlVariate */ false) {
            @Override
            protected PathPricer< MultiPath > pathPricer() {
                return MCEuropeanHestonEngine.this.pathPricer();
            }

            @Override
            protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator() {
                return MCEuropeanHestonEngine.this.pathGenerator();
            }

            @Override
            protected TimeGrid timeGrid() {
                return MCEuropeanHestonEngine.this.timeGrid();
            }
        };
        this.simulation_.calculate(requiredTolerance_, requiredSamples_, maxSamples_);
        r.value = this.simulation_.sampleAccumulator().mean();
        if ( allowsErrorEstimate() ) {
            r.errorEstimate = this.simulation_.errorEstimate();
        }
    }
}
