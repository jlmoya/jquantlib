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
package org.jquantlib.math.optimization;

import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;

/**
 * Base class of the methods that search along a line: {@link ConjugateGradient}, {@link SteepestDescent} and
 * {@link Bfgs}. They share this loop and differ only in how they choose the next direction.
 * <p>
 * Port of {@code ql/math/optimization/linesearchbasedmethod.{hpp,cpp}}. As in C++, the line search keeps its last
 * gradient between calls to {@link #minimize}, so a method object that is used twice may follow a different path than
 * a new one.
 */
public abstract class LineSearchBasedMethod extends OptimizationMethod {

    /** line search */
    protected final LineSearch lineSearch_;

    /** @param lineSearch the line search, or null for {@link ArmijoLineSearch} */
    protected LineSearchBasedMethod(final LineSearch lineSearch) {
        lineSearch_ = lineSearch != null ? lineSearch : new ArmijoLineSearch();
    }

    /**
     * Computes the new search direction.
     *
     * @param gold2       squared norm of the previous gradient
     * @param oldGradient previous gradient
     */
    protected abstract Array getUpdatedDirection(Problem P, double gold2, Array oldGradient);

    @Override
    public EndCriteria.Type minimize(final Problem P, final EndCriteria endCriteria) {
        final double ftol = endCriteria.getFunctionEpsilon();
        // C++ passes this as the counter of stationary iterations, so the check below succeeds at once
        final int[] maxStationaryStateIterations = { endCriteria.getMaxStationaryStateIterations() };
        final EndCriteria.Type[] ecType = { EndCriteria.Type.None };
        P.reset();
        Array x = P.currentValue();
        int iterationNumber = 0;
        boolean done = false;

        // classical initial value for line-search step
        double t = 1.0;
        Array prevGradient = new Array(x.size());
        P.setFunctionValue(P.valueAndGradient(prevGradient, x));
        P.setGradientNormValue(prevGradient.dotProduct(prevGradient));
        lineSearch_.setSearchDirection(prevGradient.mul(-1.0));

        boolean firstTime = true;
        do {
            if ( !firstTime ) {
                prevGradient = lineSearch_.lastGradient();
            }
            t = lineSearch_.evaluate(P, ecType, endCriteria, t);
            // don't throw: it can fail just because maxIterations exceeded
            if ( lineSearch_.succeed() ) {
                // new point and function value
                x = lineSearch_.lastX();
                final double fold = P.functionValue();
                P.setFunctionValue(lineSearch_.lastFunctionValue());

                // orthogonalization coefficient
                final double gold2 = P.gradientNormValue();
                P.setGradientNormValue(lineSearch_.lastGradientNorm2());

                lineSearch_.setSearchDirection(getUpdatedDirection(P, gold2, prevGradient));

                // Numerical Recipes exit strategy on fx (see NR in C++, p.423)
                final double fnew = P.functionValue();
                final double fdiff =
                        2.0 * Math.abs(fnew - fold) / (Math.abs(fnew) + Math.abs(fold) + Constants.QL_EPSILON);
                if ( fdiff < ftol || endCriteria.checkMaxIterations(iterationNumber, ecType) ) {
                    endCriteria.checkStationaryFunctionValue(0.0, 0.0, maxStationaryStateIterations, ecType);
                    endCriteria.checkMaxIterations(iterationNumber, ecType);
                    return ecType[0];
                }
                P.setCurrentValue(x);
                ++iterationNumber;
                firstTime = false;
            } else {
                done = true;
            }
        } while ( !done );
        P.setCurrentValue(x);
        return ecType[0];
    }
}
