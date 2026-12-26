/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.coupons;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.DigitalCmsLeg;
import org.jquantlib.cashflow.DigitalCoupon;
import org.jquantlib.cashflow.DigitalIborLeg;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.coupons.CappedFlooredCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadLeg;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadLeg;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The index of a CMS spread, its name, fixings and refusals; the coupons and legs on it; and the three kinds of digital
 * legs, which are built by the same class. Reference:
 * {@code migration-harness/cpp/probes/experimental/coupons/cms_spread_legs_probe.cpp}.
 */
public class CmsSpreadLegsReferenceTest {

    private static final double NONE = Constants.NULL_REAL;

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date YESTERDAY = new Date(15, Month.September, 2015);

    private final ReferenceReader reference = ReferenceReader.load("experimental/coupons/cms_spread_legs");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Calendar target = new Target();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);

    private Date savedDate;
    private boolean savedEnforce;
    private IborIndex euribor;
    private SwapIndex cms10;
    private SwapIndex cms2;
    private SwapSpreadIndex spread;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate();
        savedEnforce = new Settings().isEnforcesTodaysHistoricFixings();
        new Settings().setEvaluationDate(TODAY);
        new Settings().setEnforcesTodaysHistoricFixings(false);
        IndexManager.getInstance().clearHistories();
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        euribor = new Euribor(months(6), curve);
        cms10 = new EuriborSwapIsdaFixA(years(10), curve);
        cms2 = new EuriborSwapIsdaFixA(years(2), curve);
        spread = new SwapSpreadIndex("spread", cms10, cms2);
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEnforcesTodaysHistoricFixings(savedEnforce);
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Array values(final double... x) {
        return new Array(x);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    //
    // the index
    //

    @Test
    public void names() {
        final JSONObject e = cpp("names");
        check.same("default gearings", e.get("default gearings"), spread::name);
        check.same("own gearings", e.get("own gearings"),
                () -> new SwapSpreadIndex("spread", cms10, cms2, 1.23456789, -20.0).name());
        check.same("rounded gearings", e.get("rounded gearings"),
                () -> new SwapSpreadIndex("spread", cms10, cms2, 0.00015, -0.00001).name());
        check.same("family", e.get("family"), spread::familyName);
        check.assertNoDifference();
    }

    private void fixing(final String name, final Supplier<Double> calculated) {
        final Object e = cpp("fixings").get(name);
        if ("null".equals(e)) {
            check.value(name, NONE, calculated::get);
        } else if (e instanceof String) {
            check.error(name, e, calculated::get);
        } else {
            check.value(name, e, calculated::get);
        }
    }

    @Test
    public void fixings() {
        fixing("yesterday, none known", () -> spread.fixing(YESTERDAY));
        fixing("today, none known", () -> spread.fixing(TODAY));
        fixing("past, none known", () -> spread.pastFixing(YESTERDAY));
        cms10.addFixing(YESTERDAY, 0.021);
        cms10.addFixing(TODAY, 0.022);
        fixing("yesterday, one known", () -> spread.fixing(YESTERDAY));
        fixing("today, one known", () -> spread.fixing(TODAY));
        fixing("today, one known, forecast", () -> spread.fixing(TODAY, true));
        new Settings().setEnforcesTodaysHistoricFixings(true);
        fixing("today, one known, enforced", () -> spread.fixing(TODAY));
        new Settings().setEnforcesTodaysHistoricFixings(false);
        cms2.addFixing(YESTERDAY, 0.011);
        cms2.addFixing(TODAY, 0.012);
        fixing("yesterday", () -> spread.fixing(YESTERDAY));
        fixing("today", () -> spread.fixing(TODAY));
        fixing("today, forecast", () -> spread.fixing(TODAY, true));
        fixing("past", () -> spread.pastFixing(YESTERDAY));
        fixing("on a holiday", () -> spread.fixing(new Date(19, Month.September, 2015)));
        fixing("past, on a holiday", () -> spread.pastFixing(new Date(12, Month.September, 2015)));
        fixing("later", () -> spread.fixing(new Date(16, Month.March, 2016)));
        check.assertNoDifference();
    }

    private void pair(final String name, final SwapIndex first, final SwapIndex second) {
        check.error(name, cpp("refused").get(name), () -> new SwapSpreadIndex("spread", first, second));
    }

    private SwapIndex swapIndex(final int fixingDays, final Currency currency, final Calendar calendar,
            final Period tenor, final BusinessDayConvention convention, final DayCounter dayCounter) {
        return new SwapIndex("other", years(5), fixingDays, currency, calendar, tenor, convention, dayCounter,
                euribor);
    }

    @Test
    public void refusedByTheIndex() {
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        final Currency eur = new EURCurrency();
        pair("fixing days", cms10, swapIndex(1, eur, target, years(1), modified, thirty));
        pair("calendar", cms10, swapIndex(2, eur, new UnitedKingdom(), years(1), modified, thirty));
        pair("currency", cms10, swapIndex(2, new USDCurrency(), target, years(1), modified, thirty));
        pair("day counter", cms10, swapIndex(2, eur, target, years(1), modified, new Actual360()));
        pair("tenor", cms10, swapIndex(2, eur, target, months(6), modified, thirty));
        pair("convention", swapIndex(2, eur, target, years(1), BusinessDayConvention.Following, thirty),
                swapIndex(2, eur, target, years(1), BusinessDayConvention.Unadjusted, thirty));
        check.error("maturity", cpp("refused").get("maturity"), () -> spread.maturityDate(TODAY));
        check.error("native fixing", cpp("refused").get("native fixing"), () -> spread.addFixing(YESTERDAY, 0.01));
        check.assertNoDifference();
    }

    //
    // coupons and legs
    //

    private static Object number(final double x) {
        return x == NONE ? "null" : (Object) x;
    }

    private static long serial(final Date d) {
        return d.isNull() ? 0 : d.serialNumber();
    }

    /** What the probe writes about a cash flow, with the same names. */
    private static Map<String, Object> describe(final CashFlow flow) {
        final Map<String, Object> row = new TreeMap<>();
        row.put("date", serial(flow.date()));
        if (flow instanceof final Coupon c) {
            row.put("nominal", c.nominal());
            row.put("day_counter", c.dayCounter().name());
            row.put("dates", List.of(serial(c.accrualStartDate()), serial(c.accrualEndDate()),
                    serial(c.referencePeriodStart()), serial(c.referencePeriodEnd()), serial(c.exCouponDate())));
        }
        if (flow instanceof final FixedRateCoupon c) {
            row.put("kind", "fixed");
            row.put("rate", c.rate());
        }
        if (flow instanceof final FloatingRateCoupon c) {
            row.put("kind", "floating");
            row.put("fixing_date", serial(c.fixingDate()));
            row.put("index", c.index().name());
            row.put("terms", List.of(c.gearing(), c.spread(), (double) c.fixingDays(), c.isInArrears() ? 1.0 : 0.0));
        }
        if (flow instanceof final CappedFlooredCoupon c) {
            row.put("kind", "capped or floored");
            row.put("cap", number(c.cap()));
            row.put("floor", number(c.floor()));
        }
        if (flow instanceof final DigitalCoupon c) {
            row.put("kind", "digital");
            row.put("call_strike", number(c.callStrike()));
            row.put("put_strike", number(c.putStrike()));
            row.put("call_payoff", number(c.callDigitalPayoff()));
            row.put("put_payoff", number(c.putDigitalPayoff()));
            row.put("options", List.of(c.hasCall(), c.hasPut(), c.isLongCall(), c.isLongPut()));
        }
        return row;
    }

    private void compare(final String what, final JSONObject cpp, final CashFlow flow) {
        final Map<String, Object> row = describe(flow);
        check.same(what + ", entries", cpp.keySet().stream().sorted().toList().toString(),
                () -> row.keySet().toString());
        for (final String key : cpp.keySet()) {
            final Object e = cpp.get(key);
            final Object actual = row.get(key);
            final String w = what + ", " + key;
            if (e instanceof final JSONArray list && !key.equals("dates") && !key.equals("options")) {
                check.values(w, list,
                        () -> ((List<?>) actual).stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray());
            } else if (e instanceof JSONArray) {
                check.same(w, e.toString(), () -> new JSONArray((List<?>) actual).toString());
            } else if (e instanceof Number && actual instanceof Double) {
                check.value(w, e, () -> (Double) actual);
            } else {
                check.same(w, e, () -> actual);
            }
        }
    }

    private void compare(final String name, final Supplier<Leg> made) {
        final JSONArray cpp = (JSONArray) reference.getCase(name).expectedRaw();
        final Leg leg;
        try {
            leg = made.get();
        } catch (final RuntimeException e) {
            check.same(name, "a leg", e::toString);
            return;
        }
        check.same(name + ", size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); ++i) {
            compare(name + " " + i, cpp.getJSONObject(i), leg.get(i));
        }
    }

    @Test
    public void coupons() {
        final Date start = new Date(18, Month.September, 2016);
        final Date end = new Date(18, Month.March, 2017);
        final Date ex = new Date(10, Month.March, 2017);
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final JSONObject e = cpp("coupons");
        for (final boolean inArrears : new boolean[] {false, true}) {
            final String name = inArrears ? " in arrears" : "";
            compare("coupon" + name, e.getJSONObject("coupon" + name), new CmsSpreadCoupon(end, 100.0, start, end, 2,
                    spread, 1.5, 0.001, new Date(), new Date(), new Actual360(), inArrears));
            compare("capped" + name, e.getJSONObject("capped coupon" + name), new CappedFlooredCmsSpreadCoupon(end,
                    100.0, start, end, 2, spread, 1.5, 0.001, 0.05, NONE, new Date(), new Date(), new Actual360(),
                    inArrears));
            compare("coupon with all arguments" + name, e.getJSONObject("coupon with all arguments" + name),
                    new CmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, new Date(), new Date(),
                            new Actual360(), inArrears, ex, following));
            compare("capped with all arguments" + name,
                    e.getJSONObject("capped coupon with all arguments" + name),
                    new CappedFlooredCmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.5, 0.001, 0.05, 0.01,
                            new Date(), new Date(), new Actual360(), inArrears, ex, following));
        }
        compare("shortest", e.getJSONObject("shortest"), new CmsSpreadCoupon(end, 100.0, start, end, 2, spread));
        check.assertNoDifference();
    }

    private Map<String, Schedule> schedules() {
        return Map.of("stubs", new MakeSchedule()
                        .from(new Date(17, Month.November, 2015))
                        .to(new Date(28, Month.June, 2018))
                        .withFirstDate(new Date(28, Month.February, 2016))
                        .withNextToLastDate(new Date(31, Month.August, 2017))
                        .withTenor(months(6))
                        .withCalendar(target)
                        .withConvention(BusinessDayConvention.ModifiedFollowing)
                        .endOfMonth()
                        .schedule(),
                "regular", regular(),
                "bare", new Schedule(List.of(new Date(18, Month.September, 2015), new Date(7, Month.January, 2016),
                        new Date(2, Month.November, 2016), new Date(1, Month.May, 2017)), target));
    }

    private Schedule regular() {
        return new MakeSchedule()
                .from(new Date(18, Month.September, 2015))
                .to(new Date(18, Month.September, 2018))
                .withTenor(months(6))
                .withCalendar(target)
                .withConvention(BusinessDayConvention.ModifiedFollowing)
                .schedule();
    }

    @Test
    public void cmsSpreadLegs() {
        schedules().forEach((name, schedule) -> {
            compare("cms spread leg, " + name, () -> new CmsSpreadLeg(schedule, spread)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual360())
                    .withPaymentAdjustment(BusinessDayConvention.Preceding)
                    .withFixingDays(values(5, 3))
                    .withGearings(values(1.0, 0.0, 1.5))
                    .withSpreads(values(0.001, 0.002))
                    .withCaps(values(0.05, 0.001, NONE))
                    .withFloors(values(0.01, NONE))
                    .Leg());
            compare("cms spread leg paid at the end, " + name,
                    () -> new CmsSpreadLeg(schedule, spread).withNotionals(100.0).withZeroPayments().Leg());
            compare("cms spread leg in arrears, " + name, () -> new CmsSpreadLeg(schedule, spread).withNotionals(100.0)
                    .inArrears().withFloors(0.01).Leg());
        });
        check.assertNoDifference();
    }

    @Test
    public void digitalCmsSpreadLegs() {
        schedules().forEach((name, schedule) -> {
            compare("digital cms spread leg, " + name, () -> new DigitalCmsSpreadLeg(schedule, spread)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual360())
                    .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing)
                    .withFixingDays(values(5, 3))
                    .withGearings(values(1.0, 0.0, 1.5))
                    .withSpreads(values(0.001, 0.002))
                    .withCallStrikes(values(0.05, 0.06))
                    .withLongCallOption(Position.Short)
                    .withCallATM()
                    .withCallPayoffs(0.07)
                    .withPutStrikes(0.01)
                    .withPutPayoffs(values(0.03, 0.02))
                    .Leg());
            compare("digital cms spread leg without strikes, " + name, () -> new DigitalCmsSpreadLeg(schedule, spread)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual365Fixed())
                    .withGearings(values(1.0, 0.0))
                    .inArrears()
                    .Leg());
        });
        check.assertNoDifference();
    }

    @Test
    public void digitalCmsLegs() {
        schedules().forEach((name, schedule) -> {
            compare("digital cms leg, " + name, () -> new DigitalCmsLeg(schedule, cms10)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual360())
                    .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing)
                    .withFixingDays(values(5, 3))
                    .withGearings(values(1.0, 0.0, 1.5))
                    .withSpreads(values(0.001, 0.002))
                    .withCallStrikes(values(0.05, 0.06))
                    .withLongCallOption(Position.Short)
                    .withCallATM()
                    .withCallPayoffs(0.07)
                    .withPutStrikes(0.01)
                    .withPutPayoffs(values(0.03, 0.02))
                    .Leg());
            compare("digital cms leg without strikes, " + name, () -> new DigitalCmsLeg(schedule, cms10)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual365Fixed())
                    .withGearings(values(1.0, 0.0))
                    .inArrears()
                    .Leg());
        });
        check.assertNoDifference();
    }

    @Test
    public void digitalIborLegs() {
        schedules().forEach((name, schedule) -> {
            compare("digital ibor leg, " + name, () -> new DigitalIborLeg(schedule, euribor)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual360())
                    .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing)
                    .withFixingDays(values(5, 3))
                    .withGearings(values(1.0, 0.0, 1.5))
                    .withSpreads(values(0.001, 0.002))
                    .withCallStrikes(values(0.05, 0.06))
                    .withLongCallOption(Position.Short)
                    .withCallATM()
                    .withCallPayoffs(0.07)
                    .withPutStrikes(0.01)
                    .withPutPayoffs(values(0.03, 0.02))
                    .Leg());
            compare("digital ibor leg without strikes, " + name, () -> new DigitalIborLeg(schedule, euribor)
                    .withNotionals(values(100.0, 200.0))
                    .withPaymentDayCounter(new Actual365Fixed())
                    .withGearings(values(1.0, 0.0))
                    .inArrears()
                    .Leg());
        });
        check.assertNoDifference();
    }

    private void refused(final String what, final String name, final Runnable made) {
        check.error(what + name, cpp("refused by a " + what).get(name), made);
    }

    private CmsSpreadLeg leg() {
        return new CmsSpreadLeg(regular(), spread).withNotionals(1.0);
    }

    @Test
    public void refusedByLegs() {
        final Array many = new Array(20).fill(0.1);
        final String c = "cms spread leg";
        refused(c, "no index", () -> new CmsSpreadLeg(regular(), null));
        refused(c, "no notionals", () -> new CmsSpreadLeg(regular(), spread).Leg());
        refused(c, "nominals", () -> leg().withNotionals(many).Leg());
        refused(c, "gearings", () -> leg().withGearings(many).Leg());
        refused(c, "spreads", () -> leg().withSpreads(many).Leg());
        refused(c, "caps", () -> leg().withCaps(many).Leg());
        refused(c, "floors", () -> leg().withFloors(many).Leg());
        refused(c, "zero in arrears", () -> leg().inArrears().withZeroPayments().Leg());
        refused(c, "cap below floor", () -> leg().withCaps(0.01).withFloors(0.025).Leg());

        final String s = "digital cms spread leg";
        final Supplier<DigitalCmsSpreadLeg> onSpread = () -> new DigitalCmsSpreadLeg(regular(), spread);
        refused(s, "no notionals", () -> onSpread.get().Leg());
        refused(s, "nominals", () -> onSpread.get().withNotionals(many).Leg());
        refused(s, "gearings", () -> onSpread.get().withNotionals(1.0).withGearings(many).Leg());
        refused(s, "spreads", () -> onSpread.get().withNotionals(1.0).withSpreads(many).Leg());
        refused(s, "call strikes", () -> onSpread.get().withNotionals(1.0).withCallStrikes(many).Leg());
        refused(s, "put strikes", () -> onSpread.get().withNotionals(1.0).withPutStrikes(many).Leg());

        final String d = "digital cms leg";
        final Supplier<DigitalCmsLeg> onSwap = () -> new DigitalCmsLeg(regular(), cms10);
        refused(d, "no notionals", () -> onSwap.get().Leg());
        refused(d, "nominals", () -> onSwap.get().withNotionals(many).Leg());
        refused(d, "gearings", () -> onSwap.get().withNotionals(1.0).withGearings(many).Leg());
        refused(d, "spreads", () -> onSwap.get().withNotionals(1.0).withSpreads(many).Leg());
        refused(d, "call strikes", () -> onSwap.get().withNotionals(1.0).withCallStrikes(many).Leg());
        refused(d, "put strikes", () -> onSwap.get().withNotionals(1.0).withPutStrikes(many).Leg());

        final String i = "digital ibor leg";
        final Supplier<DigitalIborLeg> onIbor = () -> new DigitalIborLeg(regular(), euribor);
        refused(i, "no notionals", () -> onIbor.get().Leg());
        refused(i, "nominals", () -> onIbor.get().withNotionals(many).Leg());
        refused(i, "gearings", () -> onIbor.get().withNotionals(1.0).withGearings(many).Leg());
        refused(i, "spreads", () -> onIbor.get().withNotionals(1.0).withSpreads(many).Leg());
        refused(i, "call strikes", () -> onIbor.get().withNotionals(1.0).withCallStrikes(many).Leg());
        refused(i, "put strikes", () -> onIbor.get().withNotionals(1.0).withPutStrikes(many).Leg());
        check.assertNoDifference();
    }
}
