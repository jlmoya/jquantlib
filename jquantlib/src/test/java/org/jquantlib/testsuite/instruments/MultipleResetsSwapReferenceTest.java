/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.MultipleResetsLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.MakeMultipleResetsSwap;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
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

import static org.junit.Assert.assertEquals;

/** Swaps whose floating coupons compound or average several resets, see multiple_resets_swap_probe. */
public class MultipleResetsSwapReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/multiple_resets_swap");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final boolean savedEvents = new Settings().includeReferenceDateEvents();
    private final Date today = new Date(7, Month.January, 2026);
    private final DayCounter bondBasis = new Thirty360(Thirty360.Convention.BondBasis);
    private final ReferenceCheck check = new ReferenceCheck();
    private Handle<YieldTermStructure> forecast;
    private Handle<YieldTermStructure> discount;
    private IborIndex euribor1m;
    private IborIndex euribor3m;
    private DiscountingSwapEngine engine;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        forecast = curve(0.021, 0.024, 0.026, 0.031);
        discount = curve(0.020, 0.022, 0.025, 0.029);
        euribor1m = new Euribor(period(1, TimeUnit.Months), forecast);
        euribor3m = new Euribor(period(3, TimeUnit.Months), forecast);
        engine = new DiscountingSwapEngine(discount);
    }

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setIncludeReferenceDateEvents(savedEvents);
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void swapsMatchCpp() {
        final JSONObject cpp = object("swaps");
        final Set<String> compared = new HashSet<>();
        final Schedule fixed = schedule(period(6, TimeUnit.Months), new Target(),
                BusinessDayConvention.ModifiedFollowing);
        final Schedule fixedRaw = schedule(period(1, TimeUnit.Years), new NullCalendar(),
                BusinessDayConvention.Unadjusted);
        final Schedule resets = resets(new Target());
        final Schedule resetsRaw = resets(new NullCalendar());
        swap(compared, cpp, "defaults", () -> priced(new MultipleResetsSwap(VanillaSwap.Type.Payer, 100.0, fixed,
                0.03, bondBasis, resets, euribor1m, 3)));
        swap(compared, cpp, "defaults_raw", () -> priced(new MultipleResetsSwap(VanillaSwap.Type.Receiver, 100.0,
                fixedRaw, 0.03, new DayCounter(), resetsRaw, euribor1m, 6)));
        for (final int lag : new int[] { 0, 2 }) {
            for (final boolean calendar : new boolean[] { false, true }) {
                for (final BusinessDayConvention convention : List.of(BusinessDayConvention.Following,
                        BusinessDayConvention.Preceding, BusinessDayConvention.ModifiedFollowing)) {
                    swap(compared, cpp, "lag_" + lag + (calendar ? "_us_" : "_none_") + cppNumber(convention),
                            () -> priced(new MultipleResetsSwap(
                                    calendar ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver, 100.0, fixed,
                                    0.025, new Actual360(), resets, euribor1m, 3, 0.001,
                                    lag == 0 ? RateAveraging.Type.Compound : RateAveraging.Type.Simple, convention,
                                    lag, calendar ? new UnitedStates(UnitedStates.Market.SETTLEMENT)
                                            : new Calendar())));
                }
            }
        }
        swap(compared, cpp, "lag_2_raw", () -> priced(new MultipleResetsSwap(VanillaSwap.Type.Payer, 100.0, fixedRaw,
                0.025, new Actual360(), resetsRaw, euribor1m, 4, 0.0, RateAveraging.Type.Compound,
                BusinessDayConvention.Following, 2, new Calendar())));
        compared.add("not_a_multiple");
        check.error("not a multiple", cpp.get("not_a_multiple"),
                () -> new MultipleResetsSwap(VanillaSwap.Type.Payer, 100.0, fixed, 0.03, new Actual360(), resets,
                        euribor1m, 5));
        check.assertNoDifference();
        assertEquals("every swap", cpp.keySet(), compared);
    }

    @Test
    public void legsMatchCpp() {
        final JSONObject cpp = object("legs");
        final Schedule resets = resets(new Target());
        leg("vectors", cpp.getJSONArray("vectors"), new MultipleResetsLeg(resets, euribor1m, 6)
                .withNotionals(List.of(100.0, 90.0)).withPaymentDayCounter(bondBasis)
                .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing).withFixingDays(List.of(3, 1))
                .withGearings(List.of(0.7, 0.8, 0.9)).withCouponSpreads(List.of(0.001, 0.002))
                .withRateSpreads(List.of(0.0005, 0.0007))
                .withExCouponPeriod(period(5, TimeUnit.Days), new Calendar(), BusinessDayConvention.Preceding).Leg());
        leg("ex-coupon calendar", cpp.getJSONArray("ex_coupon_calendar"), new MultipleResetsLeg(resets, euribor1m, 6)
                .withNotionals(100.0).withPaymentLag(1).withPaymentCalendar(new NullCalendar())
                .withAveragingMethod(RateAveraging.Type.Simple)
                .withExCouponPeriod(period(1, TimeUnit.Months), new NullCalendar(),
                        BusinessDayConvention.Unadjusted, true).Leg());
        check.error("no notional", cpp.get("no_notional"), () -> new MultipleResetsLeg(resets, euribor1m, 6).Leg());
        check.assertNoDifference();
    }

    @Test
    public void makersMatchCpp() {
        final JSONObject cpp = object("makers");
        final Set<String> compared = new HashSet<>();
        final Period years2 = period(2, TimeUnit.Years);
        final Period years3 = period(3, TimeUnit.Years);
        swap(compared, cpp, "defaults", () -> new MakeMultipleResetsSwap(years3, euribor3m, 2).value());
        swap(compared, cpp, "ends_on_holiday",
                () -> new MakeMultipleResetsSwap(period(1, TimeUnit.Years), euribor3m, 2).value());
        swap(compared, cpp, "ends_on_holiday_one_reset",
                () -> new MakeMultipleResetsSwap(period(1, TimeUnit.Years), euribor3m, 1).value());
        final IborIndex without = new Euribor(period(3, TimeUnit.Months));
        swap(compared, cpp, "no_curve", () -> new MakeMultipleResetsSwap(years3, without, 2).value());
        swap(compared, cpp, "no_curve_rate",
                () -> new MakeMultipleResetsSwap(years3, without, 2).withFixedRate(0.02).value());
        swap(compared, cpp, "everything", () -> new MakeMultipleResetsSwap(years3, euribor1m, 3).receiveFixed(true)
                .withNominal(1000.0).withSettlementDays(3).withForwardStart(period(2, TimeUnit.Months))
                .withFixedLegFrequency(Frequency.Annual).withFixedLegDayCount(bondBasis)
                .withFixedLegConvention(BusinessDayConvention.Unadjusted).withFloatingLegSpread(0.002)
                .withAveragingMethod(RateAveraging.Type.Simple).withDiscountingTermStructure(discount).value());
        euribor3m.addFixing(new Date(31, Month.December, 2025), 0.0215);
        swap(compared, cpp, "backward_start", () -> new MakeMultipleResetsSwap(years2, euribor3m, 2)
                .withFixedRate(0.02).withSettlementDays(0).withForwardStart(period(-2, TimeUnit.Days))
                .withPricingEngine(engine).value());
        swap(compared, cpp, "dates", () -> new MakeMultipleResetsSwap(years2, euribor1m, 6)
                .withEffectiveDate(new Date(14, Month.March, 2026))
                .withTerminationDate(new Date(14, Month.March, 2027)).value());
        swap(compared, cpp, "both_starts", () -> new MakeMultipleResetsSwap(years2, euribor1m, 6)
                .withEffectiveDate(today).withSettlementDays(2).value());

        euribor1m.addFixing(new Date(3, Month.October, 2025), 0.02);
        euribor1m.addFixing(new Date(5, Month.November, 2025), 0.021);
        euribor1m.addFixing(new Date(4, Month.December, 2025), 0.022);
        euribor1m.addFixing(new Date(5, Month.January, 2026), 0.023);
        for (final boolean include : new boolean[] { false, true }) {
            new Settings().setIncludeReferenceDateEvents(include);
            final Period year = period(1, TimeUnit.Years);
            final Date start = new Date(7, Month.October, 2025);
            swap(compared, cpp, include ? "paid_today_included" : "paid_today",
                    () -> new MakeMultipleResetsSwap(year, euribor1m, 3).withEffectiveDate(start)
                            .withFixedRate(0.03).value());
            swap(compared, cpp, include ? "paid_today_included_fair" : "paid_today_fair",
                    () -> new MakeMultipleResetsSwap(year, euribor1m, 3).withEffectiveDate(start)
                            .withDiscountingTermStructure(discount).value());
        }
        check.assertNoDifference();
        assertEquals("every swap", cpp.keySet(), compared);
    }

    @Test
    public void rateHelpersMatchCpp() {
        euribor1m.addFixing(new Date(6, Month.January, 2026), 0.0205);
        final JSONObject cpp = object("helpers");
        final JSONArray years = cpp.getJSONArray("years");
        final JSONArray rates = cpp.getJSONArray("rates");
        for (final boolean exogenous : new boolean[] { false, true }) {
            final String name = exogenous ? "exogenous" : "own_curve";
            final JSONObject expected = cpp.getJSONObject(name);
            final RateHelper[] helpers = new RateHelper[years.length()];
            for (int i = 0; i < helpers.length; i++) {
                final Period tenor = period(years.getInt(i), TimeUnit.Years);
                final Handle<Quote> quote = new Handle<>(new SimpleQuote(rates.getDouble(i)));
                helpers[i] = exogenous
                        ? new MultipleResetsSwapRateHelper(1, tenor, quote, new Euribor(period(1, TimeUnit.Months)),
                                3, discount, RateAveraging.Type.Simple, 0.001, Frequency.Annual, bondBasis,
                                BusinessDayConvention.Following)
                        : new MultipleResetsSwapRateHelper(2, tenor, quote, new Euribor(period(3, TimeUnit.Months)),
                                2);
                helpers[i].setTermStructure(forecast.currentLink());
                final JSONObject given = expected.getJSONArray("given_curve").getJSONObject(i);
                dates(name + " " + tenor, given, helpers[i]);
                check.value(name + " " + tenor + " implied quote", given.get("implied_quote"),
                        helpers[i]::impliedQuote);
            }
            final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> fitted = new PiecewiseYieldCurve<>(
                    Discount.class, LogLinear.class, IterativeBootstrap.class, today, helpers, new Actual360());
            fitted.enableExtrapolation();
            final JSONArray nodes = expected.getJSONArray("fitted");
            check.dates(name + " fitted dates", new JSONArray(IntStream.range(0, nodes.length())
                    .mapToObj(i -> nodes.getJSONObject(i).get("date")).toList()), () -> List.of(fitted.dates()));
            for (int i = 0; i < nodes.length(); i++) {
                final Date d = new Date(nodes.getJSONObject(i).getLong("date"));
                check.value(name + " discount at " + d, nodes.getJSONObject(i).get("discount"),
                        () -> fitted.discount(d));
            }
        }

        final MultipleResetsSwapRateHelper moved = new MultipleResetsSwapRateHelper(2, period(5, TimeUnit.Years),
                new Handle<Quote>(new SimpleQuote(0.02)), new Euribor(period(3, TimeUnit.Months)), 2);
        final JSONArray days = cpp.getJSONArray("moved");
        for (int i = 0; i < days.length(); i++) {
            final Date day = new Date(days.getJSONObject(i).getLong("today"));
            new Settings().setEvaluationDate(day);
            dates("on " + day, days.getJSONObject(i), moved);
        }
        check.error("no curve", cpp.get("no_curve"), moved::impliedQuote);
        check.assertNoDifference();
    }

    private MultipleResetsSwap priced(final MultipleResetsSwap swap) {
        swap.setPricingEngine(engine);
        return swap;
    }

    private void dates(final String what, final JSONObject cpp, final RateHelper h) {
        check.date(what + " earliest date", cpp.get("earliest_date"), h::earliestDate);
        check.date(what + " latest date", cpp.get("latest_date"), h::latestDate);
        check.date(what + " latest relevant date", cpp.get("latest_relevant_date"), h::latestRelevantDate);
        check.date(what + " maturity date", cpp.get("maturity_date"), h::maturityDate);
        check.date(what + " pillar date", cpp.get("pillar_date"), h::pillarDate);
    }

    private void swap(final Set<String> compared, final JSONObject cpp, final String name,
            final Supplier<MultipleResetsSwap> make) {
        compared.add(name);
        if (cpp.get(name) instanceof String) {
            check.error(name, cpp.get(name), make::get);
            return;
        }
        final JSONObject expected = cpp.getJSONObject(name);
        final MultipleResetsSwap swap = make.get();
        check.same(name + " type", expected.get("type"), () -> swap.type().name());
        number(name + " nominal", expected.get("nominal"), swap::nominal);
        check.values(name + " fixed nominals", expected.get("fixed_nominals"), swap::fixedNominals);
        check.values(name + " floating nominals", expected.get("floating_nominals"), swap::floatingNominals);
        check.dates(name + " floating schedule", expected.get("floating_schedule"),
                () -> swap.floatingSchedule().dates());
        check.same(name + " floating day count", expected.get("floating_day_count"),
                () -> swap.floatingDayCount().name());
        number(name + " fixed rate", expected.get("fixed_rate"), swap::fixedRate);
        check.same(name + " fixed day count", expected.get("fixed_day_count"), () -> swap.fixedDayCount().name());
        check.same(name + " payment convention", expected.get("payment_convention"),
                () -> cppNumber(swap.paymentConvention()));
        check.date(name + " start date", expected.get("start_date"), swap::startDate);
        check.date(name + " maturity date", expected.get("maturity_date"), swap::maturityDate);
        leg(name + " fixed leg", expected.getJSONArray("fixed_leg"), swap.fixedLeg());
        leg(name + " floating leg", expected.getJSONArray("floating_leg"), swap.floatingLeg());
        if (expected.get("npv") instanceof String) {
            check.error(name + " npv", expected.get("npv"), swap::NPV);
        } else {
            // added to a leg, because the npv of a swap at the fair rate is only what rounding leaves
            check.value(name + " npv", expected.getDouble("npv") + expected.getDouble("fixed_leg_npv"),
                    () -> swap.NPV() + swap.fixedLegNPV());
        }
        number(name + " fixed leg npv", expected.get("fixed_leg_npv"), swap::fixedLegNPV);
        number(name + " fixed leg bps", expected.get("fixed_leg_bps"), swap::fixedLegBPS);
        number(name + " floating leg npv", expected.get("floating_leg_npv"), swap::floatingLegNPV);
        number(name + " floating leg bps", expected.get("floating_leg_bps"), swap::floatingLegBPS);
        number(name + " fair rate", expected.get("fair_rate"), swap::fairRate);
        number(name + " fair spread", expected.get("fair_spread"), swap::fairSpread);
    }

    private void leg(final String what, final JSONArray cpp, final Leg leg) {
        check.same(what + " size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); i++) {
            final JSONObject expected = cpp.getJSONObject(i);
            final String name = what + " " + i;
            final Coupon c = (Coupon) leg.get(i);
            check.date(name + " payment date", expected.get("payment_date"), c::date);
            check.date(name + " ex-coupon date", expected.get("ex_coupon_date"), c::exCouponDate);
            number(name + " nominal", expected.get("nominal"), c::nominal);
            check.date(name + " accrual start", expected.get("accrual_start"), c::accrualStartDate);
            check.date(name + " accrual end", expected.get("accrual_end"), c::accrualEndDate);
            check.date(name + " reference start", expected.get("reference_start"), c::referencePeriodStart);
            check.date(name + " reference end", expected.get("reference_end"), c::referencePeriodEnd);
            number(name + " accrual period", expected.get("accrual_period"), c::accrualPeriod);
            number(name + " rate", expected.get("rate"), c::rate);
            number(name + " amount", expected.get("amount"), c::amount);
            if (c instanceof MultipleResetsCoupon m) {
                check.dates(name + " fixing dates", expected.get("fixing_dates"), m::fixingDates);
                number(name + " gearing", expected.get("gearing"), m::gearing);
                number(name + " coupon spread", expected.get("coupon_spread"), m::spread);
                number(name + " rate spread", expected.get("rate_spread"), m::rateSpread);
            }
        }
    }

    /** A number, or the message of the error that C++ gives instead. */
    private void number(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private static int cppNumber(final BusinessDayConvention convention) {
        return List.of(BusinessDayConvention.Following, BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.Preceding, BusinessDayConvention.ModifiedPreceding,
                BusinessDayConvention.Unadjusted).indexOf(convention);
    }

    private Schedule resets(final Calendar calendar) {
        return schedule(period(1, TimeUnit.Months), calendar, BusinessDayConvention.Unadjusted);
    }

    private static Schedule schedule(final Period tenor, final Calendar calendar,
            final BusinessDayConvention convention) {
        return new Schedule(new Date(10, Month.January, 2026), new Date(10, Month.January, 2028), tenor, calendar,
                convention, convention, DateGeneration.Rule.Backward, false);
    }

    private Handle<YieldTermStructure> curve(final double... rates) {
        final Date[] dates = { today, today.add(period(1, TimeUnit.Years)), today.add(period(5, TimeUnit.Years)),
                today.add(period(40, TimeUnit.Years)) };
        return new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<>(Linear.class, dates, rates, new Actual365Fixed()));
    }

    private static Period period(final int length, final TimeUnit unit) {
        return new Period(length, unit);
    }

    private static JSONObject object(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }
}
