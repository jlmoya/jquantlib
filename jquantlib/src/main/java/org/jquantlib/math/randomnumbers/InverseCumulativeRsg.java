/*
 Copyright (C) 2007 Richard Gomes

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
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.math.randomnumbers;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.methods.montecarlo.Sample;

/**
 * Inverse cumulative random sequence generator
 * <p>
 * It uses a sequence of uniform deviate in (0, 1) as the source of cumulative distribution values. Then an inverse
 * cumulative distribution is used to calculate the distribution deviate.
 *
 * The uniform deviate sequence is supplied by USG.
 *
 * @author Richard Gomes
 */

@SuppressWarnings("deprecation")
public class InverseCumulativeRsg< USG extends UniformRandomSequenceGenerator, IC extends InverseCumulative >
        implements UniformRandomSequenceGenerator, RandomSequenceGeneratorIntf {

    private final /*@NonNegative*/ int dimension;
    private final UniformRandomSequenceGenerator ursg;
    /**
     * Backing array for {@link #sequence}, kept across calls so that {@link #lastSequence()} returns the array that
     * {@link #nextSequence()} actually populated. Without this, the antithetic-variate path of any MC engine driven by
     * this RSG would read the zero-initialised constructor sample every time.
     */
    private final double[] storage;
    private Sample< double[] > sequence;
    private final InverseCumulative ic;
    private double weight;

    private InverseCumulativeRsg(final InverseCumulativeRsg<USG, IC> source) {
        ursg = source.ursg.copy();
        dimension = source.dimension;
        weight = source.weight;
        storage = source.storage.clone();
        sequence = new Sample<>(storage, weight);
        ic = source.ic.copy();
    }

    @Override
    public InverseCumulativeRsg<USG, IC> copy() {
        return new InverseCumulativeRsg<>(this);
    }

    /** Java erases IC. Pass an explicit inverse for distributions other than the standard normal. */
    public InverseCumulativeRsg(final USG ursg) {
        this(ursg, null);
    }

    public InverseCumulativeRsg(final USG ursg, final IC ic) {
        this.ursg = ursg.copy();
        this.dimension = this.ursg.dimension();
        this.weight = 1.0;
        this.storage = new double[this.dimension];
        this.sequence = new Sample< double[] >(this.storage, this.weight);
        this.ic = ic == null ? new InverseCumulativeNormal() : ic.copy();
    }

    //
    // implements UniformRandomSequenceGenerator
    //

    @Override
    public/*@NonNegative*/int dimension() /* @ReadOnly */ {
        return this.dimension;
    }

    /**
     * Returns raw 32-bit integer samples from the underlying uniform generator.
     * <p>
     * C++ {@code InverseCumulativeRsg} only exposes the
     * inverse-cumulative-mapped {@code Real} sequence — it does not declare
     * an {@code Int32Sequence} accessor. The Java
     * {@link org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf}
     * interface unifies both shapes, so this no-op shape is unreachable on
     * an inverse-cumulative wrapper.
     */
    @Override
    public long[] nextInt32Sequence() /* @ReadOnly */ {
        throw new UnsupportedOperationException(
                "InverseCumulativeRsg: int32 sequence is not defined on the inverse-cumulative wrapper "
                        + "(C++ exposes only the Real sequence); call nextSequence() instead");
    }

    /**
     * @return next sample from the Gaussian distribution
     */
    @Override
    public Sample< double[] > nextSequence() /* @ReadOnly */ {
        final Sample< double[] > sample = this.ursg.nextSequence();
        final double[] v = sample.value();
        this.weight = sample.weight();

        // Write into the persistent storage so lastSequence() returns
        // the same data on the next call (mirrors the C++ template
        // contract used by PathGenerator's antithetic branch).
        for ( int i = 0; i < this.dimension; i++ ) {
            this.storage[i] = this.ic.op(v[i]);
        }
        this.sequence = new Sample< double[] >(this.storage, this.weight);
        return this.sequence;
    }

    @Override
    public final Sample< double[] > lastSequence() /* @ReadOnly */ {
        return this.sequence;
    }

}
