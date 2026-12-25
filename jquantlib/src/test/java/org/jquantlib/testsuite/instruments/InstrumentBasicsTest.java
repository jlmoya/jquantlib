/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.CompositeInstrument;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Stock;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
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
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Instruments hear of a new evaluation date also when none of their inputs does; the order and the type of Bermudan
 * exercises; a CPI swap whose inflation leg has a fixed rate of zero. Reference:
 * {@code migration-harness/cpp/probes/instruments/instrument_basics_probe.cpp}.
 */
public class InstrumentBasicsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/instrument_basics");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new Handle<>(new FlatForward(TODAY.clone(), 0.02, new Actual365Fixed()));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(TODAY.clone());
        IndexManager.getInstance().clearHistory(new UKRPI(Frequency.Monthly, false, false).name());
    }

    private static final class Counter implements Observer {
        private int count = 0;

        @Override
        public void update() {
            ++count;
        }

        int next() {
            final int result = count;
            count = 0;
            return result;
        }
    }

    @Test
    public void newEvaluationDate() {
        final Handle<Quote> spot = new Handle<>(new SimpleQuote(100.0));
        final Handle<BlackVolTermStructure> vol = new Handle<>(
                new BlackConstantVol(TODAY.clone(), new Target(), 0.2, new Actual365Fixed()));
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 100.0),
                new EuropeanExercise(TODAY.add(365)));
        option.setPricingEngine(new AnalyticEuropeanEngine(new BlackScholesMertonProcess(spot, curve, curve, vol)));
        final Swap swap = new Swap(leg(100.0, 200), leg(101.0, 300));
        swap.setPricingEngine(new DiscountingSwapEngine(curve));
        final CompositeInstrument composite = new CompositeInstrument();
        composite.add(new Stock(spot));

        final Map<String, Instrument> instruments =
                Map.of("stock", new Stock(spot), "option", option, "swap", swap, "composite", composite);
        instruments.forEach((name, instrument) -> {
            final Counter counter = new Counter();
            instrument.addObserver(counter);
            final JSONArray seen = new JSONArray();
            instrument.NPV();
            new Settings().setEvaluationDate(TODAY.add(1));
            seen.put(counter.next());
            new Settings().setEvaluationDate(TODAY.add(2));
            seen.put(counter.next());
            instrument.NPV();
            new Settings().setEvaluationDate(TODAY.add(2));
            seen.put(counter.next());
            new Settings().setEvaluationDate(TODAY.add(3));
            seen.put(counter.next());
            new Settings().setEvaluationDate(TODAY.clone());
            check.same(name, REFERENCE.getCase("notifications/" + name).expectedArray().toString(), seen::toString);
        });
        check.assertNoDifference();
    }

    private static Leg leg(final double amount, final int days) {
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(amount, TODAY.add(days)));
        return leg;
    }

    @Test
    public void bermudanExercise() {
        exercise("one date", false, 10);
        exercise("one date at expiry", true, 10);
        exercise("in disorder", true, 30, 10, 20);
        check.assertNoDifference();
    }

    private void exercise(final String name, final boolean payoffAtExpiry, final int... days) {
        final Date[] dates = IntStream.of(days).mapToObj(TODAY::add).toArray(Date[]::new);
        final Date[] given = dates.clone();
        final BermudanExercise exercise = new BermudanExercise(dates, payoffAtExpiry);
        final JSONObject expected = (JSONObject) REFERENCE.getCase("exercise/" + name).expectedRaw();
        check.same(name + ", type", expected.get("type"), () -> exercise.type().toString());
        check.same(name + ", at expiry", expected.get("payoffAtExpiry"), exercise::payoffAtExpiry);
        check.dates(name, expected.get("dates"), exercise::dates);
        check.date(name + ", last", expected.get("last"), exercise::lastDate);
        check.same(name + ", the dates of the caller", List.of(given).toString(), () -> List.of(dates).toString());
    }

    @Test
    public void cpiSwapWithoutRate() {
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        final UKRPI ukrpi = new UKRPI(Frequency.Monthly, false, false);
        ukrpi.addFixing(new Date(1, 6, 2015), 258.9, true);
        final Schedule schedule = new Schedule(new Date(18, 9, 2015), new Date(18, 9, 2017),
                new Period(6, TimeUnit.Months), new Target(), modified, modified, DateGeneration.Rule.Backward, false);
        final CPISwap swap = new CPISwap(CPISwap.Type.Payer, 100.0, false, 0.001, new Actual360(), schedule, modified,
                2, new Euribor6M(curve), 0.0, 250.0, new Actual365Fixed(), schedule, modified,
                new Period(27, TimeUnit.Months), ukrpi, CPI.InterpolationType.Flat, 90.0);
        swap.setPricingEngine(new DiscountingSwapEngine(curve));

        final JSONObject expected = (JSONObject) REFERENCE.getCase("cpi swap without rate").expectedRaw();
        final JSONArray flows = expected.getJSONArray("flows");
        check.same("flows", flows.length(), () -> swap.cpiLeg().size());
        for (int i = 0; i < flows.length(); ++i) {
            final CashFlow flow = swap.cpiLeg().get(i);
            check.date("date " + i, flows.getJSONObject(i).get("date"), flow::date);
            check.value("amount " + i, flows.getJSONObject(i).get("amount"), flow::amount);
        }
        check.value("NPV", expected.get("NPV"), swap::NPV);
        check.value("fixedLegNPV", expected.get("fixedLegNPV"), swap::fixedLegNPV);
        check.value("floatLegNPV", expected.get("floatLegNPV"), swap::floatLegNPV);
        check.value("fixedLegBPS", expected.get("fixedLegBPS"), () -> swap.legBPS(0));
        check.value("fairRate", expected.get("fairRate"), swap::fairRate);
        check.value("fairSpread", expected.get("fairSpread"), swap::fairSpread);
        check.assertNoDifference();
    }
}
