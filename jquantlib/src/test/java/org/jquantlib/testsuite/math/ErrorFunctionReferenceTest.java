/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import org.jquantlib.math.ErrorFunction;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * The error function on every branch of its algorithm. Reference:
 * {@code migration-harness/cpp/probes/python/math_errorfunction.cpp}.
 */
public class ErrorFunctionReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/math_errorfunction");

    private final ErrorFunction erf = new ErrorFunction();
    private final CppComparison comparison = new CppComparison();

    @Test
    public void matchesCpp() {
        for (final Object o : REFERENCE.getCase("values").expectedArray()) {
            final double[] cpp = CppComparison.numbers((JSONArray) o);
            comparison.relative("erf(" + cpp[0] + ")", erf.op(cpp[0]), cpp[1], 1.0e-12);
            comparison.relative("erf(-" + cpp[0] + ")", erf.op(-cpp[0]), cpp[2], 1.0e-12);
        }
        comparison.verify();
    }

    @Test
    public void infinitiesAndNan() {
        final double[] cpp = CppComparison.numbers(REFERENCE.getCase("at_infinity").expectedArray());
        comparison.exact("erf(inf)", erf.op(Double.POSITIVE_INFINITY), cpp[0]);
        comparison.exact("erf(-inf)", erf.op(Double.NEGATIVE_INFINITY), cpp[1]);
        comparison.exact("erf(NaN)", erf.op(Double.NaN),
                CppComparison.number(REFERENCE.getCase("at_nan").expectedRaw()));
        comparison.verify();
    }
}
