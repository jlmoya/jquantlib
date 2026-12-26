/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.NullPayoff;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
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
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Everything these engines give, with the results by name. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/named_results_probe.cpp}.
 */
public class NamedResultsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/named_results");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static Handle<YieldTermStructure> flat(final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), rate, dc));
    }

    private static PricingEngine engine(final JSONObject in) {
        final GeneralizedBlackScholesProcess process = new GeneralizedBlackScholesProcess(
                new Handle<Quote>(new SimpleQuote(in.getDouble("spot"))),
                flat(in.getDouble("q"), new Actual365Fixed()), flat(in.getDouble("r"), new Actual360()),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY.clone(), new NullCalendar(),
                        in.getDouble("vol"), new Actual365Fixed())));
        switch (in.getString("engine")) {
            case "european":
                return new AnalyticEuropeanEngine(process);
            case "discounted":
                return new AnalyticEuropeanEngine(process, flat(0.02, new Actual365Fixed()));
            default:
                return new BjerksundStenslandApproximationEngine(process);
        }
    }

    private void compare(final String what) {
        for (final String name : REFERENCE.caseNames()) {
            if (!name.startsWith(what)) {
                continue;
            }
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final Date maturity = TODAY.add(in.getInt("days"));
            final Exercise exercise = "bjerksund".equals(what) ? new AmericanExercise(TODAY.clone(), maturity)
                    : new EuropeanExercise(maturity);
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(
                    in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, in.getDouble("strike")), exercise);
            option.setPricingEngine(engine(in));
            check.value(name + ", value", cpp.get("value"), option::NPV);
            check.value(name + ", delta", cpp.get("delta"), option::delta);
            check.value(name + ", gamma", cpp.get("gamma"), option::gamma);
            check.value(name + ", theta", cpp.get("theta"), option::theta);
            check.value(name + ", theta per day", cpp.get("thetaPerDay"), option::thetaPerDay);
            check.value(name + ", vega", cpp.get("vega"), option::vega);
            check.value(name + ", rho", cpp.get("rho"), option::rho);
            check.value(name + ", dividend rho", cpp.get("dividendRho"), option::dividendRho);
            check.value(name + ", strike sensitivity", cpp.get("strikeSensitivity"), option::strikeSensitivity);

            final JSONObject named = cpp.getJSONObject("named");
            check.same(name + ", names", new TreeSet<>(named.keySet()).toString(),
                    () -> new TreeSet<>(option.additionalResults().keySet()).toString());
            for (final String key : named.keySet()) {
                if (named.get(key) instanceof String) {
                    check.same(name + ", " + key, named.get(key), () -> option.additionalResults().get(key));
                } else {
                    check.value(name + ", " + key, named.get(key), () -> (Double) option.additionalResults().get(key));
                }
            }
        }
    }

    @Test
    public void analyticEuropeanEngine() {
        compare("european");
        compare("discounted");
        check.assertNoDifference();
    }

    @Test
    public void payoffWithoutStrike() {
        final AnalyticEuropeanEngine engine = (AnalyticEuropeanEngine) engine(
                REFERENCE.getCase("european 1 100 400").inputs());
        final OneAssetOption.ArgumentsImpl arguments = (OneAssetOption.ArgumentsImpl) engine.getArguments();
        arguments.payoff = new NullPayoff();
        arguments.exercise = new EuropeanExercise(TODAY.add(365));
        check.error("no strike", REFERENCE.getCase("no strike").expectedRaw(), engine::calculate);
        check.assertNoDifference();
    }

    @Test
    public void bjerksundStenslandApproximationEngine() {
        compare("bjerksund");
        check.assertNoDifference();
    }
}
