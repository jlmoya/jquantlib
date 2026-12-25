/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.DividendVanillaOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.vanilla.AnalyticDividendEuropeanEngine;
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
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link AnalyticDividendEuropeanEngine} against C++: value and Greeks, with dividends before, on and after today and on
 * the exercise date. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/analytic_dividend_european_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class AnalyticDividendEuropeanEngineTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/analytic_dividend_european");

    private final String name;

    public AnalyticDividendEuropeanEngineTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Date today = new Date(15, Month.June, 2026);
        new Settings().setEvaluationDate(today);

        final List<Date> dates = new ArrayList<>();
        final List<Double> amounts = new ArrayList<>();
        final JSONArray days = in.getJSONArray("dividend_days");
        for (int i = 0; i < days.length(); i++) {
            dates.add(today.add(days.getInt(i)));
            amounts.add(5.0);
        }
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(today, in.getDouble("q"), new Actual360())),
                new Handle<YieldTermStructure>(new FlatForward(today, in.getDouble("r"), new Actual360())),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(today, new NullCalendar(), in.getDouble("vol"), new Actual365Fixed())));
        final DividendVanillaOption option = new DividendVanillaOption(
                new PlainVanillaPayoff(in.getBoolean("call") ? Option.Type.Call : Option.Type.Put,
                        in.getDouble("strike")),
                new EuropeanExercise(new Date(15, Month.December, 2027)), dates, amounts);
        option.setPricingEngine(new AnalyticDividendEuropeanEngine(process));

        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check("npv", expected, option.NPV());
        check("delta", expected, option.delta());
        check("gamma", expected, option.gamma());
        check("theta", expected, option.theta());
        check("rho", expected, option.rho());
        check("vega", expected, option.vega());
    }

    private static void check(final String quantity, final JSONObject expected, final double actual) {
        final double cpp = expected.getDouble(quantity);
        assertTrue(quantity + ": expected " + cpp + ", got " + actual, Tolerance.tight(actual, cpp));
    }
}
