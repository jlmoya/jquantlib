package org.jquantlib.testsuite.cashflows;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationLeg;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.inflation.YYEUHICP;
import org.jquantlib.instruments.YearOnYearInflationSwap;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** {@link YoYInflationLeg}, alone and as the leg of a {@link YearOnYearInflationSwap}, against C++. */
public class YoYInflationLegReferenceTest {

    private static final Date START = new Date(13, Month.August, 2007);
    private static final Period LAG = new Period(3, TimeUnit.Months);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final YoYInflationIndex index = new YYEUHICP(Frequency.Monthly, false, false);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(START);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static MakeSchedule yearly(final Date from, final Date to, final BusinessDayConvention convention) {
        return new MakeSchedule().from(from).to(to).withTenor(new Period(1, TimeUnit.Years))
                .withCalendar(new Target()).withConvention(convention);
    }

    /** Reference: {@code migration-harness/cpp/probes/python/cf_yoyleg.cpp}. */
    @Test
    public void datesMatchCpp() {
        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        final Map<String, Schedule> schedules = new HashMap<>();
        schedules.put("regular", yearly(START, new Date(13, Month.August, 2010), unadjusted).backwards().schedule());
        schedules.put("short_first",
                yearly(START, new Date(13, Month.February, 2011), unadjusted).backwards().schedule());
        schedules.put("short_first_adjusted",
                yearly(START, new Date(10, Month.February, 2011), modified).backwards().schedule());
        schedules.put("short_last",
                yearly(START, new Date(13, Month.November, 2010), unadjusted).forwards().schedule());
        schedules.put("short_last_adjusted", yearly(new Date(8, Month.August, 2007),
                new Date(12, Month.November, 2010), modified).forwards().schedule());
        schedules.put("single_short",
                yearly(START, new Date(13, Month.February, 2008), unadjusted).backwards().schedule());
        schedules.put("dates_only", new Schedule(
                Arrays.asList(START, new Date(13, Month.February, 2008), new Date(13, Month.February, 2009))));

        final DayCounter dc = new ActualActual(ActualActual.Convention.ISMA);
        final ReferenceReader reference = ReferenceReader.load("python/cf_yoyleg");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final Schedule schedule = schedules.get(name);
            final JSONArray cpp = (JSONArray) reference.getCase(name).expectedRaw();
            compareDates(check, name + " leg", cpp, new YoYInflationLeg(schedule, new Target(), index, LAG,
                    CPI.InterpolationType.Flat).withNotionals(1000.0).withPaymentDayCounter(dc)
                    .withPaymentAdjustment(modified).leg());
            compareDates(check, name + " swap", cpp, new YearOnYearInflationSwap(YearOnYearInflationSwap.Type.Payer,
                    1000.0, schedule, 0.02, dc, schedule, index, LAG, CPI.InterpolationType.Flat, 0.0, dc,
                    new Target(), modified).yoyLeg());
        }
        check.assertNoDifference();
    }

    private static void compareDates(final ReferenceCheck check, final String name, final JSONArray cpp,
            final Leg leg) {
        check.same(name + " size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); ++i) {
            final JSONObject expected = cpp.getJSONObject(i);
            final YoYInflationCoupon coupon = (YoYInflationCoupon) leg.get(i);
            final String what = name + " " + i;
            check.date(what + " payment", expected.get("payment_date"), coupon::date);
            check.date(what + " accrual start", expected.get("accrual_start"), coupon::accrualStartDate);
            check.date(what + " accrual end", expected.get("accrual_end"), coupon::accrualEndDate);
            check.date(what + " reference start", expected.get("reference_start"), coupon::referencePeriodStart);
            check.date(what + " reference end", expected.get("reference_end"), coupon::referencePeriodEnd);
            check.date(what + " fixing", expected.get("fixing_date"), coupon::fixingDate);
            check.value(what + " accrual period", expected.get("accrual_period"), coupon::accrualPeriod);
        }
    }

    /** Reference: {@code migration-harness/cpp/probes/cashflows/yoy_inflation_leg_probe.cpp}. */
    @Test
    public void optionsMatchCpp() {
        final DayCounter dc = new Thirty360(Thirty360.Convention.BondBasis);
        final Map<String, Consumer<YoYInflationLeg>> options = new HashMap<>();
        options.put("vectors", l -> l.withNotionals(100.0, 90.0).withPaymentDayCounter(dc).withFixingDays(0, 2)
                .withPaymentAdjustment(BusinessDayConvention.Preceding).withGearings(1.5, 0.0, 2.0)
                .withSpreads(0.01, 0.03, 0.02));
        options.put("options", l -> l.withNotionals(100.0).withPaymentDayCounter(dc).withGearings(1.5, -1.0, 0.0)
                .withSpreads(0.03).withCaps(0.05, 0.04, 0.02).withFloors(0.01));
        options.put("floor", l -> l.withNotionals(100.0).withPaymentDayCounter(dc).withFloors(0.01));
        options.put("error_day_counter", l -> l.withNotionals(100.0));
        options.put("error_notional", l -> l.withPaymentDayCounter(dc));
        final double[] four = {1.0, 1.0, 1.0, 1.0};
        options.put("error_notionals", l -> l.withPaymentDayCounter(dc).withNotionals(four));
        options.put("error_gearings", l -> l.withPaymentDayCounter(dc).withNotionals(1.0).withGearings(four));
        options.put("error_spreads", l -> l.withPaymentDayCounter(dc).withNotionals(1.0).withSpreads(four));
        options.put("error_caps", l -> l.withPaymentDayCounter(dc).withNotionals(1.0).withCaps(four));
        options.put("error_floors", l -> l.withPaymentDayCounter(dc).withNotionals(1.0).withFloors(four));

        final Schedule schedule = yearly(START, new Date(13, Month.August, 2010), BusinessDayConvention.Unadjusted)
                .backwards().schedule();
        final ReferenceReader reference = ReferenceReader.load("cashflows/yoy_inflation_leg");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final YoYInflationLeg builder = new YoYInflationLeg(schedule, new Target(), index, LAG,
                    CPI.InterpolationType.Flat);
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
                check.value(what + " nominal", expected.get("nominal"), coupon::nominal);
                check.same(what + " fixed", expected.has("fixed_rate"), () -> coupon instanceof FixedRateCoupon);
                check.same(what + " optional", expected.has("capped"),
                        () -> coupon instanceof CappedFlooredYoYInflationCoupon);
                if (coupon instanceof FixedRateCoupon) {
                    check.value(what + " rate", expected.get("fixed_rate"), coupon::rate);
                }
                if (coupon instanceof final YoYInflationCoupon c) {
                    check.date(what + " fixing", expected.get("fixing"), c::fixingDate);
                    check.value(what + " gearing", expected.get("gearing"), c::gearing);
                    check.value(what + " spread", expected.get("spread"), c::spread);
                    check.same(what + " pricer", expected.get("has_pricer"), () -> c.pricer() != null);
                }
                if (coupon instanceof final CappedFlooredYoYInflationCoupon c) {
                    check.same(what + " capped", expected.get("capped"), c::isCapped);
                    check.same(what + " floored", expected.get("floored"), c::isFloored);
                    if (c.isCapped()) {
                        check.value(what + " cap", expected.get("cap"), c::cap);
                    }
                    if (c.isFloored()) {
                        check.value(what + " floor", expected.get("floor"), c::floor);
                    }
                }
            }
        }
        check.assertNoDifference();
    }
}
