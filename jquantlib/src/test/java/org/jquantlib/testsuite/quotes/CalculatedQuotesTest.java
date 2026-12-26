/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.quotes;

import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.instruments.Option;
import org.jquantlib.quotes.CompositeQuote;
import org.jquantlib.quotes.DerivedQuote;
import org.jquantlib.quotes.EurodollarFuturesImpliedStdDevQuote;
import org.jquantlib.quotes.FuturesConvAdjustmentQuote;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.ImpliedStdDevQuote;
import org.jquantlib.quotes.MultiCompositeQuote;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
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
}
