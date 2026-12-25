/*
 Copyright (C) 2026 JQuantLib migration contributors.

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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Port of test-suite/optimizers.cpp::nestedOptimizationTest: a cost function
 * whose {@code values()} runs an optimisation of its own. The C++ test only
 * runs it, so what both optimisations give is compared with
 * {@code migration-harness/cpp/probes/math/optimization/nested_optimization_probe.cpp}.
 */
public class NestedOptimizationTest {

    public NestedOptimizationTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /**
     * 1-D polynomial of degree N, mirroring C++
     * {@code OneDimensionalPolynomialDegreeN}.
     */
    private static final class OneDimensionalPolynomialDegreeN extends CostFunction {
        private final Array coefficients;
        private final int polynomialDegree;

        OneDimensionalPolynomialDegreeN(final Array coefficients) {
            this.coefficients = coefficients;
            this.polynomialDegree = coefficients.size() - 1;
        }

        @Override
        public double value(final Array x) {
            QL.require(x.size() == 1, "independent variable must be 1 dimensional");
            double y = 0.0;
            for (int i = 0; i <= polynomialDegree; ++i) {
                y += coefficients.get(i) * Math.pow(x.get(0), i);
            }
            return y;
        }

        @Override
        public Array values(final Array x) {
            QL.require(x.size() == 1, "independent variable must be 1 dimensional");
            return new Array(new double[] { value(x) });
        }
    }

    /**
     * Outer cost function whose values() runs a nested LM optimisation,
     * mirroring C++ {@code OptimizationBasedCostFunction}.
     */
    private static final class OptimizationBasedCostFunction extends CostFunction {
        private final List<Problem> innerProblems = new ArrayList<>();
        private final List<EndCriteria.Type> innerTypes = new ArrayList<>();

        @Override
        public double value(final Array x) {
            return 1.0;
        }

        @Override
        public Array values(final Array x) {
            // Nested 1D LM optimisation with known minimum at -0.5
            final Array coeffs = new Array(new double[] { 1.0, 1.0, 1.0 });
            final OneDimensionalPolynomialDegreeN inner =
                    new OneDimensionalPolynomialDegreeN(coeffs);
            final NoConstraint constraint = new NoConstraint();
            final Array initialValues = new Array(new double[] { 100.0 });
            final Problem problem = new Problem(inner, constraint, initialValues);
            final LevenbergMarquardt optimizer = new LevenbergMarquardt();
            final EndCriteria endCriteria = new EndCriteria(1000, 100, 1e-5, 1e-5, 1e-5);
            innerTypes.add(optimizer.minimize(problem, endCriteria));
            innerProblems.add(problem);
            return new Array(new double[] { 0.0 });
        }
    }

    private static void check(final String which, final JSONObject cpp, final Problem problem,
            final EndCriteria.Type type) {
        assertEquals(which + " end criteria", cpp.getString("end_criteria"), type.toString());
        final double x = problem.currentValue().get(0);
        assertTrue(which + " x " + x + ", C++ " + cpp.getDouble("x"), Tolerance.tight(x, cpp.getDouble("x")));
        final double value = problem.functionValue();
        assertTrue(which + " function value " + value + ", C++ " + cpp.getDouble("function_value"),
                Tolerance.tight(value, cpp.getDouble("function_value")));
        assertEquals(which + " function evaluations", cpp.getInt("function_evaluations"),
                problem.functionEvaluation());
        assertEquals(which + " gradient evaluations", cpp.getInt("gradient_evaluations"),
                problem.gradientEvaluation());
    }

    @Test
    public void nestedOptimizationTest() {
        QL.info("Testing nested optimizations...");

        final OptimizationBasedCostFunction outerCost = new OptimizationBasedCostFunction();
        final NoConstraint constraint = new NoConstraint();
        final Array initialValues = new Array(new double[] { 0.0 });
        final Problem problem = new Problem(outerCost, constraint, initialValues);
        final LevenbergMarquardt optimizer = new LevenbergMarquardt();
        final EndCriteria endCriteria = new EndCriteria(1000, 100, 1e-5, 1e-5, 1e-5);
        final EndCriteria.Type type = optimizer.minimize(problem, endCriteria);

        final JSONObject cpp = (JSONObject) ReferenceReader.load("math/optimization/nested_optimization")
                .getCase("nested").expectedRaw();
        check("outer", cpp.getJSONObject("outer"), problem, type);
        final JSONArray inner = cpp.getJSONArray("inner");
        assertEquals("inner optimisations", inner.length(), outerCost.innerProblems.size());
        for (int i = 0; i < inner.length(); ++i) {
            check("inner " + i, inner.getJSONObject(i), outerCost.innerProblems.get(i), outerCost.innerTypes.get(i));
        }
    }
}
