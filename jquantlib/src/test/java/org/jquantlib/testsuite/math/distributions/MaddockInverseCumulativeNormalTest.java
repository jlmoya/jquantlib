/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Maddock's inverse cumulative normal distribution against C++. Reference:
 * {@code migration-harness/cpp/probes/math/distributions/maddock_inverse_normal_probe.cpp}.
 */
public class MaddockInverseCumulativeNormalTest {

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/distributions/maddock_inverse_normal");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final MaddockInverseCumulativeNormal f =
                    new MaddockInverseCumulativeNormal(in.getDouble("average"), in.getDouble("sigma"));
            final double x = in.getDouble("x");
            if ("throws".equals(reference.getCase(name).expectedRaw())) {
                assertThrows("x = " + x, LibraryException.class, () -> f.op(x));
                continue;
            }
            final double cpp = reference.getCase(name).expectedDouble();
            assertTrue("x = " + x + ": " + f.op(x) + ", C++ " + cpp, Tolerance.tight(f.op(x), cpp));
        }
    }
}
