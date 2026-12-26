/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.StubIborCoupon;
import org.jquantlib.cashflow.StubIborCoupon.WeightedIndex;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Oceania.NZDCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Bkbm1M;
import org.jquantlib.indexes.ibor.Bkbm2M;
import org.jquantlib.indexes.ibor.Bkbm3M;
import org.jquantlib.indexes.ibor.Bkbm6M;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.Weekday;
import org.jquantlib.time.calendars.BespokeCalendar;
import org.jquantlib.time.calendars.NewZealand;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Ibor coupons of irregular periods, which fix on a selection of indexes: the five cases of C++ v1.44.1
 * {@code test-suite/cashflows.cpp:624-918}, and the reference of {@code cashflows/stub_ibor_coupon_probe.cpp}.
 */
public class StubIborCouponTest {

    private static final double TOLERANCE = 1.0e-14; // of the C++ cases

    private final ReferenceReader reference = ReferenceReader.load("cashflows/stub_ibor_coupon");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final Date start = new Date(30, Month.October, 2015);
    private final Date end = new Date(20, Month.January, 2016);
    private SavedSettings backup;
    private IborIndex m1;
    private IborIndex m2;
    private IborIndex m3;
    private IborIndex m6;

    @Before
    public void saveSettings() {
        backup = new SavedSettings();
        new Settings().setEvaluationDate(today);
        m1 = euribor(1, 0.01);
        m2 = euribor(2, 0.015);
        m3 = euribor(3, 0.02);
        m6 = euribor(6, 0.03);
    }

    @After
    public void restoreSettings() {
        backup.close();
    }

    private static YieldTermStructure flatRate(final Date referenceDate, final double rate) {
        return new FlatForward(referenceDate, rate, new Actual365Fixed());
    }

    private Handle<YieldTermStructure> curve(final double rate) {
        return new Handle<>(flatRate(today, rate));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private IborIndex euribor(final int months, final double rate) {
        return new Euribor(months(months), curve(rate));
    }

    private static StubIndexSelection interpolated(final IborIndex... indexes) {
        return new StubIndexSelection(StubIndexSelection.Convention.Interpolated, Arrays.asList(indexes));
    }

    private static StubIndexSelection closest(final IborIndex... indexes) {
        return new StubIndexSelection(StubIndexSelection.Convention.ClosestIndex, Arrays.asList(indexes));
    }

    //
    // C++ cases
    //

    private static Schedule schedule(final Calendar calendar, final DateGeneration.Rule rule,
            final List<Boolean> isRegular, final Date... dates) {
        return new Schedule(List.of(dates), calendar, BusinessDayConvention.ModifiedFollowing, null, months(3), rule,
                true, isRegular);
    }

    private static Leg indexedLeg(final Schedule schedule, final IborIndex index, final StubIndexSelection selection) {
        return new IborLeg(schedule, index).withNotionals(1.0).withIndexedCoupons(true)
                .withStubIndexSelection(selection).Leg();
    }

    private static double weight(final Date end, final Date shortMaturity, final Date longMaturity) {
        return (double) end.sub(shortMaturity) / (double) longMaturity.sub(shortMaturity);
    }

    @Test
    public void testInterpolatedIborStubCoupon() {
        final Date today = new Date(27, Month.May, 2026);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new NewZealand();
        final IborIndex bkbm2m = new IborIndex("Bkbm", months(2), 0, new NZDCurrency(), calendar,
                BusinessDayConvention.ModifiedFollowing, false, new Actual365Fixed(),
                new RelinkableHandle<>(flatRate(today, 0.02)));
        final IborIndex bkbm3m = new IborIndex("Bkbm", months(3), 0, new NZDCurrency(), calendar,
                BusinessDayConvention.ModifiedFollowing, false, new Actual365Fixed(),
                new RelinkableHandle<>(flatRate(today, 0.04)));
        final Date start = new Date(29, Month.May, 2026);
        final Schedule schedule = new MakeSchedule().from(start).to(new Date(28, Month.February, 2027))
                .withTenor(months(3)).withCalendar(calendar).withConvention(BusinessDayConvention.ModifiedFollowing)
                .backwards().schedule();
        assertFalse(schedule.isRegular(1));
        assertEquals(new Date(28, Month.August, 2026), schedule.date(1));

        final StubIndexSelection convention = interpolated(bkbm2m, bkbm3m);
        final Leg leg = indexedLeg(schedule, bkbm3m, convention);
        final StubIborCoupon coupon = (StubIborCoupon) leg.get(0);
        assertFalse(leg.get(1) instanceof StubIborCoupon);

        final Date fixingDate = coupon.fixingDate();
        final Date shortMaturity = bkbm2m.maturityDate(start);
        final Date longMaturity = bkbm3m.maturityDate(start);
        assertEquals(new Date(29, Month.July, 2026), shortMaturity);
        assertEquals(new Date(31, Month.August, 2026), longMaturity);
        final double shortRate = bkbm2m.fixing(fixingDate);
        final double longRate = bkbm3m.fixing(fixingDate);
        assertEquals(shortRate
                        + (longRate - shortRate) * weight(coupon.accrualEndDate(), shortMaturity, longMaturity),
                coupon.indexFixing(), TOLERANCE);

        final StubIborCoupon closestCoupon =
                (StubIborCoupon) indexedLeg(schedule, bkbm3m, closest(bkbm2m, bkbm3m)).get(0);
        assertEquals(longRate, closestCoupon.indexFixing(), TOLERANCE);

        assertThrows("par coupons", LibraryException.class, () -> new IborLeg(schedule, bkbm3m).withNotionals(1.0)
                .withIndexedCoupons(false).withStubIndexSelection(convention).Leg());
        final StubIndexSelection duplicate = interpolated(bkbm2m, bkbm3m, bkbm3m);
        assertThrows("equal maturities", LibraryException.class, () -> indexedLeg(schedule, bkbm3m, duplicate));

        assertTrue(new StubIndexSelection().empty());
        assertFalse(indexedLeg(schedule, bkbm3m, new StubIndexSelection()).get(0) instanceof StubIborCoupon);

        assertThrows("no candidates", LibraryException.class, StubIborCouponTest::interpolated);
        assertThrows("a null candidate", LibraryException.class, () -> interpolated(bkbm2m, null));
    }

    @Test
    public void testIborStubInterpolationEndpointsAndRegularSchedule() {
        final Date today = new Date(27, Month.May, 2026);
        new Settings().setEvaluationDate(today);
        final IborIndex bkbm2m = new Bkbm2M(new Handle<>(flatRate(today, 0.02)));
        final IborIndex bkbm3m = new Bkbm3M(new Handle<>(flatRate(today, 0.04)));
        final Date start = new Date(29, Month.May, 2026);
        final StubIndexSelection convention = interpolated(bkbm2m, bkbm3m);

        for (final IborIndex endpoint : List.of(bkbm2m, bkbm3m)) {
            final Schedule schedule = schedule(endpoint.fixingCalendar(), DateGeneration.Rule.Backward,
                    List.of(false), start, endpoint.maturityDate(start));
            final StubIborCoupon coupon = (StubIborCoupon) indexedLeg(schedule, bkbm3m, convention).get(0);
            assertEquals(endpoint.fixing(coupon.fixingDate()), coupon.indexFixing(), TOLERANCE);
        }

        final Schedule regular = schedule(bkbm3m.fixingCalendar(), DateGeneration.Rule.Backward, List.of(true), start,
                bkbm3m.maturityDate(start));
        final Leg defaultLeg = new IborLeg(regular, bkbm3m).withNotionals(1.0).withIndexedCoupons(true).Leg();
        final Leg configuredLeg = indexedLeg(regular, bkbm3m, convention);
        assertFalse(configuredLeg.get(0) instanceof StubIborCoupon);
        assertEquals(((IborCoupon) defaultLeg.get(0)).rate(), ((IborCoupon) configuredLeg.get(0)).rate(), TOLERANCE);
    }

    @Test
    public void testFinalAndLongIborStubCoupons() {
        final Date today = new Date(27, Month.May, 2026);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new NewZealand();
        final IborIndex bkbm1m = new Bkbm1M(new Handle<>(flatRate(today, 0.01)));
        final IborIndex bkbm3m = new Bkbm3M(new Handle<>(flatRate(today, 0.03)));
        final IborIndex bkbm6m = new Bkbm6M(new Handle<>(flatRate(today, 0.06)));

        final Leg finalStubLeg = indexedLeg(schedule(calendar, DateGeneration.Rule.Forward, List.of(true, false),
                        new Date(29, Month.May, 2026), new Date(31, Month.August, 2026),
                        new Date(30, Month.October, 2026)),
                bkbm3m, interpolated(bkbm1m, bkbm3m));
        assertFalse(finalStubLeg.get(0) instanceof StubIborCoupon);
        checkInterpolation((StubIborCoupon) finalStubLeg.get(1), bkbm1m, bkbm3m);

        final Leg longStubLeg = indexedLeg(schedule(calendar, DateGeneration.Rule.Backward, List.of(false),
                        new Date(29, Month.May, 2026), new Date(30, Month.October, 2026)),
                bkbm3m, interpolated(bkbm3m, bkbm6m));
        checkInterpolation((StubIborCoupon) longStubLeg.get(0), bkbm3m, bkbm6m);
    }

    private static void checkInterpolation(final StubIborCoupon coupon, final IborIndex shorter,
            final IborIndex longer) {
        final Date start = coupon.accrualStartDate();
        final double weight = weight(coupon.accrualEndDate(), shorter.maturityDate(start), longer.maturityDate(start));
        final double shortRate = shorter.fixing(coupon.fixingDate());
        final double longRate = longer.fixing(coupon.fixingDate());
        assertEquals(shortRate + (longRate - shortRate) * weight, coupon.indexFixing(), TOLERANCE);
    }

    @Test
    public void testIborStubCouponHistoricalFixingsAndRelinking() {
        final Date fixingDate = new Date(29, Month.May, 2026);
        final Date end = new Date(28, Month.August, 2026);
        final RelinkableHandle<YieldTermStructure> twoMonthCurve = new RelinkableHandle<>(flatRate(fixingDate, 0.02));
        final IborIndex bkbm2m = new Bkbm2M(twoMonthCurve);
        final IborIndex bkbm3m = new Bkbm3M(new RelinkableHandle<>(flatRate(fixingDate, 0.04)));
        final Leg leg = indexedLeg(schedule(bkbm3m.fixingCalendar(), DateGeneration.Rule.Backward, List.of(false),
                fixingDate, end), bkbm3m, interpolated(bkbm2m, bkbm3m));
        final StubIborCoupon coupon = (StubIborCoupon) leg.get(0);

        new Settings().setEvaluationDate(new Date(27, Month.May, 2026));
        final double initialRate = coupon.rate();
        final Flag flag = new Flag();
        coupon.addObserver(flag);
        twoMonthCurve.linkTo(flatRate(fixingDate, 0.03));
        assertTrue(flag.isUp());
        assertTrue(Math.abs(coupon.rate() - initialRate) > 1.0e-6);

        new Settings().setEvaluationDate(new Date(1, Month.June, 2026));
        try {
            bkbm2m.addFixing(fixingDate, 0.05);
            bkbm3m.addFixing(fixingDate, 0.08);
            final double weight = weight(end, bkbm2m.maturityDate(fixingDate), bkbm3m.maturityDate(fixingDate));
            assertEquals(0.05 + (0.08 - 0.05) * weight, coupon.indexFixing(), TOLERANCE);
        } finally {
            bkbm2m.clearFixings();
            bkbm3m.clearFixings();
        }
    }

    @Test
    public void testIborStubCouponHasFixedUsesSelectedIndices() {
        final Date fixingDate = new Date(29, Month.May, 2026);
        final Date end = new Date(28, Month.August, 2026);
        new Settings().setEvaluationDate(fixingDate);
        final IborIndex bkbm2m = new Bkbm2M(new Handle<>(flatRate(fixingDate, 0.02)));
        final IborIndex bkbm3m = new Bkbm3M(new Handle<>(flatRate(fixingDate, 0.04)));
        final Leg leg = indexedLeg(schedule(bkbm3m.fixingCalendar(), DateGeneration.Rule.Backward, List.of(false),
                fixingDate, end), bkbm3m, interpolated(bkbm2m, bkbm3m));
        final IborCoupon coupon = (StubIborCoupon) leg.get(0);
        assertEquals(fixingDate, coupon.fixingDate());
        assertFalse(coupon.hasFixed());

        try {
            // the fixing of the index of the leg is not enough, that of two months is still missing
            bkbm3m.addFixing(fixingDate, 0.08);
            assertFalse(coupon.hasFixed());
            bkbm2m.addFixing(fixingDate, 0.05);
            assertTrue(coupon.hasFixed());
            final double weight = weight(end, bkbm2m.maturityDate(fixingDate), bkbm3m.maturityDate(fixingDate));
            assertEquals(0.05 + (0.08 - 0.05) * weight, coupon.indexFixing(), TOLERANCE);
        } finally {
            bkbm2m.clearFixings();
            bkbm3m.clearFixings();
        }
    }

    //
    // reference
    //

    private static BlackIborCouponPricer pricer(final boolean indexed) {
        return new BlackIborCouponPricer(new Handle<OptionletVolatilityStructure>(),
                BlackIborCouponPricer.TimingAdjustment.Black76, new Handle<Quote>(new SimpleQuote(1.0)), indexed);
    }

    private static StubIborCoupon stub(final StubIndexSelection selection, final Date from, final Date to,
            final int fixingDays) {
        final StubIborCoupon coupon = new StubIborCoupon(to, 100.0, from, to, fixingDays, selection, 1.5, 0.001);
        coupon.setPricer(pricer(true));
        return coupon;
    }

    private static StubIborCoupon stub(final StubIndexSelection selection, final Date from, final Date to) {
        return stub(selection, from, to, 2);
    }

    private void described(final String name, final StubIborCoupon c) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final WeightedIndex index = (WeightedIndex) c.iborIndex();
        final JSONArray components = cpp.getJSONArray("components");
        check.same(name + ", components", components.length(), index.components()::size);
        for (int i = 0; i < components.length(); ++i) {
            final JSONObject component = components.getJSONObject(i);
            final int n = i;
            check.same(name + ", index", component.get("index"), () -> index.components().get(n).index().name());
            check.value(name + ", weight", component.get("weight"), () -> index.components().get(n).weight());
        }
        check.same(name + ", name", cpp.get("name"), index::name);
        check.same(name + ", family", cpp.get("family"), index::familyName);
        check.same(name + ", tenor", cpp.get("tenor"), () -> index.tenor().getShortFormat());
        check.date(name + ", fixingDate", cpp.get("fixingDate"), c::fixingDate);
        check.date(name + ", valueDate", cpp.get("valueDate"), c::fixingValueDate);
        check.date(name + ", maturityDate", cpp.get("maturityDate"), c::fixingMaturityDate);
        check.date(name + ", endDate", cpp.get("endDate"), c::fixingEndDate);
        check.value(name + ", spanningTime", cpp.get("spanningTime"), c::spanningTime);
        check.same(name + ", hasFixed", cpp.get("hasFixed"), c::hasFixed);
        check.value(name + ", indexFixing", cpp.get("indexFixing"), c::indexFixing);
        check.value(name + ", rate", cpp.get("rate"), c::rate);
        check.value(name + ", amount", cpp.get("amount"), c::amount);
    }

    @Test
    public void chosenIndexesMatchCpp() {
        for (final String name : reference.caseNames()) {
            if (!name.startsWith("coupon: ")) {
                continue;
            }
            final JSONObject in = reference.getCase(name).inputs();
            final StubIndexSelection selection =
                    in.getBoolean("closest") ? closest(m3, m1, m6, m2) : interpolated(m3, m1, m6, m2);
            final Date to = new Date(in.getLong("end"));
            final Object expected = reference.getCase(name).expectedRaw();
            if (expected instanceof String) {
                check.error(name, expected, () -> stub(selection, start, to));
            } else {
                described(name, stub(selection, start, to));
            }
        }
        described("tie", stub(closest(m3, m1), start, new Date(30, Month.December, 2015)));
        check.assertNoDifference();
    }

    @Test
    public void otherPricersMatchCpp() {
        final StubIborCoupon coupon = stub(interpolated(m3, m1, m6, m2), start, end);
        coupon.setPricer(pricer(false));
        described("par pricer", coupon);

        final BlackIborCouponPricer black = new BlackIborCouponPricer(new Handle<>(new ConstantOptionletVolatility(
                today, new Target(), BusinessDayConvention.Following, 0.2, new Actual365Fixed())));
        black.initialize(coupon);
        final JSONObject cpp = (JSONObject) reference.getCase("optionlets").expectedRaw();
        check.value("capletRate", cpp.get("capletRate"), () -> black.capletRate(0.02));
        check.value("floorletRate", cpp.get("floorletRate"), () -> black.floorletRate(0.02));
        check.error("swapletPrice", cpp.get("swapletPrice"), black::swapletPrice);
        check.assertNoDifference();
    }

    private void leg(final String name, final double firstGearing) {
        final Schedule schedule = new Schedule(
                List.of(start, new Date(14, Month.December, 2015), new Date(14, Month.March, 2016),
                        new Date(14, Month.June, 2016), new Date(22, Month.July, 2016)),
                new Target(), BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                months(3), DateGeneration.Rule.Backward, false, List.of(false, true, true, false));
        final Leg leg = new IborLeg(schedule, m3)
                .withNotionals(new Array(new double[] {100.0, 90.0, 80.0, 70.0}))
                .withGearings(new Array(new double[] {firstGearing, 1.2, 1.3, 1.4}))
                .withSpreads(new Array(new double[] {0.001, 0.002, 0.003, 0.004}))
                .withPaymentDayCounter(new Actual365Fixed())
                .withPaymentLag(2)
                .withPaymentCalendar(new Target())
                .withExCouponPeriod(new Period(5, TimeUnit.Days), new Target(), BusinessDayConvention.Preceding)
                .withIndexedCoupons()
                .withStubIndexSelection(interpolated(m1, m2, m3))
                .Leg();
        final JSONArray rows = (JSONArray) reference.getCase(name).expectedRaw();
        check.same(name + ", size", rows.length(), leg::size);
        for (int i = 0; i < Math.min(rows.length(), leg.size()); ++i) {
            final JSONObject cpp = rows.getJSONObject(i);
            final String what = name + " " + i + ", ";
            final CashFlow flow = leg.get(i);
            final Coupon c = (Coupon) flow;
            check.same(what + "stub", cpp.get("stub"), () -> flow instanceof StubIborCoupon);
            check.same(what + "index", cpp.get("index"),
                    () -> flow instanceof final IborCoupon ibor ? ibor.iborIndex().name() : "none");
            check.date(what + "date", cpp.get("date"), flow::date);
            check.value(what + "nominal", cpp.get("nominal"), c::nominal);
            check.date(what + "accrualStart", cpp.get("accrualStart"), c::accrualStartDate);
            check.date(what + "accrualEnd", cpp.get("accrualEnd"), c::accrualEndDate);
            check.date(what + "referenceStart", cpp.get("referenceStart"), c::referencePeriodStart);
            check.date(what + "referenceEnd", cpp.get("referenceEnd"), c::referencePeriodEnd);
            check.date(what + "exCouponDate", cpp.get("exCouponDate"), c::exCouponDate);
            check.same(what + "dayCounter", cpp.get("dayCounter"), () -> c.dayCounter().name());
            check.value(what + "rate", cpp.get("rate"), c::rate);
            check.value(what + "amount", cpp.get("amount"), flow::amount);
        }
    }

    @Test
    public void legsMatchCpp() {
        leg("leg", 1.1);
        leg("leg that starts with a fixed coupon", 0.0);
        check.assertNoDifference();
    }

    private static WeightedIndex weighted(final IborIndex first, final double firstWeight, final IborIndex second,
            final double secondWeight) {
        return new WeightedIndex(List.of(new WeightedIndex.Component(first, firstWeight),
                new WeightedIndex.Component(second, secondWeight)));
    }

    @Test
    public void weightedIndexMatchesCpp() {
        final JSONObject cpp = (JSONObject) reference.getCase("weighted index").expectedRaw();
        final WeightedIndex index = weighted(m1, 0.25, m3, 0.75);
        final Date yesterday = new Date(15, Month.September, 2015);
        try {
            m1.addFixing(yesterday, 0.04);
            check.same("missing", cpp.get("missing"), () -> index.pastFixing(yesterday) == Constants.NULL_REAL);
            m3.addFixing(yesterday, 0.06);
            check.value("past", cpp.get("past"), () -> index.fixing(yesterday));
            check.value("forecast", cpp.get("forecast"), () -> index.fixing(today));
            m1.addFixing(today, 0.05);
            check.value("oneToday", cpp.get("oneToday"), () -> index.fixing(today));
        } finally {
            m1.clearFixings();
            m3.clearFixings();
        }
        check.same("name", cpp.get("name"), index::name);
        check.date("maturityDate", cpp.get("maturityDate"), () -> index.maturityDate(start));
        check.same("nativeFixings", cpp.get("nativeFixings"), index::allowsNativeFixings);
        check.assertNoDifference();
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, reference.getCase("refused: " + name).expectedRaw(), refused);
    }

    private IborIndex other(final int fixingDays, final Currency currency, final Calendar calendar,
            final DayCounter dayCounter) {
        return new IborIndex("Other", months(1), fixingDays, currency, calendar,
                BusinessDayConvention.ModifiedFollowing, false, dayCounter, curve(0.01));
    }

    @Test
    public void refusedCouponsMatchCpp() {
        refused("selection without indices", StubIborCouponTest::interpolated);
        refused("selection with a null index", () -> interpolated(m1, null));
        refused("coupon with an empty selection", () -> stub(new StubIndexSelection(), start, end));
        refused("coupon in arrears", () -> new StubIborCoupon(end, 100.0, start, end, 2, interpolated(m1, m3), 1.0,
                0.0, new Date(), new Date(), new DayCounter(), true));
        refused("coupon that starts on a holiday", () -> stub(interpolated(m1, m3), start.add(1), end));
        refused("coupon with other fixing days", () -> stub(interpolated(m1, m3), start, end, 1));
        refused("coupon without a gearing",
                () -> new StubIborCoupon(end, 100.0, start, end, 2, interpolated(m1, m3), 0.0));
        refused("duplicate maturities", () -> stub(interpolated(m1, m3, m1), start, end));
        refused("duplicate maturities, closest", () -> stub(closest(m1, m3, m1), start, end));
        refused("end before the maturities", () -> stub(interpolated(m1, m3), start, start.add(7)));
        refused("end after the maturities",
                () -> stub(interpolated(m1, m3), start, new Date(29, Month.April, 2016)));
        refused("fixing date by another calendar", () -> stub(differentCalendars(), start, end));
        check.assertNoDifference();
    }

    private StubIndexSelection differentCalendars() {
        final BespokeCalendar calendar = new BespokeCalendar("other");
        calendar.addWeekend(Weekday.Saturday);
        calendar.addWeekend(Weekday.Sunday);
        calendar.addHoliday(new Date(28, Month.October, 2015));
        final IborIndex first = new IborIndex("First", months(1), 2, new EURCurrency(), calendar,
                BusinessDayConvention.ModifiedFollowing, false, new Actual360(), curve(0.01));
        final IborIndex second = new IborIndex("Second", months(3), 3, new EURCurrency(), new WeekendsOnly(),
                BusinessDayConvention.ModifiedFollowing, false, new Actual360(), curve(0.01));
        return closest(first, second);
    }

    @Test
    public void calendarMismatchLeavesStubObserversUnchanged() {
        final StubIndexSelection selection = differentCalendars();
        final IborIndex first = selection.indices().get(0);
        final IborIndex second = selection.indices().get(1);
        final StubIborCoupon live = new StubIborCoupon(end, 100.0, start, end, 3, closest(second));
        live.alwaysForwardNotifications();
        final IndexManager manager = IndexManager.getInstance();
        final var base = manager.notifier("Weighted3M Actual/360");
        final var named = manager.notifier(live.iborIndex().name());
        final var firstHistory = manager.notifier(first.name());
        final var secondHistory = manager.notifier(second.name());
        final List<Observable> sources = List.of(first, second, new Settings().evaluationDate(), base, named,
                live.iborIndex(), firstHistory, secondHistory);
        final var before = sources.stream().map(Observable::getObservers).toList();
        final int[] updates = { 0 };
        final Observer counter = () -> ++updates[0];
        live.addObserver(counter);
        try {
            for (final double gearing : new double[] { 0.0, 1.5 }) {
                final var error = assertThrows(LibraryException.class,
                        () -> new StubIborCoupon(end, 100.0, start, end, 2, selection, gearing, 0.001));
                final var after = sources.stream().map(Observable::getObservers).toList();
                final String refusal = gearing == 0.0 ? "coupon without a gearing" : "fixing date by another calendar";
                assertEquals(reference.getCase("refused: " + refusal).expectedRaw(), error.getMessage());
                assertEquals(refusal, before.stream().map(List::size).toList(), after.stream().map(List::size).toList());
                assertEquals(before, after);
                assertEquals(0, updates[0]);
            }
            firstHistory.notifyObservers();
            assertEquals(0, updates[0]);
            secondHistory.notifyObservers();
            assertEquals(1, updates[0]);
            base.notifyObservers();
            assertEquals(2, updates[0]);
            named.notifyObservers();
            assertEquals(3, updates[0]);
        } finally {
            live.deleteObserver(counter);
        }
    }

    @Test
    public void zeroGearingLeavesStubIndexObserversUnchanged() {
        final StubIndexSelection selection = interpolated(m1, m3);
        final StubIborCoupon valid = new StubIborCoupon(end, 100.0, start, end, 2, selection);
        final IborIndex index = valid.iborIndex();
        final var base = IndexManager.getInstance().notifier("Weighted3M Actual/360");
        final var named = IndexManager.getInstance().notifier(index.name());
        final List<Observable> sources = List.of(m3, m1, new Settings().evaluationDate(), base, named);
        final var before = sources.stream().map(Observable::getObservers).toList();
        final int[] updates = { 0 };
        final Observer counter = () -> ++updates[0];
        index.addObserver(counter);
        try {
            for (final double gearing : new double[] { 0.0, -0.0 }) {
                final var error = assertThrows(LibraryException.class,
                        () -> new StubIborCoupon(end, 100.0, start, end, 2, selection, gearing));
                final var after = sources.stream().map(Observable::getObservers).toList();
                assertEquals(reference.getCase("refused: coupon without a gearing").expectedRaw(), error.getMessage());
                assertEquals("3M, 1M, date, base and named history observer counts",
                        before.stream().map(List::size).toList(), after.stream().map(List::size).toList());
                assertEquals(before, after);
                assertEquals(0, updates[0]);
            }
            m1.notifyObservers();
            m3.notifyObservers();
            base.notifyObservers();
            named.notifyObservers();
            assertEquals(4, updates[0]);
        } finally {
            index.deleteObserver(counter);
        }
    }

    @Test
    public void stubIndexErrorsPrecedeZeroGearing() {
        refused("duplicate maturities",
                () -> new StubIborCoupon(end, 100.0, start, end, 2, interpolated(m3, m1, m1), 0.0));
        final IborIndex usd = other(2, new USDCurrency(), new Target(), new Actual360());
        final var error = assertThrows(LibraryException.class,
                () -> new StubIborCoupon(end, 100.0, start, end, 2, interpolated(m3, usd), 0.0));
        assertEquals("Euribor3M Actual/360 currency does not match Other1M Actual/360", error.getMessage());
        check.assertNoDifference();
    }

    @Test
    public void weightedIndexKeepsItsSubscriptionsAfterARejection() {
        final WeightedIndex index = weighted(m1, 0.5, m3, 0.5);
        final var base = IndexManager.getInstance().notifier("Weighted3M Actual/360");
        final var named = IndexManager.getInstance().notifier(index.name());
        final var date = new Settings().evaluationDate();
        final int[] updates = { 0 };
        final Observer counter = () -> ++updates[0];
        index.addObserver(counter);
        try {
            final IborIndex other = other(0, new EURCurrency(), new Target(), new Actual360());
            refused("weighted index with other fixing days", () -> weighted(m3, 0.5, other, 0.5));
            check.assertNoDifference();
            assertEquals(0, updates[0]);
            m1.notifyObservers();
            assertEquals(1, updates[0]);
            m3.notifyObservers();
            assertEquals(2, updates[0]);
            base.notifyObservers();
            assertEquals(3, updates[0]);
            named.notifyObservers();
            assertEquals(4, updates[0]);
            // One direct update and one through each component.
            date.notifyObservers();
            assertEquals(7, updates[0]);

            final Observer failing = () -> { throw new IllegalStateException("refused"); };
            index.addObserver(failing);
            try {
                final var error = assertThrows(LibraryException.class, m3::notifyObservers);
                assertEquals("could not notify one or more observers: could not notify one or more observers: refused",
                        error.getMessage());
                assertEquals(8, updates[0]);
            } finally {
                index.deleteObserver(failing);
            }
            m3.notifyObservers();
            assertEquals(9, updates[0]);
            assertEquals(List.of(index), m3.getObservers());
        } finally {
            index.deleteObserver(counter);
        }
    }

    private void refusedComponent(final String name, final IborIndex other) {
        final var base = IndexManager.getInstance().notifier("Weighted3M Actual/360");
        final List<Observable> sources = List.of(new Settings().evaluationDate(), base, m3, other);
        final var before = sources.stream().map(Observable::getObservers).toList();
        refused(name, () -> weighted(m3, 0.5, other, 0.5));
        final var after = sources.stream().map(Observable::getObservers).toList();
        check.same(name + " observers on date, base history and components", before, () -> after);
    }

    @Test
    public void refusedWeightedIndexesMatchCpp() {
        final Calendar target = new Target();
        refused("weighted index without components", () -> new WeightedIndex(List.of()));
        refusedComponent("weighted index with other fixing days", other(0, new EURCurrency(), target, new Actual360()));
        refusedComponent("weighted index with another calendar",
                other(2, new EURCurrency(), new NullCalendar(), new Actual360()));
        refusedComponent("weighted index with another day counter",
                other(2, new EURCurrency(), target, new Actual365Fixed()));
        refusedComponent("weighted index with another currency", other(2, new USDCurrency(), target, new Actual360()));
        final WeightedIndex index = weighted(m1, 0.5, m3, 0.5);
        refused("clone", () -> index.clone(curve(0.01)));
        refused("fixing of a weighted index", () -> index.addFixing(today, 0.01));
        refused("missing fixing", () -> index.fixing(new Date(15, Month.September, 2015)));
        new Settings().setEnforcesTodaysHistoricFixings(true);
        refused("missing component fixing today", () -> index.fixing(today));
        check.assertNoDifference();
    }

    @Test
    public void refusedLegsMatchCpp() {
        final Schedule irregular = new Schedule(List.of(start, end), new Target(),
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing, months(3),
                DateGeneration.Rule.Backward, false, List.of(false));
        final StubIndexSelection selection = interpolated(m1, m3);
        final IborIndex index = m3;
        refused("leg with caps", () -> new IborLeg(irregular, index).withNotionals(100.0).withCaps(0.03)
                .withIndexedCoupons().withStubIndexSelection(selection).Leg());
        refused("leg with floors", () -> new IborLeg(irregular, index).withNotionals(100.0).withFloors(0.03)
                .withIndexedCoupons().withStubIndexSelection(selection).Leg());
        refused("leg in arrears", () -> new IborLeg(irregular, index).withNotionals(100.0).inArrears()
                .withIndexedCoupons().withStubIndexSelection(selection).Leg());
        refused("leg with par coupons", () -> new IborLeg(irregular, index).withNotionals(100.0).withAtParCoupons()
                .withStubIndexSelection(selection).Leg());
        refused("leg with the default coupons", () -> new IborLeg(irregular, index).withNotionals(100.0)
                .withStubIndexSelection(selection).Leg());
        refused("leg with a list of dates", () -> new IborLeg(new Schedule(List.of(start, end)), index)
                .withNotionals(100.0).withIndexedCoupons().withStubIndexSelection(selection).Leg());
        check.assertNoDifference();

        new IborLeg(irregular, index).withNotionals(100.0).withCaps(0.03)
                .withStubIndexSelection(new StubIndexSelection()).Leg();
    }
}
