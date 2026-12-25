/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.quotes;

import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** A {@link SimpleQuote} with and without a value, see simple_quote_probe. */
public class SimpleQuoteReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("quotes/simple_quote");

    private final ReferenceCheck check = new ReferenceCheck();
    private int updates = 0;

    @Test
    public void matchesCpp() {
        final SimpleQuote quote = new SimpleQuote();
        final Observer count = () -> ++updates;
        quote.addObserver(count);
        state("empty", (JSONObject) REFERENCE.getCase("empty").expectedRaw(), quote);

        quote.setValue(1.5);
        final JSONArray steps = (JSONArray) REFERENCE.getCase("set").expectedRaw();
        state("set 0", steps.getJSONObject(0), quote);
        for (int i = 1; i < steps.length(); i++) {
            final JSONObject cpp = steps.getJSONObject(i);
            final double change = quote.setValue(cpp.getDouble("set"));
            check.value("change " + i, cpp.get("change"), () -> change);
            state("set " + i, cpp, quote);
        }

        quote.reset();
        state("reset", (JSONObject) REFERENCE.getCase("reset").expectedRaw(), quote);
        quote.setValue();
        state("reset again", (JSONObject) REFERENCE.getCase("reset_again").expectedRaw(), quote);
        check.same("not a number", REFERENCE.getCase("not_a_number").expectedRaw(),
                () -> new SimpleQuote(Double.NaN).isValid());
        check.assertNoDifference();
    }

    private void state(final String what, final JSONObject cpp, final SimpleQuote quote) {
        check.same(what + " valid", cpp.get("valid"), quote::isValid);
        check.same(what + " updates", cpp.get("updates"), () -> updates);
        if (cpp.get("value") instanceof Number) {
            check.value(what + " value", cpp.get("value"), quote::value);
        } else {
            check.error(what + " value", cpp.get("value"), quote::value);
        }
    }
}
