package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collection;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaSwingOption;
import org.jquantlib.pricingengines.vanilla.FdSimpleBSSwingEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/** Swing options against C++, see fd_simple_bs_swing_engine_probe. */
@RunWith(Parameterized.class)
public class FdSimpleBSSwingEngineTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/fd_simple_bs_swing_engine");

    private final String name;

    public FdSimpleBSSwingEngineTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Date today = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(30.0)),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.02, dc)),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.14, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(today, new NullCalendar(), 0.4, dc)));

        final Date[] dates = new Date[6];
        Arrays.setAll(dates, i -> today.add(30 * (i + 1)));

        final VanillaSwingOption option = new VanillaSwingOption(
                new PlainVanillaPayoff(in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, in.getDouble("strike")),
                new SwingExercise(dates), in.getInt("min_rights"), in.getInt("max_rights"));
        option.setPricingEngine(new FdSimpleBSSwingEngine(process, 50, 60));

        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check("npv", expected, option.NPV());
        check("delta", expected, option.delta());
        check("gamma", expected, option.gamma());
        check("theta", expected, option.theta());
    }

    private void check(final String what, final JSONObject expected, final double actual) {
        assertTrue(name + " " + what + ": expected " + expected.getDouble(what) + ", got " + actual,
                Tolerance.tight(actual, expected.getDouble(what)));
    }
}
