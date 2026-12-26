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
import java.util.function.LongFunction;
import java.util.function.Supplier;

import org.jquantlib.QL;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.PolarStudentTRng;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.randomnumbers.BoxMullerGaussianRng;
import org.jquantlib.math.randomnumbers.RandomNumberGenerator;
import org.jquantlib.math.randomnumbers.SeedGenerator;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.methods.montecarlo.Sample;

/**
 * Samples of the factors {@code (M_k, Z_i)} of a {@link LatentModel} for a Monte-Carlo simulation, C++'s
 * {@code LatentModel<TC>::FactorSampler<USNG>} ({@code ql/experimental/math/latentmodel.hpp}).
 *
 * <p>In general the sampler draws uniform numbers and inverts the cumulative distributions of the copula with
 * {@link CopulaPolicy#allFactorCumulInverter}. The generators of {@link #boxMuller} and {@link #polarStudent}, for which
 * C++ specializes its template, give the factors themselves: their numbers are not inverted.
 */
public final class FactorSampler< P extends CopulaPolicy > {

    private final UniformRandomSequenceGenerator rsg_;
    private final P copula_;

    /**
     * @param rsg    uniform sequence generator, or one of {@link #boxMuller} or {@link #polarStudent}, with dimension
     *               equal to {@code copula.numFactors()}
     * @param copula copula policy providing {@code allFactorCumulInverter}
     */
    public FactorSampler(final UniformRandomSequenceGenerator rsg, final P copula) {
        if ( rsg.dimension() != copula.numFactors() ) {
            throw new LibraryException(
                    "FactorSampler: rsg dimension (" + rsg.dimension() + ") must match copula.numFactors() ("
                            + copula.numFactors() + ")");
        }
        QL.require(!(rsg instanceof FactorSequence factors) || factors.copulaType.isInstance(copula),
                "generator for another copula");
        this.rsg_ = rsg;
        this.copula_ = copula;
    }

    /**
     * Generators of Gaussian factors by the method of Box and Muller, given a dimension and a seed.
     *
     * @param uniform makes the generator of uniform numbers for a seed
     */
    public static BiFunction< Integer, Long, UniformRandomSequenceGenerator > boxMuller(
            final LongFunction< ? extends RandomNumberGenerator > uniform) {
        return (dimension, seed) -> {
            final var rng = new BoxMullerGaussianRng<>(uniform.apply(seed));
            return new FactorSequence(GaussianCopulaPolicy.class, Collections.nCopies(dimension, rng::next));
        };
    }

    /**
     * Generators of Student-t factors by the polar method, given a dimension and a seed. There is one generator for each
     * systemic factor and one for all idiosyncratic factors. As in C++ all of them start from the same uniform numbers.
     *
     * @param uniform makes the generator of uniform numbers for a seed
     */
    public static BiFunction< Integer, Long, UniformRandomSequenceGenerator > polarStudent(final TCopulaPolicy copula,
            final LongFunction< ? extends RandomNumberGenerator > uniform) {
        return (dimension, seed) -> {
            // a seed of zero stands for a random one, which has to be the same for all of them
            final long common = seed != 0 ? seed : SeedGenerator.getInstance().get();
            final List< Supplier< Sample< Double > > > generators = new ArrayList<>();
            for ( final double factor : copula.varianceFactors() ) {
                generators.add(new PolarStudentTRng(2.0 / (1.0 - factor * factor), uniform.apply(common))::next);
            }
            while ( generators.size() < dimension ) {
                generators.add(generators.get(generators.size() - 1));
            }
            return new FactorSequence(TCopulaPolicy.class, generators);
        };
    }

    /** Number of factors per sample. */
    public int dimension() {
        return copula_.numFactors();
    }

    /** The next sample of all factors, the systemic ones first. */
    public Sample< double[] > nextSequence() {
        final Sample< double[] > sample = rsg_.nextSequence();
        return rsg_ instanceof FactorSequence ? sample
                : new Sample<>(copula_.allFactorCumulInverter(sample.value()), sample.weight());
    }

    /** Takes each factor of a sample from its own generator. */
    private static final class FactorSequence implements UniformRandomSequenceGenerator {

        private final Class< ? extends CopulaPolicy > copulaType;
        private final List< Supplier< Sample< Double > > > generators;
        private Sample< double[] > last;

        FactorSequence(final Class< ? extends CopulaPolicy > copulaType,
                final List< Supplier< Sample< Double > > > generators) {
            this.copulaType = copulaType;
            this.generators = generators;
            this.last = new Sample<>(new double[generators.size()], 1.0);
        }

        @Override
        public Sample< double[] > nextSequence() {
            final double[] factors = new double[generators.size()];
            double weight = 1.0;
            for ( int i = 0; i < factors.length; i++ ) {
                final Sample< Double > sample = generators.get(i).get();
                factors[i] = sample.value();
                weight *= sample.weight();
            }
            last = new Sample<>(factors, weight);
            return last;
        }

        @Override
        public Sample< double[] > lastSequence() {
            return last;
        }

        @Override
        public long[] nextInt32Sequence() {
            throw new LibraryException("factors are not integers");
        }

        @Override
        public int dimension() {
            return generators.size();
        }
    }
}
