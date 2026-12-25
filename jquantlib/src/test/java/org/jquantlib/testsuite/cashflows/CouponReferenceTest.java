package org.jquantlib.testsuite.cashflows;

import java.util.HashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Coupons without reference dates, and the accrued amount of coupons that trade ex coupon, against C++. Reference:
 * {@code migration-harness/cpp/probes/cashflows/coupon_defaults_probe.cpp}.
 */
public class CouponReferenceTest {

    private final Date savedDate = new Settings().evaluationDate().clone();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(15, Month.June, 2026));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(new Date(15, Month.June, 2026), 0.03, new Actual360()));
        final Date start = new Date(1, Month.July, 2026);
        final Date end = new Date(4, Month.January, 2027);
        final Date payment = new Date(6, Month.January, 2027);
        final Date ex = new Date(21, Month.December, 2026);
        final DayCounter isma = new ActualActual(ActualActual.Convention.ISMA);

        final Map<String, Coupon> coupons = new HashMap<>();
        coupons.put("fixed", new FixedRateCoupon(100.0, payment, 0.04, isma, start, end, new Date(), new Date(), ex));
        final IborCoupon ibor = new IborCoupon(payment, 100.0, start, end, 2,
                new Euribor(new Period(6, TimeUnit.Months), curve), 1.0, 0.0, new Date(), new Date(), isma, false, ex);
        ibor.setPricer(new BlackIborCouponPricer());
        coupons.put("ibor", ibor);
        coupons.put("overnight", new OvernightIndexedCoupon(payment, 100.0, start, end, new Estr(curve), 1.0, 0.0,
                new Date(), new Date(), isma, false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false,
                false));
        coupons.put("yoy", new YoYInflationCoupon(100.0, payment, start, end, 0,
                new YoYInflationIndex(new EUHICP(Frequency.Monthly, false, false)), new Period(3, TimeUnit.Months),
                CPI.InterpolationType.Flat, isma));

        final ReferenceReader reference = ReferenceReader.load("cashflows/coupon_defaults");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final Coupon coupon = coupons.get(name);
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            check.date(name + " reference start", cpp.get("ref_start"), coupon::referencePeriodStart);
            check.date(name + " reference end", cpp.get("ref_end"), coupon::referencePeriodEnd);
            check.value(name + " accrual period", cpp.get("accrual_period"), coupon::accrualPeriod);
            if (cpp.has("fixing_date")) {
                check.date(name + " fixing date", cpp.get("fixing_date"), ((YoYInflationCoupon) coupon)::fixingDate);
                continue;
            }
            check.value(name + " amount", cpp.get("amount"), coupon::amount);
            final JSONArray accrued = cpp.getJSONArray("accrued");
            for (int i = 0; i < accrued.length(); ++i) {
                final Date date = new Date(accrued.getJSONArray(i).getInt(0));
                check.value(name + " accrued period on " + date, accrued.getJSONArray(i).get(1),
                        () -> coupon.accruedPeriod(date));
                check.value(name + " accrued amount on " + date, accrued.getJSONArray(i).get(2),
                        () -> coupon.accruedAmount(date));
            }
        }
        check.assertNoDifference();
    }
}
