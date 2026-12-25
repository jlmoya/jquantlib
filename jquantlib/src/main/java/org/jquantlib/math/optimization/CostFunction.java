/*
 Copyright (C) 2009 Ueli Hofstetter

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
 Copyright (C) 2001, 2002, 2003 Nicolas Di Cesare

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

package org.jquantlib.math.optimization;

import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;

/**
 * Cost function abstract class for optimization problem.
 */
@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = "Richard Gomes" )
public abstract class CostFunction {

    //
    // public methods
    //

    /**
     * Method to overload to compute gradient(f), the first derivative of the cost function with respect to
     * {@latex$ x }
     */
    public void gradient(final Array grad, final Array x) /* @ReadOnly */ {
        final double eps = finiteDifferenceEpsilon();
        double fp, fm;
        final Array xx = x.clone();
        for ( int i = 0; i < x.size(); i++ ) {
            // xx[i] += eps;
            xx.set(i, eps + xx.get(i));
            fp = value(xx);
            // xx[i] -= 2.0*eps;
            xx.set(i, xx.get(i) - 2.0 * eps);
            fm = value(xx);
            // grad[i] = 0.5*(fp - fm)/eps;
            grad.set(i, 0.5 * (fp - fm) / eps);
            // xx[i] = x[i];
            xx.set(i, x.get(i));
        }
    }

    /**
     * Method to overload to compute gradient(f), the first derivative of the cost function with respect to {@latex$ x }
     * and also the cost function
     */
    public double valueAndGradient(final Array grad, final Array x) /* @ReadOnly */ {
        gradient(grad, x);
        return value(x);
    }

    /**
     * Computes the derivatives of the cost function values with respect to {@code x}: {@code jac[j][i]} is the derivative of
     * value {@code j} by variable {@code i}. Central differences, unless overridden.
     */
    public void jacobian(final Matrix jac, final Array x) /* @ReadOnly */ {
        final double eps = finiteDifferenceEpsilon();
        final Array xx = x.clone();
        for ( int i = 0; i < x.size(); i++ ) {
            xx.set(i, xx.get(i) + eps);
            final Array fp = values(xx);
            xx.set(i, xx.get(i) - 2.0 * eps);
            final Array fm = values(xx);
            for ( int j = 0; j < fp.size(); j++ ) {
                jac.set(j, i, 0.5 * (fp.get(j) - fm.get(j)) / eps);
            }
            xx.set(i, x.get(i));
        }
    }

    /**
     * Computes the derivatives of the cost function values, and returns the values too.
     */
    public Array valuesAndJacobian(final Matrix jac, final Array x) /* @ReadOnly */ {
        jacobian(jac, x);
        return values(x);
    }

    /**
     * {@link Default} epsilon for finite difference method
     */
    public double finiteDifferenceEpsilon() /* @ReadOnly */ {
        return 1e-8;
    }

    //
    // public abstract methods
    //

    /**
     * Method to overload to compute the cost function value in {@latex$ x }.
     *
     * <p>Default implementation matches C++ v1.42.1
     * {@code ql/math/optimization/costfunction.hpp:38} — RMS over
     * {@link #values}: {@code sqrt(sum(v[i]²)/N)}. Subclasses may override
     * for a custom scalar reduction, but the default is what the optimizers
     * expect (BFGS in particular is sensitive to the magnitude of
     * {@code value}, since its line search uses {@code ||g||²} of the
     * finite-difference gradient).
     */
    public double value(final Array x) /* @ReadOnly */ {
        final Array v = values(x);
        double sum = 0.0;
        for (int i = 0; i < v.size(); ++i) {
            final double vi = v.get(i);
            sum += vi * vi;
        }
        return Math.sqrt(sum / v.size());
    }

    /**
     * Method to overload to compute the cost function values in {@latex$ x }
     */
    public abstract Array values(final Array x) /* @ReadOnly */;

}
