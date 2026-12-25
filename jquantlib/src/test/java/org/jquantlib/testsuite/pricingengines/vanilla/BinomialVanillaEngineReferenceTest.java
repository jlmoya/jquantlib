/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertThrows;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.methods.lattices.Tree;
import org.jquantlib.pricingengines.vanilla.BinomialVanillaEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Every result of the binomial engine against C++, for each tree and exercise type. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/binomial_vanilla_engine_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BinomialVanillaEngineReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/binomial_vanilla_engine");
    private static final Date TODAY = new Date(15, Month.June, 2026);
    private static final int DAYS = 400;

    private final String name;

    public BinomialVanillaEngineReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Handle<YieldTermStructure> curve(final double r1, final double r2, final DayCounter dc) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { TODAY, TODAY.add(new Period(5, TimeUnit.Years)) }, new double[] { r1, r2 }, dc));
    }

    private static BlackScholesMertonProcess process(final double spot, final double q, final double r,
            final double vol) {
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spot)),
                curve(q, q + 0.01, new Actual365Fixed()), curve(r, r + 0.02, new Actual360()),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), vol,
                        new Actual365Fixed())));
    }

    private static Exercise exercise(final String type) {
        switch (type) {
        case "european":
            return new EuropeanExercise(TODAY.add(DAYS));
        case "american":
            return new AmericanExercise(TODAY, TODAY.add(DAYS));
        default:
            return new BermudanExercise(new Date[] { TODAY.add(100), TODAY.add(250), TODAY.add(DAYS) });
        }
    }

    private static Class<? extends Tree> tree(final String tree) throws ClassNotFoundException {
        final String packageName = tree.startsWith("Extended")
                ? "org.jquantlib.experimental.lattices."
                : "org.jquantlib.methods.lattices.";
        return Class.forName(packageName + tree).asSubclass(Tree.class);
    }

    private static void refusal(final JSONObject cpp, final Runnable run) {
        if (cpp.getBoolean("throws"))
            assertThrows(LibraryException.class, run::run);
        else
            run.run();
    }

    private boolean close(final String result, final double java, final double cpp) {
        if (name.startsWith("ExtendedTian/") && result.equals("theta"))
            return Tolerance.within(java, cpp, 1.0e-11,
                    "the tree loses digits in q * q + 2 * q - 3, and the three terms of theta cancel again");
        return Tolerance.tight(java, cpp);
    }

    @Test
    public void matchesCpp() throws ClassNotFoundException {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (name.startsWith("steps/")) {
            refusal(cpp, () -> new BinomialVanillaEngine<CoxRossRubinstein>(CoxRossRubinstein.class,
                    process(90.0, 0.01, 0.05, 0.30), in.getInt("steps")));
        } else if (name.startsWith("payoff/")) {
            final StrikedTypePayoff payoff = in.getBoolean("plain")
                    ? new PlainVanillaPayoff(Option.Type.Call, 100.0)
                    : new CashOrNothingPayoff(Option.Type.Call, 100.0, 10.0);
            final VanillaOption option = new VanillaOption(payoff, exercise("european"));
            option.setPricingEngine(new BinomialVanillaEngine<CoxRossRubinstein>(CoxRossRubinstein.class,
                    process(90.0, 0.01, 0.05, 0.30), 10));
            refusal(cpp, option::NPV);
        } else {
            final VanillaOption option = new VanillaOption(
                    new PlainVanillaPayoff(in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, 100.0),
                    exercise(in.getString("exercise")));
            option.setPricingEngine(new BinomialVanillaEngine<Tree>(tree(in.getString("tree")),
                    process(in.getDouble("spot"), in.getDouble("q"), in.getDouble("r"), in.getDouble("vol")),
                    in.getInt("steps")));
            OptionResults.check(cpp, option, this::close);
        }
    }
}
