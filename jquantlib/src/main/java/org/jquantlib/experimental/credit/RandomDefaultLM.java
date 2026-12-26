/*
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2009, 2014 Jose Aparicio
 Copyright (C) 2026 JQuantLib migration contributors.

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
package org.jquantlib.experimental.credit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;

import org.jquantlib.QL;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.time.Date;

/**
 * Simulation of the defaults of a latent model with fixed recoveries.
 *
 * <p>Port of {@code RandomDefaultLM} in {@code ql/experimental/credit/randomdefaultlatentmodel.hpp}.
 *
 * @param <P> the copula of the latent model
 */
public class RandomDefaultLM< P extends CopulaPolicy > extends RandomLM< P > {

    private final DefaultLatentModel< P > model_;
    private final List< Double > recoveries_;

    /**
     * @param model      model of the defaults
     * @param recoveries recovery rate of each name; an empty list stands for zeros
     * @param nSims      number of paths
     * @param accuracy   accuracy of the time of a default, in days
     * @param seed       seed of the generator
     * @param generator  makes a generator from a dimension and a seed
     */
    public RandomDefaultLM(final DefaultLatentModel< P > model, final List< Double > recoveries, final int nSims,
            final double accuracy, final long seed,
            final BiFunction< Integer, Long, UniformRandomSequenceGenerator > generator) {
        super(model, nSims, accuracy, seed, generator);
        this.model_ = model;
        this.recoveries_ = recoveries.isEmpty() ? Collections.nCopies(model.size(), 0.0) : new ArrayList<>(recoveries);
        model.addObserver(this);
    }

    public RandomDefaultLM(final DefaultLatentModel< P > model, final List< Double > recoveries, final int nSims,
            final double accuracy, final long seed) {
        this(model, recoveries, nSims, accuracy, seed, RandomLM::sobol);
    }

    public RandomDefaultLM(final DefaultLatentModel< P > model, final List< Double > recoveries, final int nSims) {
        this(model, recoveries, nSims, DEFAULT_ACCURACY, DEFAULT_SEED);
    }

    /** With the recoveries of the model. */
    public RandomDefaultLM(final ConstantLossLatentModel< P > model, final int nSims, final double accuracy,
            final long seed) {
        this(model, model.recoveries(), nSims, accuracy, seed);
    }

    public RandomDefaultLM(final ConstantLossLatentModel< P > model, final int nSims) {
        this(model, nSims, DEFAULT_ACCURACY, DEFAULT_SEED);
    }

    @Override
    protected void resetModel() {
        model_.resetBasket(basket);
        QL.require(basket.size() == model_.size(), "Incompatible basket and model sizes.");
        QL.require(recoveries_.size() == basket.size(), "Incompatible basket and recovery sizes.");
        basketChanged();
    }

    @Override
    protected DefaultSimEvent event(final double[] sample, final int iName, final int dayFromRef,
            final DefaultProbabilityTermStructure curve) {
        // After a hazard decrease the original horizon probabilities can admit much later defaults.
        // v1.44.1 randomdefaultlatentmodel.hpp:793-796 stores the day in 16 bits.
        return new DefaultSimEvent(iName, dayFromRef & 0xFFFF);
    }

    @Override
    public double getEventRecovery(final DefaultSimEvent event) {
        return recoveries_.get(event.nameIdx);
    }

    @Override
    public double expectedRecovery(final Date d, final int iName, final DefaultProbKey key) {
        return recoveries_.get(iName);
    }
}
