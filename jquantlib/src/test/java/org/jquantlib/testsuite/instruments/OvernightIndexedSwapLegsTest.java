/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.ibor.Sofr;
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
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Both legs of {@link OvernightIndexedSwap} against C++ for every constructor, payment lag, payment calendar and payment
 * convention. Reference: {@code migration-harness/cpp/probes/instruments/overnight_indexed_swap_legs_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class OvernightIndexedSwapLegsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/overnight_indexed_swap_legs");
    private static final Date TODAY = new Date(5, Month.February, 2025);
    private static final double RATE = 0.0325;
    private static final double SPREAD = 0.0010;
    private static final double[] STEPS = { 100.0, 80.0, 60.0, 40.0 };
    private static final DayCounter DC = new Actual360();

    private final String name;
    private Date savedDate;

    public OvernightIndexedSwapLegsTest(final String name) {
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
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> curve(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Schedule schedule(final Date start, final Period tenor, final Calendar calendar,
            final BusinessDayConvention convention) {
        return new Schedule(start, start.add(new Period(2, TimeUnit.Years)), tenor, calendar, convention, convention,
                DateGeneration.Rule.Backward, false);
    }

    private static Calendar calendar(final String name) {
        return switch (name) {
            case "" -> new Calendar();
            case "TARGET" -> new Target();
            case "UK settlement" -> new UnitedKingdom();
            default -> throw new AssertionError("unexpected calendar " + name);
        };
    }

    private static OvernightIndexedSwap build(final JSONObject in) {
        final Sofr index = new Sofr(curve(0.035));
        final String constructor = in.getString("constructor");
        final Date start;
        final BusinessDayConvention convention;
        final int lag;
        final BusinessDayConvention adjustment;
        final Calendar calendar;
        boolean telescopic = false;
        RateAveraging.Type averaging = RateAveraging.Type.Compound;
        int lookback = Constants.NULL_NATURAL;
        int lockout = 0;
        boolean shift = false;
        if (in.has("rates")) {
            start = new Date(18, Month.April, 2025);
            convention = BusinessDayConvention.Unadjusted;
            lag = 3;
            adjustment = BusinessDayConvention.Preceding;
            calendar = new Target();
            switch (in.getString("rates")) {
                case "lookback" -> {
                    lookback = 2;
                    lockout = 1;
                    shift = true;
                }
                case "simple" -> averaging = RateAveraging.Type.Simple;
                default -> telescopic = true;
            }
        } else {
            start = new Date(in.getLong("start"));
            convention = BusinessDayConvention.valueOf(in.getString("convention"));
            lag = in.getInt("lag");
            adjustment = BusinessDayConvention.valueOf(in.getString("adjustment"));
            calendar = calendar(in.getString("calendar"));
        }
        final VanillaSwap.Type type = in.has("rates") || constructor.startsWith("nominal,")
                || constructor.equals("nominal") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
        final Schedule fixed = schedule(start, new Period(1, TimeUnit.Years),
                new UnitedStates(UnitedStates.Market.SOFR), convention);
        final Schedule overnight = schedule(start, new Period(6, TimeUnit.Months), new UnitedKingdom(),
                convention == BusinessDayConvention.ModifiedFollowing ? BusinessDayConvention.Following : convention);
        return switch (constructor) {
            case "nominal" -> new OvernightIndexedSwap(type, 100.0, overnight, RATE, DC, index, SPREAD, lag,
                    adjustment, calendar, telescopic, averaging, lookback, lockout, shift);
            case "nominals" -> new OvernightIndexedSwap(type, STEPS, overnight, RATE, DC, index, SPREAD, lag,
                    adjustment, calendar, telescopic, averaging, lookback, lockout, shift);
            case "nominal, two schedules" -> new OvernightIndexedSwap(type, 100.0, fixed, RATE, DC, overnight, index,
                    SPREAD, lag, adjustment, calendar, telescopic, averaging, lookback, lockout, shift);
            default -> new OvernightIndexedSwap(type, new double[] { 100.0, 60.0 }, fixed, RATE, DC, STEPS,
                    overnight, index, SPREAD, lag, adjustment, calendar, telescopic, averaging, lookback, lockout,
                    shift);
        };
    }

    private static void checkLeg(final String what, final Leg leg, final JSONArray cpp) {
        assertEquals(what + " leg size", cpp.length(), leg.size());
        for (int i = 0; i < leg.size(); i++) {
            final JSONObject flow = cpp.getJSONObject(i);
            assertEquals(what + " payment date " + i, new Date(flow.getLong("date")), leg.get(i).date());
            check(what + " amount " + i, leg.get(i).amount(), flow.getDouble("amount"));
        }
    }

    private static void check(final String what, final double java, final double cpp) {
        assertTrue(what + " " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (cpp.has("error")) {
            assertThrows(cpp.getString("error"), LibraryException.class, () -> build(in));
            return;
        }
        final OvernightIndexedSwap swap = build(in);
        swap.setPricingEngine(new DiscountingSwapEngine(curve(0.030)));
        checkLeg("fixed", swap.fixedLeg(), cpp.getJSONArray("fixed"));
        checkLeg("overnight", swap.overnightLeg(), cpp.getJSONArray("overnight"));
        assertEquals(BusinessDayConvention.valueOf(cpp.getString("payment_convention")), swap.paymentConvention());
        assertEquals(cpp.getInt("payment_lag"), swap.paymentLag());
        assertEquals(cpp.getString("payment_calendar"),
                swap.paymentCalendar().empty() ? "" : swap.paymentCalendar().name());
        check("npv", swap.NPV(), cpp.getDouble("npv"));
        check("fixed npv", swap.fixedLegNPV(), cpp.getDouble("fixed_npv"));
        check("overnight npv", swap.overnightLegNPV(), cpp.getDouble("overnight_npv"));
        check("fixed bps", swap.fixedLegBPS(), cpp.getDouble("fixed_bps"));
        check("overnight bps", swap.overnightLegBPS(), cpp.getDouble("overnight_bps"));
        check("fair rate", swap.fairRate(), cpp.getDouble("fair_rate"));
        check("fair spread", swap.fairSpread(), cpp.getDouble("fair_spread"));
    }
}
