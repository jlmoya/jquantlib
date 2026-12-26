/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.quotes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.Option;
import org.jquantlib.quotes.CompositeQuote;
import org.jquantlib.quotes.DerivedQuote;
import org.jquantlib.quotes.EurodollarFuturesImpliedStdDevQuote;
import org.jquantlib.quotes.ForwardSwapQuote;
import org.jquantlib.quotes.FuturesConvAdjustmentQuote;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.ImpliedStdDevQuote;
import org.jquantlib.quotes.MultiCompositeQuote;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Reference: {@code migration-harness/cpp/probes/quotes/calculated_quotes_probe.cpp}. */
public class CalculatedQuotesTest {

    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceReader reference = ReferenceReader.load("quotes/calculated_quotes");
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    @After
    public void resetDate() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private void compare(final String what, final Object expected, final DoubleSupplier value) {
        if (expected instanceof String) {
            check.error(what, expected, value::getAsDouble);
        } else {
            check.value(what, expected, value);
        }
    }

    private static Handle<Quote> handle(final Quote quote) {
        return new Handle<>(quote);
    }

    @Test
    public void impliedStandardDeviations() {
        for (final int iterations : new int[] { 100, 3, 1 }) {
            final JSONArray values = reference.getCase("implied/" + iterations).expectedArray();
            final SimpleQuote forward = new SimpleQuote(0.05), price = new SimpleQuote(0.0125);
            final ImpliedStdDevQuote implied = new ImpliedStdDevQuote(Option.Type.Call, handle(forward),
                    handle(price), 0.045, 0.3, 1.0e-10, iterations);
            compare("start, " + iterations, values.get(0), implied::value);
            forward.setValue(0.051);
            compare("from the last result, " + iterations, values.get(1), implied::value);
            price.setValue(0.001);
            compare("less than the intrinsic value, " + iterations, values.get(2), implied::value);
            price.setValue(0.0125);
            compare("from zero, " + iterations, values.get(3), implied::value);
        }
        check.assertNoDifference();
    }

    @Test
    public void eurodollarFutures() {
        for (final int iterations : new int[] { 100, 3, 1 }) {
            final JSONArray rates = reference.getCase("eurodollar/" + iterations).expectedArray();
            final SimpleQuote future = new SimpleQuote(95.0), call = new SimpleQuote(0.6), put = new SimpleQuote(0.7);
            final EurodollarFuturesImpliedStdDevQuote eurodollar = new EurodollarFuturesImpliedStdDevQuote(
                    handle(future), handle(call), handle(put), 95.5, 0.15, 1.0e-10, iterations);
            compare("call, " + iterations, rates.get(0), eurodollar::value);
            future.setValue(95.8);
            compare("put, " + iterations, rates.get(1), eurodollar::value);
            put.setValue(-0.1);
            compare("negative price, " + iterations, rates.get(2), eurodollar::value);
        }
        check.assertNoDifference();
    }

    @Test
    public void resultsThatAreNotNumbersAreKept() {
        final JSONObject calls =
                (JSONObject) reference.getCase("calls when the result is not a number").expectedRaw();
        final int[] count = { 0 };
        final Handle<Quote> one = handle(new SimpleQuote(-1.0));
        final Map<String, Quote> quotes = Map.of(
                "derived", new DerivedQuote(one, x -> {
                    count[0]++;
                    return Math.sqrt(x);
                }),
                "composite", new CompositeQuote(one, one, (x, y) -> {
                    count[0]++;
                    return Math.sqrt(x);
                }),
                "multi", new MultiCompositeQuote(List.of(one, one), x -> {
                    count[0]++;
                    return Math.sqrt(x[0]);
                }));
        for (final String name : calls.keySet()) {
            count[0] = 0;
            for (int i = 0; i < 3; i++) {
                quotes.get(name).value();
            }
            check.same(name, calls.get(name), () -> count[0]);
        }
        check.assertNoDifference();
    }

    private static final class Counter implements Observer {
        private int count = 0;

        @Override
        public void update() {
            count++;
        }
    }

    @Test
    public void convexityAdjustment() {
        final Date imm = new Date(16, 12, 2015);
        final SimpleQuote volatility = new SimpleQuote(0.015);
        final FuturesConvAdjustmentQuote adjustment = new FuturesConvAdjustmentQuote(new Euribor3M(), imm,
                handle(new SimpleQuote(99.0)), handle(volatility), handle(new SimpleQuote(0.03)));
        final Map<String, Runnable> changes = Map.of(
                "start", () -> { },
                "next day", () -> new Settings().setEvaluationDate(TODAY.add(1)),
                "same day", () -> new Settings().setEvaluationDate(TODAY.add(1)),
                "later", () -> new Settings().setEvaluationDate(TODAY.add(60)),
                "volatility", () -> volatility.setValue(0.02),
                "after the future", () -> new Settings().setEvaluationDate(imm.add(1)),
                "back", () -> new Settings().setEvaluationDate(TODAY.clone()));
        final Counter counter = new Counter();
        adjustment.addObserver(counter);
        for (final Object o : reference.getCase("convexity adjustment").expectedArray()) {
            final JSONObject step = (JSONObject) o;
            final String what = step.getString("what");
            changes.get(what).run();
            check.same(what + ", notifications", step.get("notifications"), () -> counter.count);
            compare(what, step.get("value"), adjustment::value);
            counter.count = 0;
        }
        check.assertNoDifference();
    }

    /** What the lazy quotes have besides {@link Quote}. */
    private record Lazy(Quote quote, BooleanSupplier isCalculated, Runnable freeze, Runnable unfreeze,
            Runnable recalculate, Runnable alwaysForwardNotifications) {
    }

    private record Change(String what, Runnable change) {
    }

    private static Change add(final String what, final SimpleQuote quote, final double x) {
        return new Change(what, () -> quote.setValue(quote.value() + x));
    }

    private void follow(final String name, final Lazy lazy, final Change... changes) {
        final Quote quote = lazy.quote;
        final DerivedQuote derived = new DerivedQuote(handle(quote), x -> 2.0 * x);
        final Counter counter = new Counter();
        quote.addObserver(counter);
        final Runnable all = () -> List.of(changes).forEach(c -> c.change.run());
        final Iterator<Object> steps = reference.getCase("quote on a quote/" + name).expectedArray().iterator();
        final BiConsumer<String, Runnable> step = (what, change) -> {
            final JSONObject cpp = (JSONObject) steps.next();
            assertEquals(cpp.getString("what"), what);
            if (cpp.has("refusal") && !"none".equals(cpp.get("refusal"))) {
                check.error(name + ", " + what, cpp.get("refusal"), change::run);
            } else {
                change.run();
            }
            check.same(name + ", " + what + ", notifications", cpp.get("notifications"), () -> counter.count);
            check.same(name + ", " + what + ", calculated", cpp.get("calculated"), lazy.isCalculated::getAsBoolean);
            check.same(name + ", " + what + ", valid", cpp.get("valid"), quote::isValid);
            check.same(name + ", " + what + ", derived valid", cpp.get("derived valid"), derived::isValid);
            compare(name + ", " + what + ", derived value", cpp.get("derived value"), derived::value);
            compare(name + ", " + what + ", value", cpp.get("value"), quote::value);
            counter.count = 0;
        };
        step.accept("start", () -> { });
        for (final Change c : changes) {
            step.accept(c.what, c.change);
        }
        step.accept("all changes", all);
        lazy.freeze.run();
        step.accept("frozen", changes[0].change);
        step.accept("unfrozen", lazy.unfreeze);
        step.accept("recalculated", lazy.recalculate);
        lazy.alwaysForwardNotifications.run();
        step.accept("all changes, each forwarded", all);
        assertFalse(steps.hasNext());
    }

    @Test
    public void quoteOnAnImpliedStandardDeviation() {
        final SimpleQuote forward = new SimpleQuote(0.05), price = new SimpleQuote(0.0125);
        final ImpliedStdDevQuote q =
                new ImpliedStdDevQuote(Option.Type.Call, handle(forward), handle(price), 0.045, 0.3, 1.0e-10);
        follow("implied", new Lazy(q, q::isCalculated, q::freeze, q::unfreeze, q::recalculate,
                q::alwaysForwardNotifications), add("forward", forward, 0.001), add("price", price, 0.0005),
                add("same price", price, 0.0));
        check.assertNoDifference();
    }

    @Test
    public void quoteOnAnEurodollarFuture() {
        final SimpleQuote future = new SimpleQuote(95.0), call = new SimpleQuote(0.6), put = new SimpleQuote(0.7);
        final EurodollarFuturesImpliedStdDevQuote q = new EurodollarFuturesImpliedStdDevQuote(handle(future),
                handle(call), handle(put), 95.5, 0.15, 1.0e-10);
        follow("eurodollar", new Lazy(q, q::isCalculated, q::freeze, q::unfreeze, q::recalculate,
                q::alwaysForwardNotifications), add("future", future, 0.1), add("call", call, 0.05),
                add("put", put, 0.05));
        final EurodollarFuturesImpliedStdDevQuote none = new EurodollarFuturesImpliedStdDevQuote(
                handle(new SimpleQuote(95.0)), new Handle<Quote>(), handle(put), 95.5);
        follow("eurodollar without a call", new Lazy(none, none::isCalculated, none::freeze, none::unfreeze,
                none::recalculate, none::alwaysForwardNotifications), add("put", put, 0.05));
        check.assertNoDifference();
    }

    @Test
    public void quoteOnAForwardSwap() {
        final SimpleQuote rate = new SimpleQuote(0.03), spread = new SimpleQuote(0.001);
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(0, new Target(), handle(rate), new Actual360()));
        final ForwardSwapQuote q = new ForwardSwapQuote(
                new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve), handle(spread),
                new Period(2, TimeUnit.Years));
        follow("forward swap", new Lazy(q, q::isCalculated, q::freeze, q::unfreeze, q::recalculate,
                q::alwaysForwardNotifications), add("rate", rate, 0.001), add("spread", spread, 0.0005),
                new Change("next day", () -> new Settings()
                        .setEvaluationDate(new Settings().evaluationDate().add(1))));
        check.assertNoDifference();
    }
}
