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

import java.util.function.BiFunction;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.time.Date;

/**
 * Simulation of defaults and of their recoveries by a spot recovery model.
 *
 * <p>Port of {@code RandomLossLM} in {@code ql/experimental/credit/randomlosslatentmodel.hpp}.
 *
 * @param <P> the copula of the latent model
 */
public class RandomLossLM< P extends CopulaPolicy > extends RandomLM< P > {

    private final SpotRecoveryLatentModel< P > copula_;

    /** A default with its recovery rate, which C++ keeps in eight bits. */
    static final class LossSimEvent extends DefaultSimEvent {

        private static final double RR_GRANULAR = 1.0 / 256.0;

        private final int compactRR;

        LossSimEvent(final int nameIdx, final int dayFromRef, final double recovery) {
            // v1.44.1 randomlosslatentmodel.hpp:38-45,205-216 packs the day after computing recovery.
            super(nameIdx & 0xFFF, dayFromRef & 0xFFF);
            this.compactRR = (int) Math.round(recovery / RR_GRANULAR) & 0xFF;
        }

        double recovery() {
            return RR_GRANULAR * compactRR;
        }
    }

    /**
     * @param copula    model of defaults and recoveries
     * @param nSims     number of paths
     * @param accuracy  accuracy of the time of a default, in days
     * @param seed      seed of the generator
     * @param generator makes a generator from a dimension and a seed
     */
    public RandomLossLM(final SpotRecoveryLatentModel< P > copula, final int nSims, final double accuracy,
            final long seed, final BiFunction< Integer, Long, UniformRandomSequenceGenerator > generator) {
        super(copula, nSims, accuracy, seed, generator);
        this.copula_ = copula;
    }

    public RandomLossLM(final SpotRecoveryLatentModel< P > copula, final int nSims, final double accuracy,
            final long seed) {
        this(copula, nSims, accuracy, seed, RandomLM::sobol);
    }

    public RandomLossLM(final SpotRecoveryLatentModel< P > copula, final int nSims) {
        this(copula, nSims, DEFAULT_ACCURACY, DEFAULT_SEED);
    }

    @Override
    protected void resetModel() {
        copula_.resetBasket(basket);
        QL.require(2 * basket.size() == copula_.size(), "Incompatible basket and model sizes.");
        basketChanged();
    }

    @Override
    protected DefaultSimEvent event(final double[] sample, final int iName, final int dayFromRef,
            final DefaultProbabilityTermStructure curve) {
        // the curve may start some days after today
        Date eventDate = new Settings().evaluationDate().add(dayFromRef);
        if ( eventDate.lt(curve.referenceDate()) ) {
            eventDate = curve.referenceDate();
        }
        final double latentRRVarSample = copula_.latentRRVarValue(sample, iName);
        return new LossSimEvent(iName, dayFromRef, copula_.conditionalRecovery(latentRRVarSample, iName, eventDate));
    }

    @Override
    public double getEventRecovery(final DefaultSimEvent event) {
        return ((LossSimEvent) event).recovery();
    }
}
