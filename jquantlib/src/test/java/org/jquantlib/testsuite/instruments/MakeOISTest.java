/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Corra;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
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
 * Swaps built by {@link MakeOIS} against C++, for the defaults and for every with...() method. Reference:
 * {@code migration-harness/cpp/probes/instruments/make_ois_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class MakeOISTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/make_ois");
    private static final Pattern SETTLEMENT =
            Pattern.compile("withSettlementDays (\\d), forward start -?\\d(, withSettlementCalendar)?");

    private final String name;
    private Date savedDate;
    private boolean savedReferenceDateEvents;

    public MakeOISTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        savedReferenceDateEvents = new Settings().includeReferenceDateEvents();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
        new Settings().setIncludeReferenceDateEvents(savedReferenceDateEvents);
        IndexManager.getInstance().clearHistory(new Sofr().name());
    }

    private static Handle<YieldTermStructure> curve(final Date today, final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, new Actual365Fixed()));
    }

    private static OvernightIndex index(final String name, final Handle<YieldTermStructure> forward) {
        return switch (name) {
            case "Sofr" -> new Sofr(forward);
            case "Sonia" -> new Sonia(forward);
            case "Corra" -> new Corra(forward);
            case "Eonia" -> new Eonia(forward);
            default -> new Estr(forward);
        };
    }

    /** Applies the method a case is named after, with the arguments of the probe. */
    private static MakeOIS apply(final MakeOIS m, final String method, final boolean monthEnd,
            final Handle<YieldTermStructure> forward, final Handle<YieldTermStructure> discount) {
        final Date effective = monthEnd ? new Date(31, Month.October, 2025) : new Date(5, Month.May, 2025);
        final Date termination = monthEnd ? new Date(30, Month.April, 2027) : new Date(18, Month.November, 2026);
        final Date weekend = monthEnd ? new Date(31, Month.January, 2027) : new Date(19, Month.September, 2026);
        final BusinessDayConvention preceding = BusinessDayConvention.Preceding;
        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;
        final DateGeneration.Rule zero = DateGeneration.Rule.Zero;
        final DateGeneration.Rule forwardRule = DateGeneration.Rule.Forward;
        final Frequency bimonthly = Frequency.Bimonthly;
        return switch (method) {
            case "defaults", "withTenor", "fixed rate", "fixed rate, forward start", "forward start",
                    "backward start" -> m;
            case "receiveFixed" -> m.receiveFixed();
            case "receiveFixed false" -> m.withType(VanillaSwap.Type.Receiver).receiveFixed(false);
            case "withType" -> m.withType(VanillaSwap.Type.Receiver);
            case "withNominal" -> m.withNominal(250.0);
            case "withSettlementDays 0" -> m.withSettlementDays(0);
            case "withSettlementDays 5" -> m.withSettlementDays(5);
            case "withEffectiveDate" -> m.withEffectiveDate(effective);
            case "withTerminationDate" -> m.withTerminationDate(termination);
            case "withTerminationDate taken back" ->
                m.withTerminationDate(termination).withTerminationDate(new Date());
            case "both dates" -> m.withEffectiveDate(effective).withTerminationDate(termination);
            case "settlement days and effective date" -> m.withSettlementDays(2).withEffectiveDate(effective);
            case "effective date taken back" ->
                m.withEffectiveDate(effective).withSettlementDays(3).withEffectiveDate(new Date());
            case "withRule" -> m.withRule(forwardRule);
            case "withRule Zero" -> m.withRule(zero);
            case "withFixedLegRule" -> m.withFixedLegRule(forwardRule);
            case "withFixedLegRule Zero" -> m.withFixedLegRule(zero);
            case "withOvernightLegRule" -> m.withOvernightLegRule(forwardRule);
            case "withOvernightLegRule Zero" -> m.withOvernightLegRule(zero);
            case "withPaymentFrequency" -> m.withPaymentFrequency(Frequency.Quarterly);
            case "withPaymentFrequency EveryFourthWeek" -> m.withPaymentFrequency(Frequency.EveryFourthWeek);
            case "withPaymentFrequency Once" -> m.withPaymentFrequency(Frequency.Once);
            case "withFixedLegPaymentFrequency" -> m.withFixedLegPaymentFrequency(Frequency.Semiannual);
            case "withFixedLegPaymentFrequency Once" -> m.withFixedLegPaymentFrequency(Frequency.Once);
            case "withOvernightLegPaymentFrequency" -> m.withOvernightLegPaymentFrequency(Frequency.Quarterly);
            case "withPaymentAdjustment" -> m.withTerminationDate(weekend)
                    .withTerminationDateConvention(unadjusted).withPaymentAdjustment(unadjusted);
            case "withPaymentLag" -> m.withPaymentLag(2);
            case "withPaymentCalendar" -> m.withPaymentFrequency(bimonthly).withPaymentLag(3)
                    .withPaymentCalendar(new UnitedKingdom());
            case "withCalendar" -> m.withPaymentFrequency(bimonthly).withPaymentLag(3)
                    .withCalendar(new UnitedKingdom());
            case "withFixedLegCalendar" -> m.withPaymentFrequency(bimonthly).withPaymentLag(3)
                    .withFixedLegCalendar(new UnitedKingdom());
            case "withOvernightLegCalendar" -> m.withPaymentFrequency(bimonthly).withPaymentLag(3)
                    .withOvernightLegCalendar(new UnitedKingdom());
            case "withConvention" -> m.withPaymentFrequency(bimonthly).withConvention(preceding);
            case "withFixedLegConvention" -> m.withPaymentFrequency(bimonthly).withFixedLegConvention(preceding);
            case "withOvernightLegConvention" ->
                m.withPaymentFrequency(bimonthly).withOvernightLegConvention(preceding);
            case "withTerminationDateConvention" ->
                m.withTerminationDate(weekend).withTerminationDateConvention(preceding);
            case "withFixedLegTerminationDateConvention" ->
                m.withTerminationDate(weekend).withFixedLegTerminationDateConvention(unadjusted);
            case "withOvernightLegTerminationDateConvention" ->
                m.withTerminationDate(weekend).withOvernightLegTerminationDateConvention(unadjusted);
            case "withEndOfMonth" -> m.withPaymentFrequency(bimonthly).withEndOfMonth();
            case "withEndOfMonth false" -> m.withPaymentFrequency(bimonthly).withEndOfMonth(false);
            case "withFixedLegEndOfMonth" -> m.withPaymentFrequency(bimonthly).withFixedLegEndOfMonth();
            case "withOvernightLegEndOfMonth" -> m.withPaymentFrequency(bimonthly).withOvernightLegEndOfMonth();
            case "withMaturityEndOfMonth" -> m.withMaturityEndOfMonth();
            case "withMaturityEndOfMonth false" -> m.withEndOfMonth(true).withMaturityEndOfMonth(false);
            case "withFixedLegDayCount" -> m.withFixedLegDayCount(new Thirty360(Thirty360.Convention.BondBasis));
            case "withOvernightLegSpread" -> m.withOvernightLegSpread(0.0015);
            case "withDiscountingTermStructure" -> m.withDiscountingTermStructure(discount);
            case "withPricingEngine" -> m.withPricingEngine(new DiscountingSwapEngine(discount));
            case "engine after curve" -> m.withDiscountingTermStructure(forward)
                    .withPricingEngine(new DiscountingSwapEngine(discount));
            case "curve after engine" -> m.withPricingEngine(new DiscountingSwapEngine(discount))
                    .withDiscountingTermStructure(forward);
            case "withTelescopicValueDates" -> m.withTelescopicValueDates(true);
            case "withAveragingMethod" -> m.withAveragingMethod(RateAveraging.Type.Simple);
            case "withLookbackDays" -> m.withLookbackDays(2);
            case "withLockoutDays" -> m.withLookbackDays(2).withLockoutDays(2);
            case "withObservationShift" -> m.withLookbackDays(2).withObservationShift();
            case "withFixedRate" -> m.withFixedRate(0.025);
            case "withForwardStart" -> m.withForwardStart(new Period(121, TimeUnit.Days));
            case "withForwardStart, backward" ->
                m.withFixedRate(0.03).withForwardStart(new Period(-33, TimeUnit.Days));
            case "withSettlementCalendar" -> m.withSettlementDays(3).withSettlementCalendar(new UnitedKingdom());
            case "withRoundingPrecision" -> m.withRoundingPrecision(4);
            case "withRoundingPrecision 0" -> m.withRoundingPrecision(0);
            case "withRoundingPrecision 16" -> m.withRoundingPrecision(16);
            case "withRoundingPrecision 17" -> m.withRoundingPrecision(17);
            case "withRoundingPrecision negative" -> m.withRoundingPrecision(-1);
            case "withRoundingPrecision taken back" -> m.withRoundingPrecision(4).withRoundingPrecision(null);
            case "coupon today" -> couponToday(m);
            case "coupon today, withDiscountingTermStructure" ->
                couponToday(m).withDiscountingTermStructure(discount);
            case "coupon today, withPricingEngine" ->
                couponToday(m).withPricingEngine(new DiscountingSwapEngine(discount));
            default -> settlement(m, method);
        };
    }

    /** "withSettlementDays 1, forward start 9, withSettlementCalendar": the constructor has the forward start. */
    private static MakeOIS settlement(final MakeOIS m, final String method) {
        final Matcher parts = SETTLEMENT.matcher(method);
        assertTrue("unexpected method " + method, parts.matches());
        m.withSettlementDays(Integer.parseInt(parts.group(1)));
        return parts.group(2) == null ? m : m.withSettlementCalendar(new UnitedKingdom());
    }

    private static MakeOIS couponToday(final MakeOIS m) {
        final Sofr sofr = new Sofr();
        final Date today = new Settings().evaluationDate().clone();
        for (Date d = new Date(20, Month.March, 2025); d.lt(today); d = d.add(1)) {
            if (sofr.isValidFixingDate(d)) {
                sofr.addFixing(d, 0.04);
            }
        }
        new Settings().setIncludeReferenceDateEvents(true);
        return m.withEffectiveDate(new Date(20, Month.March, 2025))
                .withTerminationDate(new Date(20, Month.November, 2025)).withPaymentFrequency(Frequency.Monthly);
    }

    private OvernightIndexedSwap build(final JSONObject in) {
        if (!in.has("method")) {
            new Settings().setEvaluationDate(new Date(17, Month.April, 2025));
            final Period year = new Period(1, TimeUnit.Years);
            return name.equals("no curve/fixed rate") ? new MakeOIS(year, new Sofr(), 0.03).value()
                    : new MakeOIS(year, new Sofr()).value();
        }
        final Date today = new Date(in.getLong("evaluation"));
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> forward = curve(today, 0.035);
        final MakeOIS make = new MakeOIS(new Period(in.getInt("tenor_months"), TimeUnit.Months),
                index(in.getString("index"), forward), in.optDouble("rate", Constants.NULL_REAL),
                new Period(in.getInt("forward_days"), TimeUnit.Days));
        return apply(make, in.getString("method"), today.month() == Month.August, forward, curve(today, 0.020))
                .value();
    }

    private static List<Long> serials(final List<Date> dates) {
        final List<Long> out = new ArrayList<>();
        for (final Date d : dates) {
            out.add(d.serialNumber());
        }
        return out;
    }

    private static List<Long> payments(final Leg leg) {
        final List<Long> out = new ArrayList<>();
        for (final CashFlow cf : leg) {
            out.add(cf.date().serialNumber());
        }
        return out;
    }

    private static List<Long> longs(final JSONArray array) {
        final List<Long> out = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            out.add(array.getLong(i));
        }
        return out;
    }

    private static void check(final String what, final DoubleSupplier java, final Object cpp) {
        if (cpp instanceof String) {
            assertThrows(what + " is not available in C++", LibraryException.class, java::getAsDouble);
            return;
        }
        final double expected = ((Number) cpp).doubleValue();
        final double actual = java.getAsDouble();
        assertTrue(what + " " + actual + ", C++ " + expected, Tolerance.tight(actual, expected));
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (cpp.has("error")) {
            assertEquals(cpp.getString("error"),
                    assertThrows(LibraryException.class, () -> build(in)).getMessage());
            return;
        }
        final OvernightIndexedSwap swap = build(in);
        assertEquals("start", cpp.getLong("start"), swap.startDate().serialNumber());
        assertEquals("maturity", cpp.getLong("maturity"), swap.maturityDate().serialNumber());
        assertEquals("fixed dates", longs(cpp.getJSONArray("fixed_dates")), serials(swap.fixedSchedule().dates()));
        assertEquals("overnight dates", longs(cpp.getJSONArray("overnight_dates")),
                serials(swap.overnightSchedule().dates()));
        assertEquals("fixed payments", longs(cpp.getJSONArray("fixed_payments")), payments(swap.fixedLeg()));
        assertEquals("overnight payments", longs(cpp.getJSONArray("overnight_payments")),
                payments(swap.overnightLeg()));
        assertEquals(VanillaSwap.Type.valueOf(cpp.getString("type")), swap.type());
        check("nominal", swap::nominal, cpp.get("nominal"));
        check("fixed rate", swap::fixedRate, cpp.get("fixed_rate"));
        check("spread", swap::spread, cpp.get("spread"));
        check("fixed npv", swap::fixedLegNPV, cpp.get("fixed_npv"));
        check("overnight npv", swap::overnightLegNPV, cpp.get("overnight_npv"));
        check("fixed bps", swap::fixedLegBPS, cpp.get("fixed_bps"));
        check("overnight bps", swap::overnightLegBPS, cpp.get("overnight_bps"));
        check("fair rate", swap::fairRate, cpp.get("fair_rate"));
        if (cpp.get("npv") instanceof String) {
            check("npv", swap::NPV, cpp.get("npv"));
        } else {
            // the difference of two legs, so the error is relative to a leg and not to the npv
            assertTight("npv", cpp.getDouble("npv"), swap.NPV(), 1.0e-14 + 1.0e-12 * Math.abs(cpp.getDouble("fixed_npv")));
        }
    }
}
