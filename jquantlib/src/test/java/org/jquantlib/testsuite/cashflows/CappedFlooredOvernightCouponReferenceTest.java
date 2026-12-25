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
import org.jquantlib.cashflow.BlackAveragingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightIndexedCouponPricer;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Capped and floored overnight coupons against C++ for every fixing convention of the underlying, on the daily rate
 * and on the rate of the period. Reference: {@code migration-harness/cpp/probes/python/cf_overnightcapfloor.cpp}.
 */
public class CappedFlooredOvernightCouponReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/cf_overnightcapfloor");
    private static final Date TODAY = new Date(23, Month.November, 2021);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Sofr sofr = new Sofr(new Handle<YieldTermStructure>());

    @Before
    public void storeFixings() {
        new Settings().setEvaluationDate(TODAY);
        sofr.clearFixings();
        final JSONArray fixings = (JSONArray) REFERENCE.getCase("fixings").expectedRaw();
        for (int i = 0; i < fixings.length(); ++i) {
            sofr.addFixing(new Date(fixings.getJSONArray(i).getLong(0)), fixings.getJSONArray(i).getDouble(1));
        }
    }

    @After
    public void restore() {
        sofr.clearFixings();
        new Settings().setEvaluationDate(savedDate);
    }

    private static double real(final JSONObject in, final String key) {
        return in.isNull(key) ? Constants.NULL_REAL : in.getDouble(key);
    }

    private static Object orNull(final Object cpp) {
        return cpp == JSONObject.NULL ? Constants.NULL_REAL : cpp;
    }

    private static OvernightIndexedCoupon underlying(final JSONObject in) {
        final Date end = new Date(in.getLong("end"));
        return new OvernightIndexedCoupon(end, 1000000.0, new Date(in.getLong("start")), end,
                new Sofr(new Handle<YieldTermStructure>(
                        new FlatForward(TODAY, in.getDouble("curve_rate"), new Actual360()))),
                in.getDouble("gearing"), in.getDouble("spread"), new Date(), new Date(), new DayCounter(), false,
                in.getBoolean("simple") ? RateAveraging.Type.Simple : RateAveraging.Type.Compound,
                in.isNull("lookback") ? Constants.NULL_NATURAL : in.getInt("lookback"), in.getInt("lockout"),
                in.getBoolean("shift"), in.getBoolean("compound_spread"));
    }

    private static CappedFlooredOvernightIndexedCoupon coupon(final JSONObject in) {
        return new CappedFlooredOvernightIndexedCoupon(underlying(in), real(in, "cap"), real(in, "floor"),
                in.getBoolean("naked"), in.getBoolean("daily"));
    }

    private static OvernightIndexedCouponPricer pricer(final JSONObject in) {
        final boolean normal = in.getBoolean("normal_vol");
        final Handle<OptionletVolatilityStructure> vol = new Handle<OptionletVolatilityStructure>(
                new ConstantOptionletVolatility(TODAY, new NullCalendar(), BusinessDayConvention.Following,
                        normal ? 0.0020 : 0.30, new Actual365Fixed(),
                        normal ? VolatilityType.Normal : VolatilityType.ShiftedLognormal, normal ? 0.0 : 0.01));
        return in.getBoolean("simple") ? new BlackAveragingOvernightIndexedCouponPricer(vol)
                : new BlackCompoundingOvernightIndexedCouponPricer(vol);
    }

    @Test
    public void matchesCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("fixings") || name.startsWith("error")) {
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final JSONObject in = cpp.getJSONObject("inputs");
            final CappedFlooredOvernightIndexedCoupon c = coupon(in);
            if (in.getBoolean("leg_pricer")) {
                CashFlows.setCouponPricer(leg(c), pricer(in));
            } else {
                c.setPricer(pricer(in));
            }
            check.same(name + " isCapped", cpp.get("is_capped"), c::isCapped);
            check.same(name + " isFloored", cpp.get("is_floored"), c::isFloored);
            check.value(name + " cap", orNull(cpp.get("cap")), c::cap);
            check.value(name + " floor", orNull(cpp.get("floor")), c::floor);
            check.value(name + " effectiveCap", orNull(cpp.get("effective_cap")), c::effectiveCap);
            check.value(name + " effectiveFloor", orNull(cpp.get("effective_floor")), c::effectiveFloor);
            check.value(name + " underlying rate", cpp.get("underlying_rate"), () -> c.underlying().rate());
            check.value(name + " rate", cpp.get("rate"), c::rate);
            check.value(name + " amount", cpp.get("amount"), c::amount);
            check.value(name + " effectiveCapletVolatility", orNull(cpp.get("effective_caplet_volatility")),
                    c::effectiveCapletVolatility);
            check.value(name + " effectiveFloorletVolatility", orNull(cpp.get("effective_floorlet_volatility")),
                    c::effectiveFloorletVolatility);
            check.value(name + " accruedAmount", cpp.get("accrued"),
                    () -> c.accruedAmount(new Date(cpp.getLong("accrual_date"))));
        }

        for (final Map.Entry<String, Runnable> refused : refused().entrySet()) {
            check.error(refused.getKey(),
                    ((JSONObject) REFERENCE.getCase(refused.getKey()).expectedRaw()).get("error"),
                    refused.getValue());
        }
        check.same("number of refused cases", REFERENCE.caseNames().stream().filter(n -> n.startsWith("error")).count(),
                () -> refused().size());
        check.assertNoDifference();
    }

    /** The current period with a cap, changed by the given keys and values. */
    private static JSONObject changed(final Object... changes) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("current_period_cap").expectedRaw();
        final JSONObject in = new JSONObject(cpp.getJSONObject("inputs").toString());
        for (int i = 0; i < changes.length; i += 2) {
            in.put((String) changes[i], changes[i + 1]);
        }
        return in;
    }

    private static Leg leg(final FloatingRateCoupon c) {
        final Leg leg = new Leg();
        leg.add(c);
        return leg;
    }

    private static Map<String, Runnable> refused() {
        final FloatingRateCouponPricer ibor = new BlackIborCouponPricer();
        final FloatingRateCouponPricer averaging = new ArithmeticAveragedOvernightIndexedCouponPricer();
        final FloatingRateCouponPricer compounding = new CompoundingOvernightIndexedCouponPricer();
        final Map<String, Runnable> refused = new HashMap<>();
        refused.put("error_cap_below_floor", () -> coupon(changed("cap", 0.0125, "floor", 0.0135)));
        refused.put("error_geared_daily_cap_below_floor",
                () -> coupon(changed("cap", 0.0125, "floor", 0.0135, "gearing", -1.0, "daily", true)));
        refused.put("error_geared_compounded_spread",
                () -> coupon(changed("compound_spread", true, "gearing", 1.5)));
        refused.put("error_no_pricer", () -> coupon(changed()).rate());
        refused.put("error_ibor_pricer", () -> coupon(changed()).setPricer(ibor));
        refused.put("error_leg_ibor_pricer_capped",
                () -> CashFlows.setCouponPricer(leg(coupon(changed())), ibor));
        refused.put("error_leg_averaging_pricer_capped",
                () -> CashFlows.setCouponPricer(leg(coupon(changed())), averaging));
        refused.put("error_leg_averaging_pricer",
                () -> CashFlows.setCouponPricer(leg(underlying(changed())), averaging));
        refused.put("error_leg_ibor_pricer",
                () -> CashFlows.setCouponPricer(leg(underlying(changed())), ibor));
        refused.put("error_leg_compounding_pricer_capped",
                () -> CashFlows.setCouponPricer(leg(coupon(changed("simple", true))), compounding));
        refused.put("error_leg_compounding_pricer",
                () -> CashFlows.setCouponPricer(leg(underlying(changed("simple", true))), compounding));
        return refused;
    }
}
