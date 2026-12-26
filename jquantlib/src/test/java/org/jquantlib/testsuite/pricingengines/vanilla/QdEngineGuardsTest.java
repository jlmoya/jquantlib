/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.QdFpAmericanEngine;
import org.jquantlib.pricingengines.vanilla.QdPlusAmericanEngine;
import org.jquantlib.pricingengines.vanilla.QdPlusAmericanEngine.SolverType;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The QD+ and QD fixed-point engines at their edges: no time left, no spot, no strike, no volatility, rates of all signs,
 * and what they refuse. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/qd_engine_guards_probe.cpp}.
 */
public class QdEngineGuardsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/qd_engine_guards");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Map<String, Function<GeneralizedBlackScholesProcess, PricingEngine>> ENGINES = Map.of(
            "qdfp/fast", p -> new QdFpAmericanEngine(p, QdFpAmericanEngine.fastScheme()),
            "qdfp/fast/A", p -> new QdFpAmericanEngine(p, QdFpAmericanEngine.fastScheme(),
                    QdFpAmericanEngine.FixedPointEquation.FP_A),
            "qdfp/fast/B", p -> new QdFpAmericanEngine(p, QdFpAmericanEngine.fastScheme(),
                    QdFpAmericanEngine.FixedPointEquation.FP_B),
            "qdfp/accurate", p -> new QdFpAmericanEngine(p, QdFpAmericanEngine.accurateScheme()),
            "qdfp/high", p -> new QdFpAmericanEngine(p, QdFpAmericanEngine.highPrecisionScheme()));

    private final Settings settings = new Settings();
    private boolean referenceDateEvents;

    @Before
    public void setUp() {
        settings.setEvaluationDate(TODAY.clone());
        referenceDateEvents = settings.includeReferenceDateEvents();
        settings.setIncludeReferenceDateEvents(true);
    }

    @After
    public void tearDown() {
        settings.setIncludeReferenceDateEvents(referenceDateEvents);
    }

    private static PricingEngine engine(final String name, final GeneralizedBlackScholesProcess process) {
        return name.startsWith("qdplus/")
                ? new QdPlusAmericanEngine(process, 8, SolverType.valueOf(name.substring("qdplus/".length())))
                : ENGINES.get(name).apply(process);
    }

    private static double npv(final JSONObject in) {
        final DayCounter dc = new Actual365Fixed();
        final Date reference = TODAY.add(in.optInt("reference"));
        final GeneralizedBlackScholesProcess process = !in.has("spot") ? null : new BlackScholesMertonProcess(
                new Handle<>(new SimpleQuote(in.getDouble("spot"))),
                new Handle<>(new FlatForward(reference, in.getDouble("q"), dc)),
                new Handle<>(new FlatForward(reference, in.getDouble("r"), dc)),
                new Handle<>(new BlackConstantVol(reference, new NullCalendar(), in.getDouble("vol"), dc)));
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(in.optInt("side", -1) == 1 ? Option.Type.Call : Option.Type.Put,
                        in.optDouble("strike", 100.0)),
                new AmericanExercise(TODAY, TODAY.add(in.optInt("days", 365))));
        option.setPricingEngine(engine(in.getString("engine"), process));
        return option.NPV();
    }

    private static double number(final JSONObject in, final String key) {
        return "NaN".equals(in.get(key)) ? Double.NaN : in.getDouble(key);
    }

    private static void check(final Predicate<String> names, final Function<JSONObject, double[]> calculated) {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            if (!names.test(name)) {
                continue;
            }
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final Object cpp = REFERENCE.getCase(name).expectedRaw();
            if (cpp instanceof final JSONObject refusal) {
                check.error(name, refusal.get("error"), () -> calculated.apply(in));
            } else if (cpp instanceof org.json.JSONArray) {
                check.values(name, cpp, () -> calculated.apply(in));
            } else {
                check.value(name, cpp, () -> calculated.apply(in)[0]);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void qdPlusEngine() {
        check(name -> name.startsWith("qdplus/"), in -> new double[] {npv(in)});
    }

    @Test
    public void fixedPointEngine() {
        check(name -> name.startsWith("qdfp/"), in -> new double[] {npv(in)});
    }

    @Test
    public void withoutProcess() {
        check(name -> name.startsWith("no process/"), in -> new double[] {npv(in)});
    }

    @Test
    public void largestBoundary() {
        check(name -> name.startsWith("xmax/"),
                in -> new double[] {QdPlusAmericanEngine.xMax(100.0, number(in, "r"), number(in, "q"))});
    }

    @Test
    public void exerciseBoundary() {
        check(name -> name.startsWith("boundary/"), in -> new QdPlusAmericanEngine(null, 8,
                SolverType.valueOf(in.getString("solver")), 1e-6, in.getInt("max_iter"))
                .putExerciseBoundaryAtTau(in.getDouble("spot"), 100.0, number(in, "r"), number(in, "q"), 0.2, 1.0,
                        in.getDouble("tau")));
    }
}
