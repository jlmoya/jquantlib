/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import java.util.HashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Overnight coupons and their two default pricers against C++ under every fixing convention: lookback, lockout,
 * observation shift, telescopic value dates, a spread that compounds daily, a rounded rate. Each moves other dates or
 * numbers, so the schedule is compared next to the rate. Reference:
 * {@code migration-harness/cpp/probes/python/cf_overnightcoupon.cpp}.
 */
public class OvernightIndexedCouponReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/cf_overnightcoupon");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Map<String, OvernightIndex> fixed = new HashMap<>();

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    @Before
    public void storeFixings() {
        final JSONObject fixings = expected("fixings");
        for (final String name : fixings.keySet()) {
            final OvernightIndex index = index(name, new Handle<YieldTermStructure>());
            index.clearFixings();
            final JSONArray series = fixings.getJSONArray(name);
            for (int i = 0; i < series.length(); ++i) {
                index.addFixing(new Date(series.getJSONArray(i).getLong(0)), series.getJSONArray(i).getDouble(1));
            }
            fixed.put(name, index);
        }
    }

    @After
    public void restore() {
        fixed.values().forEach(OvernightIndex::clearFixings);
        new Settings().setEvaluationDate(savedDate);
    }

    private static OvernightIndex index(final String name, final Handle<YieldTermStructure> curve) {
        return switch (name) {
            case "sofr" -> new Sofr(curve);
            case "estr" -> new Estr(curve);
            default -> new OvernightIndex(name, name.equals("delayed") ? 1 : 0, new USDCurrency(),
                    new UnitedStates(UnitedStates.Market.SOFR), new Actual360(), curve);
        };
    }

    private static Date date(final JSONObject in, final String key) {
        return in.isNull(key) ? new Date() : new Date(in.getLong(key));
    }

    private static OvernightIndexedCoupon coupon(final JSONObject in) {
        final Date today = date(in, "eval");
        new Settings().setEvaluationDate(today);
        Handle<YieldTermStructure> curve = new Handle<>();
        if (!in.isNull("curve_end")) {
            curve = new Handle<YieldTermStructure>(new InterpolatedDiscountCurve<LogLinear>(LogLinear.class,
                    new Date[] { today, date(in, "curve_end") }, new double[] { 1.0, 0.99 }, new Actual360()));
        } else if (!in.isNull("curve_rate")) {
            curve = new Handle<YieldTermStructure>(new FlatForward(today, in.getDouble("curve_rate"),
                    new Actual360()));
        }
        final OvernightIndexedCoupon coupon = new OvernightIndexedCoupon(date(in, "payment"), 1000000.0,
                date(in, "start"), date(in, "end"), index(in.getString("index"), curve), in.getDouble("gearing"),
                in.getDouble("spread"), new Date(), new Date(),
                in.getBoolean("act365") ? new Actual365Fixed() : new DayCounter(), in.getBoolean("telescopic"),
                in.getBoolean("simple") ? RateAveraging.Type.Simple : RateAveraging.Type.Compound,
                in.isNull("lookback") ? Constants.NULL_NATURAL : in.getInt("lookback"), in.getInt("lockout"),
                in.getBoolean("shift"), in.getBoolean("compound_spread"), date(in, "rate_start"),
                date(in, "rate_end"), date(in, "ex_coupon"), in.isNull("rounding") ? null : in.getInt("rounding"));
        if (!in.isNull("pricer")) {
            final JSONArray p = in.getJSONArray("pricer");
            coupon.setPricer(new ArithmeticAveragedOvernightIndexedCouponPricer(p.getDouble(0), p.getDouble(1),
                    p.getBoolean(2)));
        }
        return coupon;
    }

    @Test
    public void matchesCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject cpp = expected(name);
            if (name.equals("fixings")) {
                continue;
            }
            if (cpp.has("error")) {
                if (cpp.getString("error_in").equals("rate")) {
                    final OvernightIndexedCoupon c = coupon(cpp.getJSONObject("inputs"));
                    check.error(name, cpp.get("error"), c::rate);
                } else {
                    check.error(name, cpp.get("error"), () -> coupon(cpp.getJSONObject("inputs")));
                }
                continue;
            }
            final OvernightIndexedCoupon c = coupon(cpp.getJSONObject("inputs"));
            check.same(name + " fixingDays", cpp.get("fixing_days"), c::fixingDays);
            check.same(name + " lockoutDays", cpp.get("lockout_days"), c::lockoutDays);
            check.same(name + " applyObservationShift", cpp.get("apply_observation_shift"), c::applyObservationShift);
            check.same(name + " canApplyTelescopicFormula", cpp.get("can_apply_telescopic_formula"),
                    c::canApplyTelescopicFormula);
            check.date(name + " fixingDate", cpp.get("fixing_date"), c::fixingDate);
            check.dates(name + " valueDates", cpp.get("value_dates"), c::valueDates);
            check.dates(name + " fixingDates", cpp.get("fixing_dates"), c::fixingDates);
            check.dates(name + " interestDates", cpp.get("interest_dates"), c::interestDates);
            check.values(name + " dt", cpp.get("dt"), c::dt);
            check.value(name + " rate", cpp.get("rate"), c::rate);
            check.value(name + " amount", cpp.get("amount"), c::amount);
            check.value(name + " effectiveSpread", cpp.get("effective_spread"), c::effectiveSpread);
            if (cpp.has("effective_index_fixing")) {
                check.value(name + " effectiveIndexFixing", cpp.get("effective_index_fixing"),
                        c::effectiveIndexFixing);
            } else {
                check.error(name + " effectiveIndexFixing", "Average OIS Coupon does not have an effectiveIndexFixing",
                        c::effectiveIndexFixing);
            }
            final JSONArray accrued = cpp.getJSONArray("accrued");
            for (int i = 0; i < accrued.length(); ++i) {
                final Date d = new Date(accrued.getJSONArray(i).getLong(0));
                check.value(name + " accrued on " + d, accrued.getJSONArray(i).get(1), () -> c.accruedAmount(d));
            }
        }
        check.assertNoDifference();
    }
}
