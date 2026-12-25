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
import java.util.function.DoubleSupplier;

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
 * The implied volatilities of the Bachelier formula against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/blackformula/bachelier_implied_vol_grid_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BachelierImpliedVolReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/blackformula/bachelier_implied_vol_grid");

    private final JSONObject in;
    private final JSONObject expected;

    public BachelierImpliedVolReferenceTest(final String name) {
        this.in = REFERENCE.getCase(name).inputs();
        this.expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void exactMatchesCpp() {
        check("exact", () -> BlackFormula.bachelierBlackFormulaImpliedVol(
                in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, in.getDouble("strike"),
                in.getDouble("forward"), in.getDouble("tte"), in.getDouble("price"), in.getDouble("discount")));
    }

    @Test
    public void choiMatchesCpp() {
        check("choi", () -> BlackFormula.bachelierBlackFormulaImpliedVolChoi(
                in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, in.getDouble("strike"),
                in.getDouble("forward"), in.getDouble("tte"), in.getDouble("price"), in.getDouble("discount")));
    }

    private void check(final String name, final DoubleSupplier f) {
        final Object cpp = expected.get(name);
        if ("throws".equals(cpp)) {
            assertThrows(in.toString(), LibraryException.class, f::getAsDouble);
        } else if (cpp instanceof String) {
            assertEquals(in.toString(), cpp, Double.toString(f.getAsDouble()));
        } else {
            final double value = ((Number) cpp).doubleValue();
            assertTrue(in + ": " + f.getAsDouble() + ", C++ " + value, Tolerance.tight(f.getAsDouble(), value));
        }
    }
}
