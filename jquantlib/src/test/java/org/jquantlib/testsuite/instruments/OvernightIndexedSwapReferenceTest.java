package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.OvernightIndexedSwap;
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
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link OvernightIndexedSwap}, built directly and by {@link MakeOIS}, with part of the first coupon already fixed,
 * against C++. Reference: {@code migration-harness/cpp/probes/python/inst_overnightswap.cpp}.
 */
public class OvernightIndexedSwapReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/inst_overnightswap");
    private static final Date TODAY = new Date(23, Month.November, 2021);
    private static final Date START = new Date(4, Month.November, 2021);
    private static final Date END = new Date(4, Month.November, 2023);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private Handle<YieldTermStructure> curve;
    private Sofr index;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.0200, new Actual360()));
        index = new Sofr(curve);
        for (final Object fixing : (JSONArray) REFERENCE.getCase("fixings").expectedRaw()) {
            index.addFixing(new Date(((JSONArray) fixing).getInt(0)), ((JSONArray) fixing).getDouble(1), true);
        }
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistory(index.name());
        new Settings().setEvaluationDate(savedDate);
    }

    private static Schedule schedule(final int months) {
        return new Schedule(START, END, new Period(months, TimeUnit.Months), new UnitedStates(UnitedStates.Market.SOFR),
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
    }

    private static double[] numbers(final JSONArray values) {
        return values.toList().stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray();
    }

    private OvernightIndexedSwap swap(final JSONObject in) {
        final double[] nominals = numbers(in.getJSONArray("fixed_nominals"));
        final double fixedRate = in.isNull("fixed_rate") ? Constants.NULL_REAL : in.getDouble("fixed_rate");
        final double spread = in.getDouble("spread");
        final int lag = in.getInt("lag");
        final BusinessDayConvention adjustment = in.getInt("adjustment") == 0
                ? BusinessDayConvention.Following : BusinessDayConvention.ModifiedFollowing;
        final Calendar calendar = in.getBoolean("target") ? new Target() : new Calendar();
        final RateAveraging.Type averaging = in.getBoolean("simple")
                ? RateAveraging.Type.Simple : RateAveraging.Type.Compound;
        final int lookback = in.isNull("lookback") ? Constants.NULL_NATURAL : in.getInt("lookback");
        if (in.getBoolean("make")) {
            return new MakeOIS(new Period(2, TimeUnit.Years), index, fixedRate).withNominal(nominals[0])
                    .withEffectiveDate(START).withTerminationDate(END)
                    .withOvernightLegPaymentFrequency(Frequency.Semiannual).withOvernightLegSpread(spread)
                    .withPaymentLag(lag).withPaymentAdjustment(adjustment).withPaymentCalendar(calendar)
                    .withTelescopicValueDates(in.getBoolean("telescopic")).withAveragingMethod(averaging)
                    .withLookbackDays(lookback).withLockoutDays(in.getInt("lockout"))
                    .withObservationShift(in.getBoolean("shift")).value();
        }
        final OvernightIndexedSwap swap = new OvernightIndexedSwap(VanillaSwap.Type.Payer, nominals, schedule(12),
                fixedRate, new Actual360(), numbers(in.getJSONArray("overnight_nominals")), schedule(6), index, spread,
                lag, adjustment, calendar, in.getBoolean("telescopic"), averaging, lookback, in.getInt("lockout"),
                in.getBoolean("shift"));
        swap.setPricingEngine(new DiscountingSwapEngine(curve, false));
        return swap;
    }

    @Test
    public void matchesCpp() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("fixings")) {
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final OvernightIndexedSwap swap = swap(cpp.getJSONObject("inputs"));
            final String what = name + " ";
            check.same(what + "payment frequency", cpp.get("payment_frequency"),
                    () -> swap.paymentFrequency().toInteger());
            check.same(what + "payment lag", cpp.get("payment_lag"), swap::paymentLag);
            check.same(what + "payment calendar", cpp.isNull("payment_calendar") ? "" : cpp.get("payment_calendar"),
                    () -> swap.paymentCalendar().empty() ? "" : swap.paymentCalendar().name());
            check.same(what + "telescopic", cpp.get("telescopic"), swap::telescopicValueDates);
            check.same(what + "simple", cpp.get("simple"), () -> swap.averagingMethod() == RateAveraging.Type.Simple);
            check.same(what + "lookback", cpp.isNull("lookback") ? Constants.NULL_NATURAL : cpp.get("lookback"),
                    swap::lookbackDays);
            check.same(what + "lockout", cpp.get("lockout"), swap::lockoutDays);
            check.same(what + "shift", cpp.get("shift"), swap::applyObservationShift);

            check.value(what + "fixed rate", cpp.get("fixed_rate"), swap::fixedRate);
            check.value(what + "npv", cpp.get("npv"), swap::NPV);
            check.value(what + "fair rate", cpp.get("fair_rate"), swap::fairRate);
            check.value(what + "fair spread", cpp.get("fair_spread"), swap::fairSpread);
            check.value(what + "fixed leg bps", cpp.get("fixed_leg_bps"), swap::fixedLegBPS);
            check.value(what + "fixed leg npv", cpp.get("fixed_leg_npv"), swap::fixedLegNPV);
            check.value(what + "overnight leg bps", cpp.get("overnight_leg_bps"), swap::overnightLegBPS);
            check.value(what + "overnight leg npv", cpp.get("overnight_leg_npv"), swap::overnightLegNPV);

            final Leg fixed = swap.fixedLeg();
            final JSONArray fixedCpp = cpp.getJSONArray("fixed_leg");
            check.same(what + "fixed leg size", fixedCpp.length(), fixed::size);
            for (int i = 0; i < fixed.size(); ++i) {
                final CashFlow flow = fixed.get(i);
                check.date(what + "fixed " + i + " date", fixedCpp.getJSONArray(i).get(0), flow::date);
                check.value(what + "fixed " + i + " amount", fixedCpp.getJSONArray(i).get(1), flow::amount);
            }
            final Leg overnight = swap.overnightLeg();
            final JSONArray overnightCpp = cpp.getJSONArray("overnight_leg");
            check.same(what + "overnight leg size", overnightCpp.length(), overnight::size);
            for (int i = 0; i < overnight.size(); ++i) {
                final OvernightIndexedCoupon coupon = (OvernightIndexedCoupon) overnight.get(i);
                final JSONArray e = overnightCpp.getJSONArray(i);
                check.date(what + "overnight " + i + " date", e.get(0), coupon::date);
                check.same(what + "overnight " + i + " fixings", e.get(1), () -> coupon.fixingDates().size());
                check.value(what + "overnight " + i + " rate", e.get(2), coupon::rate);
                check.value(what + "overnight " + i + " amount", e.get(3), coupon::amount);
            }
        }
        check.assertNoDifference();
    }
}
