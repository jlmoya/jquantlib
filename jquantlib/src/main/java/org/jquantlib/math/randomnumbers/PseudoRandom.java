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

package org.jquantlib.math.randomnumbers;

import org.jquantlib.math.distributions.InverseCumulativeNormal;

/**
 * Default traits for pseudo-random number generation: a Mersenne twister mapped through the inverse of the cumulative
 * normal distribution.
 *
 * @author Richard Gomes
 */
public final class PseudoRandom {

    /** Whether the generated samples allow an error estimate. */
    public static final boolean ALLOWS_ERROR_ESTIMATE = true;

    /** The inverse cumulative function to use; if {@code null}, a default one is built for each generator. */
    public static InverseCumulativeNormal icInstance = null;

    private PseudoRandom() {
        // only static members
    }

    public static InverseCumulativeRsg< RandomSequenceGenerator< MersenneTwisterUniformRng >, InverseCumulativeNormal > makeSequenceGenerator(
            final /*@NonNegative*/ int dimension, final /*@NonNegative*/ long seed) {
        final GenericPseudoRandom< MersenneTwisterUniformRng, InverseCumulativeNormal > traits = new GenericPseudoRandom<>(
                MersenneTwisterUniformRng.class, InverseCumulativeNormal.class);
        traits.icInstance = icInstance;
        return traits.makeSequenceGenerator(dimension, seed);
    }

}
