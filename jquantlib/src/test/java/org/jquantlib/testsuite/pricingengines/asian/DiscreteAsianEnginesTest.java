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
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.ChoiAsianEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPHestonEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticASEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPHestonEngine;
import org.jquantlib.pricingengines.asian.PastFixingsOnly;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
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
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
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
    private HestonProcess heston;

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
        heston = new HestonProcess(r, q, spot, 0.09, 1.15, 0.0348, 0.39, -0.64);
    }

    @Test
    public void testAnalyticGeometric() {
        checkAnalytic("geometricUnseasoned", 1.0, 0);
        checkAnalytic("geometricSeasoned", 95.0 * 100.0 * 104.0, 3);
    }

    @Test
    public void testAnalyticGeometricHeston() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("hestonGeometricAnalytic").expectedRaw();
        final PricingEngine engine = new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(heston);
        final DiscreteAveragingAsianOption unseasoned = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                monthly(1, 12), payoff, exercise);
        unseasoned.setPricingEngine(engine);
        check("unseasoned", expected.getDouble("unseasoned"), unseasoned.NPV());
        final DiscreteAveragingAsianOption seasoned = new DiscreteAveragingAsianOption(AverageType.Geometric,
                95.0 * 100.0 * 104.0, 3, monthly(1, 12), payoff, exercise);
        seasoned.setPricingEngine(engine);
        check("seasoned", expected.getDouble("seasoned"), seasoned.NPV());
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

    @Test
    public void testMonteCarlo() {
        checkMonteCarlo("arithmeticPriceSobol", AverageType.Arithmetic, arithmeticPrice().withLowDiscrepancy().value());
        checkMonteCarlo("arithmeticPriceSobolControlled", AverageType.Arithmetic,
                arithmeticPrice().withLowDiscrepancy().withControlVariate().value());
        checkMonteCarlo("arithmeticPriceSobolNoBridge", AverageType.Arithmetic,
                arithmeticPrice().withLowDiscrepancy().withBrownianBridge(false).value());
        checkMonteCarlo("arithmeticPricePseudo", AverageType.Arithmetic, arithmeticPrice().value());
        checkMonteCarlo("geometricPriceSobol", AverageType.Geometric, geometricPrice().withLowDiscrepancy().value());
        checkMonteCarlo("geometricPricePseudo", AverageType.Geometric, geometricPrice().value());
        checkMonteCarlo("arithmeticStrikeSobol", AverageType.Arithmetic,
                arithmeticStrike().withLowDiscrepancy().value());
        checkMonteCarlo("arithmeticStrikePseudo", AverageType.Arithmetic, arithmeticStrike().value());
        checkMonteCarlo("hestonArithmeticPriceSobol", AverageType.Arithmetic,
                hestonArithmeticPrice().withLowDiscrepancy().value());
        checkMonteCarlo("hestonArithmeticPriceSobolSteps", AverageType.Arithmetic,
                hestonArithmeticPrice().withLowDiscrepancy().withSteps(48).value());
        // called without an argument, C++ leaves the control variate of this engine off
        checkMonteCarlo("hestonArithmeticPriceSobolSteps", AverageType.Arithmetic,
                hestonArithmeticPrice().withLowDiscrepancy().withSteps(48).withControlVariate().value());
        checkMonteCarlo("hestonArithmeticPriceSobolControlled", AverageType.Arithmetic,
                hestonArithmeticPrice().withLowDiscrepancy().withSteps(48).withControlVariate(true).value());
        checkMonteCarlo("hestonArithmeticPricePseudo", AverageType.Arithmetic, hestonArithmeticPrice().value());
        checkMonteCarlo("hestonGeometricPriceSobol", AverageType.Geometric,
                hestonGeometricPrice().withLowDiscrepancy().value());
        checkMonteCarlo("hestonGeometricPricePseudo", AverageType.Geometric, hestonGeometricPrice().value());
    }

    private MakeMCDiscreteArithmeticAPEngine arithmeticPrice() {
        return new MakeMCDiscreteArithmeticAPEngine(process).withSamples(SAMPLES).withSeed(SEED);
    }

    private MakeMCDiscreteGeometricAPEngine geometricPrice() {
        return new MakeMCDiscreteGeometricAPEngine(process).withSamples(SAMPLES).withSeed(SEED);
    }

    private MakeMCDiscreteArithmeticASEngine arithmeticStrike() {
        return new MakeMCDiscreteArithmeticASEngine(process).withSamples(SAMPLES).withSeed(SEED);
    }

    private MakeMCDiscreteArithmeticAPHestonEngine hestonArithmeticPrice() {
        return new MakeMCDiscreteArithmeticAPHestonEngine(heston).withSamples(SAMPLES).withSeed(SEED);
    }

    private MakeMCDiscreteGeometricAPHestonEngine hestonGeometricPrice() {
        return new MakeMCDiscreteGeometricAPHestonEngine(heston).withSamples(SAMPLES).withSeed(SEED);
    }

    private void checkMonteCarlo(final String name, final AverageType average, final PricingEngine engine) {
        final boolean geometric = average == AverageType.Geometric;
        checkMonteCarlo(name, new DiscreteAveragingAsianOption(average, geometric ? 1.0 : 0.0, 0, monthly(1, 12),
                payoff, exercise), engine);
        checkMonteCarlo(name + "Seasoned", new DiscreteAveragingAsianOption(average,
                geometric ? 95.0 * 100.0 * 104.0 : 95.0 + 100.0 + 104.0, 3, monthly(1, 12), payoff, exercise), engine);
    }

    private static void checkMonteCarlo(final String name, final DiscreteAveragingAsianOption option,
            final PricingEngine engine) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        option.setPricingEngine(engine);
        final double calculated = option.NPV();
        if (expected.isNull("errorEstimate")) {
            assertThrows(name + " has no error estimate", LibraryException.class, option::errorEstimate);
        } else {
            check(name + " error estimate", expected.getDouble("errorEstimate"), option.errorEstimate());
        }
        final JSONArray times = expected.getJSONArray("timeGrid");
        final TimeGrid grid = (TimeGrid) ((Instrument.ResultsImpl) engine.getResults()).additionalResults()
                .get("TimeGrid");
        assertEquals(name + " time grid", times.length(), grid.size());
        for (int i = 0; i < times.length(); i++) {
            check(name + " time " + i, times.getDouble(i), grid.get(i));
        }
        check(name, expected.getDouble("npv"), calculated);
    }

    /** A quasi-random sequence has no error estimate, so it cannot stop at a tolerance. */
    @Test
    public void testLowDiscrepancyRefusesATolerance() {
        final MakeMCDiscreteArithmeticAPEngine factory =
                new MakeMCDiscreteArithmeticAPEngine(process).withLowDiscrepancy();
        assertThrows(LibraryException.class, () -> factory.withAbsoluteTolerance(0.01));
    }

    @Test
    public void testAllFixingsInThePast() {
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(spot,
                new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.005, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.01, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, 0.20, dc)));
        final Date exerciseDate = today.add(new Period(2, TimeUnit.Weeks));
        final Date startDate = exerciseDate.sub(new Period(1, TimeUnit.Years));
        final List<Date> fixingDates = new ArrayList<>();
        for (int i = 0; i < 12; ++i) {
            fixingDates.add(startDate.add(new Period(i, TimeUnit.Months)));
        }
        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final int pastFixings = 12;
        final double runningSum = pastFixings * 100.0;
        final double runningProduct = Math.pow(100.0, pastFixings);

        final DiscreteAveragingAsianOption arithmeticPrice = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, pastFixings, fixingDates, payoff, exercise);
        arithmeticPrice.setPricingEngine(
                new MakeMCDiscreteArithmeticAPEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption arithmeticStrike = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, pastFixings, fixingDates, payoff, exercise);
        arithmeticStrike.setPricingEngine(
                new MakeMCDiscreteArithmeticASEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption geometricPrice = new DiscreteAveragingAsianOption(AverageType.Geometric,
                runningProduct, pastFixings, fixingDates, payoff, exercise);
        geometricPrice.setPricingEngine(
                new MakeMCDiscreteGeometricAPEngine(process).withLowDiscrepancy().withSamples(2047).value());
        final DiscreteAveragingAsianOption choi = new DiscreteAveragingAsianOption(AverageType.Arithmetic,
                runningSum, pastFixings, fixingDates, payoff, exercise);
        choi.setPricingEngine(new ChoiAsianEngine(process));

        // also check with the evaluation date on the last fixing
        for (final Date evaluationDate : List.of(today, fixingDates.get(11))) {
            new Settings().setEvaluationDate(evaluationDate);
            assertThrows(PastFixingsOnly.class, arithmeticPrice::NPV);
            assertThrows(PastFixingsOnly.class, arithmeticStrike::NPV);
            assertThrows(PastFixingsOnly.class, geometricPrice::NPV);
            assertThrows(LibraryException.class, choi::NPV);
        }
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
        geometric.setPricingEngine(geometricPrice().value());
        check("geometric", expected.getDouble("geometric"), geometric.NPV());
        final DiscreteAveragingAsianOption arithmetic = new DiscreteAveragingAsianOption(AverageType.Arithmetic, 50.0,
                0, monthly(1, 12), payoff, exercise);
        arithmetic.setPricingEngine(arithmeticPrice().value());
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
