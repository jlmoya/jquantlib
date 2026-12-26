/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import org.jquantlib.SavedSettings;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationCouponPricer;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.UKRegion;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class YoYCouponProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    private static double strike(final JSONObject row, final String key) {
        return "null".equals(row.get(key)) ? Constants.NULL_REAL : row.getDouble(key);
    }

    @Test
    public void ratesAndEffectiveStrikes() {
        final Date today = new Date(13, Month.August, 2007);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date[] dates = {new Date(1, Month.May, 2007), new Date(13, Month.August, 2008),
                new Date(13, Month.August, 2009), new Date(13, Month.August, 2010),
                new Date(13, Month.August, 2012), new Date(13, Month.August, 2017)};
        final double[] rates = {0.025, 0.027, 0.029, 0.031, 0.034, 0.036};
        final YoYInflationTermStructure curve = new InterpolatedYoYInflationCurve<>(Linear.class, today, dates,
                rates, Frequency.Monthly, dc);
        curve.enableExtrapolation();
        final YoYInflationIndex index = new YoYInflationIndex("YY_UKRPI", new UKRegion(), false, Frequency.Monthly,
                new Period(2, TimeUnit.Months), new Europe.GBPCurrency(), new Handle<>(curve));
        try {
            for (int i = 0; i < 31; ++i) {
                index.addFixing(new Date(1, Month.January, 2005).add(new Period(i, TimeUnit.Months)), 0.025);
            }
            compare(index, dc);
        } finally {
            index.clearFixings();
        }
    }

    private static void compare(final YoYInflationIndex index, final DayCounter dc) {
        final ReferenceReader ref = ReferenceReader.load("cashflows/capped_floored_yoy_inflation_coupon");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final YoYInflationCoupon base = new YoYInflationCoupon(new Date(in.getLong("paymentDate_serial")),
                    in.getDouble("notional"), new Date(in.getLong("startDate_serial")), new Date(in.getLong("endDate_serial")),
                    0, index, new Period(in.getInt("observationLag_months"), TimeUnit.Months),
                    CPI.InterpolationType.AsIndex, dc, in.getDouble("gearing"), in.getDouble("spread"));
            final CappedFlooredYoYInflationCoupon coupon = new CappedFlooredYoYInflationCoupon(base,
                    strike(in, "cap"), strike(in, "floor"));
            check.same(name + " capped", cpp.get("isCapped"), coupon::isCapped);
            check.same(name + " floored", cpp.get("isFloored"), coupon::isFloored);
            check.date(name, cpp.get("date_serial"), coupon::date);
            if (cpp.has("rate")) {
                coupon.setPricer(new YoYInflationCouponPricer());
                check.value(name + " underlying", cpp.get("underlyingRate"), base::rate);
                check.value(name + " rate", cpp.get("rate"), coupon::rate);
                check.value(name + " amount", cpp.get("amount"), coupon::amount);
            } else {
                check.value(name + " cap", strike(cpp, "cap"), coupon::cap);
                check.value(name + " floor", strike(cpp, "floor"), coupon::floor);
                if (cpp.has("effectiveCap")) {
                    check.value(name + " effective cap", cpp.get("effectiveCap"), coupon::effectiveCap);
                }
                if (cpp.has("effectiveFloor")) {
                    check.value(name + " effective floor", cpp.get("effectiveFloor"), coupon::effectiveFloor);
                }
            }
        }
        check.assertNoDifference();
    }
}
