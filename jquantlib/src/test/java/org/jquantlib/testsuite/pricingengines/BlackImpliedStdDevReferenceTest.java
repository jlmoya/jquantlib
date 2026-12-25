/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The exact and approximated implied standard deviations of the Black formula against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/blackformula/implied_std_dev_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BlackImpliedStdDevReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/blackformula/implied_std_dev");

    private final String name;

    public BlackImpliedStdDevReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private double value(final JSONObject in) {
        final double strike = in.getDouble("strike");
        final double forward = in.getDouble("forward");
        final double discount = in.getDouble("discount");
        final double displacement = in.getDouble("displacement");
        final String function = name.substring(0, name.indexOf('/'));
        if (function.equals("derivative"))
            return BlackFormula.blackFormulaStdDevDerivative(strike, forward, in.getDouble("std_dev"), discount,
                    displacement);
        if (function.equals("second-derivative"))
            return BlackFormula.blackFormulaStdDevSecondDerivative(strike, forward, in.getDouble("std_dev"), discount,
                    displacement);
        final Option.Type type = in.getBoolean("call") ? Option.Type.Call : Option.Type.Put;
        final double price = in.getDouble("price");
        switch (function) {
        case "approximation":
            return BlackFormula.blackFormulaImpliedStdDevApproximation(type, strike, forward, price, discount,
                    displacement);
        case "rs":
            return BlackFormula.blackFormulaImpliedStdDevApproximationRS(type, strike, forward, price, discount,
                    displacement);
        case "chambers":
            return BlackFormula.blackFormulaImpliedStdDevChambers(type, strike, forward, price,
                    in.getDouble("atm_price"), discount, displacement);
        case "exact":
            return BlackFormula.blackFormulaImpliedStdDev(type, strike, forward, price, discount,
                    in.isNull("guess") ? Double.NaN : in.getDouble("guess"), in.getDouble("accuracy"), displacement,
                    in.getInt("max_iterations"));
        default:
            throw new AssertionError(function);
        }
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Object expected = REFERENCE.getCase(name).expectedRaw();
        if ("throws".equals(expected)) {
            // the solvers of this library report too many evaluations with an exception of their own
            final Class<? extends RuntimeException> type =
                    in.optInt("max_iterations", 100) < 100 ? ArithmeticException.class : LibraryException.class;
            assertThrows(type, () -> value(in));
            return;
        }
        final double java = value(in);
        if (expected instanceof String) {
            assertEquals(expected, Double.toString(java));
            return;
        }
        final double cpp = REFERENCE.getCase(name).expectedDouble();
        assertTrue(in + ": " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }
}
