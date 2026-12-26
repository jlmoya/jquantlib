/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.swaption.gaussian1d;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine.Probabilities;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link Gaussian1dSwaptionEngine} with a {@link Gsr} model against the probes
 * {@code gaussian1d_swaption_engine_probe.cpp} and {@code gaussian1d_swaption_probabilities_probe.cpp} in
 * {@code migration-harness/cpp/probes/pricingengines/swaption}.
 */
public class Gaussian1dSwaptionEngineTest {

    private static final Date EVAL = new Date(15, Month.January, 2026);
    private static final Calendar CALENDAR = new Target();

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(EVAL);
        curve = new Handle<>(new FlatForward(EVAL, 0.03, new Actual365Fixed()));
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void testEuropeanSwaptionsMatchCpp() {
        final Gsr gsr = new Gsr(curve, volatilityDates(), new double[] { 0.01, 0.012, 0.014, 0.016 }, 0.01);
        final Euribor3M index = new Euribor3M(curve);
        final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/gaussian1d_swaption_engine");
        assertEquals(144, reference.caseNames().size());
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final Date exercise = CALENDAR.advance(EVAL, years(in.getInt("exercise_years")));
            final Date start = CALENDAR.advance(exercise, 2, TimeUnit.Days);
            final Date maturity = CALENDAR.advance(start, years(in.getInt("swap_years")));
            final VanillaSwap swap = new VanillaSwap(
                    in.getString("type").equals("Payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver, 100.0,
                    schedule(start, maturity, years(1)), in.getDouble("strike"),
                    new Thirty360(Thirty360.Convention.European),
                    schedule(start, maturity, new Period(3, TimeUnit.Months)), index, 0.0, new Actual365Fixed());
            final Swaption swaption = new Swaption(swap, new EuropeanExercise(exercise));
            swaption.setPricingEngine(new Gaussian1dSwaptionEngine(gsr, in.getInt("integration_points"),
                    in.getDouble("stddevs"), in.getBoolean("extrapolate_payoff"),
                    in.getBoolean("flat_payoff_extrapolation"), new Handle<>(), Probabilities.None));
            // C++ payer NPVs move by 3.294e-11 (three years) and 2.40e-10 (five years)
            // relative across Linux and macOS.
            final double expected = ((JSONObject) reference.getCase(name).expectedRaw()).getDouble("npv");
            final boolean sensitive = in.getString("type").equals("Payer") && in.getInt("exercise_years") > 1;
            final double relative = !sensitive ? 1e-12 : in.getInt("exercise_years") == 3 ? 3.3e-11 : 2.5e-10;
            assertEquals(name, expected, swaption.NPV(), relative * expected);
        }
    }

    @Test
    public void testBermudanSwaptionsAndProbabilitiesMatchCpp() {
        final Gsr gsr = new Gsr(curve, volatilityDates(), new double[] { 0.01, 0.012, 0.014, 0.016 }, 0.01, 12.0);
        final Handle<YieldTermStructure> other = new Handle<>(new FlatForward(EVAL, 0.02, new Actual365Fixed()));
        final Euribor6M index = new Euribor6M(curve);
        final Date start = CALENDAR.advance(EVAL, years(1)).add(2);
        final Date maturity = start.add(years(6));
        // the first date is over
        final List<Date> dates = new ArrayList<>(List.of(EVAL.sub(7)));
        for (int i = 1; i <= 4; i++) {
            dates.add(CALENDAR.advance(EVAL, years(i)));
        }

        final ReferenceReader reference =
                ReferenceReader.load("pricingengines/swaption/gaussian1d_swaption_probabilities");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final Swaption swaption = new Swaption(new VanillaSwap(
                    in.getBoolean("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver, 100.0,
                    schedule(start, maturity, years(1)), 0.032, new Thirty360(Thirty360.Convention.European),
                    schedule(start, maturity, new Period(6, TimeUnit.Months)), index, 0.001, new Actual360()),
                    new BermudanExercise(dates.toArray(Date[]::new)));
            final int tail = in.getInt("tail");
            for (final Probabilities probabilities : Probabilities.values()) {
                final Gaussian1dSwaptionEngine engine = new Gaussian1dSwaptionEngine(gsr, 24, 5.0, tail > 0, tail > 1,
                        in.getBoolean("own_curve") ? other : new Handle<>(), probabilities);
                swaption.setPricingEngine(engine);
                final double npv = expected.getDouble("npv");
                assertEquals(name + ", " + probabilities, npv, swaption.NPV(), 1e-12 * npv);
                final double[] actual = (double[]) ((Swaption.ResultsImpl) engine.getResults())
                        .additionalResults().get("probabilities");
                if (probabilities == Probabilities.None) {
                    assertNull(name, actual);
                    continue;
                }
                final JSONArray values = expected.getJSONArray(probabilities.name().toLowerCase());
                assertEquals(name, values.length(), actual.length);
                // they jump from grid point to grid point: C++'s own move by up to 2.6e-12 with the last bit of its erf
                for (int i = 0; i < actual.length; i++) {
                    assertTight(name + ", " + probabilities + " " + i, values.getDouble(i), actual[i], 3e-12 * values.getDouble(i));
                }
            }
        }
    }

    private static List<Date> volatilityDates() {
        return List.of(EVAL.add(years(1)), EVAL.add(years(2)), EVAL.add(years(5)));
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Schedule schedule(final Date start, final Date maturity, final Period tenor) {
        return new Schedule(start, maturity, tenor, CALENDAR, BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Forward, false);
    }
}
