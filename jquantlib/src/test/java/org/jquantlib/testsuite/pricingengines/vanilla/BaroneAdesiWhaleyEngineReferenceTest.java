/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Every result of the Barone-Adesi and Whaley engine against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/barone_adesi_whaley_engine_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BaroneAdesiWhaleyEngineReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/barone_adesi_whaley_engine");
    private static final Date TODAY = new Date(15, Month.June, 2026);

    private final String name;

    public BaroneAdesiWhaleyEngineReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(in.getDouble("spot"))),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("q"),
                        new ActualActual(ActualActual.Convention.ISDA))),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("r"), new Actual360())),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), in.getDouble("vol"),
                        new Actual365Fixed())));
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, 100.0),
                new AmericanExercise(TODAY, TODAY.add(in.getInt("days"))));
        option.setPricingEngine(new BaroneAdesiWhaleyApproximationEngine(process));
        OptionResults.check((JSONObject) REFERENCE.getCase(name).expectedRaw(), option);
    }
}
