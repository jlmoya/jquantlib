package org.jquantlib.testsuite.time;

import java.util.function.Supplier;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Relations, arithmetic and text of every ordered pair of 30 periods, against C++. Reference:
 * {@code migration-harness/cpp/probes/python/time_period.cpp}. A string there is the message of an exception.
 */
public class PeriodReferenceTest {

    private final ReferenceReader reference = ReferenceReader.load("python/time_period");
    private final ReferenceCheck check = new ReferenceCheck();

    private static Period period(final JSONObject c, final String key) {
        final JSONArray p = c.getJSONArray(key);
        return new Period(p.getInt(0), TimeUnit.values()[p.getInt(1)]);
    }

    /** What {@code f} returns, or the message of its exception, in the form that the probe prints. */
    private static String outcome(final Supplier<?> f) {
        final Object value;
        try {
            value = f.get();
        } catch (final LibraryException e) {
            return e.getMessage();
        }
        // length and unit, because equality of periods does not tell 60M from 5Y
        return value instanceof Period p ? "[" + p.length() + "," + p.units().ordinal() + "]"
                : value instanceof Boolean b ? (b ? "1" : "0") : value.toString();
    }

    private void compare(final String what, final Object cpp, final Supplier<?> f) {
        check.same(what, cpp.toString(), () -> outcome(f));
    }

    @Test
    public void pairsMatchCpp() {
        for (final Object o : (JSONArray) reference.getCase("pairs").expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final Period a = period(c, "a");
            final Period b = period(c, "b");
            final String pair = a.length() + " " + a.units() + ", " + b.length() + " " + b.units() + ": ";
            compare(pair + "lt", c.get("lt"), () -> a.lt(b));
            compare(pair + "eq", c.get("eq"), () -> a.eq(b));
            compare(pair + "ne", c.get("ne"), () -> a.neq(b));
            compare(pair + "gt", c.get("gt"), () -> a.gt(b));
            compare(pair + "le", c.get("le"), () -> a.le(b));
            compare(pair + "ge", c.get("ge"), () -> a.ge(b));
            compare(pair + "add", c.get("add"), () -> a.add(b));
            compare(pair + "sub", c.get("sub"), () -> a.sub(b));
            // equals must not throw, so two periods that C++ cannot compare are different
            final boolean equal = c.get("eq") instanceof Integer i && i == 1;
            check.same(pair + "equals", equal, () -> a.equals(b));
            if (equal) {
                check.same(pair + "hash", a.hashCode(), b::hashCode);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void divisionsMatchCpp() {
        for (final Object o : (JSONArray) reference.getCase("divisions").expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final Period a = period(c, "a");
            final int n = c.getInt("n");
            compare(a.length() + " " + a.units() + " / " + n, c.get("value"), () -> a.div(n));
        }
        check.assertNoDifference();
    }

    @Test
    public void normalizedAndTextMatchCpp() {
        for (final Object o : (JSONArray) reference.getCase("single").expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final Period a = period(c, "a");
            final String what = a.length() + " " + a.units();
            compare(what + " normalized", c.get("normalized"), a::normalized);
            final String cppShort = c.getString("short").replaceFirst("^error: ", "");
            compare(what + " short", cppShort, a::getShortFormat);
            compare(what + " long", c.getString("long").replaceFirst("^error: ", ""), a::getLongFormat);
            if (cppShort.equals(c.getString("short"))) {
                compare(what + " text", cppShort, a::toString);
            }
        }
        check.assertNoDifference();
    }
}
