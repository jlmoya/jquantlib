/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.barrier.AnalyticBinaryBarrierEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDigitalAmericanEngine;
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
 * American binaries at small volatilities, where a power overflows and the probability that it multiplies underflows.
 * Reference: {@code migration-harness/cpp/probes/pricingengines/low_volatility_binaries_probe.cpp}.
 */
public class LowVolatilityBinariesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/low_volatility_binaries");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static BlackScholesMertonProcess process(final JSONObject in) {
        final DayCounter dc = new Actual365Fixed();
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("q"), dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("r"), dc)),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(TODAY, new NullCalendar(), in.getDouble("vol"), dc)));
    }

    private static StrikedTypePayoff payoff(final JSONObject in) {
        final Option.Type side = in.getInt("side") == 1 ? Option.Type.Call : Option.Type.Put;
        return in.getBoolean("cash")
                ? new CashOrNothingPayoff(side, in.getDouble("strike"), 10.0)
                : new AssetOrNothingPayoff(side, in.getDouble("strike"));
    }

    @Test
    public void digitalAmericanEngineMatchesCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            if (in.has("barrier")) {
                continue;
            }
            final VanillaOption option = new VanillaOption(payoff(in), new AmericanExercise(TODAY, TODAY.add(365)));
            option.setPricingEngine(new AnalyticDigitalAmericanEngine(process(in)));
            check.same(name, "", () -> OptionResults.differences(
                    (JSONObject) REFERENCE.getCase(name).expectedRaw(), option));
        }
        check.assertNoDifference();
    }

    @Test
    public void binaryBarrierEngineMatchesCpp() {
        final BarrierType[] types = { BarrierType.DownIn, BarrierType.UpIn, BarrierType.DownOut, BarrierType.UpOut };
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            if (!in.has("barrier")) {
                continue;
            }
            final BarrierOption option = new BarrierOption(types[in.getInt("type")], in.getDouble("barrier"), 0.0,
                    payoff(in), new AmericanExercise(TODAY, TODAY.add(365), true));
            option.setPricingEngine(new AnalyticBinaryBarrierEngine(process(in)));
            check.value(name, ((JSONObject) REFERENCE.getCase(name).expectedRaw()).get("npv"), option::NPV);
        }
        check.assertNoDifference();
    }
}
