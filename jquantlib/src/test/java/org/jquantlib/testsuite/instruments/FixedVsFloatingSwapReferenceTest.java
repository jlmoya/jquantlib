/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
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
 * What {@link FixedVsFloatingSwap} does for itself and for the swaps that extend it: the fixed leg, the inspectors, what
 * an engine is given, and the results. Also the non-standard swap that is made from any of them. Reference:
 * {@code migration-harness/cpp/probes/instruments/fixed_vs_floating_swaps_probe.cpp}.
 */
public class FixedVsFloatingSwapReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/fixed_vs_floating_swaps");

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date START = new Date(18, Month.September, 2015);
    private static final Date END = new Date(18, Month.September, 2018);

    private static final VanillaSwap.Type PAYER = VanillaSwap.Type.Payer;
    private static final VanillaSwap.Type RECEIVER = VanillaSwap.Type.Receiver;
    private static final BusinessDayConvention PRECEDING = BusinessDayConvention.Preceding;

    /** A swap without floating coupons: everything that it has comes from the base class. */
    private static final class FixedLegOnly extends FixedVsFloatingSwap {

        FixedLegOnly(final VanillaSwap.Type type, final double[] fixedNominals, final Schedule fixedSchedule,
                final double fixedRate, final DayCounter fixedDayCount, final double[] floatingNominals,
                final Schedule floatingSchedule, final IborIndex index, final double spread) {
            super(type, fixedNominals, fixedSchedule, fixedRate, fixedDayCount, floatingNominals, floatingSchedule,
                    index, spread, new Actual360());
        }

        FixedLegOnly(final VanillaSwap.Type type, final double[] fixedNominals, final Schedule fixedSchedule,
                final double fixedRate, final DayCounter fixedDayCount, final double[] floatingNominals,
                final Schedule floatingSchedule, final IborIndex index, final double spread,
                final BusinessDayConvention convention, final int lag, final Calendar calendar) {
            super(type, fixedNominals, fixedSchedule, fixedRate, fixedDayCount, floatingNominals, floatingSchedule,
                    index, spread, new Actual360(), convention, lag, calendar);
        }

        @Override
        protected void setupFloatingArguments(final ArgumentsImpl args) {
        }
    }

    private Date savedDate;
    private ReferenceCheck check;

    private DiscountingSwapEngine engine;
    private IborIndex euribor;
    private IborIndex euribor1m;
    private OvernightIndex sofr;
    private DayCounter thirty360;
    private Schedule annual;
    private Schedule semiannual;
    private Schedule monthly;
    private Schedule stub;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate();
        new Settings().setEvaluationDate(TODAY);
        check = new ReferenceCheck();
        final Handle<YieldTermStructure> forward = flat(0.03);
        engine = new DiscountingSwapEngine(flat(0.02));
        euribor = new Euribor(new Period(6, TimeUnit.Months), forward);
        euribor1m = new Euribor(new Period(1, TimeUnit.Months), forward);
        sofr = new Sofr(forward);
        thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
        annual = schedule(END, 12, BusinessDayConvention.ModifiedFollowing);
        semiannual = schedule(END, 6, BusinessDayConvention.Following);
        monthly = schedule(END, 1, BusinessDayConvention.ModifiedFollowing);
        stub = schedule(new Date(18, Month.March, 2018), 12, BusinessDayConvention.ModifiedFollowing);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Schedule schedule(final Date end, final int months, final BusinessDayConvention convention) {
        return new Schedule(START, end, new Period(months, TimeUnit.Months), new Target(), convention, convention,
                DateGeneration.Rule.Backward, false);
    }

    private static double[] nominals(final double... nominals) {
        return nominals;
    }

    /** The value, or the message of the error that takes its place. */
    private void valueOrError(final String what, final Object cpp, final Supplier<Double> calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::get);
        } else {
            check.value(what, cpp, calculated::get);
        }
    }

    private void numbers(final String what, final Object cpp, final Supplier<double[]> calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::get);
            return;
        }
        final JSONArray expected = new JSONArray();
        for (final Object x : (JSONArray) cpp) {
            expected.put("null".equals(x) ? (Object) Constants.NULL_REAL : x);
        }
        check.values(what, expected, calculated);
    }

    private void numbers(final String what, final Object cpp, final List<Double> calculated) {
        numbers(what, cpp, () -> calculated.stream().mapToDouble(Double::doubleValue).toArray());
    }

    private void leg(final String what, final Object cpp, final Leg leg) {
        final JSONArray coupons = (JSONArray) cpp;
        check.same(what + "size", coupons.length(), leg::size);
        for (int i = 0; i < Math.min(coupons.length(), leg.size()); ++i) {
            final JSONObject e = coupons.getJSONObject(i);
            final Coupon c = (Coupon) leg.get(i);
            final String w = what + i + " ";
            check.date(w + "date", e.get("date"), c::date);
            check.date(w + "start", e.get("start"), c::accrualStartDate);
            check.date(w + "end", e.get("end"), c::accrualEndDate);
            check.date(w + "reference start", e.get("reference_start"), c::referencePeriodStart);
            check.date(w + "reference end", e.get("reference_end"), c::referencePeriodEnd);
            check.same(w + "day counter", e.get("day_counter"), () -> c.dayCounter().name());
            check.value(w + "nominal", e.get("nominal"), c::nominal);
            valueOrError(w + "amount", e.get("amount"), c::amount);
        }
    }

    private void describe(final String name, final FixedVsFloatingSwap s) {
        final JSONObject e = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final String w = name + " ";
        check.same(w + "type", e.get("type"), () -> s.type().toString());
        check.same(w + "payer 0", e.get("payer0"), () -> s.payer(0));
        check.same(w + "payer 1", e.get("payer1"), () -> s.payer(1));
        check.same(w + "legs", e.get("legs"), s::numberOfLegs);
        valueOrError(w + "nominal", e.get("nominal"), s::nominal);
        numbers(w + "nominals", e.get("nominals"), s::nominals);
        numbers(w + "fixed nominals", e.get("fixed_nominals"), s::fixedNominals);
        numbers(w + "floating nominals", e.get("floating_nominals"), s::floatingNominals);
        check.dates(w + "fixed schedule", e.get("fixed_schedule"), () -> s.fixedSchedule().dates());
        check.dates(w + "floating schedule", e.get("floating_schedule"), () -> s.floatingSchedule().dates());
        check.value(w + "fixed rate", e.get("fixed_rate"), s::fixedRate);
        check.value(w + "spread", e.get("spread"), s::spread);
        check.same(w + "fixed day counter", e.get("fixed_day_counter"), () -> s.fixedDayCount().name());
        check.same(w + "floating day counter", e.get("floating_day_counter"),
                () -> s.floatingDayCount().empty() ? "" : s.floatingDayCount().name());
        check.same(w + "index", e.get("index"), () -> s.iborIndex().name());
        check.same(w + "payment convention", e.get("payment_convention"), () -> s.paymentConvention().ordinal());
        check.same(w + "payment lag", e.get("payment_lag"), s::paymentLag);
        check.same(w + "payment calendar", e.get("payment_calendar"),
                () -> s.paymentCalendar().empty() ? "" : s.paymentCalendar().name());
        leg(w + "fixed leg ", e.get("fixed_leg"), s.fixedLeg());
        leg(w + "floating leg ", e.get("floating_leg"), s.floatingLeg());

        final JSONObject args = e.getJSONObject("arguments");
        final String v = w + "arguments ";
        final FixedVsFloatingSwap.ArgumentsImpl a = new FixedVsFloatingSwap.ArgumentsImpl();
        s.setupArguments(a);
        check.same(v + "type", args.get("type"), () -> a.type.toString());
        check.value(v + "nominal", "null".equals(args.get("nominal")) ? Constants.NULL_REAL : args.get("nominal"),
                () -> a.nominal);
        numbers(v + "fixed nominals", args.get("fixed_nominals"), a.fixedNominals);
        check.dates(v + "fixed reset dates", args.get("fixed_reset_dates"), () -> a.fixedResetDates);
        check.dates(v + "fixed pay dates", args.get("fixed_pay_dates"), () -> a.fixedPayDates);
        numbers(v + "fixed coupons", args.get("fixed_coupons"), a.fixedCoupons);
        numbers(v + "floating nominals", args.get("floating_nominals"), a.floatingNominals);
        numbers(v + "floating accrual times", args.get("floating_accrual_times"), a.floatingAccrualTimes);
        check.dates(v + "floating reset dates", args.get("floating_reset_dates"), () -> a.floatingResetDates);
        check.dates(v + "floating fixing dates", args.get("floating_fixing_dates"), () -> a.floatingFixingDates);
        check.dates(v + "floating pay dates", args.get("floating_pay_dates"), () -> a.floatingPayDates);
        numbers(v + "floating spreads", args.get("floating_spreads"), a.floatingSpreads);
        numbers(v + "floating coupons", args.get("floating_coupons"), a.floatingCoupons);
        check.same(v + "validate", e.get("validate"), () -> {
            a.validate();
            return "valid";
        });
    }

    private void nonstandard(final String name, final Supplier<NonstandardSwap> made) {
        final Object expected = REFERENCE.getCase(name).expectedRaw();
        if (expected instanceof String) {
            check.error(name, expected, made::get);
            return;
        }
        final JSONObject e = (JSONObject) expected;
        final String w = name + " ";
        final NonstandardSwap s = made.get();
        check.same(w + "type", e.get("type"), () -> s.type().toString());
        numbers(w + "fixed nominals", e.get("fixed_nominals"), s::fixedNominal);
        numbers(w + "floating nominals", e.get("floating_nominals"), s::floatingNominal);
        numbers(w + "fixed rates", e.get("fixed_rates"), s::fixedRate);
        check.value(w + "spread", e.get("spread"), s::spread);
        check.same(w + "payment convention", e.get("payment_convention"), () -> s.paymentConvention().ordinal());
        leg(w + "fixed leg ", e.get("fixed_leg"), s.fixedLeg());
        leg(w + "floating leg ", e.get("floating_leg"), s.floatingLeg());
    }

    private void add(final String name, final FixedVsFloatingSwap s) {
        describe(name, s);
        if (!s.floatingLeg().isEmpty()) {
            final JSONObject e = (JSONObject) REFERENCE.getCase(name + "/results").expectedRaw();
            s.setPricingEngine(engine);
            check.value(name + " npv", e.get("npv"), s::NPV);
            check.value(name + " fair rate", e.get("fair_rate"), s::fairRate);
            check.value(name + " fair spread", e.get("fair_spread"), s::fairSpread);
            check.value(name + " fixed leg npv", e.get("fixed_leg_npv"), s::fixedLegNPV);
            check.value(name + " fixed leg bps", e.get("fixed_leg_bps"), s::fixedLegBPS);
            check.value(name + " floating leg npv", e.get("floating_leg_npv"), s::floatingLegNPV);
            check.value(name + " floating leg bps", e.get("floating_leg_bps"), s::floatingLegBPS);
        }
        nonstandard(name + "/nonstandard", () -> new NonstandardSwap(s));
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    @Test
    public void baseClass() {
        final double[] hundred = nominals(100.0);
        add("base", new FixedLegOnly(PAYER, hundred, annual, 0.04, thirty360, hundred, semiannual, euribor, 0.001));
        add("base/amortizing", new FixedLegOnly(RECEIVER, nominals(100.0, 80.0), stub, 0.04, new DayCounter(),
                nominals(100.0, 80.0), semiannual, euribor, 0.0, PRECEDING, 3,
                new UnitedKingdom(UnitedKingdom.Market.Settlement)));
        add("base/different nominals", new FixedLegOnly(PAYER, nominals(100.0, 100.0), annual, 0.04, thirty360, hundred,
                semiannual, euribor, 0.0, null, 1, new Calendar()));
        refused("base/no index",
                () -> new FixedLegOnly(PAYER, hundred, annual, 0.04, thirty360, hundred, semiannual, null, 0.0));
        refused("base/no fixed nominal",
                () -> new FixedLegOnly(PAYER, nominals(), annual, 0.04, thirty360, hundred, semiannual, euribor, 0.0));
        check.assertNoDifference();
    }

    @Test
    public void vanillaSwap() {
        add("vanilla", new VanillaSwap(PAYER, 100.0, annual, 0.025, thirty360, semiannual, euribor, 0.001,
                new Actual360()));
        add("vanilla/no day counter", new VanillaSwap(RECEIVER, 100.0, stub, 0.025, new DayCounter(), semiannual,
                euribor, 0.0, new Actual365Fixed(), PRECEDING));
        describe("vanilla/no forecast curve", new VanillaSwap(PAYER, 100.0, annual, 0.025, thirty360, semiannual,
                new Euribor(new Period(6, TimeUnit.Months)), 0.0, new Actual360()));
        check.assertNoDifference();
    }

    @Test
    public void overnightIndexedSwap() {
        final double[] hundred = nominals(100.0);
        add("overnight", new OvernightIndexedSwap(PAYER, 100.0, annual, 0.025, thirty360, sofr));
        add("overnight/two schedules", new OvernightIndexedSwap(RECEIVER, 100.0, annual, 0.025, new DayCounter(),
                semiannual, sofr, 0.002, 2, BusinessDayConvention.ModifiedFollowing,
                new UnitedKingdom(UnitedKingdom.Market.Settlement)));
        add("overnight/amortizing", new OvernightIndexedSwap(PAYER, nominals(100.0, 80.0, 60.0), annual, 0.025,
                new Actual360(), sofr));
        add("overnight/different nominals", new OvernightIndexedSwap(PAYER, hundred, annual, 0.025, new Actual360(),
                nominals(100.0, 90.0), semiannual, sofr));
        refused("overnight/no fixed nominal", () -> new OvernightIndexedSwap(PAYER, nominals(), annual, 0.025,
                new Actual360(), hundred, annual, sofr));
        refused("overnight/no overnight nominal", () -> new OvernightIndexedSwap(PAYER, hundred, annual, 0.025,
                new Actual360(), nominals(), annual, sofr));
        refused("overnight/no index", () -> new OvernightIndexedSwap(PAYER, 100.0, annual, 0.025, new Actual360(),
                (OvernightIndex) null));
        check.assertNoDifference();
    }

    @Test
    public void multipleResetsSwap() {
        add("multiple resets", new MultipleResetsSwap(PAYER, 100.0, annual, 0.025, thirty360, monthly, euribor1m, 6));
        add("multiple resets/as many coupons", new MultipleResetsSwap(RECEIVER, 100.0, annual, 0.025, new DayCounter(),
                monthly, euribor1m, 12, 0.001, RateAveraging.Type.Simple, BusinessDayConvention.Following, 2,
                new UnitedKingdom(UnitedKingdom.Market.Settlement)));
        refused("multiple resets/not a multiple",
                () -> new MultipleResetsSwap(PAYER, 100.0, annual, 0.025, thirty360, monthly, euribor1m, 7));
        check.assertNoDifference();
    }

    @Test
    public void nonstandardSwaptionOnAnOvernightSwap() {
        final OvernightIndexedSwap swap = new OvernightIndexedSwap(PAYER, 100.0, annual, 0.025, thirty360, semiannual,
                sofr);
        nonstandard("non-standard swaption on an overnight swap",
                () -> new NonstandardSwaption(new Swaption(swap, new EuropeanExercise(START))).underlyingSwap());
        check.assertNoDifference();
    }
}
