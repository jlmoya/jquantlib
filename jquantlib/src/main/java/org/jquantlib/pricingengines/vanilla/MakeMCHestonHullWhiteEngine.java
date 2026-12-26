/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2008 Klaus Spanderen
*/

package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;

/**
 * Fluent builder for {@link MCHestonHullWhiteEngine}.
 *
 * <p>Java port of QuantLib v1.42.1 {@code MakeMCHestonHullWhiteEngine}
 * (ql/pricingengines/vanilla/mchestonhullwhiteengine.hpp). Phase 2 L3-D port.
 *
 * @see MCHestonHullWhiteEngine
 */
public class MakeMCHestonHullWhiteEngine {

    private static final String NO_ERROR_ESTIMATE =
            "chosen random generator policy does not allow an error estimate";

    private final HybridHestonHullWhiteProcess process_;
    private boolean antithetic_ = false;
    private boolean controlVariate_ = false;
    private int steps_ = McSimulation.NULL_SAMPLES;
    private int stepsPerYear_ = McSimulation.NULL_SAMPLES;
    private int samples_ = McSimulation.NULL_SAMPLES;
    private int maxSamples_ = McSimulation.NULL_SAMPLES;
    private double tolerance_ = McSimulation.NULL_TOLERANCE;
    private long seed_ = 0L;
    private boolean lowDiscrepancy_ = false;

    public MakeMCHestonHullWhiteEngine(final HybridHestonHullWhiteProcess process) {
        QL.require(process != null, "null Heston/HullWhite hybrid process");
        this.process_ = process;
    }

    public MakeMCHestonHullWhiteEngine withSteps(final int steps) {
        this.steps_ = steps;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withStepsPerYear(final int steps) {
        this.stepsPerYear_ = steps;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withAntitheticVariate(final boolean b) {
        this.antithetic_ = b;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withAntitheticVariate() {
        return withAntitheticVariate(true);
    }

    public MakeMCHestonHullWhiteEngine withControlVariate(final boolean b) {
        this.controlVariate_ = b;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withControlVariate() {
        return withControlVariate(true);
    }

    public MakeMCHestonHullWhiteEngine withSamples(final int samples) {
        QL.require(tolerance_ == Constants.NULL_REAL, "tolerance already set");
        this.samples_ = samples;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withAbsoluteTolerance(final double tolerance) {
        QL.require(samples_ == McSimulation.NULL_SAMPLES, "number of samples already set");
        QL.require(!lowDiscrepancy_, NO_ERROR_ESTIMATE);
        this.tolerance_ = tolerance;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withMaxSamples(final int samples) {
        this.maxSamples_ = samples;
        return this;
    }

    public MakeMCHestonHullWhiteEngine withSeed(final long seed) {
        this.seed_ = seed;
        return this;
    }

    /** Uses a Sobol sequence, C++'s {@code LowDiscrepancy}, instead of pseudo-random numbers. */
    public MakeMCHestonHullWhiteEngine withLowDiscrepancy() {
        QL.require(tolerance_ == Constants.NULL_REAL, NO_ERROR_ESTIMATE);
        this.lowDiscrepancy_ = true;
        return this;
    }

    public PricingEngine value() {
        QL.require(steps_ != McSimulation.NULL_SAMPLES || stepsPerYear_ != McSimulation.NULL_SAMPLES,
                "number of steps not given");
        QL.require(steps_ == McSimulation.NULL_SAMPLES || stepsPerYear_ == McSimulation.NULL_SAMPLES,
                "number of steps overspecified");
        return new MCHestonHullWhiteEngine(process_, steps_, stepsPerYear_, antithetic_, controlVariate_, samples_,
                tolerance_, maxSamples_, seed_, lowDiscrepancy_);
    }
}
