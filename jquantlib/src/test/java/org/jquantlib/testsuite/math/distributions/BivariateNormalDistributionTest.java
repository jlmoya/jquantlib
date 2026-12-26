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

package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.DoubleFunction;

import org.jquantlib.QL;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionDr78;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionWe04DP;
import org.jquantlib.math.distributions.BivariateNormalDistribution;
import org.junit.Test;

/**
 * {@link #testBivariate()} is a case of C++'s {@code test-suite/distributions.cpp}.
 *
 * @author <Richard Gomes>
 */
public class BivariateNormalDistributionTest {

	public BivariateNormalDistributionTest() {
		QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
	}

	@Test
	public void testBivariate() {
	    final DoubleFunction<Ops.BinaryDoubleOp> drezner = BivariateCumulativeNormalDistributionDr78::new;
	    final DoubleFunction<Ops.BinaryDoubleOp> west =
	            rho -> new BivariateCumulativeNormalDistributionWe04DP(rho)::op;

	    checkBivariateAtZero("Drezner 1978", drezner, 1.0e-6);
	    checkBivariate("Drezner 1978", drezner);
	    // due to relative low accuracy of Dr78, it does not pass with a smaller perturbation
	    checkBivariateTail("Drezner 1978", drezner, 1.0e-5);

	    checkBivariateAtZero("West 2004", west, 1.0e-15);
	    checkBivariate("West 2004", west);
	    checkBivariateTail("West 2004", west, 1.0e-6);
	    checkBivariateTail("West 2004", west, 1.0e-8);
	}

	@Test
	public void testBivariateNormalDistribution() {
	    checkBivariateAtZero("BivariateNormalDistribution", BivariateNormalDistribution::new, 1.0e-15);
	    checkBivariate("BivariateNormalDistribution", BivariateNormalDistribution::new);
	}

	/** Numerical errors in the tails can make garbage greeks for partial-time barrier options. */
	private static void checkBivariateTail(final String tag, final DoubleFunction<Ops.BinaryDoubleOp> bivariate,
	        final double tolerance) {
	    final double x = -6.9;
	    double y = 6.9;
	    final Ops.BinaryDoubleOp bvn = bivariate.apply(-0.999);
	    for (int i = 0; i < 10; i++) {
	        final double cdf0 = bvn.op(x, y);
	        y = y + tolerance;
	        final double cdf1 = bvn.op(x, y);
	        assertTrue(tag + " cdf must be decreasing in the tails: " + cdf0 + ", " + cdf1 + " at y=" + y, cdf0 <= cdf1);
	    }
	}

	private static void checkBivariateAtZero(final String tag, final DoubleFunction<Ops.BinaryDoubleOp> bivariate,
	        final double tolerance) {

	    /*
	    BVN(0.0,0.0,rho) = 1/4 + arcsin(rho)/(2*M_PI)
	    "Handbook of the Normal Distribution", J.K. Patel & C.B.Read, 2nd Ed, 1996
	    */
		final double rho[] = { 0.0, 0.1, 0.2, 0.3, 0.4, 0.5,
	                         0.6, 0.7, 0.8, 0.9, 0.99999 };
	    final double x = 0.0;
	    final double y = 0.0;

	    for (final double element : rho) {
	        for (Integer sgn=-1; sgn < 2; sgn+=2) {
	            final Ops.BinaryDoubleOp bvn = bivariate.apply(sgn*element);
	            final double expected = 0.25 + Math.asin(sgn*element) / (2*Math.PI) ;
	            final double realised = bvn.op(x,y);

	            if (Math.abs(realised-expected)>=tolerance)
	            	fail(tag + " bivariate cumulative distribution\n"
                            + "    rho: " + sgn*element + "\n"
                            + "    expected:  " + expected + "\n"
                            + "    realised:  " + realised + "\n"
                            + "    tolerance: " + tolerance);
	        }
	    }
	}


	private static void checkBivariate(final String tag, final DoubleFunction<Ops.BinaryDoubleOp> bivariate) {

	    final double[][] values = {
	        /* The data below are from
	           "Option pricing formulas", E.G. Haug, McGraw-Hill 1998
	           pag 193
	        */
	        {  0.0,  0.0,  0.0, 0.250000 },
	        {  0.0,  0.0, -0.5, 0.166667 },
	        {  0.0,  0.0,  0.5, 1.0/3    },
	        {  0.0, -0.5,  0.0, 0.154269 },
	        {  0.0, -0.5, -0.5, 0.081660 },
	        {  0.0, -0.5,  0.5, 0.226878 },
	        {  0.0,  0.5,  0.0, 0.345731 },
	        {  0.0,  0.5, -0.5, 0.273122 },
	        {  0.0,  0.5,  0.5, 0.418340 },

	        { -0.5,  0.0,  0.0, 0.154269 },
	        { -0.5,  0.0, -0.5, 0.081660 },
	        { -0.5,  0.0,  0.5, 0.226878 },
	        { -0.5, -0.5,  0.0, 0.095195 },
	        { -0.5, -0.5, -0.5, 0.036298 },
	        { -0.5, -0.5,  0.5, 0.163319 },
	        { -0.5,  0.5,  0.0, 0.213342 },
	        { -0.5,  0.5, -0.5, 0.145218 },
	        { -0.5,  0.5,  0.5, 0.272239 },

	        {  0.5,  0.0,  0.0, 0.345731 },
	        {  0.5,  0.0, -0.5, 0.273122 },
	        {  0.5,  0.0,  0.5, 0.418340 },
	        {  0.5, -0.5,  0.0, 0.213342 },
	        {  0.5, -0.5, -0.5, 0.145218 },
	        {  0.5, -0.5,  0.5, 0.272239 },
	        {  0.5,  0.5,  0.0, 0.478120 },
	        {  0.5,  0.5, -0.5, 0.419223 },
	        {  0.5,  0.5,  0.5, 0.546244 },

	        // known analytical values
	        {  0.0, 0.0, Math.sqrt(1/2.0), 3.0/8},

//	      {  0.0,  big,  any, 0.500000 },
	        {  0.0,   30, -1.0, 0.500000 },
	        {  0.0,   30,  0.0, 0.500000 },
	        {  0.0,   30,  1.0, 0.500000 },

//	      { big,  big,   any, 1.000000 },
	        {  30,   30,  -1.0, 1.000000 },
	        {  30,   30,   0.0, 1.000000 },
	        {  30,   30,   1.0, 1.000000 },

//	      {-big,  any,   any, 0.000000 }
	        { -30, -1.0,  -1.0, 0.000000 },
	        { -30,  0.0,  -1.0, 0.000000 },
	        { -30,  1.0,  -1.0, 0.000000 },
	        { -30, -1.0,   0.0, 0.000000 },
	        { -30,  0.0,   0.0, 0.000000 },
	        { -30,  1.0,   0.0, 0.000000 },
	        { -30, -1.0,   1.0, 0.000000 },
	        { -30,  0.0,   1.0, 0.000000 },
	        { -30,  1.0,   1.0, 0.000000 }
	    };

	    for (int i=0; i<values.length; i++) {
	    	final double a = values[i][0];
	    	final double b = values[i][1];
	    	final double rho = values[i][2];
	    	final double result = values[i][3];

	        final Ops.BinaryDoubleOp bcd = bivariate.apply(rho);
	        final double value = bcd.op(a, b);

	        final double tolerance = 1.0e-6;
	        if (Math.abs(value-result) >= tolerance)
	        	fail(tag + " bivariate cumulative distribution\n"
                      + "    case: " + i+1 + "\n"
                      + "    a:    " + a + "\n"
                      + "    b:    " + b + "\n"
                      + "    rho:  " + rho + "\n"
                      + "    tabulated value:  " + result + "\n"
                      + "    result:           " + value);
	    }
	}
}
