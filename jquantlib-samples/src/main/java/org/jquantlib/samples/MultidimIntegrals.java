/*
 Copyright (C) 2014 Jose Aparicio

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

package org.jquantlib.samples;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.jquantlib.QL;
import org.jquantlib.math.integrals.GaussianQuadMultidimIntegrator;
import org.jquantlib.math.integrals.Integrator;
import org.jquantlib.math.integrals.MultidimIntegral;
import org.jquantlib.math.integrals.TrapezoidIntegral;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.util.DataFormatters;

/**
 * Integrates a function over several dimensions, with a Gaussian quadrature and on a grid
 *
 * @see http://quantlib.org/reference/_multidim_integral_8cpp-example.html
 */
public class MultidimIntegrals implements Runnable {

    public static void main(final String[] args) {
        new MultidimIntegrals().run();
    }

    // Correct value is: (e^{-.25} \sqrt{\pi})^{dimension}
    private static double integrand(final double[] arg) {
        double product = 1.0;
        for (final double x : arg) {
            product *= JQuantMath.exp(-x * x) * JQuantMath.cos(x);
        }
        return product;
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        // The size of the argument of the function is the dimension.
        // Both algorithms are not really on the same stand since the
        // quadrature will be incorrect to use if the integrand is not
        // appropriately behaved. Over dimension 3 you might need to
        // modify the points in the integral to retain a sensible
        // computing time.
        final int dimension = 3;
        final double exact = JQuantMath.pow(JQuantMath.exp(-0.25) * Math.sqrt(Math.PI), dimension);
        final Function<double[], Double> f = MultidimIntegrals::integrand;

        final double quadrature = new GaussianQuadMultidimIntegrator(dimension, 15).integrate(f);

        final Integrator trapezoid = new TrapezoidIntegral<TrapezoidIntegral.Default>(
                TrapezoidIntegral.Default.class, 1.0e-4, 20);
        final List<Integrator> integrators = Collections.nCopies(dimension, trapezoid);
        final double[] from = { -4.0, -4.0, -4.0 };
        final double[] to = { 4.0, 4.0, 4.0 };
        final double grid = new MultidimIntegral(integrators).op(f, from, to);

        System.out.println();
        System.out.println();
        System.out.println("-------------- ");
        System.out.println("Exact: " + DataFormatters.fixed(exact, 4));
        System.out.println("Quad: " + DataFormatters.fixed(quadrature, 4));
        System.out.println("Grid: " + DataFormatters.fixed(grid, 4));
        System.out.println();

        clock.stopClock();
        clock.log();
    }
}
