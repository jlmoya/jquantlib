/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.credit;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Default curves solved for as a whole, against C++: their traits have neither a guess for the whole curve nor
 * transforms. Reference:
 * {@code migration-harness/cpp/probes/termstructures/credit/credit_global_bootstrap_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CreditGlobalBootstrapReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/credit/credit_global_bootstrap");

    private static final double ACCURACY = 1.0e-12;
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final String name;
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();

    public CreditGlobalBootstrapReferenceTest(final String name) {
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

    /** Levenberg-Marquardt that keeps the point each minimization starts from. */
    private static final class Recorder extends OptimizationMethod {
        private final LevenbergMarquardt lm = new LevenbergMarquardt(ACCURACY, ACCURACY, ACCURACY);
        private final List<Array> guesses = new ArrayList<>();

        @Override
        public EndCriteria.Type minimize(final Problem p, final EndCriteria endCriteria) {
            guesses.add(p.currentValue().clone());
            return lm.minimize(p, endCriteria);
        }
    }

    /** Quotes the probability of a default until its pillar. */
    private static final class ProbabilityHelper extends DefaultProbabilityHelper {

        ProbabilityHelper(final Handle<Quote> quote, final Date pillar) {
            super(quote);
            earliestDate = TODAY.clone();
            latestDate = latestRelevantDate = maturityDate = pillarDate = pillar;
        }

        @Override
        public double impliedQuote() {
            return termStructure.defaultProbability(latestDate);
        }
    }

    private static PiecewiseDefaultCurve<?> curve(final String traits, final List<ProbabilityHelper> helpers,
            final GlobalBootstrap<PiecewiseYieldCurve> bootstrap) {
        final Date date = TODAY.clone();
        return switch (traits) {
            case "hazard_rate" -> new PiecewiseDefaultCurve<>(PiecewiseDefaultCurve.Flavor.HAZARD_RATE,
                    BackwardFlat.class, date, helpers, new Actual365Fixed(), bootstrap);
            case "survival_probability" -> new PiecewiseDefaultCurve<>(
                    PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY, LogLinear.class, date, helpers,
                    new Actual365Fixed(), bootstrap);
            case "default_density" -> new PiecewiseDefaultCurve<>(PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY,
                    Linear.class, date, helpers, new Actual365Fixed(), bootstrap);
            default -> throw new IllegalArgumentException(traits);
        };
    }

    private static void check(final String message, final JSONArray expected, final double[] actual) {
        assertEquals(message + " size", expected.length(), actual.length);
        for (int i = 0; i < actual.length; ++i) {
            final double e = expected.getDouble(i);
            assertEquals(message + "[" + i + "]", e, actual[i], Math.max(1.0e-14, 1.0e-12 * Math.abs(e)));
        }
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = a.get(i);
        }
        return values;
    }

    private static List<ProbabilityHelper> helpers(final JSONObject in, final List<SimpleQuote> quotes) {
        final JSONArray probabilities = in.getJSONArray("probabilities");
        final JSONArray years = in.getJSONArray("years");
        final List<ProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < years.length(); ++i) {
            quotes.add(new SimpleQuote(probabilities.getDouble(i)));
            helpers.add(new ProbabilityHelper(new Handle<Quote>(quotes.get(i)),
                    TODAY.add(new Period(years.getInt(i), TimeUnit.Years))));
        }
        return helpers;
    }

    @Test
    public void solvesAsInCpp() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final List<SimpleQuote> quotes = new ArrayList<>();
        final Recorder recorder = new Recorder();
        final PiecewiseDefaultCurve<?> curve = curve(name, helpers(reference.inputs(), quotes),
                new GlobalBootstrap<>(PiecewiseDefaultCurve.class, ACCURACY, recorder, null, null));

        final JSONArray steps = (JSONArray) reference.expectedRaw();
        for (int i = 0; i < steps.length(); ++i) {
            final JSONObject expected = steps.getJSONObject(i);
            final double shift = expected.getDouble("shift");
            for (final SimpleQuote q : quotes) {
                q.setValue(q.value() + shift);
            }
            final double[] data = curve.data();
            assertEquals("bootstraps", expected.getInt("bootstraps"), recorder.guesses.size());
            check("guess " + i, expected.getJSONArray("guess"), values(recorder.guesses.get(i)));
            check("data " + i, expected.getJSONArray("data"), data);
        }
    }

    /** Each curve works with its own copy of the bootstrap. */
    @Test
    public void curvesCanShareABootstrap() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final GlobalBootstrap<PiecewiseYieldCurve> bootstrap =
                new GlobalBootstrap<>(PiecewiseDefaultCurve.class, ACCURACY);
        final List<SimpleQuote> quotes = new ArrayList<>();
        final PiecewiseDefaultCurve<?> first = curve(name, helpers(reference.inputs(), quotes), bootstrap);
        final PiecewiseDefaultCurve<?> second =
                curve(name, helpers(reference.inputs(), new ArrayList<>()), bootstrap);

        final JSONArray steps = (JSONArray) reference.expectedRaw();
        final JSONArray expected = steps.getJSONObject(0).getJSONArray("data");
        check("second", expected, second.data());
        check("first", expected, first.data());
        for (final SimpleQuote q : quotes) {
            q.setValue(q.value() + steps.getJSONObject(1).getDouble("shift"));
        }
        check("first moved", steps.getJSONObject(1).getJSONArray("data"), first.data());
        check("second kept", expected, second.data());
    }
}
