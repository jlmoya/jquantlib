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

package org.jquantlib.testsuite.math.optimization;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Bfgs;
import org.jquantlib.math.optimization.ConjugateGradient;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LBFGSB;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.optimization.Simplex;
import org.junit.Test;

/**
 * Port of test-suite/optimizers.cpp. {@code nestedOptimizationTest} is in {@link NestedOptimizationTest}.
 */
public class OptimizerTest {

    /**
     * Port of {@code test-suite/optimizers.cpp} {@code BOOST_AUTO_TEST_CASE(test)}: every optimizer has to find the
     * minimum of x^2 + x + 1 from x = -100, and has to say that it converged.
     */
    @Test(timeout = 30_000)
    public void test() {
        final double a = 1;
        final double b = 1;
        final double c = 1;
        final CostFunction costFunction = new OneDimensionalPolynomDegreeN(List.of(c, b, a));
        final double xMinExpected = -b / (2.0 * a);
        final double yMinExpected = -(b * b - 4.0 * a * c) / (4.0 * a);
        final EndCriteria endCriteria = new EndCriteria(10000, 100, 1e-8, 1e-8, 1e-8);

        // steepestDescent is commented out in C++ too
        final Map<String, OptimizationMethod> methods = new LinkedHashMap<>();
        methods.put("Simplex", new Simplex(0.1));
        methods.put("Levenberg Marquardt", new LevenbergMarquardt(1.0e-8, 1.0e-8, 1.0e-8));
        methods.put("Levenberg Marquardt (cost function's jacobian)",
                new LevenbergMarquardt(1.0e-8, 1.0e-8, 1.0e-8, true));
        methods.put("Conjugate Gradient", new ConjugateGradient());
        methods.put("BFGS", new Bfgs());
        methods.put("L-BFGS-B", new LBFGSB());

        final Problem problem = new Problem(costFunction, new NoConstraint(), new Array(new double[] { -100.0 }));
        methods.forEach((name, method) -> {
            problem.setCurrentValue(new Array(new double[] { -100.0 }));
            final EndCriteria.Type result = method.minimize(problem, endCriteria);
            final double x = problem.currentValue().get(0);
            final double y = problem.values(problem.currentValue()).get(0);

            final boolean completed = result != EndCriteria.Type.None && result != EndCriteria.Type.MaxIterations
                    && result != EndCriteria.Type.Unknown;
            final boolean correct = Math.abs(x - xMinExpected) <= endCriteria.getRootEpsilon()
                    || Math.abs(y - yMinExpected) <= endCriteria.getFunctionEpsilon();
            assertTrue(name + ": x=" + x + " (expected " + xMinExpected + "), y=" + y + " (expected " + yMinExpected
                    + "), ended with " + result, completed && correct);
        });
    }

    private class OneDimensionalPolynomDegreeN extends CostFunction {

        private final List<Double> coefficients_;
        private final int polynominalDegree_;

        public OneDimensionalPolynomDegreeN(final List<Double> coefficients) {
            this.coefficients_ = coefficients;
            this.polynominalDegree_ = coefficients.size() - 1;
        }

        @Override
        public double value(final Array x) {
            if (x.size() != 1)
                throw new IllegalArgumentException("Independent variable must be 1 dimensional");
            double y = 0;
            for (int i = 0; i <= polynominalDegree_; ++i) {
                y += coefficients_.get(i) * Math.pow(x.first(), i);
            }
            return y;
        }

        @Override
        public Array values(final Array x) {
            if (x.size() != 1)
                throw new IllegalArgumentException("Independent variable must be 1 dimensional");
            final Array y = new Array(1);
            y.set(0, value(x));
            return y;
        }
    }

    /** The simplex refuses to start outside the constraint, as in C++. */
    @Test
    public void simplexRefusesAnUnfeasibleStart() {
        final CostFunction costFunction = new OneDimensionalPolynomDegreeN(List.of(1.0, 1.0, 1.0));
        final Problem problem =
                new Problem(costFunction, new PositiveConstraint(), new Array(new double[] { -100.0 }));
        final LibraryException e = assertThrows(LibraryException.class, () -> new Simplex(0.1).minimize(problem,
                new EndCriteria(10000, 100, 1e-8, 1e-8, 1e-8)));
        assertTrue(e.getMessage(), e.getMessage().startsWith("Initial guess "));
        assertTrue(e.getMessage(), e.getMessage().endsWith(" is not in the feasible region."));
    }
}
