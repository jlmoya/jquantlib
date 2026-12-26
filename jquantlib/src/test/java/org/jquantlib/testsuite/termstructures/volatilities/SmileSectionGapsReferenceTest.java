/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.InterpolatedSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Digital prices and densities of smile sections, from rates to index levels and beyond. Both are difference quotients
 * whose gap follows the strike. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/smile_section_gaps_probe.cpp}.
 */
public class SmileSectionGapsReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/smile_section_gaps");

    private static SmileSection section(final JSONObject in) {
        final String kind = in.getString("kind");
        final double forward = in.getDouble("forward");
        final double volatility = in.getDouble("volatility");
        if (kind.equals("interpolated")) {
            return new InterpolatedSmileSection(1.0, new double[] { 0.9 * forward, forward, 1.1 * forward },
                    new double[] { volatility, volatility, volatility }, forward, new Linear(), new Actual365Fixed(),
                    VolatilityType.ShiftedLognormal, 0.0, false);
        }
        return new FlatSmileSection(1.0, volatility, new Actual365Fixed(), forward,
                kind.equals("normal") ? VolatilityType.Normal : VolatilityType.ShiftedLognormal,
                in.getDouble("shift"));
    }

    private static void compare(final List<String> differences, final String what, final JSONObject cpp,
            final double actual) {
        final double expected = cpp.getDouble("value");
        final double allowed = Math.max(1.0e-14, 1.0e-12 * Math.abs(expected));
        if (!(Math.abs(actual - expected) <= allowed)) {
            differences.add(what + ": " + actual + ", C++ " + expected + ", allowed " + allowed);
        }
    }

    @Test
    public void digitalPricesAndDensitiesMatchCpp() {
        final List<String> differences = new ArrayList<>();
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final SmileSection section = section(in);
            final double strike = in.getDouble("strike");
            final double digitalGap = in.optDouble("gap", 1.0e-5);
            final double densityGap = in.optDouble("gap", 1.0e-4);
            compare(differences, name + "/call", cpp.getJSONObject("call"),
                    section.digitalOptionPrice(strike, Option.Type.Call, 0.9, digitalGap));
            compare(differences, name + "/put", cpp.getJSONObject("put"),
                    section.digitalOptionPrice(strike, Option.Type.Put, 0.9, digitalGap));
            compare(differences, name + "/density", cpp.getJSONObject("density"),
                    section.density(strike, 0.9, densityGap));
        }
        assertEquals(String.join("\n", differences), 0, differences.size());
    }
}
