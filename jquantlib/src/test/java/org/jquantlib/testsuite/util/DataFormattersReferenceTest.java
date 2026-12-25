/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.Constants;
import org.jquantlib.util.DataFormatters;
import org.json.JSONObject;
import org.junit.Test;

/** Numbers in messages look as C++ prints them. */
public class DataFormattersReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("utilities/number_text");

    @Test
    public void numbersLookAsInCpp() {
        for (final String name : REFERENCE.caseNames()) {
            if (!"special".equals(name) && !"sequence".equals(name)) {
                final double x = REFERENCE.getCase(name).inputs().getDouble("number");
                final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                assertEquals(name, expected.getString("plain"), DataFormatters.number(x));
                assertEquals(name, expected.getString("scientific"), DataFormatters.scientific(x));
                assertEquals(name, expected.getString("digits12"), DataFormatters.number(x, 12));
                assertEquals(name, expected.getString("digits16"), DataFormatters.number(x, 16));
                // the largest number is Null<Rate> here, and a smaller one in C++
                final String rate = x == Constants.NULL_REAL ? "null" : expected.getString("rate");
                assertEquals(name, rate, DataFormatters.rate(x));
            }
        }
    }

    @Test
    public void infinityAndNaN() {
        final var expected = REFERENCE.getCase("special").expectedArray();
        final double[] numbers = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN};
        for (int i = 0; i < numbers.length; ++i) {
            assertEquals(expected.getString(i), DataFormatters.number(numbers[i]));
            assertEquals(expected.getString(i), DataFormatters.scientific(numbers[i]));
        }
    }

    @Test
    public void sequences() {
        final var expected = REFERENCE.getCase("sequence").expectedArray();
        assertEquals(expected.getString(0), DataFormatters.sequence());
        assertEquals(expected.getString(1), DataFormatters.sequence(1.0, 0.25, 1.0 / 3.0));
    }

    @Test
    public void onlyTheFirstTeensAreSpecialOrdinals() {
        assertEquals("1st 2nd 3rd 4th 11th 12th 13th 21st 111st", String.join(" ", DataFormatters.ordinal(1),
                DataFormatters.ordinal(2), DataFormatters.ordinal(3), DataFormatters.ordinal(4),
                DataFormatters.ordinal(11), DataFormatters.ordinal(12), DataFormatters.ordinal(13),
                DataFormatters.ordinal(21), DataFormatters.ordinal(111)));
    }
}
