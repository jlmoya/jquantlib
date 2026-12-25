/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflow;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AverageBMACoupon;
import org.jquantlib.cashflow.AverageBMALeg;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.BMASwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BMASwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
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
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.JointCalendar.JointCalendarRule;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The BMA index and what is built on its average, see average_bma_probe. */
public class AverageBMAReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/average_bma");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date today = new Date(6, Month.January, 2026);
    private final ReferenceCheck check = new ReferenceCheck();
    private Handle<YieldTermStructure> bmaCurve;
    private Handle<YieldTermStructure> liborCurve;
    private BMAIndex bma;
    private Schedule stubs;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        bmaCurve = curve(0.021, 0.024, 0.026, 0.031);
        liborCurve = curve(0.036, 0.034, 0.037, 0.041);
        bma = new BMAIndex(bmaCurve);
        final JSONArray stored = object("index").getJSONArray("stored");
        for (int i = 0; i < stored.length(); i++) {
            final JSONObject fixing = stored.getJSONObject(i);
            bma.addFixing(new Date(fixing.getLong("date")), fixing.getDouble("fixing"));
        }
        stubs = new Schedule(new Date(10, Month.November, 2025), new Date(20, Month.January, 2027),
                new Period(3, TimeUnit.Months), bma.fixingCalendar(), BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Backward, false);
    }

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void indexMatchesCpp() {
        final JSONObject cpp = object("index");
        final JSONArray valid = cpp.getJSONArray("valid");
        final JSONArray maturities = cpp.getJSONArray("maturities");
        for (int i = 0; i < valid.length(); i++) {
            final Date d = new Date(1, Month.September, 2025).add(i);
            check.same(d + " is valid", valid.get(i), () -> bma.isValidFixingDate(d));
            if (!maturities.isNull(i)) {
                check.date(d + " maturity", maturities.get(i), () -> bma.maturityDate(d));
            }
        }
        final JSONArray forecast = cpp.getJSONArray("forecast");
        for (int i = 0; i < forecast.length(); i++) {
            final Date d = new Date(forecast.getJSONObject(i).getLong("date"));
            check.value(d + " fixing", forecast.getJSONObject(i).get("fixing"), () -> bma.fixing(d));
        }
        final JSONArray schedules = cpp.getJSONArray("schedules");
        for (int i = 0; i < schedules.length(); i++) {
            final JSONObject s = schedules.getJSONObject(i);
            check.dates("schedule " + i, s.get("dates"),
                    () -> bma.fixingSchedule(new Date(s.getLong("start")), new Date(s.getLong("end"))).dates());
        }
        check.error("no curve", cpp.get("no_curve"),
                () -> new BMAIndex().fixing(new Date(14, Month.January, 2026)));
        check.assertNoDifference();
    }

    @Test
    public void couponsMatchCpp() {
        final JSONArray cpp = (JSONArray) REFERENCE.getCase("coupons").expectedRaw();
        final int[] lengths = { 13, 91 };
        for (int i = 0; i < cpp.length(); i++) {
            final Date start = new Date(17, Month.November, 2025).add(i / 2);
            final Date end = start.add(lengths[i % 2]);
            coupon("from " + start + " to " + end, cpp.getJSONObject(i),
                    () -> new AverageBMACoupon(end.add(2), 100.0, start, end, bma, 0.8, 0.001));
        }

        final JSONObject defaults = object("defaults");
        final AverageBMACoupon c = new AverageBMACoupon(new Date(1, Month.April, 2026), 100.0,
                new Date(1, Month.January, 2026), new Date(1, Month.April, 2026), bma);
        coupon("defaults", defaults.getJSONObject("coupon"), () -> c);
        check.error("fixing date", defaults.get("fixing_date"), c::fixingDate);
        check.error("index fixing", defaults.get("index_fixing"), c::indexFixing);
        check.error("convexity adjustment", defaults.get("convexity_adjustment"), c::convexityAdjustment);
        check.assertNoDifference();
    }

    @Test
    public void legsMatchCpp() {
        final JSONObject cpp = object("legs");
        check.dates("schedule", cpp.get("schedule"), stubs::dates);
        leg("vectors", cpp.getJSONArray("vectors"), new AverageBMALeg(stubs, bma)
                .withNotionals(new Array(new double[] { 100.0, 90.0 }))
                .withPaymentDayCounter(new Thirty360(Thirty360.Convention.BondBasis))
                .withPaymentAdjustment(BusinessDayConvention.Preceding)
                .withGearings(new Array(new double[] { 0.7, 0.75, 0.8 }))
                .withSpreads(new Array(new double[] { 0.001, 0.002 })));
        leg("single", cpp.getJSONArray("single"), new AverageBMALeg(stubs, bma).withNotionals(100.0)
                .withPaymentDayCounter(new Actual360()).withGearings(0.7).withSpreads(0.001));
        final List<Date> dates = List.of(new Date(10, Month.November, 2025), new Date(20, Month.January, 2026),
                new Date(20, Month.April, 2026));
        leg("dates only", cpp.getJSONArray("dates_only"),
                new AverageBMALeg(new Schedule(dates), bma).withNotionals(100.0));
        check.error("no notional", cpp.get("no_notional"), () -> new AverageBMALeg(stubs, bma).Leg());
        check.assertNoDifference();
    }

    @Test
    public void swapsMatchCpp() {
        final JSONObject cpp = object("swaps");
        final IborIndex libor = new USDLibor(new Period(3, TimeUnit.Months), liborCurve);
        final Date start = new Date(8, Month.January, 2026);
        for (final BMASwap.Type type : new BMASwap.Type[] { BMASwap.Type.Payer, BMASwap.Type.Receiver }) {
            for (final int years : new int[] { 2, 7 }) {
                final String name = (type == BMASwap.Type.Payer ? "payer " : "receiver ") + years;
                final JSONObject expected = cpp.getJSONObject(name);
                final Date end = start.add(new Period(years, TimeUnit.Years));
                final Schedule bmaSchedule = new MakeSchedule().from(start).to(end)
                        .withTenor(new Period(3, TimeUnit.Months)).withCalendar(bma.fixingCalendar())
                        .withConvention(BusinessDayConvention.Following).backwards().schedule();
                final Schedule liborSchedule = new MakeSchedule().from(start).to(end)
                        .withTenor(new Period(6, TimeUnit.Months)).withCalendar(libor.fixingCalendar())
                        .withConvention(BusinessDayConvention.ModifiedFollowing).backwards().schedule();
                final BMASwap swap = new BMASwap(type, 1000.0, liborSchedule, 0.72, 0.0015, libor, new Actual360(),
                        bmaSchedule, bma, new ActualActual(ActualActual.Convention.ISDA));
                swap.setPricingEngine(new DiscountingSwapEngine(liborCurve));
                check.value(name + " npv", expected.get("npv"), swap::NPV);
                check.value(name + " libor leg npv", expected.get("libor_leg_npv"), swap::liborLegNPV);
                check.value(name + " libor leg bps", expected.get("libor_leg_bps"), swap::liborLegBPS);
                check.value(name + " bma leg npv", expected.get("bma_leg_npv"), swap::bmaLegNPV);
                check.value(name + " bma leg bps", expected.get("bma_leg_bps"), swap::bmaLegBPS);
                check.value(name + " fair libor fraction", expected.get("fair_libor_fraction"),
                        swap::fairLiborFraction);
                check.value(name + " fair libor spread", expected.get("fair_libor_spread"), swap::fairLiborSpread);
                check.dates(name + " libor payment dates", expected.get("libor_payment_dates"),
                        () -> swap.liborLeg().stream().map(CashFlow::date).toList());
                leg(name + " bma leg", expected.getJSONArray("bma_leg"), swap.bmaLeg());
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void rateHelpersMatchCpp() {
        final JSONObject cpp = object("helpers");
        final JSONArray tenors = cpp.getJSONArray("tenors");
        final JSONArray fractions = cpp.getJSONArray("fractions");
        final IborIndex libor = new USDLibor(new Period(3, TimeUnit.Months), liborCurve);
        final Calendar joint = new JointCalendar(bma.fixingCalendar(), libor.fixingCalendar(),
                JointCalendarRule.JoinHolidays);
        final RateHelper[] helpers = new RateHelper[tenors.length()];
        for (int i = 0; i < helpers.length; i++) {
            helpers[i] = helper(tenors.getInt(i), fractions.getDouble(i), joint, libor);
            helpers[i].setTermStructure(bmaCurve.currentLink());
            final RateHelper h = helpers[i];
            final JSONObject expected = cpp.getJSONArray("given_curve").getJSONObject(i);
            final String what = tenors.getInt(i) + " years";
            check.date(what + " earliest date", expected.get("earliest_date"), h::earliestDate);
            check.date(what + " latest date", expected.get("latest_date"), h::latestDate);
            check.date(what + " latest relevant date", expected.get("latest_relevant_date"), h::latestRelevantDate);
            check.date(what + " maturity date", expected.get("maturity_date"), h::maturityDate);
            check.date(what + " pillar date", expected.get("pillar_date"), h::pillarDate);
            check.value(what + " implied quote", expected.get("implied_quote"), h::impliedQuote);
        }

        final BMASwapRateHelper alone = helper(2, 0.68, new UnitedStates(UnitedStates.Market.SETTLEMENT), libor);
        alone.setTermStructure(bmaCurve.currentLink());
        final JSONArray moved = cpp.getJSONArray("moved");
        for (int i = 0; i < moved.length(); i++) {
            final JSONObject expected = moved.getJSONObject(i);
            final Date day = new Date(expected.getLong("today"));
            new Settings().setEvaluationDate(day);
            check.date("on " + day + " earliest date", expected.get("earliest_date"), alone::earliestDate);
            check.date("on " + day + " latest date", expected.get("latest_date"), alone::latestDate);
        }
        new Settings().setEvaluationDate(today);
        check.error("no curve", cpp.get("no_curve"), () -> helper(1, 0.68, joint, libor).impliedQuote());

        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> fitted = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, today, helpers, new Actual360());
        final JSONArray nodes = cpp.getJSONArray("fitted");
        check.dates("fitted dates", new JSONArray(IntStream.range(0, nodes.length())
                .mapToObj(i -> nodes.getJSONObject(i).get("date")).toList()), () -> List.of(fitted.dates()));
        for (int i = 0; i < nodes.length(); i++) {
            final Date d = new Date(nodes.getJSONObject(i).getLong("date"));
            check.value("discount at " + d, nodes.getJSONObject(i).get("discount"), () -> fitted.discount(d));
        }
        // 1e-10: the bootstrap stops when a discount is known to 1e-12, and the first quote moves 30 times as much
        check.values("fitted quotes", cpp.get("fitted_quotes"), 1e-10, () -> {
            final double[] quotes = new double[helpers.length];
            for (int i = 0; i < quotes.length; i++) {
                quotes[i] = helpers[i].impliedQuote();
            }
            return quotes;
        });
        check.assertNoDifference();
    }

    private BMASwapRateHelper helper(final int years, final double fraction, final Calendar calendar,
            final IborIndex libor) {
        return new BMASwapRateHelper(new Handle<Quote>(new SimpleQuote(fraction)),
                new Period(years, TimeUnit.Years), 2, calendar, new Period(3, TimeUnit.Months),
                BusinessDayConvention.Following, new ActualActual(ActualActual.Convention.ISDA), new BMAIndex(),
                libor);
    }

    private void leg(final String what, final JSONArray cpp, final AverageBMALeg builder) {
        final Leg[] leg = new Leg[1];
        check.same(what + " size", cpp.length(), () -> {
            leg[0] = builder.Leg();
            return leg[0].size();
        });
        if (leg[0] != null) {
            leg(what, cpp, leg[0]);
        }
    }

    private void leg(final String what, final JSONArray cpp, final Leg leg) {
        for (int i = 0; i < cpp.length(); i++) {
            final CashFlow flow = leg.get(i);
            coupon(what + " " + i, cpp.getJSONObject(i), () -> (AverageBMACoupon) flow);
        }
    }

    private void coupon(final String what, final JSONObject cpp, final Supplier<AverageBMACoupon> of) {
        final AverageBMACoupon c = of.get();
        check.date(what + " payment date", cpp.get("payment_date"), c::date);
        check.value(what + " nominal", cpp.get("nominal"), c::nominal);
        check.date(what + " accrual start", cpp.get("accrual_start"), c::accrualStartDate);
        check.date(what + " accrual end", cpp.get("accrual_end"), c::accrualEndDate);
        check.date(what + " reference start", cpp.get("reference_start"), c::referencePeriodStart);
        check.date(what + " reference end", cpp.get("reference_end"), c::referencePeriodEnd);
        check.value(what + " accrual period", cpp.get("accrual_period"), c::accrualPeriod);
        check.value(what + " gearing", cpp.get("gearing"), c::gearing);
        check.value(what + " spread", cpp.get("spread"), c::spread);
        check.same(what + " day counter", cpp.get("day_counter"), () -> c.dayCounter().name());
        check.dates(what + " fixing dates", cpp.get("fixing_dates"), c::fixingDates);
        check.values(what + " index fixings", cpp.get("index_fixings"),
                () -> c.indexFixings().stream().mapToDouble(Double::doubleValue).toArray());
        check.value(what + " rate", cpp.get("rate"), c::rate);
        check.value(what + " amount", cpp.get("amount"), c::amount);
    }

    private Handle<YieldTermStructure> curve(final double... rates) {
        final Date[] dates = { today, today.add(new Period(1, TimeUnit.Years)),
                today.add(new Period(5, TimeUnit.Years)), today.add(new Period(40, TimeUnit.Years)) };
        return new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<>(Linear.class, dates, rates, new Actual365Fixed()));
    }

    private static JSONObject object(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }
}
