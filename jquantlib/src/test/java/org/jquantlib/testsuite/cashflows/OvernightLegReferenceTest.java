/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightIndexedCouponPricer;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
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
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Every option of {@link OvernightLeg} against C++, on a schedule with a short first period. Reference:
 * {@code migration-harness/cpp/probes/python/cf_overnightleg.cpp}.
 */
public class OvernightLegReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/cf_overnightleg");
    private static final Date TODAY = new Date(23, Month.November, 2021);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final OvernightIndex sofr = new Sofr(
            new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.0200, new Actual360())));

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

    private static Schedule schedule() {
        return new MakeSchedule().from(new Date(4, Month.November, 2021)).to(new Date(14, Month.October, 2022))
                .withTenor(new Period(3, TimeUnit.Months))
                .withCalendar(new UnitedStates(UnitedStates.Market.SOFR))
                .withConvention(BusinessDayConvention.ModifiedFollowing).backwards().schedule();
    }

    private static OvernightIndexedCouponPricer blackPricer() {
        return new BlackCompoundingOvernightIndexedCouponPricer(new Handle<OptionletVolatilityStructure>(
                new ConstantOptionletVolatility(TODAY, new NullCalendar(), BusinessDayConvention.Following, 0.30,
                        new Actual365Fixed(), VolatilityType.ShiftedLognormal, 0.01)));
    }

    private static Map<String, Consumer<OvernightLeg>> options() {
        final Map<String, Consumer<OvernightLeg>> options = new HashMap<>();
        options.put("default", l -> { });
        options.put("telescopic", l -> l.withTelescopicValueDates(true));
        options.put("averaged", l -> l.withAveragingMethod(RateAveraging.Type.Simple));
        options.put("averaged_telescopic",
                l -> l.withAveragingMethod(RateAveraging.Type.Simple).withTelescopicValueDates(true));
        options.put("lookback", l -> l.withLookbackDays(3));
        options.put("lockout", l -> l.withLockoutDays(4));
        options.put("lookback_shift", l -> l.withLookbackDays(3).withObservationShift(true));
        options.put("compounded_spread", l -> l.compoundingSpreadDaily(true));
        options.put("rounding", l -> l.withRoundingPrecision(4));
        options.put("daily_caps", l -> l.withCaps(0.0210).withDailyCapFloor(true).withCouponPricer(blackPricer()));
        options.put("period_caps", l -> l.withCaps(0.0210).withCouponPricer(blackPricer()));
        options.put("last_days", l -> l.withLookbackDays(2).withLastRecentPeriod(new Period(1, TimeUnit.Weeks)));
        options.put("everything", l -> l.withPaymentLag(2).withTelescopicValueDates(true).withLookbackDays(3)
                .withLockoutDays(2).withObservationShift(true).compoundingSpreadDaily(true)
                .withRoundingPrecision(5));
        options.put("tiny_gearing", l -> l.withGearings(1.0e-30).withPaymentDayCounter(new Actual360()));
        return options;
    }

    @Test
    public void matchesCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        final Map<String, Consumer<OvernightLeg>> options = options();
        assertEquals("cases", REFERENCE.caseNames().size(), options.size() + 3);
        for (final Map.Entry<String, Consumer<OvernightLeg>> option : options.entrySet()) {
            final JSONArray cpp = (JSONArray) REFERENCE.getCase(option.getKey()).expectedRaw();
            final OvernightLeg builder = new OvernightLeg(schedule(), sofr).withNotionals(1000000.0)
                    .withSpreads(0.0015);
            option.getValue().accept(builder);
            final Leg leg = builder.leg();
            check.same(option.getKey() + " size", cpp.length(), leg::size);
            for (int i = 0; i < cpp.length(); ++i) {
                compare(check, option.getKey() + " " + i, cpp.getJSONObject(i), leg.get(i));
            }
        }

        check.error("error_averaged_lookback", REFERENCE.getCase("error_averaged_lookback").expectedRaw(),
                () -> new OvernightLeg(schedule(), sofr).withNotionals(1.0)
                        .withAveragingMethod(RateAveraging.Type.Simple).withLookbackDays(2).leg());
        final List<Date> dates = Arrays.asList(new Date(4, Month.November, 2021), new Date(14, Month.January, 2022),
                new Date(14, Month.April, 2022));
        check.error("error_irregular_without_tenor",
                REFERENCE.getCase("error_irregular_without_tenor").expectedRaw(),
                () -> new OvernightLeg(new Schedule(dates, new NullCalendar(), BusinessDayConvention.Unadjusted, null,
                        null, null, false, Arrays.asList(false, true)), sofr).withNotionals(1.0).leg());
        check.assertNoDifference();
    }

    /** Reference: {@code migration-harness/cpp/probes/cashflows/overnight_leg_dates_probe.cpp}. */
    @Test
    public void datesMatchCpp() {
        new Settings().setEvaluationDate(new Date(3, Month.January, 2022));
        final OvernightIndex index = new Sofr(new Handle<YieldTermStructure>(
                new FlatForward(new Date(3, Month.January, 2022), 0.0200, new Actual360())));
        final Schedule schedule = new MakeSchedule().from(new Date(14, Month.April, 2022))
                .to(new Date(30, Month.November, 2022)).withTenor(new Period(3, TimeUnit.Months))
                .withCalendar(new UnitedStates(UnitedStates.Market.SOFR))
                .withConvention(BusinessDayConvention.ModifiedFollowing).forwards().schedule();
        final Schedule dates = new Schedule(Arrays.asList(new Date(14, Month.April, 2022),
                new Date(14, Month.July, 2022), new Date(14, Month.October, 2022)),
                new UnitedStates(UnitedStates.Market.SOFR));
        final Period fourDays = new Period(4, TimeUnit.Days);
        final Map<String, Consumer<OvernightLeg>> options = new HashMap<>();
        options.put("short_last", l -> { });
        options.put("in_advance", l -> l.inArrears(false));
        options.put("in_advance_dates_only", l -> l.inArrears(false));
        options.put("in_advance_last_week",
                l -> l.inArrears(false).withLastRecentPeriod(new Period(1, TimeUnit.Weeks)));
        options.put("last_days", l -> l.withLastRecentPeriod(fourDays));
        options.put("last_days_calendar", l -> l.inArrears(false).withLastRecentPeriod(fourDays)
                .withLastRecentPeriodCalendar(new Target()));
        options.put("payment_dates", l -> l.withPaymentLag(2).withPaymentDates(
                Arrays.asList(new Date(20, Month.July, 2022), new Date(23, Month.October, 2022))));
        options.put("zero_gearing", l -> l.withGearings(0.0).withSpreads(Arrays.asList(0.0100, 0.0300))
                .withCaps(0.0200).withFloors(0.0150).withPaymentDayCounter(new Actual360()));
        options.put("error_payment_dates",
                l -> l.withPaymentDates(Arrays.asList(new Date(20, Month.July, 2022))));
        options.put("error_averaging_pricer",
                l -> l.withCouponPricer(new ArithmeticAveragedOvernightIndexedCouponPricer()));
        options.put("error_compounding_pricer", l -> l.withAveragingMethod(RateAveraging.Type.Simple)
                .withCouponPricer(new CompoundingOvernightIndexedCouponPricer()));

        final ReferenceReader reference = ReferenceReader.load("cashflows/overnight_leg_dates");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final boolean datesOnly = !Arrays.asList("short_last", "in_advance", "in_advance_last_week", "last_days",
                    "last_days_calendar").contains(name);
            final OvernightLeg builder = new OvernightLeg(datesOnly ? dates : schedule, index)
                    .withNotionals(1000000.0);
            options.get(name).accept(builder);
            final Object cpp = reference.getCase(name).expectedRaw();
            if (cpp instanceof String) {
                check.error(name, cpp, builder::leg);
                continue;
            }
            final Leg leg = builder.leg();
            check.same(name + " size", ((JSONArray) cpp).length(), leg::size);
            for (int i = 0; i < leg.size(); ++i) {
                final JSONObject expected = ((JSONArray) cpp).getJSONObject(i);
                final Coupon coupon = (Coupon) leg.get(i);
                final String what = name + " " + i;
                check.date(what + " payment", expected.get("payment"), coupon::date);
                check.date(what + " reference start", expected.get("ref_start"), coupon::referencePeriodStart);
                check.date(what + " reference end", expected.get("ref_end"), coupon::referencePeriodEnd);
                check.value(what + " rate", expected.get("rate"), coupon::rate);
                check.value(what + " amount", expected.get("amount"), coupon::amount);
                check.same(what + " overnight", expected.has("rate_start"),
                        () -> coupon instanceof OvernightIndexedCoupon);
                if (coupon instanceof final OvernightIndexedCoupon c) {
                    check.date(what + " rate start", expected.get("rate_start"), c::rateComputationStartDate);
                    check.date(what + " rate end", expected.get("rate_end"), c::rateComputationEndDate);
                }
            }
        }
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final String what, final JSONObject cpp,
            final CashFlow flow) {
        final Coupon coupon = (Coupon) flow;
        check.date(what + " payment", cpp.get("payment"), coupon::date);
        check.date(what + " reference start", cpp.get("ref_start"), coupon::referencePeriodStart);
        check.date(what + " reference end", cpp.get("ref_end"), coupon::referencePeriodEnd);
        check.value(what + " rate", cpp.get("rate"), coupon::rate);
        check.value(what + " amount", cpp.get("amount"), coupon::amount);
        check.same(what + " capped", !cpp.isNull("daily_cap_floor"),
                () -> flow instanceof CappedFlooredOvernightIndexedCoupon);
        if (!cpp.isNull("daily_cap_floor")) {
            check.same(what + " daily cap", cpp.get("daily_cap_floor"),
                    () -> ((CappedFlooredOvernightIndexedCoupon) flow).dailyCapFloor());
        }
        final CashFlow underlying = flow instanceof final CappedFlooredOvernightIndexedCoupon c ? c.underlying() : flow;
        check.same(what + " overnight", cpp.has("rate_start"), () -> underlying instanceof OvernightIndexedCoupon);
        if (underlying instanceof final OvernightIndexedCoupon c && cpp.has("rate_start")) {
            check.date(what + " rate start", cpp.get("rate_start"), c::rateComputationStartDate);
            check.date(what + " rate end", cpp.get("rate_end"), c::rateComputationEndDate);
            check.same(what + " fixing days", cpp.get("fixing_days"), c::fixingDays);
            check.same(what + " lockout", cpp.get("lockout"), c::lockoutDays);
            check.same(what + " shift", cpp.get("shift"), c::applyObservationShift);
            check.same(what + " compounded spread", cpp.get("compound_spread"), c::compoundSpreadDaily);
            check.same(what + " simple", cpp.get("simple"),
                    () -> c.averagingMethod() == RateAveraging.Type.Simple);
            check.same(what + " fixings", cpp.get("n_fixings"), () -> c.fixingDates().size());
        }
    }
}
