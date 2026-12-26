/*
 Copyright (C) 2008 Srinivas Hasti
 Copyright (C) 2008 Tim Swetonic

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
package org.jquantlib.methods.lattices;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.NonNegative;
import org.jquantlib.lang.annotation.Real;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.processes.StochasticProcess1D;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Leisen & Reimer tree: multiplicative approach
 *
 * @author Srinivas Hasti
 * @author Tim Swetonic
 * @category lattices
 */
public class LeisenReimer extends BinomialTree {

    protected double up, down, pu, pd;

    public LeisenReimer(final StochasticProcess1D process, final @Time double end, final @NonNegative int steps,
            final @Real double strike) {
        super(process, end, (steps % 2 > 0 ? steps : steps + 1));
        QL.require(strike > 0.0, "strike must be positive");

        final int oddSteps = (steps % 2 > 0 ? steps : steps + 1);
        final double variance = process.variance(0.0, x0, end);
        final double ermqdt = JQuantMath.exp(driftPerStep + 0.5 * variance / oddSteps);
        final double d2 = (JQuantMath.log(x0 / strike) + driftPerStep * oddSteps) / Math.sqrt(variance);
        pu = BinomialDistribution.PeizerPrattMethod2Inversion(d2, oddSteps);
        if ( !(pu > 0.0 && pu < 1.0) ) {
            throw new LibraryException("invalid up probability: " + number(pu));
        }
        pd = 1.0 - pu;
        final double pdash = BinomialDistribution.PeizerPrattMethod2Inversion(d2 + Math.sqrt(variance), oddSteps);
        up = ermqdt * pdash / pu;
        down = (ermqdt - pu * up) / (1.0 - pu);
    }

    @Override
    public double underlying(final int i, final int index) {
        final int j = i - index;
        final double d = j;
        return x0 * JQuantMath.pow(down, d) * JQuantMath.pow(up, (index));
    }

    @Override
    public double probability(final int n, final int m, final int branch) {
        return (branch == 1 ? pu : pd);
    }

}
