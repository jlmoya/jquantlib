package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Boost's normal distribution against C++, see maddock_normal_probe. The results may differ by one unit in the last place, because
 * the exponential of the C library is not always correctly rounded and the one used here is.
 */
public class MaddockNormalTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/distributions/maddock_normal");

    @Test
    public void cumulativeMatchesCppToTheLastPlace() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            check(name, new MaddockCumulativeNormal(in.getDouble("average"), in.getDouble("sigma")), in.getJSONArray("x"),
                    ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("cumulative"));
        }
    }

    @Test
    public void inverseMatchesCppToTheLastPlace() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            check(name, new MaddockInverseCumulativeNormal(in.getDouble("average"), in.getDouble("sigma")), in.getJSONArray("p"),
                    ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("inverse"));
        }
    }

    @Test
    public void sigmaMustBePositive() {
        assertThrows(LibraryException.class, () -> new MaddockCumulativeNormal(0.0, 0.0));
        assertThrows(LibraryException.class, () -> new MaddockInverseCumulativeNormal(0.0, 0.0));
    }

    private static void check(final String name, final Ops.DoubleOp f, final JSONArray arguments, final JSONArray expected) {
        int different = 0;
        String first = "";
        for (int i = 0; i < arguments.length(); i++) {
            final double actual = f.op(arguments.getDouble(i));
            if (Math.abs(actual - expected.getDouble(i)) > Math.ulp(expected.getDouble(i))) {
                different++;
                if (first.isEmpty()) {
                    first = " first at " + arguments.getDouble(i) + ": java " + actual + ", C++ " + expected.getDouble(i);
                }
            }
        }
        assertEquals(name + first, 0, different);
    }
}
