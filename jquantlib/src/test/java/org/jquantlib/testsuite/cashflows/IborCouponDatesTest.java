/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.GBPLibor;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The dates and times behind an {@link IborCoupon} fixing, and the forecast fixing, against C++. Reference:
 * {@code migration-harness/cpp/probes/cashflows/ibor_coupon_dates_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class IborCouponDatesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/ibor_coupon_dates");

    private final String name;

    public IborCouponDatesTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static IborIndex index(final String index, final Handle<YieldTermStructure> curve) {
        return switch (index) {
            case "Euribor6M" -> new Euribor(new Period(6, TimeUnit.Months), curve);
            case "Euribor1W" -> new Euribor(new Period(1, TimeUnit.Weeks), curve);
            case "USDLibor3M" -> new USDLibor(new Period(3, TimeUnit.Months), curve);
            case "GBPLibor6M" -> new GBPLibor(new Period(6, TimeUnit.Months), curve);
            default -> throw new IllegalArgumentException(index);
        };
    }

    @After
    public void restoreParCoupons() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Date today = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        if (in.getBoolean("par")) {
            IborCoupon.Settings.getInstance().createAtParCoupons();
        } else {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
        final IborIndex index = index(in.getString("index"),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, new Actual365Fixed())));

        for (int i = 0; i < expected.getJSONArray("dates").length(); i++) {
            final String row = expected.getJSONArray("dates").getString(i);
            final String[] serials = row.split(" ");
            final Date start = new Date(Long.parseLong(serials[0]));
            final Date end = new Date(Long.parseLong(serials[1]));
            final IborCoupon coupon = new IborCoupon(end, 100.0, start, end, in.getInt("fixing_days"), index, 1.0, 0.0,
                    new Date(), new Date(), index.dayCounter(), in.getBoolean("arrears"));
            coupon.setPricer(new BlackIborCouponPricer());
            assertEquals(in.getString("columns"), row,
                    start.serialNumber() + " " + end.serialNumber() + " " + coupon.fixingDate().serialNumber() + " "
                            + coupon.fixingValueDate().serialNumber() + " "
                            + coupon.fixingMaturityDate().serialNumber() + " "
                            + coupon.fixingEndDate().serialNumber());
            check("spanningTime", expected, i, coupon.spanningTime());
            check("spanningTimeIndexMaturity", expected, i, coupon.spanningTimeIndexMaturity());
            check("indexFixing", expected, i, coupon.indexFixing());
        }
    }

    private static void check(final String quantity, final JSONObject expected, final int i, final double actual) {
        final double cpp = expected.getJSONArray(quantity).getDouble(i);
        assertTrue(quantity + " of coupon " + i + ": expected " + cpp + ", got " + actual,
                Tolerance.tight(actual, cpp));
    }
}
