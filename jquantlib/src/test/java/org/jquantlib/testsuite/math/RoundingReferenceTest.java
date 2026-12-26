/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import org.jquantlib.math.Rounding;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Large amounts and all precisions, compared with C++. */
public class RoundingReferenceTest {

    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/rounding");
        for (final String name : reference.caseNames()) {
            final ReferenceReader.Case c = reference.getCase(name);
            final JSONObject in = c.inputs();
            final JSONArray values = in.getJSONArray("values");
            final Rounding rounding = new Rounding(in.getInt("precision"), Rounding.Type.valueOf(in.getString("type")),
                    in.getInt("digit"));
            check.values(name, c.expectedRaw(), () -> {
                final double[] rounded = new double[values.length()];
                for (int i = 0; i < rounded.length; i++) {
                    rounded[i] = rounding.operator(values.getDouble(i));
                }
                return rounded;
            });
        }
        check.assertNoDifference();
    }
}
