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
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Factorial;
import org.jquantlib.math.Ops;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Binomial Distribution
 * <p>
 * In probability theory and statistics, the binomial distribution is the discrete probability distribution of the
 * number of successes in a sequence of n independent yes/no experiments, each of which yields success with probability
 * p. Such a success/failure experiment is also called a Bernoulli experiment or Bernoulli trial. In fact, when n = 1,
 * the binomial distribution is a Bernoulli distribution.
 * <p>
 * The binomial distribution is the basis for the popular binomial test of statistical significance. A binomial
 * distribution should not be confused with a bimodal distribution.
 *
 * @author Richard Gomes
 * @author Dominik Holenstein
 * @see <a href="http://en.wikipedia.org/wiki/Binomial_distribution">Binomial Distribution</a>
 */
public class BinomialDistribution implements Ops.IntToDouble {

    //
    // private static final methods
    //

    private static final Factorial factorial = new Factorial();

    //
    // private final fields
    //

    private final int nExp;

    //
    // private fields
    //

    private final double logP;
    private final double logOneMinusP;

    /**
     * Constructor of the Binomial Distribution taking two arguments for initialization.
     *
     * @param p Probability of success of each trial
     * @param n Sequence of independent yes/no experiments
     */
    public BinomialDistribution(final double p, final int n) {
        this.nExp = n;
        if ( p == 0.0 ) {
            this.logP = -Constants.QL_MAX_REAL;
            this.logOneMinusP = 0.0;
        } else if ( p == 1.0 ) {
            this.logP = 0.0;
            this.logOneMinusP = -Constants.QL_MAX_REAL;
        } else {
            QL.require(p > 0, "negative p not allowed");
            QL.require(p < 1.0, "p>1.0 not allowed");
            this.logP = JQuantMath.log(p);
            this.logOneMinusP = JQuantMath.log(1.0 - p);
        }
    }

    //
    // implements UnaryFunctionInteger
    //

    /**
     * Given an odd integer n and a real number z it returns p such that:
     * <pre>
     * 1 - CumulativeBinomialDistribution((n-1)/2, n, p) = CumulativeNormalDistribution(z)
     * </pre>
     * Pre-condition: n must be odd
     */
    static public /*@Real*/ double PeizerPrattMethod2Inversion(final double z, final long n) {

        if ( !(n % 2 == 1) ) {
            throw new LibraryException("n must be an odd number: " + n + " not allowed");
        }

        /*@Real*/
        double result = (z / (n + 1.0 / 3.0 + 0.1 / (n + 1.0)));
        result *= result;
        result = JQuantMath.exp(-result * (n + 1.0 / 6.0));
        /*@Real*/ final double root = Math.sqrt(1.0 - result);
        // 0.5 * (1.0 - root) rewritten to keep its digits as root nears 1
        return z > 0.0 ? 0.5 * (1.0 + root) : 0.5 * result / (1.0 + root);
    }

    /**
     * Computes the probability of <code>k</code> successful trials.
     *
     * @param k Number of successful trials
     * @return Math.exp(binomialCoefficientLn(nExp, k) + k * logP + (nExp-k) * logOneMinusP);
     */
    @Override
    public double op(final int k) {

        if ( k > nExp ) {
            return 0.0;
        }

        // p == 1.0
        if ( logP == 0.0 ) {
            return (k == nExp ? 1.0 : 0.0);
        }

        // p==0.0
        if ( logOneMinusP == 0.0 ) {
            return (k == 0 ? 1.0 : 0.0);
        }

        return JQuantMath.exp(binomialCoefficientLn(nExp, k) + k * logP + (nExp - k) * logOneMinusP);
    }

    /**
     * Computes the natural logarithm of the binomial coefficient.
     *
     * @param n Number of total trials
     * @param k Number of successful trials
     * @return Natural logarithm of the binomial coefficient
     */
    public static double binomialCoefficientLn(final int n, final int k) {
        QL.require(n >= 0, "n<0 not allowed");
        QL.require(k >= 0, "k<0 not allowed");
        QL.require(n >= k, "n<k not allowed");
        return factorial.ln(n) - factorial.ln(k) - factorial.ln(n - k);
    }

    /**
     * Computes the binomial coefficient.
     *
     * @param n Number of total trials
     * @param k Number of successful trials
     * @return Math.floor(0.5 + Math.exp(binomialCoefficientLn(n, k)))
     */
    public static double binomialCoefficient(final int n, final int k) {
        return Math.floor(0.5 + JQuantMath.exp(binomialCoefficientLn(n, k)));
    }

}
