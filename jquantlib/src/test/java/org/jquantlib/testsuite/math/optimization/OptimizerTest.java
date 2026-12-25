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

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Bfgs;
import org.jquantlib.math.optimization.ConjugateGradient;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LBFGSB;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.optimization.Simplex;
import org.junit.Test;

public class OptimizerTest {

    /** C++-name alias for `optimizers.cpp::nestedOptimizationTest`. */
    @Test
    public void nestedOptimizationTest() { testNestedOptimization(); }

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

    /**
     * Faithful port of {@code test-suite/optimizers.cpp:346}
     * {@code BOOST_AUTO_TEST_CASE(nestedOptimizationTest)}.
     *
     * <p>Exercises a nested-optimization pattern where the outer optimizer's
     * cost function itself instantiates and runs an inner LevenbergMarquardt
     * solve. The test is essentially a smoke test: it asserts the run
     * completes without throwing — there is no expected value to compare
     * because the inner solve returns a dummy {@code Array(1, 0)} and the
     * outer cost function's {@code value()} always returns {@code 1.0}.
     *
     * <p>Tolerance tier: exact (no numerical comparison — the test passes
     * if {@code minimize()} returns normally without throwing).
     */
    @Test
    public void testNestedOptimization() {
        System.out.println("::::: " + this.getClass().getSimpleName()
                + "#testNestedOptimization :::::");
        System.out.println("Testing nested optimizations... ");

        final OptimizationBasedCostFunction outerCost =
                new OptimizationBasedCostFunction();
        final NoConstraint constraint = new NoConstraint();
        final Array initialValues = new Array(new double[] { 0.0 });
        final Problem problem = new Problem(outerCost, constraint, initialValues);

        final LevenbergMarquardt optimizationMethod = new LevenbergMarquardt();
        final EndCriteria endCriteria = new EndCriteria(1000, 100, 1e-5, 1e-5, 1e-5);
        // Should complete without throwing — that is the assertion.
        optimizationMethod.minimize(problem, endCriteria);
    }

    /**
     * Outer cost function whose {@code values()} runs a nested
     * LevenbergMarquardt solve on a 1-D polynomial. Matches the C++ helper
     * {@code OptimizationBasedCostFunction} in
     * {@code test-suite/optimizers.cpp:89}.
     */
    private class OptimizationBasedCostFunction extends CostFunction {
        @Override
        public double value(final Array x) {
            return 1.0;
        }

        @Override
        public Array values(final Array x) {
            // dummy nested optimization
            final List<Double> coefficients = new ArrayList<>();
            coefficients.add(1.0);
            coefficients.add(1.0);
            coefficients.add(1.0);
            final OneDimensionalPolynomDegreeN innerCost =
                    new OneDimensionalPolynomDegreeN(coefficients);
            final NoConstraint constraint = new NoConstraint();
            final Array innerInit = new Array(new double[] { 100.0 });
            final Problem innerProblem =
                    new Problem(innerCost, constraint, innerInit);
            final LevenbergMarquardt innerMethod = new LevenbergMarquardt();
            final EndCriteria innerEnd =
                    new EndCriteria(1000, 100, 1e-5, 1e-5, 1e-5);
            innerMethod.minimize(innerProblem, innerEnd);
            // dummy result
            return new Array(new double[] { 0.0 });
        }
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
}
