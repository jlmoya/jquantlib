/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.swap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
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
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link DiscountingSwapEngine} against C++ for every choice of settlement date, npv date and settlement-date flows.
 * Reference: {@code migration-harness/cpp/probes/pricingengines/swap/discounting_swap_engine_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class DiscountingSwapEngineTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/swap/discounting_swap_engine");
    private static final int NONE = 9999;

    private final String name;
    private Date savedDate;

    public DiscountingSwapEngineTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Swap swap() {
        final Calendar calendar = new NullCalendar();
        final Date start = new Date(15, Month.March, 2025);
        final Date end = start.add(new Period(2, TimeUnit.Years));
        final Leg first = new FixedRateLeg(schedule(start, end, 6, calendar),
                new Thirty360(Thirty360.Convention.BondBasis)).withNotionals(1000.0).withCouponRates(0.05)
                .withExCouponPeriod(new Period(10, TimeUnit.Days), calendar, BusinessDayConvention.Unadjusted).Leg();
        final Leg second = new FixedRateLeg(schedule(start, end, 3, calendar), new Actual365Fixed())
                .withNotionals(1200.0).withCouponRates(0.03).Leg();
        second.add(new SimpleCashFlow(7.5, end));
        return new Swap(Arrays.asList(first, second), new boolean[] { true, false });
    }

    private static Schedule schedule(final Date start, final Date end, final int months, final Calendar calendar) {
        return new Schedule(start, end, new Period(months, TimeUnit.Months), calendar,
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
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
        new Settings().setEvaluationDate(new Date(in.getLong("evaluation")));
        final Date reference = new Date(in.getLong("reference"));
        final int include = in.getInt("include");
        final int settlement = in.getInt("settlement");
        final int npv = in.getInt("npv");
        final Swap swap = swap();
        swap.setPricingEngine(new DiscountingSwapEngine(
                new Handle<YieldTermStructure>(new FlatForward(reference, 0.04, new Actual365Fixed())),
                include < 0 ? null : Boolean.valueOf(include == 1),
                settlement == NONE ? new Date() : reference.add(settlement),
                npv == NONE ? new Date() : reference.add(npv)));
        if (cpp.has("error")) {
            assertThrows(cpp.getString("error"), LibraryException.class, swap::NPV);
            return;
        }
        check("npv", swap::NPV, cpp.get("npv"));
        check("error estimate", swap::errorEstimate, cpp.get("error_estimate"));
        assertEquals("valuation date", new Date(cpp.getLong("valuation_date")), swap.valuationDate());
        check("npv date discount", swap::npvDateDiscount, cpp.get("npv_date_discount"));
        final JSONArray legs = cpp.getJSONArray("legs");
        for (int i = 0; i < legs.length(); i++) {
            final int j = i;
            final JSONObject leg = legs.getJSONObject(i);
            check("npv of leg " + i, () -> swap.legNPV(j), leg.get("npv"));
            check("bps of leg " + i, () -> swap.legBPS(j), leg.get("bps"));
            check("start discount of leg " + i, () -> swap.startDiscounts(j), leg.get("start_discount"));
            check("end discount of leg " + i, () -> swap.endDiscounts(j), leg.get("end_discount"));
        }
    }
}
