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

import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Monte Carlo engine for European options in the Heston model, driven by a Sobol sequence; C++'s
 * {@code MCEuropeanHestonEngine<LowDiscrepancy>}. It gives no error estimate.
 */
public class MCEuropeanHestonEngineLowDiscrepancy extends MCEuropeanHestonEngine {

    public MCEuropeanHestonEngineLowDiscrepancy(final HestonProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean antitheticVariate, final int requiredSamples,
            final int maxSamples, final long seed) {
        super(process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples, Constants.NULL_REAL,
                maxSamples, seed);
    }

    public MCEuropeanHestonEngineLowDiscrepancy(final HestonStochasticLocalVolProcess process, final int timeSteps,
            final int timeStepsPerYear, final boolean antitheticVariate, final int requiredSamples,
            final int maxSamples, final long seed) {
        super(process, timeSteps, timeStepsPerYear, antitheticVariate, requiredSamples, Constants.NULL_REAL,
                maxSamples, seed);
    }

    @Override
    protected MonteCarloModel.PathGeneratorAdapter< MultiPath > pathGenerator() {
        final TimeGrid grid = timeGrid();
        final InverseCumulativeRsg< SobolRsg, InverseCumulativeNormal > generator = LowDiscrepancy
                .makeSequenceGenerator(process_.factors() * (grid.size() - 1), seed_);
        return new MonteCarloModel.MultiPathGeneratorAdapterImpl(
                new MultiPathGenerator< InverseCumulativeRsg< SobolRsg, InverseCumulativeNormal > >(process_, grid,
                        generator, false));
    }

    @Override
    protected boolean allowsErrorEstimate() {
        return LowDiscrepancy.ALLOWS_ERROR_ESTIMATE;
    }
}
