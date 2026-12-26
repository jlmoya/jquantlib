/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.quotes;

import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.instruments.Option;
import org.jquantlib.quotes.EurodollarFuturesImpliedStdDevQuote;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.ImpliedStdDevQuote;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.json.JSONArray;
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
}
