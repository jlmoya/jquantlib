/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2020 Jack Gillett
*/

package org.jquantlib.pricingengines.forward;

import org.jquantlib.QL;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.time.TimeGrid;

import java.util.List;

/**
 * Base class of the Monte Carlo engines for forward-starting vanilla options, C++'s
 * {@code MCForwardVanillaEngine<MC,RNG,S>}.
 *
 * <p>C++ also inherits from the simulation; here the engine owns one.
 *
 * @param <PathType> {@code Path} for a process with one factor, {@code MultiPath} for more
 */
public abstract class MCForwardVanillaEngine< PathType > extends ForwardVanillaOption.EngineImpl {

    protected final StochasticProcess process_;
    protected final int timeSteps_;
    protected final int timeStepsPerYear_;
    protected final boolean brownianBridge_;
    protected final boolean antitheticVariate_;
    protected final boolean controlVariate_;
    protected final int requiredSamples_;
    protected final int maxSamples_;
    protected final double requiredTolerance_;
    protected final long seed_;
    protected final boolean lowDiscrepancy_;

    /** Made by {@link #calculate()}. */
    protected McSimulation< PathType > simulation_;

    /**
     * Pass {@link McSimulation#NULL_SAMPLES} or {@link McSimulation#NULL_TOLERANCE} for the numbers that are not given.
     *
     * @param lowDiscrepancy whether to draw from a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of
     * pseudo-random numbers
     */
    protected MCForwardVanillaEngine(final StochasticProcess process, final int timeSteps, final int timeStepsPerYear,
            final boolean brownianBridge, final boolean antitheticVariate, final int requiredSamples,
            final double requiredTolerance, final int maxSamples, final long seed, final boolean controlVariate,
            final boolean lowDiscrepancy) {
        super();
        QL.require(process != null, "null process");
        QL.require(timeSteps != McSimulation.NULL_SAMPLES || timeStepsPerYear != McSimulation.NULL_SAMPLES,
                "no time steps provided");
        QL.require(timeSteps == McSimulation.NULL_SAMPLES || timeStepsPerYear == McSimulation.NULL_SAMPLES,
                "both time steps and time steps per year were provided");
        QL.require(timeSteps != 0, "timeSteps must be positive, " + timeSteps + " not allowed");
        QL.require(timeStepsPerYear != 0, "timeStepsPerYear must be positive, " + timeStepsPerYear + " not allowed");
        this.process_ = process;
        this.timeSteps_ = timeSteps;
        this.timeStepsPerYear_ = timeStepsPerYear;
        this.brownianBridge_ = brownianBridge;
        this.antitheticVariate_ = antitheticVariate;
        this.requiredSamples_ = requiredSamples;
        this.maxSamples_ = maxSamples;
        this.requiredTolerance_ = requiredTolerance;
        this.controlVariate_ = controlVariate;
        this.seed_ = seed;
        this.lowDiscrepancy_ = lowDiscrepancy;
        this.process_.addObserver(this);
    }

    protected abstract PathPricer< PathType > pathPricer();

    protected abstract MonteCarloModel.PathGeneratorAdapter< PathType > pathGenerator();

    protected PathPricer< PathType > controlPathPricer() {
        return null;
    }

    protected PricingEngine controlPricingEngine() {
        return null;
    }

    protected final ForwardVanillaOption.ArgumentsImpl optionArguments() {
        return (ForwardVanillaOption.ArgumentsImpl) arguments_;
    }

    /** The payoff of the option; the engines require a plain vanilla payoff and a European exercise. */
    protected final PlainVanillaPayoff plainVanillaPayoff() {
        final ForwardVanillaOption.ArgumentsImpl a = optionArguments();
        QL.require(a.payoff instanceof PlainVanillaPayoff, "non-plain payoff given");
        QL.require(a.exercise instanceof EuropeanExercise, "wrong exercise given");
        return (PlainVanillaPayoff) a.payoff;
    }

    /** The reset and the exercise time are always in the grid, whatever the number of steps. */
    protected TimeGrid timeGrid() {
        final double t1 = process_.time(optionArguments().resetDate);
        final double t2 = process_.time(optionArguments().exercise.lastDate());
        final int totalSteps = timeSteps_ != McSimulation.NULL_SAMPLES ? timeSteps_ : (int) (timeStepsPerYear_ * t2);
        return new TimeGrid(List.of(t1, t2), totalSteps);
    }

    protected RandomSequenceGeneratorIntf sequenceGenerator(final TimeGrid grid) {
        final int dimensions = process_.factors() * (grid.size() - 1);
        return lowDiscrepancy_ ? LowDiscrepancy.makeSequenceGenerator(dimensions, seed_)
                : PseudoRandom.makeSequenceGenerator(dimensions, seed_);
    }

    /** The value of the vanilla option with the same expiry that is struck at the moneyness times today's price. */
    protected double controlVariateValue() {
        final PricingEngine controlEngine = controlPricingEngine();
        QL.require(controlEngine != null, "engine does not provide control variation pricing engine");
        final ForwardVanillaOption.ArgumentsImpl a = optionArguments();
        if ( !(a.payoff instanceof final StrikedTypePayoff payoff) ) {
            throw new LibraryException("non-plain payoff given");
        }
        final double strike = a.moneyness * process_.initialValues().get(0);
        final VanillaOption control = new VanillaOption(new PlainVanillaPayoff(payoff.optionType(), strike),
                a.exercise);
        control.setPricingEngine(controlEngine);
        return control.NPV();
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final MCForwardVanillaEngine< PathType > engine = this;
        this.simulation_ = new McSimulation< PathType >(antitheticVariate_, controlVariate_) {
            @Override
            protected PathPricer< PathType > pathPricer() {
                return engine.pathPricer();
            }

            @Override
            protected MonteCarloModel.PathGeneratorAdapter< PathType > pathGenerator() {
                return engine.pathGenerator();
            }

            @Override
            protected TimeGrid timeGrid() {
                return engine.timeGrid();
            }

            @Override
            protected PathPricer< PathType > controlPathPricer() {
                return engine.controlPathPricer();
            }

            @Override
            protected double controlVariateValue() {
                return engine.controlVariateValue();
            }
        };
        this.simulation_.calculate(requiredTolerance_, requiredSamples_, maxSamples_);
        final ForwardVanillaOption.ResultsImpl r = (ForwardVanillaOption.ResultsImpl) results_;
        r.value = this.simulation_.sampleAccumulator().mean();
        if ( !lowDiscrepancy_ ) {
            r.errorEstimate = this.simulation_.errorEstimate();
        }
    }
}
