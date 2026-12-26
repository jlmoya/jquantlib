/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities.equityfx;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationEntry;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationType;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.InterpolationType;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

/**
 * Compares {@link AndreasenHugeVolatilityInterpl} with C++ (probe
 * {@code termstructures/volatility/andreasen_huge_probe.cpp}).
 */
public class AndreasenHugeReferenceTest {

    private static final ReferenceReader REF = ReferenceReader.load("termstructures/volatility/andreasen_huge");

    private final Date today = new Date(4, Month.January, 2018);
    private final DayCounter dc = new Actual365Fixed();
    private final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));

    private Handle<YieldTermStructure> flatRate(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, dc));
    }

    private CalibrationEntry entry(final Option.Type type, final double strike, final int months, final double vol) {
        return new CalibrationEntry(new VanillaOption(new PlainVanillaPayoff(type, strike),
                new EuropeanExercise(today.add(new Period(months, TimeUnit.Months)))), new SimpleQuote(vol));
    }

    private void check(final ReferenceReader.Case reference, final InterpolationType interpolation,
            final CalibrationType calibration) {
        final JSONObject in = reference.inputs();
        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final Object e : in.getJSONArray("entries")) {
            final JSONArray entry = (JSONArray) e;
            calibrationSet.add(entry(Option.Type.Call, entry.getDouble(0), entry.getInt(1), entry.getDouble(2)));
        }
        final AndreasenHugeVolatilityInterpl ah = new AndreasenHugeVolatilityInterpl(calibrationSet, spot,
                flatRate(in.getDouble("r")), flatRate(in.getDouble("q")), interpolation, calibration, 101);

        final JSONObject expected = (JSONObject) reference.expectedRaw();
        int n = 0;
        for (final Object t : in.getJSONArray("times")) {
            for (final Object k : in.getJSONArray("strikes")) {
                final double time = ((Number) t).doubleValue();
                final double strike = ((Number) k).doubleValue();
                final String name = reference.name() + ", t " + time + ", strike " + strike;
                assertClose(name + ", call", expected.getJSONArray("call").getDouble(n),
                        ah.optionPrice(time, strike, Option.Type.Call));
                assertClose(name + ", put", expected.getJSONArray("put").getDouble(n),
                        ah.optionPrice(time, strike, Option.Type.Put));
                assertClose(name + ", local volatility", expected.getJSONArray("localVol").getDouble(n),
                        ah.localVol(time, strike));
                ++n;
            }
        }
        final double[] error = ah.calibrationError();
        assertClose(reference.name() + ", maximum error", expected.getDouble("maxError"), error[1]);
        assertClose(reference.name() + ", average error", expected.getDouble("avgError"), error[2]);
    }

    private static void assertClose(final String message, final double expected, final double calculated) {
        assertTrue(message + ": " + expected + ", " + calculated, Tolerance.tight(calculated, expected));
    }

    @Test
    public void pricesAndLocalVolatilities() {
        for (final InterpolationType interpolation : InterpolationType.values()) {
            for (final CalibrationType calibration : CalibrationType.values()) {
                check(REF.getCase(interpolation + "_" + calibration), interpolation, calibration);
            }
        }
    }

    /** Where the squared local volatility is negative, the local volatility is 0.25 and not zero. */
    @Test
    public void localVolatilityFarFromTheForward() {
        final List<CalibrationEntry> calibrationSet = new ArrayList<>();
        for (final double strike : new double[] { 50, 80, 100, 120, 150 }) {
            calibrationSet.add(entry(Option.Type.Put, strike, 12, 0.18));
        }
        final AndreasenHugeVolatilityInterpl ah = new AndreasenHugeVolatilityInterpl(calibrationSet, spot,
                flatRate(0.02), flatRate(0.0), InterpolationType.CubicSpline, CalibrationType.Put);

        double minimum = Double.MAX_VALUE;
        for (double strike = ah.minStrike(); strike < ah.maxStrike(); strike *= 1.01) {
            minimum = Math.min(minimum, ah.localVol(1.0, strike));
        }
        final JSONObject expected = (JSONObject) REF.getCase("wings").expectedRaw();
        // which nodes are affected depends on rounding errors, so there is no closer comparison
        assertTrue("minimum " + minimum, minimum > 0.5 * expected.getDouble("minimum"));
    }
}
