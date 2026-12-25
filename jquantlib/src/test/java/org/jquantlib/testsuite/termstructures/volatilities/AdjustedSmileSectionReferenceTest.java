/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.NoArbSabrSmileSection;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.volatilities.AtmAdjustedSmileSection;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Smile sections with another at-the-money level, over sources with their own density, a fixed and a moving reference
 * date, and volatilities converted between types. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/adjusted_smile_section_probe.cpp}.
 */
public class AdjustedSmileSectionReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/adjusted_smile_section");
    private static final double[] SABR = {0.026, 0.5, 0.4, -0.1};

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private int values;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private void check(final String name, final Object expected, final Supplier<Object> f) {
        values++;
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        // differences of prices divided by a gap: C++ moves by 5e-9 when the last bit of the strike changes
        final boolean loose = name.endsWith("density") || name.endsWith("digitalOptionPrice");
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? (loose ? Tolerance.loose(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                        : Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue()))
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private static SmileSection source(final String name) {
        final Date expiry = new Date(15, Month.May, 2028);
        final VolatilityType lognormal = VolatilityType.ShiftedLognormal;
        return switch (name) {
            case "noArbSabr" -> new NoArbSabrSmileSection(2.0, 0.03, SABR);
            case "sabrOnTime" -> new SabrSmileSection(2.0, 0.03, SABR, 0.01, lognormal);
            case "sabrFixed" -> new SabrSmileSection(expiry, 0.03, SABR, new Date(1, Month.April, 2026),
                    new Actual365Fixed(), 0.0, lognormal);
            case "sabrMoving" -> new SabrSmileSection(expiry, 0.03, SABR);
            case "flat" -> new FlatSmileSection(expiry, 0.2, new Actual365Fixed(), new Date(15, Month.May, 2026), 0.03);
            default -> new FlatSmileSection(2.0, 0.01, new Actual365Fixed(), 0.03, VolatilityType.Normal, 0.0);
        };
    }

    @Test
    public void adjustedSections() {
        for (final String name : REFERENCE.caseNames()) {
            settings.setEvaluationDate(new Date(15, Month.May, 2026));
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            final JSONObject e = (JSONObject) c.expectedRaw();
            final String kind = c.inputs().getString("kind");
            final SmileSection source = source(c.inputs().getString("source"));
            final SmileSection a = "same".equals(kind) ? new AtmAdjustedSmileSection(source)
                    : new AtmAdjustedSmileSection(source, 0.035, "recentred".equals(kind));
            final JSONArray rows = e.getJSONArray("values");
            for (int i = 0; i < rows.length(); i++) {
                final JSONObject v = rows.getJSONObject(i);
                final double k = v.getDouble("strike");
                final Option.Type put = Option.Type.Put;
                final String at = name + "/" + k + "/";
                check(at + "volatility", v.get("volatility"), () -> a.volatility(k));
                check(at + "variance", v.get("variance"), () -> a.variance(k));
                check(at + "optionPrice", v.get("optionPrice"), () -> a.optionPrice(k, put, 0.95));
                check(at + "digitalOptionPrice", v.get("digitalOptionPrice"),
                        () -> a.digitalOptionPrice(k, put, 0.95, 1.0e-5));
                check(at + "vega", v.get("vega"), () -> a.vega(k, 0.95));
                check(at + "density", v.get("density"), () -> a.density(k));
                check(at + "densityWithGap", v.get("densityWithGap"), () -> a.density(k, 0.95, 1.0e-3));
                check(at + "normal", v.get("normal"), () -> a.volatility(k, VolatilityType.Normal));
                check(at + "shifted", v.get("shifted"),
                        () -> a.volatility(k, VolatilityType.ShiftedLognormal, 0.02));
            }
            check(name + "/atmLevel", e.get("atmLevel"), a::atmLevel);
            check(name + "/exerciseDate", e.get("exerciseDate"), () -> (int) a.exerciseDate().serialNumber());
            check(name + "/exerciseTime", e.get("exerciseTime"), a::exerciseTime);
            check(name + "/referenceDate", e.get("referenceDate"), () -> (int) a.referenceDate().serialNumber());
            check(name + "/variance at the money", a.variance(a.atmLevel()), a::variance);
            settings.setEvaluationDate(settings.evaluationDate().add(40));
            check(name + "/laterExerciseTime", e.get("laterExerciseTime"), a::exerciseTime);
            check(name + "/laterReferenceDate", e.get("laterReferenceDate"),
                    () -> (int) a.referenceDate().serialNumber());
            check(name + "/laterVariance", e.get("laterVariance"), () -> a.variance(0.05));
        }
        assertEquals(failures.size() + " of " + values + " differ: " + failures, 0, failures.size());
        assertEquals(18 * 44, values);
    }
}
