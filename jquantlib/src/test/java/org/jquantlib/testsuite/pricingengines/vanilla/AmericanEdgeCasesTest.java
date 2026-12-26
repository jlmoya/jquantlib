/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import java.util.Map;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.pricingengines.vanilla.JuQuadraticApproximationEngine;
import org.jquantlib.pricingengines.vanilla.QdFpAmericanEngine;
import org.jquantlib.pricingengines.vanilla.QdPlusAmericanEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * American approximations where a formula degenerates: rates of zero and below, no volatility, deep in the money, and a
 * perpetual exercise boundary at infinity. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/american_edge_cases_probe.cpp}.
 */
public class AmericanEdgeCasesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/american_edge_cases");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Map<String, Function<BlackScholesMertonProcess, PricingEngine>> ENGINES = Map.of(
            "baw", BaroneAdesiWhaleyApproximationEngine::new,
            "ju", JuQuadraticApproximationEngine::new,
            "bjerksund", BjerksundStenslandApproximationEngine::new,
            "qdplus", QdPlusAmericanEngine::new,
            "qdfp", QdFpAmericanEngine::new);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static VanillaOption option(final JSONObject in) {
        final DayCounter dc = in.getBoolean("actual360") ? new Actual360() : new Actual365Fixed();
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(in.getDouble("spot"))),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("q"), dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("r"), dc)),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(TODAY, new NullCalendar(), in.getDouble("vol"), dc)));
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(in.getInt("side") == 1 ? Option.Type.Call : Option.Type.Put,
                        in.getDouble("strike")),
                new AmericanExercise(TODAY, TODAY.add(in.getInt("days"))));
        option.setPricingEngine(ENGINES.get(in.getString("engine")).apply(process));
        return option;
    }

    private static void check(final String engine) {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            if (!engine.equals(in.getString("engine"))) {
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final VanillaOption option = option(in);
            if (cpp.has("error")) {
                check.error(name, cpp.get("error"), option::NPV);
                continue;
            }
            check.same(name, "", () -> OptionResults.differences(cpp, option));
            if (cpp.has("exercise_type")) {
                check.same(name + ", exercise", cpp.get("exercise_type"),
                        () -> option.additionalResults().get("exerciseType"));
                check.value(name + ", strike gamma", cpp.get("strike_gamma"),
                        () -> (Double) option.additionalResults().get("strikeGamma"));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void baroneAdesiWhaley() {
        check("baw");
    }

    @Test
    public void juQuadratic() {
        check("ju");
    }

    @Test
    public void bjerksundStensland() {
        check("bjerksund");
    }

    @Test
    public void qdPlus() {
        check("qdplus");
    }

    @Test
    public void qdFixedPoint() {
        check("qdfp");
    }
}
