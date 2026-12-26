package org.jquantlib.testsuite.math.integrals;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.ExpSinhIntegral;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;
import org.junit.Test;

/** {@link ExpSinhIntegral} against C++, see exp_sinh_integral_probe. */
public class ExpSinhIntegralTest {

    private static final double INF = Constants.QL_MAX_REAL;

    private static Ops.DoubleOp function(final String name) {
        return switch (name) {
        case "x_exp" -> x -> x * Math.exp(-x);
        case "rational" -> x -> 1.0 / ((1.0 + x) * (1.0 + x));
        case "singular" -> x -> Math.exp(-x) / Math.sqrt(x);
        case "oscillating" -> x -> Math.cos(3.0 * x) * Math.exp(-x);
        case "peak" -> x -> Math.exp(-(x - 5.0) * (x - 5.0));
        case "step" -> x -> x < 1.1 ? 1.0 : 0.0;
        case "zero" -> x -> 0.0;
        case "gauss" -> x -> Math.exp(-x * x);
        default -> throw new IllegalArgumentException(name);
        };
    }

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("math/integrals/exp_sinh_integral");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final ExpSinhIntegral integral = new ExpSinhIntegral(in.getDouble("tolerance"), in.getInt("refinements"));
            final double value = integral.op(function(in.getString("function")), in.getDouble("a"), in.getDouble("b"));

            assertEquals(name + " evaluations", expected.getInt("evaluations"), integral.numberOfEvaluations());
            assertTrue(name + ": expected " + expected.getDouble("value") + ", got " + value,
                    Tolerance.tight(value, expected.getDouble("value")));
            // the error is a difference of two estimates
            assertTight(name + " error", expected.getDouble("error"), integral.absoluteError(), 1e-14 * Math.max(1.0, Math.abs(value)));
        }
    }

    @Test
    public void halfLineOverloadGivesTheSame() {
        final ExpSinhIntegral integral = new ExpSinhIntegral();
        final double expected = integral.op(function("x_exp"), 0.0, INF);
        final int evaluations = integral.numberOfEvaluations();
        assertEquals(expected, integral.integrate(function("x_exp")), 0.0);
        assertEquals(evaluations, integral.numberOfEvaluations());
    }

    @Test
    public void rejectsOtherIntervals() {
        final ExpSinhIntegral integral = new ExpSinhIntegral();
        assertThrows(LibraryException.class, () -> integral.op(function("gauss"), 0.0, 1.0));
        assertThrows(LibraryException.class, () -> integral.op(function("gauss"), -INF, INF));
        assertThrows(LibraryException.class, () -> integral.op(x -> x < 1.0 ? 1.0 : Double.NaN, 0.0, INF));
    }
}
