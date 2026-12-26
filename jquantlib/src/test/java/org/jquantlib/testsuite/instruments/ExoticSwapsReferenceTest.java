/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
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
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Float-float and nonstandard swaps, and the swaptions on them: their legs, what they give to an engine, and what they
 * refuse. Reference: {@code migration-harness/cpp/probes/instruments/exotic_swaps_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class ExoticSwapsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/exotic_swaps");

    private static final double NULL = Constants.NULL_REAL;
    private static final double[] NONE = {};
    private static final double[] ONE = { 0.01 };
    private static final double[] N2 = { 1.0, 1.0 };
    private static final double[] N4 = { 1.0, 1.0, 1.0, 1.0 };
    private static final double[] R2 = { 0.02, 0.02 };

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date START = new Date(18, Month.September, 2015);
    private static final Date END = new Date(18, Month.September, 2017);

    private static final VanillaSwap.Type PAYER = VanillaSwap.Type.Payer;
    private static final VanillaSwap.Type RECEIVER = VanillaSwap.Type.Receiver;

    private final String name;
    private final ReferenceCheck check = new ReferenceCheck();
    /** What the port has for each case: numbers, texts, lists or maps of them. */
    private final Map<String, Supplier<Object>> port = new HashMap<>();
    private Date savedDate;

    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
    private Handle<YieldTermStructure> curve;
    private IborIndex euribor3;
    private IborIndex euribor6;
    private OvernightIndex sofr;
    private SwapIndex cms10;
    private Schedule half;
    private Schedule year;

    public ExoticSwapsReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        euribor3 = new Euribor3M(curve);
        euribor6 = new Euribor6M(curve);
        sofr = new Sofr(curve);
        cms10 = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
        half = schedule(6, BusinessDayConvention.ModifiedFollowing);
        year = schedule(12, BusinessDayConvention.Following);
        floatAgainstFloat();
        floatFloatArguments();
        fixedAgainstFloat();
        nonstandardArguments();
        paymentLagsAndCalendars();
        conversions();
        swaptions();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final Supplier<Object> calculated = port.get(name);
        assertNotNull("no case of this name in the test", calculated);
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof final JSONObject o && o.has("error")) {
            check.error(name, o.getString("error"), calculated::get);
        } else {
            compare(name, cpp, calculated.get());
        }
        check.assertNoDifference();
    }

    private void compare(final String what, final Object cpp, final Object calculated) {
        if (cpp instanceof final JSONObject expected) {
            final Map<?, ?> actual = (Map<?, ?>) calculated;
            assertEquals(what, expected.keySet(), actual.keySet());
            for (final String key : expected.keySet()) {
                compare(what + "/" + key, expected.get(key), actual.get(key));
            }
        } else if (cpp instanceof final JSONArray expected) {
            final List<?> actual = (List<?>) calculated;
            check.same(what + ", size", expected.length(), actual::size);
            for (int i = 0; i < Math.min(expected.length(), actual.size()); ++i) {
                compare(what + "[" + i + "]", expected.get(i), actual.get(i));
            }
        } else if (cpp instanceof Number && calculated instanceof Double) {
            check.value(what, cpp, () -> (Double) calculated);
        } else {
            check.same(what, cpp, () -> calculated);
        }
    }

    private static Schedule schedule(final int months, final BusinessDayConvention convention) {
        return new Schedule(START, END, new Period(months, TimeUnit.Months), new Target(), convention, convention,
                DateGeneration.Rule.Forward, false);
    }

    private static Object number(final double x) {
        return x == NULL ? (Object) "null" : (Object) x;
    }

    private static List<Object> numbers(final double[] xs) {
        return Arrays.stream(xs).mapToObj(ExoticSwapsReferenceTest::number).toList();
    }

    private static List<Object> numbers(final List<Double> xs) {
        return xs.stream().map(ExoticSwapsReferenceTest::number).toList();
    }

    private static List<Object> serials(final List<Date> dates) {
        return dates.stream().map(d -> (Object) d.serialNumber()).toList();
    }

    private static List<Object> flags(final boolean[] flags) {
        final Object[] result = new Object[flags.length];
        for (int i = 0; i < flags.length; ++i) {
            result[i] = flags[i];
        }
        return List.of(result);
    }

    private static boolean[] shorter(final boolean[] flags) {
        return Arrays.copyOf(flags, flags.length - 1);
    }

    private static double[] shorter(final double[] xs) {
        return Arrays.copyOf(xs, xs.length - 1);
    }

    private void given(final String name, final Supplier<Object> calculated) {
        assertEquals("two cases of this name: " + name, null, port.put(name, calculated));
    }

    private void refused(final String name, final Runnable refused) {
        given(name, () -> {
            refused.run();
            return "no error";
        });
    }

    //
    // float against float
    //

    private static Map<String, Object> arguments(final FloatFloatSwap swap) {
        final FloatFloatSwap.ArgumentsImpl a = new FloatFloatSwap.ArgumentsImpl();
        swap.setupArguments(a);
        a.validate();
        final Map<String, Object> result = new HashMap<>();
        result.put("type", a.type.toInteger());
        result.put("nominal1", numbers(a.nominal1));
        result.put("nominal2", numbers(a.nominal2));
        result.put("leg1_reset_dates", serials(a.leg1ResetDates));
        result.put("leg1_fixing_dates", serials(a.leg1FixingDates));
        result.put("leg1_pay_dates", serials(a.leg1PayDates));
        result.put("leg2_reset_dates", serials(a.leg2ResetDates));
        result.put("leg2_fixing_dates", serials(a.leg2FixingDates));
        result.put("leg2_pay_dates", serials(a.leg2PayDates));
        result.put("leg1_spreads", numbers(a.leg1Spreads));
        result.put("leg2_spreads", numbers(a.leg2Spreads));
        result.put("leg1_gearings", numbers(a.leg1Gearings));
        result.put("leg2_gearings", numbers(a.leg2Gearings));
        result.put("leg1_capped_rates", numbers(a.leg1CappedRates));
        result.put("leg1_floored_rates", numbers(a.leg1FlooredRates));
        result.put("leg2_capped_rates", numbers(a.leg2CappedRates));
        result.put("leg2_floored_rates", numbers(a.leg2FlooredRates));
        result.put("leg1_coupons", numbers(a.leg1Coupons));
        result.put("leg2_coupons", numbers(a.leg2Coupons));
        result.put("leg1_accrual_times", numbers(a.leg1AccrualTimes));
        result.put("leg2_accrual_times", numbers(a.leg2AccrualTimes));
        result.put("leg1_is_redemption_flow", flags(a.leg1IsRedemptionFlow));
        result.put("leg2_is_redemption_flow", flags(a.leg2IsRedemptionFlow));
        return result;
    }

    private static Map<String, Object> inspectors(final FloatFloatSwap s) {
        return Map.of("nominal1", numbers(s.nominal1()), "nominal2", numbers(s.nominal2()),
                "spread1", numbers(s.spread1()), "spread2", numbers(s.spread2()),
                "gearing1", numbers(s.gearing1()), "gearing2", numbers(s.gearing2()),
                "capped_rate1", numbers(s.cappedRate1()), "capped_rate2", numbers(s.cappedRate2()),
                "floored_rate1", numbers(s.flooredRate1()), "floored_rate2", numbers(s.flooredRate2()));
    }

    private FloatFloatSwap swap(final double[] nominal1, final double[] nominal2, final double[] gearing1,
            final double[] spread1, final double[] cap1, final double[] floor1, final double[] gearing2,
            final double[] spread2, final double[] cap2, final double[] floor2) {
        return new FloatFloatSwap(PAYER, nominal1, nominal2, half, euribor6, new Actual360(), year, euribor3,
                new Actual365Fixed(), true, true, gearing1, spread1, cap1, floor1, gearing2, spread2, cap2, floor2);
    }

    /** One nominal, gearing and spread for each leg; no gearing on the first one. */
    private FloatFloatSwap single(final InterestRateIndex index1, final InterestRateIndex index2, final double cap1,
            final double floor1, final double cap2, final double floor2, final boolean exchange) {
        return new FloatFloatSwap(RECEIVER, 100.0, 80.0, half, index1, new Actual360(), year, index2,
                new Actual365Fixed(), exchange, exchange, 0.0, 0.001, cap1, floor1, 2.0, -0.002, cap2, floor2);
    }

    private FloatFloatSwap plainFloatFloat() {
        return single(euribor6, euribor3, NULL, NULL, NULL, NULL, false);
    }

    private void floatAgainstFloat() {
        final String size = "float/size/";
        refused(size + "nominal1", () -> swap(N2, N2, NONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE));
        refused(size + "nominal2", () -> swap(N4, N4, NONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE));
        refused(size + "gearing1", () -> swap(N4, N2, ONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE));
        refused(size + "gearing2", () -> swap(N4, N2, NONE, NONE, NONE, NONE, ONE, NONE, NONE, NONE));
        refused(size + "capped rate1", () -> swap(N4, N2, NONE, NONE, ONE, NONE, NONE, NONE, NONE, NONE));
        refused(size + "capped rate2", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, ONE, NONE));
        refused(size + "floored rate1", () -> swap(N4, N2, NONE, NONE, NONE, ONE, NONE, NONE, NONE, NONE));
        refused(size + "floored rate2", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, NONE, ONE));
        refused(size + "too many spreads", () -> swap(N4, N2, NONE, N4, NONE, NONE, NONE, N4, NONE, NONE));

        final String some = "float/null/";
        final double[] first4 = { 0.05, NULL, 0.05, 0.05 };
        final double[] later4 = { NULL, NULL, 0.05, NULL };
        final double[] first2 = { 0.04, NULL };
        final double[] later2 = { NULL, 0.0425 };
        refused(some + "capped rate1/first", () -> swap(N4, N2, NONE, NONE, first4, NONE, NONE, NONE, NONE, NONE));
        refused(some + "capped rate1/later", () -> swap(N4, N2, NONE, NONE, later4, NONE, NONE, NONE, NONE, NONE));
        refused(some + "capped rate2/first", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, first2, NONE));
        refused(some + "capped rate2/later", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, later2, NONE));
        refused(some + "floored rate1/first", () -> swap(N4, N2, NONE, NONE, NONE, first4, NONE, NONE, NONE, NONE));
        refused(some + "floored rate1/later", () -> swap(N4, N2, NONE, NONE, NONE, later4, NONE, NONE, NONE, NONE));
        refused(some + "floored rate2/first", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, NONE, first2));
        refused(some + "floored rate2/later", () -> swap(N4, N2, NONE, NONE, NONE, NONE, NONE, NONE, NONE, later2));

        final BMAIndex bma = new BMAIndex(curve);
        refused("float/index1", () -> single(bma, euribor3, NULL, NULL, NULL, NULL, false));
        refused("float/index2", () -> single(euribor3, bma, NULL, NULL, NULL, NULL, false));
        refused("float/no index1", () -> single(null, euribor3, NULL, NULL, NULL, NULL, false));

        final SwapIndex cms2 = new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve);
        final Map<String, InterestRateIndex> indexes = Map.of("ibor", euribor6, "cms", cms10, "cms spread",
                new SwapSpreadIndex("spread", cms10, cms2));
        indexes.forEach((kind, i) -> {
            final String filled = "float/filled/" + kind;
            given(filled + "/plain", () -> arguments(single(i, i, NULL, NULL, NULL, NULL, false)));
            given(filled + "/capped and exchanged", () -> arguments(single(i, i, 0.05, NULL, 0.06, 0.01, true)));
            given(filled + "/floored", () -> arguments(single(i, i, NULL, 0.01, NULL, 0.02, false)));
        });
        given("float/inspectors", () -> inspectors(single(euribor6, euribor3, NULL, 0.01, 0.06, NULL, true)));

        final double[] steps1 = { 100.0, 100.0, 80.0, 50.0 };
        final double[] steps2 = { 120.0, 60.0 };
        final double[] spreads = { 0.001, 0.002, 0.003, 0.004 };
        final Supplier<FloatFloatSwap> steps = () -> swap(steps1, steps2, new double[] { 1.0, 0.0, 0.9, 0.8 }, spreads,
                NONE, NONE, new double[] { 1.1, 1.2 }, ONE, NONE, NONE);
        given("float/steps/arguments", () -> arguments(steps.get()));
        given("float/steps/inspectors", () -> inspectors(steps.get()));
        given("float/steps/values", () -> {
            final FloatFloatSwap s = swap(steps1, steps2, NONE, spreads, NONE, NONE, NONE, ONE, NONE, NONE);
            s.setPricingEngine(new DiscountingSwapEngine(curve));
            return List.of(s.NPV(), s.legNPV(0), s.legNPV(1), s.fairSpread1(), s.fairSpread2());
        });
        given("float/payment conventions", () -> {
            final FloatFloatSwap given = new FloatFloatSwap(PAYER, 1.0, 1.0, half, euribor6, new Actual360(), year,
                    euribor3, new Actual360(), false, false, 1.0, 0.0, NULL, NULL, 1.0, 0.0, NULL, NULL,
                    BusinessDayConvention.Preceding, BusinessDayConvention.Unadjusted);
            final FloatFloatSwap taken = plainFloatFloat();
            return List.of(given.paymentConvention1().ordinal(), given.paymentConvention2().ordinal(),
                    taken.paymentConvention1().ordinal(), taken.paymentConvention2().ordinal());
        });
    }

    private void changedFloat(final String what, final Consumer<FloatFloatSwap.ArgumentsImpl> change) {
        refused("float/arguments/" + what, () -> {
            final FloatFloatSwap.ArgumentsImpl a = new FloatFloatSwap.ArgumentsImpl();
            plainFloatFloat().setupArguments(a);
            change.accept(a);
            a.validate();
        });
    }

    private void floatFloatArguments() {
        changedFloat("nothing wrong", a -> { });
        changedFloat("leg1 reset dates", a -> a.leg1ResetDates.removeLast());
        changedFloat("leg1 fixing dates", a -> a.leg1FixingDates.removeLast());
        changedFloat("leg1 pay dates", a -> a.leg1PayDates.removeLast());
        changedFloat("leg1 spreads", a -> a.leg1Spreads.removeLast());
        changedFloat("leg1 gearings", a -> a.leg1Gearings.removeLast());
        changedFloat("leg1 capped rates", a -> a.leg1CappedRates.removeLast());
        changedFloat("leg1 floored rates", a -> a.leg1FlooredRates.removeLast());
        changedFloat("leg1 coupons", a -> a.leg1Coupons.removeLast());
        changedFloat("leg1 accrual times", a -> a.leg1AccrualTimes.removeLast());
        changedFloat("leg1 is redemption flow", a -> a.leg1IsRedemptionFlow = shorter(a.leg1IsRedemptionFlow));
        changedFloat("leg2 reset dates", a -> a.leg2ResetDates.removeLast());
        changedFloat("leg2 fixing dates", a -> a.leg2FixingDates.removeLast());
        changedFloat("leg2 pay dates", a -> a.leg2PayDates.removeLast());
        changedFloat("leg2 spreads", a -> a.leg2Spreads.removeLast());
        changedFloat("leg2 gearings", a -> a.leg2Gearings.removeLast());
        changedFloat("leg2 capped rates", a -> a.leg2CappedRates.removeLast());
        changedFloat("leg2 floored rates", a -> a.leg2FlooredRates.removeLast());
        changedFloat("leg2 coupons", a -> a.leg2Coupons.removeLast());
        changedFloat("leg2 accrual times", a -> a.leg2AccrualTimes.removeLast());
        changedFloat("leg2 is redemption flow", a -> a.leg2IsRedemptionFlow = shorter(a.leg2IsRedemptionFlow));
        changedFloat("index1", a -> a.index1 = null);
        changedFloat("index2", a -> a.index2 = null);
    }

    //
    // fixed against float, with terms for each period
    //

    private static Map<String, Object> arguments(final NonstandardSwap swap) {
        final NonstandardSwap.ArgumentsImpl a = new NonstandardSwap.ArgumentsImpl();
        swap.setupArguments(a);
        a.validate();
        final Map<String, Object> result = new HashMap<>();
        result.put("type", a.type.toInteger());
        result.put("fixed_nominal", numbers(a.fixedNominal));
        result.put("floating_nominal", numbers(a.floatingNominal));
        result.put("fixed_reset_dates", serials(a.fixedResetDates));
        result.put("fixed_pay_dates", serials(a.fixedPayDates));
        result.put("floating_accrual_times", numbers(a.floatingAccrualTimes));
        result.put("floating_reset_dates", serials(a.floatingResetDates));
        result.put("floating_fixing_dates", serials(a.floatingFixingDates));
        result.put("floating_pay_dates", serials(a.floatingPayDates));
        result.put("fixed_coupons", numbers(a.fixedCoupons));
        result.put("fixed_rate", numbers(a.fixedRate));
        result.put("floating_spreads", numbers(a.floatingSpreads));
        result.put("floating_gearings", numbers(a.floatingGearings));
        result.put("floating_coupons", numbers(a.floatingCoupons));
        result.put("fixed_is_redemption_flow", flags(a.fixedIsRedemptionFlow));
        result.put("floating_is_redemption_flow", flags(a.floatingIsRedemptionFlow));
        return result;
    }

    private NonstandardSwap nonstandard(final double[] nominal1, final double[] nominal2, final double[] rates,
            final double[] gearings, final double[] spreads, final boolean exchange) {
        return new NonstandardSwap(PAYER, nominal1, nominal2, year, rates, thirty, half, euribor6, gearings, spreads,
                new Actual360(), exchange, exchange);
    }

    private NonstandardSwap level() {
        return nonstandard(N2, N4, R2, N4, N4, false);
    }

    private VanillaSwap vanilla() {
        return new VanillaSwap(RECEIVER, 50.0, year, 0.025, thirty, half, euribor6, 0.004, new Actual360(),
                BusinessDayConvention.Preceding);
    }

    private void fixedAgainstFloat() {
        final String size = "nonstandard/size/";
        refused(size + "fixed rate", () -> nonstandard(N2, N4, R2, N4, N4, false));
        refused(size + "rates", () -> nonstandard(N2, N4, ONE, N4, N4, false));
        refused(size + "fixed nominal", () -> nonstandard(new double[] { 1.0 }, N4, ONE, N4, N4, false));
        refused(size + "floating nominal", () -> nonstandard(N2, N2, R2, N2, N2, false));
        refused(size + "spread", () -> nonstandard(N2, N4, R2, N4, NONE, false));
        refused(size + "gearing", () -> nonstandard(N2, N4, R2, ONE, N4, false));

        final double[] nominals = { 100.0, 90.0 };
        final double[] rates = { 0.02, 0.03 };
        final double[] gearings = { 1.0, 0.0, 0.9, 0.8 };
        final double[] spreads = { 0.0, 0.001, 0.002, 0.003 };
        given("nonstandard/filled/plain", () -> arguments(nonstandard(nominals,
                new double[] { 100.0, 95.0, 90.0, 85.0 }, rates, gearings, spreads, false)));
        given("nonstandard/filled/exchanged", () -> arguments(nonstandard(nominals,
                new double[] { 100.0, 100.0, 90.0, 85.0 }, rates, gearings, spreads, true)));
        given("nonstandard/values", () -> values(nonstandard(nominals, new double[] { 100.0, 100.0, 90.0, 85.0 },
                rates, new double[] { 1.0, 0.5, 0.9, 0.8 }, spreads, true)));
        refused("nonstandard/spread of many", () -> level().spread());
        refused("nonstandard/gearing of many", () -> level().gearing());
        given("nonstandard/one spread", () -> {
            final NonstandardSwap s = new NonstandardSwap(RECEIVER, N2, N4, year, R2, thirty, half, euribor6, 0.0,
                    0.003, new Actual360());
            return Map.of("spread", s.spread(), "gearing", s.gearing(), "spreads", numbers(s.spreads()), "gearings",
                    numbers(s.gearings()), "payment convention", s.paymentConvention().ordinal());
        });
        given("nonstandard/from a vanilla swap", () -> {
            final NonstandardSwap s = new NonstandardSwap(vanilla());
            return Map.of("arguments", arguments(s), "spread", s.spread(), "gearing", s.gearing(),
                    "payment convention", s.paymentConvention().ordinal());
        });
    }

    private void changedNonstandard(final String what, final Consumer<NonstandardSwap.ArgumentsImpl> change) {
        refused("nonstandard/arguments/" + what, () -> {
            final NonstandardSwap.ArgumentsImpl a = new NonstandardSwap.ArgumentsImpl();
            level().setupArguments(a);
            change.accept(a);
            a.validate();
        });
    }

    private void nonstandardArguments() {
        changedNonstandard("nothing wrong", a -> { });
        changedNonstandard("fixed nominal", a -> a.fixedNominal = shorter(a.fixedNominal));
        changedNonstandard("fixed rate", a -> a.fixedRate = shorter(a.fixedRate));
        changedNonstandard("floating nominal", a -> a.floatingNominal = shorter(a.floatingNominal));
        changedNonstandard("fixed reset dates", a -> a.fixedResetDates.removeLast());
        changedNonstandard("fixed coupons", a -> a.fixedCoupons.removeLast());
        changedNonstandard("floating reset dates", a -> a.floatingResetDates.removeLast());
        changedNonstandard("floating fixing dates", a -> a.floatingFixingDates.removeLast());
        changedNonstandard("floating accrual times", a -> a.floatingAccrualTimes.removeLast());
        changedNonstandard("floating spreads", a -> a.floatingSpreads.removeLast());
        changedNonstandard("floating coupons", a -> a.floatingCoupons.removeLast());
        changedNonstandard("floating gearings", a -> a.floatingGearings.removeLast());
        changedNonstandard("ibor index", a -> a.iborIndex = null);
    }

    //
    // a payment lag, a payment calendar, and overnight coupons
    //

    private List<Double> values(final NonstandardSwap s) {
        s.setPricingEngine(new DiscountingSwapEngine(curve));
        return List.of(s.NPV(), s.legNPV(0), s.legNPV(1), s.legBPS(0), s.legBPS(1));
    }

    private Map<String, Object> priced(final NonstandardSwap s) {
        final Map<String, Object> result = new HashMap<>();
        result.put("arguments", arguments(s));
        result.put("payment convention", s.paymentConvention().ordinal());
        result.put("payment lag", s.paymentLag());
        result.put("payment calendar", s.paymentCalendar().empty() ? "" : s.paymentCalendar().name());
        result.put("values", values(s));
        return result;
    }

    private void paymentLagsAndCalendars() {
        final double[] nominals = { 100.0, 90.0 };
        final double[] floatingNominals = { 100.0, 100.0, 90.0, 85.0 };
        final double[] rates = { 0.02, 0.03 };
        for (final IborIndex index : List.of(euribor6, sofr)) {
            for (final int lag : new int[] { 0, 3 }) {
                for (final Calendar calendar : List.of(new Calendar(), new UnitedKingdom())) {
                    final String payments = "nonstandard/payments/" + (index == sofr ? "overnight" : "ibor") + "/lag "
                            + lag + "/" + (calendar.empty() ? "no calendar" : "UK");
                    given(payments + "/one spread", () -> priced(new NonstandardSwap(PAYER, nominals, floatingNominals,
                            year, rates, thirty, half, index, 0.9, 0.003, new Actual360(), true, true,
                            BusinessDayConvention.Preceding, lag, calendar)));
                    given(payments + "/spreads", () -> priced(new NonstandardSwap(RECEIVER, nominals,
                            floatingNominals, year, rates, thirty, half, index, new double[] { 1.0, 0.0, 0.9, 0.8 },
                            new double[] { 0.0, 0.001, 0.002, 0.003 }, new Actual365Fixed(), false, false, null, lag,
                            calendar)));
                }
            }
        }
    }

    private static Map<String, Object> overnightCoupon(final CashFlow flow) {
        final OvernightIndexedCoupon c = (OvernightIndexedCoupon) flow;
        return Map.of("fixing days", c.fixingDays(), "lockout days", c.lockoutDays(), "observation shift",
                c.applyObservationShift(), "averaging", c.averagingMethod().ordinal(), "value dates",
                serials(c.valueDates()), "fixing dates", serials(c.fixingDates()), "rate", c.rate());
    }

    private void converted(final String what, final Supplier<FixedVsFloatingSwap> swap) {
        given("nonstandard/from " + what, () -> {
            final NonstandardSwap n = new NonstandardSwap(swap.get());
            final Map<String, Object> result = priced(n);
            if (n.iborIndex() == sofr) {
                result.put("first coupon", overnightCoupon(n.floatingLeg().get(0)));
            }
            return result;
        });
    }

    private void conversions() {
        final DayCounter a360 = new Actual360();
        final Calendar us = sofr.fixingCalendar();
        final BusinessDayConvention following = BusinessDayConvention.Following;
        converted("a plain OIS", () -> new OvernightIndexedSwap(PAYER, 50.0, half, 0.03, a360, sofr, 0.001));
        converted("an averaged OIS", () -> new OvernightIndexedSwap(RECEIVER, 50.0, half, 0.03, a360, sofr, 0.001, 2,
                following, us, false, RateAveraging.Type.Simple));
        // the rounding of the rate is not kept
        converted("an OIS with a lookback", () -> new OvernightIndexedSwap(PAYER, 50.0, half, 0.03, a360, sofr, 0.0, 2,
                BusinessDayConvention.ModifiedFollowing, us, false, RateAveraging.Type.Compound, 1, 2, true, 3));
        converted("a telescopic OIS", () -> new OvernightIndexedSwap(PAYER, 50.0, half, 0.03, a360, sofr, 0.0, 0,
                following, new Calendar(), true));
        given("nonstandard/from an OIS without fixings", () -> arguments(new NonstandardSwap(new OvernightIndexedSwap(
                PAYER, 50.0, half, 0.03, a360, sofr, 0.0, 0, following, new Calendar(), false,
                RateAveraging.Type.Compound, 5))));
        converted("a swap with multiple resets", () -> new MultipleResetsSwap(PAYER, 50.0, half, 0.03, thirty,
                schedule(3, BusinessDayConvention.ModifiedFollowing), euribor3, 2, 0.001,
                RateAveraging.Type.Compound, null, 3, new UnitedKingdom()));
    }

    //
    // the swaptions
    //

    private static final class BareArguments implements Instrument.Arguments {
        @Override
        public void validate() {
        }
    }

    /** Has the given arguments, changes them once the instrument has filled them, and checks them. */
    private static final class Checking<A extends Instrument.Arguments>
            extends GenericEngine<A, Instrument.Results> {

        private final Consumer<A> change;

        Checking(final A arguments, final Consumer<A> change) {
            super(arguments, new Instrument.ResultsImpl());
            this.change = change;
        }

        @Override
        public void calculate() {
            change.accept(arguments_);
            arguments_.validate();
        }
    }

    private <A extends Instrument.Arguments> void filled(final String name, final Supplier<Instrument> swaption,
            final A arguments, final Consumer<A> change) {
        refused("swaption/" + name, () -> {
            final Instrument s = swaption.get();
            s.setPricingEngine(new Checking<>(arguments, change));
            s.NPV();
        });
    }

    private void swaptions() {
        final Exercise exercise = new EuropeanExercise(START);
        final ConstantSwaptionVolatility volatility = new ConstantSwaptionVolatility(TODAY, new Target(),
                BusinessDayConvention.Following, 0.2, new Actual365Fixed());

        final Supplier<Instrument> floating = () -> new FloatFloatSwaption(plainFloatFloat(), exercise);
        filled("float/argument type", floating, new BareArguments(), a -> { });
        refused("swaption/float/engine",
                () -> new FloatFloatSwaption(plainFloatFloat(), exercise).calibrationBasket(cms10, volatility));
        filled("float/arguments of the swap", floating, new FloatFloatSwap.ArgumentsImpl(), a -> { });
        filled("float/no exercise", floating, new FloatFloatSwaption.ArgumentsImpl(), a -> a.exercise = null);
        filled("float/no swap", floating, new FloatFloatSwaption.ArgumentsImpl(), a -> a.swap = null);
        filled("float/method", () -> new FloatFloatSwaption(plainFloatFloat(), exercise, Settlement.Type.Physical,
                Settlement.Method.ParYieldCurve), new FloatFloatSwaption.ArgumentsImpl(), a -> { });

        final Supplier<Instrument> fixed = () -> new NonstandardSwaption(level(), exercise);
        filled("nonstandard/argument type", fixed, new BareArguments(), a -> { });
        refused("swaption/nonstandard/engine",
                () -> new NonstandardSwaption(level(), exercise).calibrationBasket(cms10, volatility));
        filled("nonstandard/arguments of the swap", fixed, new NonstandardSwap.ArgumentsImpl(), a -> { });
        filled("nonstandard/no exercise", fixed, new NonstandardSwaption.ArgumentsImpl(), a -> a.exercise = null);
        filled("nonstandard/no swap", fixed, new NonstandardSwaption.ArgumentsImpl(), a -> a.swap = null);
        filled("nonstandard/method", () -> new NonstandardSwaption(level(), exercise, Settlement.Type.Cash,
                Settlement.Method.PhysicalOTC), new NonstandardSwaption.ArgumentsImpl(), a -> { });
        given("swaption/nonstandard/from a swaption", () -> {
            final NonstandardSwaption s = new NonstandardSwaption(new Swaption(vanilla(), exercise,
                    Settlement.Type.Cash, Settlement.Method.CollateralizedCashPrice));
            return Map.of("arguments", arguments(s.underlyingSwap()), "exercise", serials(s.exercise().dates()),
                    "settlement type", s.settlementType().ordinal(), "settlement method",
                    s.settlementMethod().ordinal());
        });

        final Supplier<Instrument> standard = () -> new Swaption(vanilla(), exercise);
        filled("standard/argument type", standard, new BareArguments(), a -> { });
        filled("standard/arguments of the swap", standard, new FixedVsFloatingSwap.ArgumentsImpl(), a -> { });
        filled("standard/method", () -> new Swaption(vanilla(), exercise, Settlement.Type.Physical,
                Settlement.Method.ParYieldCurve), new Swaption.ArgumentsImpl(), a -> { });
        given("swaption/settlement", () -> Settlement.Type.Physical + ", " + Settlement.Type.Cash + ", "
                + Settlement.Method.PhysicalOTC + ", " + Settlement.Method.PhysicalCleared + ", "
                + Settlement.Method.CollateralizedCashPrice + ", " + Settlement.Method.ParYieldCurve);
    }
}
