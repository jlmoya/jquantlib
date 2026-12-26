/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.forward;

import java.util.Map;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.forward.MCVarianceSwapEngine;
import org.jquantlib.pricingengines.forward.ReplicatingVarianceSwapEngine;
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
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * The engines for variance swaps do not listen to their process, so a swap keeps its price until it is told to
 * calculate again. Values and counts are those of
 * {@code migration-harness/cpp/probes/pricingengines/forward/variance_swap_notifications_probe.cpp}.
 */
public class VarianceSwapNotificationsTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static final class Listener implements Observer {
        private int told = 0;

        @Override
        public void update() {
            ++told;
        }
    }

    private static PricingEngine engine(final String kind, final BlackScholesMertonProcess process) {
        if (kind.equals("replicating")) {
            return new ReplicatingVarianceSwapEngine(process, 5.0,
                    new double[] { 100.0, 105.0, 110.0, 115.0, 120.0, 125.0, 130.0, 135.0 },
                    new double[] { 50.0, 55.0, 60.0, 65.0, 70.0, 75.0, 80.0, 85.0, 90.0, 95.0, 100.0 });
        }
        return new MCVarianceSwapEngine.MakeMCVarianceSwapEngine(process).withStepsPerYear(50).withSamples(15)
                .withSeed(42).value();
    }

    @Test
    public void keepTheirPrice() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/forward/variance_swap_notifications");
        final ReferenceCheck check = new ReferenceCheck();
        final DayCounter act365 = new Actual365Fixed();
        final Calendar nullCalendar = new NullCalendar();
        for (final String kind : reference.caseNames()) {
            new Settings().setEvaluationDate(TODAY.clone());
            final SimpleQuote spot = new SimpleQuote(100.0);
            final SimpleQuote rate = new SimpleQuote(0.05);
            final SimpleQuote volatility = new SimpleQuote(0.2);
            final BlackScholesMertonProcess process = new BlackScholesMertonProcess(new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(new FlatForward(0, nullCalendar, 0.0, act365)),
                    new Handle<YieldTermStructure>(
                            new FlatForward(0, nullCalendar, new Handle<Quote>(rate), act365)),
                    new Handle<BlackVolTermStructure>(
                            new BlackConstantVol(0, nullCalendar, new Handle<Quote>(volatility), act365)));
            final Supplier<PricingEngine> engine = () -> engine(kind, process);
            final VarianceSwap swap =
                    new VarianceSwap(Position.Long, 0.03, 1000.0, TODAY.clone(), TODAY.add(180));
            swap.setPricingEngine(engine.get());
            final Listener listener = new Listener();
            swap.addObserver(listener);
            final Map<String, Runnable> changes = Map.of(
                    "start", () -> { },
                    "volatility", () -> volatility.setValue(0.3),
                    "recalculate", swap::recalculate,
                    "rate", () -> rate.setValue(0.08),
                    "new engine", () -> swap.setPricingEngine(engine.get()),
                    "spot", () -> spot.setValue(104.0),
                    "update of the swap", swap::update,
                    "volatility again", () -> volatility.setValue(0.25),
                    "evaluation date", () -> new Settings().setEvaluationDate(TODAY.add(30)));
            for (final Object o : (JSONArray) reference.getCase(kind).expectedRaw()) {
                final JSONObject expected = (JSONObject) o;
                final String what = expected.getString("what");
                listener.told = 0;
                changes.get(what).run();
                final int told = listener.told;
                final String name = kind + ", " + what;
                check.same(name + ", told", expected.get("told"), () -> told);
                check.value(name + ", NPV", expected.get("NPV"), swap::NPV);
                check.value(name + ", variance", expected.get("variance"), swap::variance);
            }
        }
        check.assertNoDifference();
    }
}
