/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.randomnumbers;

import org.jquantlib.math.randomnumbers.HaltonRsg;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Halton sequences with and without random start and random shift. Reference:
 * {@code migration-harness/cpp/probes/python/math_halton.cpp}.
 */
public class HaltonRsgReferenceTest {

    @Test
    public void matchesCpp() {
        final CppComparison comparison = new CppComparison();
        for (final Object o : ReferenceReader.load("python/math_halton").getCase("cases").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final HaltonRsg rsg = new HaltonRsg(cpp.getInt("dimension"), cpp.getLong("seed"),
                    cpp.getBoolean("random_start"), cpp.getBoolean("random_shift"));
            final String name = "dimension " + rsg.dimension() + ", seed " + cpp.getLong("seed") + ", start "
                    + cpp.getBoolean("random_start") + ", shift " + cpp.getBoolean("random_shift");
            comparison.exact(name + ", dimension", rsg.dimension(), cpp.getInt("dimension"));
            comparison.exact(name + ", before", rsg.lastSequence().value,
                    CppComparison.numbers(cpp.getJSONArray("before")));
            final JSONArray points = cpp.getJSONArray("points");
            for (int n = 1; n <= 1000; n++) {
                final double[] java = rsg.nextSequence().value;
                if (n <= 5 || n == 1000) {
                    comparison.exact(name + ", point " + n, java,
                            CppComparison.numbers(points.getJSONArray(n == 1000 ? 5 : n - 1)));
                }
            }
        }
        comparison.verify();
    }
}
