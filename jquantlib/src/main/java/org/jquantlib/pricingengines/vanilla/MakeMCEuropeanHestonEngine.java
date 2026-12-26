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
*/
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.StochasticProcess;

/**
 * Builder of {@link MCEuropeanHestonEngine}, for a {@link HestonProcess} or a {@link HestonStochasticLocalVolProcess}.
 *
 * <p>The random numbers are pseudo-random unless {@link #withLowDiscrepancy()} is called; in C++ they are a template
 * argument.
 */
public class MakeMCEuropeanHestonEngine {

    private final StochasticProcess process_;
    private boolean antithetic_ = false;
    private int steps_ = McSimulation.NULL_SAMPLES;
    private int stepsPerYear_ = McSimulation.NULL_SAMPLES;
    private int samples_ = McSimulation.NULL_SAMPLES;
    private int maxSamples_ = McSimulation.NULL_SAMPLES;
    private double tolerance_ = McSimulation.NULL_TOLERANCE;
    private long seed_ = 0L;
    private boolean lowDiscrepancy_ = false;

    public MakeMCEuropeanHestonEngine(final HestonProcess process) {
        QL.require(process != null, "null Heston process");
        this.process_ = process;
    }

    public MakeMCEuropeanHestonEngine(final HestonStochasticLocalVolProcess process) {
        QL.require(process != null, "null Heston-SLV process");
        this.process_ = process;
    }

    public MakeMCEuropeanHestonEngine withSteps(final int steps) {
        QL.require(stepsPerYear_ == McSimulation.NULL_SAMPLES, "number of steps per year already set");
        this.steps_ = steps;
        return this;
    }

    public MakeMCEuropeanHestonEngine withStepsPerYear(final int steps) {
        QL.require(steps_ == McSimulation.NULL_SAMPLES, "number of steps already set");
        this.stepsPerYear_ = steps;
        return this;
    }

    public MakeMCEuropeanHestonEngine withAntitheticVariate(final boolean b) {
        this.antithetic_ = b;
        return this;
    }

    public MakeMCEuropeanHestonEngine withAntitheticVariate() {
        return withAntitheticVariate(true);
    }

    public MakeMCEuropeanHestonEngine withSamples(final int samples) {
        QL.require(tolerance_ == Constants.NULL_REAL, "tolerance already set");
        this.samples_ = samples;
        return this;
    }

    public MakeMCEuropeanHestonEngine withAbsoluteTolerance(final double tolerance) {
        QL.require(samples_ == McSimulation.NULL_SAMPLES, "number of samples already set");
        QL.require(!lowDiscrepancy_, "chosen random generator policy does not allow an error estimate");
        this.tolerance_ = tolerance;
        return this;
    }

    public MakeMCEuropeanHestonEngine withMaxSamples(final int samples) {
        this.maxSamples_ = samples;
        return this;
    }

    public MakeMCEuropeanHestonEngine withSeed(final long seed) {
        this.seed_ = seed;
        return this;
    }

    /** Uses a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random numbers. */
    public MakeMCEuropeanHestonEngine withLowDiscrepancy() {
        QL.require(tolerance_ == Constants.NULL_REAL,
                "chosen random generator policy does not allow an error estimate");
        this.lowDiscrepancy_ = true;
        return this;
    }

    public PricingEngine value() {
        QL.require(steps_ != McSimulation.NULL_SAMPLES || stepsPerYear_ != McSimulation.NULL_SAMPLES,
                "number of steps not given");
        if (process_ instanceof HestonProcess hp) {
            if ( lowDiscrepancy_ ) {
                return new MCEuropeanHestonEngineLowDiscrepancy(hp, steps_, stepsPerYear_, antithetic_, samples_,
                        maxSamples_, seed_);
            }
            return new MCEuropeanHestonEngine(hp, steps_, stepsPerYear_, antithetic_, samples_,
                    tolerance_, maxSamples_, seed_);
        }
        if (process_ instanceof HestonStochasticLocalVolProcess hslvp) {
            if ( lowDiscrepancy_ ) {
                return new MCEuropeanHestonEngineLowDiscrepancy(hslvp, steps_, stepsPerYear_, antithetic_, samples_,
                        maxSamples_, seed_);
            }
            return new MCEuropeanHestonEngine(hslvp, steps_, stepsPerYear_,
                    antithetic_, samples_, tolerance_, maxSamples_, seed_);
        }
        throw new LibraryException("unsupported process type: " + process_.getClass().getName());
    }
}
