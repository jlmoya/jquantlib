package org.jquantlib.testsuite.cashflows;

import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.FractionalDividend;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

/** Dividends and call prices without an amount, against {@code missing_amounts_probe.cpp}. */
public class MissingAmountsReferenceTest {

    private final ReferenceReader reference = ReferenceReader.load("cashflows/missing_amounts");
    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void dividend() {
        final JSONObject cpp = (JSONObject) reference.getCase("dividend").expectedRaw();
        final Date date = new Date(16, Month.September, 2015);
        check.error("no nominal", cpp.get("no nominal"), () -> new FractionalDividend(0.02, date).amount());
        check.value("of an underlying", cpp.get("of an underlying"),
                () -> new FractionalDividend(0.02, date).amount(150.0));
        check.value("nominal", cpp.get("nominal"), () -> new FractionalDividend(0.02, 100.0, date).amount());
        check.assertNoDifference();
    }

    @Test
    public void price() {
        final JSONObject cpp = (JSONObject) reference.getCase("price").expectedRaw();
        final Callability.Price none = new Callability.Price();
        check.error("none", cpp.get("none"), none::amount);
        check.same("clean", cpp.get("clean"), () -> none.type() == Callability.Price.Type.Clean);
        check.same("valid", cpp.get("valid"), none::isValid);
        check.value("given", cpp.get("given"),
                () -> new Callability.Price(101.0, Callability.Price.Type.Dirty).amount());
        check.assertNoDifference();
    }
}
