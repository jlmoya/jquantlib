/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.asian;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Compares the engines for discrete-averaging Asian options with C++, with and without past fixings.
 */
public class DiscreteAsianEnginesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/asian/discrete_asian");
    private static final double TOLERANCE = 1.0e-12;
    private static final int SAMPLES = 511;
    private static final long SEED = 42;

    private final Date today = new Date(15, Month.May, 2025);
    private final DayCounter dc = new Actual360();
    private final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
    private final Exercise exercise = new EuropeanExercise(today.add(new Period(13, TimeUnit.Months)));
    private Handle<Quote> spot;
    private Handle<YieldTermStructure> q;
    private Handle<YieldTermStructure> r;
    private BlackScholesMertonProcess process;

    public DiscreteAsianEnginesTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        spot = new Handle<Quote>(new SimpleQuote(100.0));
        q = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.03, dc));
        r = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.06, dc));
        process = new BlackScholesMertonProcess(spot, q, r,
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, 0.20, dc)));
    }

    @Test
    public void testAnalyticGeometric() {
        checkAnalytic("geometricUnseasoned", 1.0, 0);
        checkAnalytic("geometricSeasoned", 95.0 * 100.0 * 104.0, 3);
    }

    private void checkAnalytic(final String name, final double accumulator, final int pastFixings) {
        checkAnalytic(name, new DiscreteAveragingAsianOption(AverageType.Geometric, accumulator, pastFixings,
                monthly(1, 12), payoff, exercise));
    }

    private void checkAnalytic(final String name, final DiscreteAveragingAsianOption option) {
        option.setPricingEngine(new AnalyticDiscreteGeometricAveragePriceAsianEngine(process));
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check(name + " value", expected.getDouble("npv"), option.NPV());
        check(name + " delta", expected.getDouble("delta"), option.delta());
        check(name + " gamma", expected.getDouble("gamma"), option.gamma());
        check(name + " theta", expected.getDouble("theta"), option.theta());
        check(name + " rho", expected.getDouble("rho"), option.rho());
        check(name + " dividendRho", expected.getDouble("dividendRho"), option.dividendRho());
        check(name + " vega", expected.getDouble("vega"), option.vega());
        check(name + " strikeSensitivity", expected.getDouble("strikeSensitivity"), option.strikeSensitivity());
    }

    /** The option takes the past dates from the evaluation date and only as many values as it needs. */
    @Test
    public void testAllPastFixings() {
        checkAnalytic("geometricAllFixings", new DiscreteAveragingAsianOption(AverageType.Geometric, monthly(-3, 12),
                payoff, exercise, 95.0, 100.0, 104.0, 1000.0));

        final DiscreteAveragingAsianOption tooFew = new DiscreteAveragingAsianOption(AverageType.Geometric,
                monthly(-3, 12), payoff, exercise, 95.0, 100.0);
        tooFew.setPricingEngine(new AnalyticDiscreteGeometricAveragePriceAsianEngine(process));
        assertThrows(LibraryException.class, tooFew::NPV);
    }

    @Test
    public void testAccumulatorIsIgnoredWithoutPastFixings() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("accumulatorWithoutPastFixings").expectedRaw();
        final DiscreteAveragingAsianOption geometric = new DiscreteAveragingAsianOption(AverageType.Geometric, 50.0, 0,
                monthly(1, 12), payoff, exercise);
        geometric.setPricingEngine(new MakeMCDiscreteGeometricAPEngine(process).withSamples(SAMPLES).withSeed(SEED)
                .value());
        check("geometric", expected.getDouble("geometric"), geometric.NPV());
        final DiscreteAveragingAsianOption arithmetic = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 50.0,
                0, monthly(1, 12), payoff, exercise);
        arithmetic.setPricingEngine(new MakeMCDiscreteArithmeticAPEngine(process).withSamples(SAMPLES).withSeed(SEED)
                .value());
        check("arithmetic", expected.getDouble("arithmetic"), arithmetic.NPV());
    }

    /** C++ does not price a continuous geometric average that has begun, and says so. */
    @Test
    public void testSeasonedContinuousGeometricIsRefused() {
        final ContinuousAveragingAsianOption option = new ContinuousAveragingAsianOption(AverageType.Geometric,
                today.sub(new Period(3, TimeUnit.Months)), payoff, exercise);
        option.setPricingEngine(new AnalyticContinuousGeometricAveragePriceAsianEngine(process));
        assertThrows(LibraryException.class, option::NPV);
    }

    /** The dates {@code from}, ..., {@code to} months after today, without today. */
    private List<Date> monthly(final int from, final int to) {
        final List<Date> dates = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            if (i != 0) {
                dates.add(today.add(new Period(i, TimeUnit.Months)));
            }
        }
        return dates;
    }

    private static void check(final String what, final double expected, final double calculated) {
        assertEquals(what, expected, calculated, TOLERANCE * Math.abs(expected));
    }
}
