/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.optimization;

import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.Derivative;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.solvers1D.Newton;
import org.jquantlib.math.solvers1D.NewtonSafe;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * What optimizers and solvers say when they refuse their arguments, against C++. Reference:
 * {@code migration-harness/cpp/probes/math/optimization/optimization_messages_probe.cpp}.
 */
public class OptimizationMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/optimization/optimization_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static final Derivative WITHOUT_DERIVATIVE = new Derivative() {
        @Override
        public double op(final double x) {
            return x * x - 2.0;
        }

        @Override
        public double derivative(final double x) {
            return Constants.NULL_REAL;
        }
    };

    @Test
    public void optimizersAndSolvers() {
        final CostFunction square = new CostFunction() {
            @Override
            public double value(final Array x) {
                return x.get(0) * x.get(0);
            }

            @Override
            public Array values(final Array x) {
                return x.mul(x);
            }
        };
        refused("problem, empty constraint", () -> new Problem(square, new Constraint() { }, new Array(1).fill(1.0)));
        refused("newton, no derivative", () -> new Newton().solve(WITHOUT_DERIVATIVE, 1.0e-8, 1.5, 0.0, 3.0));
        refused("safe newton, no derivative",
                () -> new NewtonSafe().solve(WITHOUT_DERIVATIVE, 1.0e-8, 1.5, 0.0, 3.0));
        check.assertNoDifference();
    }
}
