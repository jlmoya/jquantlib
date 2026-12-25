/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.forward;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanBSEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanHestonEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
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
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.junit.Test;

/** Compares the Monte Carlo engines for forward-start options with C++, for the same seed and number of samples. */
public class MCForwardVanillaEnginesTest {

    @Test
    public void testAgainstCpp() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/forward/mc_forward_vanilla");
        final Date today = new Date(12, Month.May, 2025);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(new FlatForward(today, 0.03, dc));
        final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(today, 0.01, dc));
        final Handle<BlackVolTermStructure> v =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(today, new NullCalendar(), 0.25, dc));
        final BlackScholesMertonProcess bs = new BlackScholesMertonProcess(spot, q, r, v);
        final HestonProcess heston = new HestonProcess(r, q, spot, 0.09, 2.0, 0.05, 0.6, -0.5);

        final Map<String, PricingEngine> engines = new LinkedHashMap<String, PricingEngine>();
        engines.put("bs", bs(bs).withSteps(10).value());
        engines.put("bsStepsPerYear", bs(bs).withStepsPerYear(8).value());
        engines.put("bsBridge", bs(bs).withSteps(10).withBrownianBridge(true).value());
        engines.put("bsAntithetic", bs(bs).withSteps(10).withAntitheticVariate().value());
        engines.put("heston", heston(heston).value());
        engines.put("hestonAntithetic", heston(heston).withAntitheticVariate().value());
        engines.put("hestonControlled", heston(heston).withControlVariate(true).value());
        engines.put("bsSobol", bs(bs).withSteps(10).withLowDiscrepancy().value());
        engines.put("hestonSobol", heston(heston).withLowDiscrepancy().value());
        engines.put("hestonSobolControlled",
                heston(heston).withLowDiscrepancy().withControlVariate(true).value());

        final Option.Type[] types = { Option.Type.Call, Option.Type.Put };
        engines.forEach((name, engine) -> {
            final JSONArray expected = (JSONArray) reference.getCase(name).expectedRaw();
            for (int i = 0; i < types.length; ++i) {
                final ForwardVanillaOption option = new ForwardVanillaOption(1.1,
                        today.add(new Period(6, TimeUnit.Months)), new PlainVanillaPayoff(types[i], 0.0),
                        new EuropeanExercise(today.add(new Period(15, TimeUnit.Months))));
                option.setPricingEngine(engine);
                final double value = expected.getDouble(i);
                assertEquals(name + ", " + types[i], value, option.NPV(), 1.0e-12 * value);
                if (name.contains("Sobol")) {
                    assertThrows("error estimate of " + name, LibraryException.class, option::errorEstimate);
                } else {
                    assertTrue("error estimate of " + name, option.errorEstimate() > 0.0);
                }
            }
        });
    }

    private static MakeMCForwardEuropeanBSEngine bs(final BlackScholesMertonProcess process) {
        return new MakeMCForwardEuropeanBSEngine(process).withSamples(511).withSeed(42);
    }

    private static MakeMCForwardEuropeanHestonEngine heston(final HestonProcess process) {
        return new MakeMCForwardEuropeanHestonEngine(process).withSteps(10).withSamples(511).withSeed(42);
    }
}
