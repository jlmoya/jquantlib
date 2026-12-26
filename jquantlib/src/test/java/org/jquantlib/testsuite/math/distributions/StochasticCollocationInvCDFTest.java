package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertTrue;

import java.util.Collection;

import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.StochasticCollocationInvCDF;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/** Stochastic collocation against C++, see stochastic_collocation_probe. */
@RunWith(Parameterized.class)
public class StochasticCollocationInvCDFTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/distributions/stochastic_collocation");

    /**
     * The interpolation adds terms as large as 11.5 that nearly cancel in the tails: moving the nodes of C++ by their
     * last bit moves its own result by up to 1.7e-13.
     */
    private static final double CANCELLATION = 2.0e-13;

    private final String name;

    public StochasticCollocationInvCDFTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Ops.DoubleOp target = "lognormal".equals(in.getString("target"))
                ? u -> Math.exp(0.1 + 0.25 * new InverseCumulativeNormal().op(u))
                : u -> -Math.log(1.0 - u);
        final String tail = in.getString("tail");
        final StochasticCollocationInvCDF f = new StochasticCollocationInvCDF(target, in.getInt("order"),
                "max".equals(tail) ? 0.99999 : Constants.NULL_REAL, "min".equals(tail) ? 0.0001 : Constants.NULL_REAL);

        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check("by_probability", f, in.getJSONArray("u"), expected);
        check("by_value", f::value, in.getJSONArray("x"), expected);
    }

    private void check(final String what, final Ops.DoubleOp f, final JSONArray at, final JSONObject expected) {
        for (int i = 0; i < at.length(); i++) {
            final double want = expected.getJSONArray(what).getDouble(i);
            final double got = f.op(at.getDouble(i));
            assertTrue(name + " " + what + " at " + at.getDouble(i) + ": expected " + want + ", got " + got,
                    Tolerance.tight(got, want) || Math.abs(got - want) <= CANCELLATION);
        }
    }
}
