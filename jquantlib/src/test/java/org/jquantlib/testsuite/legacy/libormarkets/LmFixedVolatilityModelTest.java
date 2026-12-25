/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.legacy.libormarkets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.legacy.libormarkets.LmFixedVolatilityModel;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link LmFixedVolatilityModel} against C++. Reference:
 * {@code migration-harness/cpp/probes/legacy/libormarketmodels/lm_fixed_volatility_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class LmFixedVolatilityModelTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("legacy/libormarketmodels/lm_fixed_volatility");

    private final String name;

    public LmFixedVolatilityModelTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Array volatilities = toArray(in.getJSONArray("volatilities"));
        final Array startTimes = toArray(in.getJSONArray("start_times"));
        if (!cpp.getString("error").isEmpty()) {
            final LibraryException e = assertThrows(LibraryException.class,
                    () -> new LmFixedVolatilityModel(volatilities, startTimes));
            assertEquals(cpp.getString("error"), e.getMessage());
            return;
        }
        final LmFixedVolatilityModel model = new LmFixedVolatilityModel(volatilities, startTimes);
        assertEquals(cpp.getInt("size"), model.size());
        final JSONArray points = cpp.getJSONArray("points");
        for (int n = 0; n < points.length(); n++) {
            final JSONObject p = points.getJSONObject(n);
            final double t = p.getDouble("t");
            if (!p.getString("error").isEmpty()) {
                assertThrows("t = " + t, LibraryException.class, () -> model.volatility(t));
                assertThrows("t = " + t, LibraryException.class, () -> model.volatility(1, t, new Array(0)));
                continue;
            }
            final Array java = model.volatility(t);
            for (int i = 0; i < model.size(); i++) {
                final String what = "volatility " + i + " at " + t;
                assertEquals(what, p.getJSONArray("volatilities").getDouble(i), java.get(i), 0.0);
                if (!p.getJSONArray("single").isNull(i)) {
                    assertEquals(what, p.getJSONArray("single").getDouble(i), model.volatility(i, t, new Array(0)),
                            0.0);
                }
            }
        }
    }

    private static Array toArray(final JSONArray a) {
        final Array result = new Array(a.length());
        for (int i = 0; i < a.length(); i++) {
            result.set(i, a.getDouble(i));
        }
        return result;
    }
}
