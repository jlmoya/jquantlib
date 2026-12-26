/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The floating leg that {@link MakeVanillaSwap} and {@link MakeCapFloor} build on an overnight index: Ibor coupons, as
 * for every other index. Reference: {@code cpp/probes/instruments/make_swap_overnight_index_probe.cpp}.
 */
public class MakeSwapOvernightIndexTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/make_swap_overnight_index");

    private final Date today = new Date(16, Month.September, 2015);
    private Handle<YieldTermStructure> curve;
    private Sofr sofr;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today.clone());
        curve = new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { today.clone(), today.add(new Period(2, TimeUnit.Years)),
                        today.add(new Period(10, TimeUnit.Years)) },
                new double[] { 0.02, 0.035, 0.03 }, new Actual365Fixed()));
        sofr = new Sofr(curve);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] numbers(final Leg leg, final Function<FloatingRateCoupon, Double> of) {
        return leg.stream().mapToDouble(cf -> of.apply((FloatingRateCoupon) cf)).toArray();
    }

    private static List<Date> dates(final Leg leg, final Function<FloatingRateCoupon, Date> of) {
        final List<Date> dates = new ArrayList<>();
        for (final CashFlow cf : leg) {
            dates.add(of.apply((FloatingRateCoupon) cf));
        }
        return dates;
    }

    private static void compareLeg(final ReferenceCheck check, final String name, final JSONObject cpp,
            final Leg leg) {
        check.same(name + ", kinds", cpp.getJSONArray("kinds").toString(), () -> {
            final JSONArray kinds = new JSONArray();
            leg.forEach(cf -> kinds.put(cf.getClass().getSimpleName()));
            return kinds.toString();
        });
        check.dates(name + ", starts", cpp.get("starts"), () -> dates(leg, FloatingRateCoupon::accrualStartDate));
        check.dates(name + ", ends", cpp.get("ends"), () -> dates(leg, FloatingRateCoupon::accrualEndDate));
        check.dates(name + ", payments", cpp.get("payments"), () -> dates(leg, FloatingRateCoupon::date));
        check.dates(name + ", fixings", cpp.get("fixings"), () -> dates(leg, FloatingRateCoupon::fixingDate));
        check.values(name + ", rates", cpp.get("rates"), () -> numbers(leg, FloatingRateCoupon::rate));
        check.values(name + ", amounts", cpp.get("amounts"), () -> numbers(leg, FloatingRateCoupon::amount));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    @Test
    public void swap() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String tenor : new String[] { "index", "3M" }) {
            final MakeVanillaSwap make = new MakeVanillaSwap(months("3M".equals(tenor) ? 12 : 3), sofr, 0.03)
                    .withNominal(1.0e6).withFloatingLegSpread(0.001);
            if ("3M".equals(tenor)) {
                make.withFloatingLegTenor(months(3));
            }
            final VanillaSwap swap = make.value();
            final JSONObject cpp = expected("swap/" + tenor);
            compareLeg(check, tenor, cpp.getJSONObject("leg"), swap.floatingLeg());
            check.value(tenor + ", NPV", cpp.get("npv"), swap::NPV);
            check.value(tenor + ", fair rate", cpp.get("fair_rate"), swap::fairRate);
        }
        check.assertNoDifference();
    }

    @Test
    public void cap() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String tenor : new String[] { "index", "3M" }) {
            final MakeCapFloor make = new MakeCapFloor(CapFloor.Type.Cap, months("3M".equals(tenor) ? 12 : 3), sofr,
                    0.021).withNominal(1.0e6)
                            .withPricingEngine(new BachelierCapFloorEngine(curve, 0.01, new Actual365Fixed()));
            if ("3M".equals(tenor)) {
                make.withTenor(months(3));
            }
            final CapFloor cap = make.value();
            final JSONObject cpp = expected("cap/" + tenor);
            compareLeg(check, tenor, cpp.getJSONObject("leg"), cap.floatingLeg());
            check.value(tenor + ", NPV", cpp.get("npv"), cap::NPV);
        }
        check.assertNoDifference();
    }
}
