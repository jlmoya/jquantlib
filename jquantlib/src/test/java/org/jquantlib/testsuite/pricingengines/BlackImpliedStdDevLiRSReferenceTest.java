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
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The Li-Radoicic-Stefanica implied standard deviation against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/blackformula/implied_std_dev_li_rs_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BlackImpliedStdDevLiRSReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/blackformula/implied_std_dev_li_rs");

    private final String name;

    public BlackImpliedStdDevLiRSReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static double implied(final JSONObject in) {
        return BlackFormula.blackFormulaImpliedStdDevLiRS(type(in), in.getDouble("strike"), in.getDouble("forward"),
                in.getDouble("price"), in.getDouble("discount"), in.getDouble("displacement"), guess(in),
                in.getDouble("omega"), in.getDouble("accuracy"), in.getInt("max_iterations"));
    }

    private static double impliedFromPayoff(final JSONObject in) {
        return BlackFormula.blackFormulaImpliedStdDevLiRS(
                new PlainVanillaPayoff(type(in), in.getDouble("strike")), in.getDouble("forward"),
                in.getDouble("price"), in.getDouble("discount"), in.getDouble("displacement"), guess(in),
                in.getDouble("omega"), in.getDouble("accuracy"), in.getInt("max_iterations"));
    }

    private static Option.Type type(final JSONObject in) {
        return in.getBoolean("call") ? Option.Type.Call : Option.Type.Put;
    }

    private static double guess(final JSONObject in) {
        return in.isNull("guess") ? Constants.NULL_REAL : in.getDouble("guess");
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        if (name.startsWith("defaults/")) {
            matchesCppDefaults(in, (JSONObject) REFERENCE.getCase(name).expectedRaw());
            return;
        }
        if ("throws".equals(REFERENCE.getCase(name).expectedRaw())) {
            assertThrows(LibraryException.class, () -> implied(in));
            return;
        }
        final double cpp = REFERENCE.getCase(name).expectedDouble();
        final double java = implied(in);
        assertEquals(java, impliedFromPayoff(in), 0.0);
        // so little time value is left that the last digit of the price moves the ninth of the result
        final double exercise = in.getDouble("discount")
                * (in.getBoolean("call") ? 1.0 : -1.0) * (in.getDouble("forward") - in.getDouble("strike"));
        final boolean illConditioned = exercise > 0.0 && in.getDouble("price") - exercise < 1.0e-9 * exercise;
        assertTrue(in + ": " + java + ", C++ " + cpp,
                illConditioned ? Tolerance.loose(java, cpp) : Tolerance.tight(java, cpp));
    }

    private static void matchesCppDefaults(final JSONObject in, final JSONObject cpp) {
        final double strike = in.getDouble("strike");
        final double forward = in.getDouble("forward");
        final double price = in.getDouble("price");
        final double[] java = {BlackFormula.blackFormulaImpliedStdDevLiRS(type(in), strike, forward, price),
                BlackFormula.blackFormulaImpliedStdDevLiRS(type(in), strike, forward, price, 0.95),
                BlackFormula.blackFormulaImpliedStdDevLiRS(type(in), strike, forward, price, 0.95, 3.0)};
        for (int i = 0; i < java.length; i++) {
            final double value = cpp.getDouble(Integer.toString(i + 4));
            assertTrue(i + 4 + " arguments: " + java[i] + ", C++ " + value, Tolerance.tight(java[i], value));
        }
    }
}
