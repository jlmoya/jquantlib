/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import org.jquantlib.math.Constants;
import org.jquantlib.math.integrals.GaussKronrodNonAdaptive;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@code DBL_MIN} is the smallest normal number, not the smallest subnormal one like {@code Double.MIN_VALUE}. A
 * missing number is the largest {@code float}, so it differs from {@code QL_MAX_REAL}.
 * Reference: {@code migration-harness/cpp/probes/math/smallest_positive_probe.cpp}.
 */
public class SmallestPositiveTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/smallest_positive");

    private final CppComparison comparison = new CppComparison();

    @Test
    public void limits() throws ReflectiveOperationException {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("limits").expectedRaw();
        for (final String name : cpp.keySet()) {
            comparison.exact(name, Constants.class.getField(name).getDouble(null), cpp.getDouble(name));
        }
        comparison.verify();
    }

    /** For a tiny integrand the estimate of the error has no lower bound. */
    @Test
    public void errorOfTheKronrodIntegral() {
        for (final String name : REFERENCE.caseNames()) {
            if (!name.equals("limits")) {
                final double scale = REFERENCE.getCase(name).inputs().getDouble("scale");
                final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                final GaussKronrodNonAdaptive integral = new GaussKronrodNonAdaptive(1.0e-15, 100, 1.0e-15);
                final double value = integral.op(x -> scale * Math.sqrt(x), 1.0, 3.0);
                comparison.relative(name + " value", value, cpp.getDouble("value"), 1.0e-12);
                comparison.relative(name + " error", integral.absoluteError(), cpp.getDouble("error"), 1.0e-12);
                comparison.exact(name + " evaluations", integral.numberOfEvaluations(), cpp.getInt("evaluations"));
            }
        }
        comparison.verify();
    }
}
