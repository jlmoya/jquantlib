/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.HazardRateStructure;
import org.jquantlib.termstructures.credit.InterpolatedDefaultDensityCurve;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.InterpolatedSurvivalProbabilityCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The jumps of default and yield curves, against C++: which ones count, what is refused, and what happens to them when
 * the evaluation date moves. Reference:
 * {@code migration-harness/cpp/probes/termstructures/credit/credit_jumps_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CreditJumpsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/credit/credit_jumps");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final DayCounter DC = new Actual365Fixed();

    private final String name;
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();

    public CreditJumpsReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static void check(final String message, final double expected, final double actual) {
        assertEquals(message, expected, actual, Math.max(1.0e-14, 1.0e-12 * Math.abs(expected)));
    }

    /** The values of a curve, or what is said instead: by the constructor, or for one of the times. */
    private static void check(final String kind, final Supplier<DoubleUnaryOperator> curve, final JSONArray times,
            final Object expected) {
        if (expected instanceof final String text) {
            assertEquals(kind, text, assertThrows(kind, LibraryException.class, curve::get).getMessage());
            return;
        }
        final DoubleUnaryOperator values = curve.get();
        for (int i = 0; i < times.length(); ++i) {
            final double t = times.getDouble(i);
            final String message = kind + " at " + t;
            final Object e = ((JSONArray) expected).get(i);
            if (e instanceof final String text) {
                assertEquals(message, text,
                        assertThrows(message, LibraryException.class, () -> values.applyAsDouble(t)).getMessage());
            } else {
                check(message, ((Number) e).doubleValue(), values.applyAsDouble(t));
            }
        }
    }

    @Test
    public void jumpsAsInCpp() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        if (name.startsWith("moving")) {
            checkMovingCurve(reference);
            return;
        }
        final JSONObject in = reference.inputs();
        final JSONArray values = in.getJSONArray("values");
        final List<Handle<Quote>> jumps = new ArrayList<>();
        for (int i = 0; i < values.length(); ++i) {
            if (values.isNull(i)) {
                jumps.add(new Handle<Quote>(new SimpleQuote()));
            } else {
                jumps.add(values.get(i) instanceof String ? new Handle<Quote>()
                        : new Handle<Quote>(new SimpleQuote(values.getDouble(i))));
            }
        }
        final JSONArray days = in.getJSONArray("days");
        final List<Date> dates = new ArrayList<>();
        for (int i = 0; i < days.length(); ++i) {
            dates.add(TODAY.add(days.getInt(i)));
        }

        final Date[] nodes = { TODAY.clone(), TODAY.add(3650) };
        final double[] rates = { 0.02, 0.03 };
        final JSONArray times = in.getJSONArray("times");
        final JSONObject expected = (JSONObject) reference.expectedRaw();
        check("discount", () -> {
            @SuppressWarnings("unchecked")
            final Handle<Quote>[] array = jumps.toArray(new Handle[0]);
            final YieldTermStructure c = new InterpolatedZeroCurve<>(Linear.class, nodes, rates, DC, new Calendar(),
                    array, dates.toArray(new Date[0]));
            return c::discount;
        }, times, expected.get("discount"));
        check("hazard rate", () -> survival(new InterpolatedHazardRateCurve<>(Linear.class, nodes, rates, DC,
                new Calendar(), jumps, dates)), times, expected.get("hazard_rate"));
        check("survival probability", () -> survival(new InterpolatedSurvivalProbabilityCurve<>(LogLinear.class, nodes,
                new double[] { 1.0, 0.8 }, DC, new Calendar(), jumps, dates)), times,
                expected.get("survival_probability"));
        check("default density", () -> survival(new InterpolatedDefaultDensityCurve<>(Linear.class, nodes, rates, DC,
                new Calendar(), jumps, dates)), times, expected.get("default_density"));
    }

    private static DoubleUnaryOperator survival(final DefaultProbabilityTermStructure curve) {
        return curve::survivalProbability;
    }

    private static final class Hazard extends HazardRateStructure {

        Hazard(final List<Handle<Quote>> jumps, final List<Date> dates) {
            super(0, new NullCalendar(), DC, jumps, dates);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double hazardRateImpl(final double t) {
            return 0.02;
        }

        @Override
        protected double survivalProbabilityImpl(final double t) {
            return JQuantMath.exp(-0.02 * t);
        }
    }

    /** The jumps keep their dates, also those at the turns of the year. */
    private void checkMovingCurve(final ReferenceReader.Case reference) {
        final List<Handle<Quote>> jumps = List.of(new Handle<Quote>(new SimpleQuote(0.98)),
                new Handle<Quote>(new SimpleQuote(0.96)));
        final Hazard curve = new Hazard(jumps,
                name.equals("moving/given") ? List.of(TODAY.add(100), TODAY.add(40)) : List.of());
        final JSONArray times = reference.inputs().getJSONArray("times");
        final JSONArray steps = (JSONArray) reference.expectedRaw();
        for (int i = 0; i < steps.length(); ++i) {
            final JSONObject step = steps.getJSONObject(i);
            final String message = step.getInt("days") + " days later";
            new Settings().setEvaluationDate(TODAY.add(step.getInt("days")));
            assertEquals(message, step.getJSONArray("jump_dates").length(), curve.jumpDates().size());
            for (int j = 0; j < jumps.size(); ++j) {
                assertEquals(message, step.getJSONArray("jump_dates").getLong(j),
                        curve.jumpDates().get(j).serialNumber());
                check(message, step.getJSONArray("jump_times").getDouble(j), curve.jumpTimes().get(j));
            }
            for (int j = 0; j < times.length(); ++j) {
                check(message, step.getJSONArray("survival").getDouble(j),
                        curve.survivalProbability(times.getDouble(j)));
            }
        }
    }
}
