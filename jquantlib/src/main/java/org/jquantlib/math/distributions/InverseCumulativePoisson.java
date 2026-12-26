/*
 Copyright (C) 2008 Richard Gomes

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

package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Factorial;
import org.jquantlib.math.Ops;
import org.jquantlib.math.randomnumbers.InverseCumulative;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Inverse cumulative Poisson distribution function.
 *
 * <p>Implements {@link InverseCumulative} (extends {@link Ops.DoubleOp})
 * so that it can be plugged into {@link org.jquantlib.math.randomnumbers.InverseCumulativeRsg} — mirrors the C++ usage
 * in {@code PoissonPseudoRandom} (rngtraits.hpp).
 *
 * @author Dominik Holenstein
 */
// TEST the correctness of the returned value is tested by checking it against known good results.
public class InverseCumulativePoisson implements Ops.DoubleOp, InverseCumulative {

    //
    // private fields
    //

    private final double lambda;

    @Override
    public InverseCumulative copy() {
        return getClass() == InverseCumulativePoisson.class ? this : InverseCumulative.super.copy();
    }

    //
    // public constructors
    //

    public InverseCumulativePoisson() {
        this(1.0);
    }

    public InverseCumulativePoisson(final double lambda) {
        QL.require(lambda > 0.0, "lambda must be positive");
        this.lambda = lambda;
    }

    //
    // public methods
    //

    private double calcSummand(final int index) {
        final Factorial fact = new Factorial();
        return JQuantMath.exp(-lambda) * JQuantMath.pow(lambda, index) / fact.get(index);
    }

    //
    // implements Ops.op
    //

    /**
     * Computes the inverse cumulative poisson distribution.
     *
     * @param x
     * @returns the inverse of the cumulative poisson distribution of input <code>x</code>
     */
    @Override
    public double op(final double x) /* @Read-only */ {
        QL.require(x >= 0.0 && x <= 1.0,
                "Inverse cumulative Poisson distribution is only defined on the interval [0,1]");

        if ( x == 1.0 ) {
            return Constants.QL_MAX_REAL;
        }
        if ( x == 0.0 ) {
            return 0.0;
        }

        double sum = 0.0;
        int index = 0;
        while ( x > sum ) {
            sum += calcSummand(index);
            index++;
        }
        return (index - 1);
    }

}
