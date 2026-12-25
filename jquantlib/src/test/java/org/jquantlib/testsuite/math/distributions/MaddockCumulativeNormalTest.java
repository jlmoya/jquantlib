/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Maddock's cumulative normal distribution against C++. Reference:
 * {@code migration-harness/cpp/probes/math/distributions/maddock_cumulative_normal_probe.cpp}.
 */
public class MaddockCumulativeNormalTest {

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/distributions/maddock_cumulative_normal");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final MaddockCumulativeNormal f =
                    new MaddockCumulativeNormal(in.getDouble("average"), in.getDouble("sigma"));
            final double x = Double.parseDouble(in.get("x").toString());
            if ("throws".equals(reference.getCase(name).expectedRaw())) {
                assertThrows("x = " + x, LibraryException.class, () -> f.op(x));
                continue;
            }
            // relative only: far down the tail an absolute tolerance would accept anything
            final double cpp = reference.getCase(name).expectedDouble();
            assertEquals("x = " + x, cpp, f.op(x), 1.0e-12 * cpp);
        }
    }
}
