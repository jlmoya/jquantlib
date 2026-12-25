/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.DoubleSupplier;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.instruments.Bond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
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
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The yield functions of {@link CashFlows} and {@link BondFunctions}, and the curve based ones next to them, before, on
 * and after ex-coupon dates and payment dates: a flow that trades ex-coupon counts as time but not as money. Reference:
 * {@code migration-harness/cpp/probes/cashflows/cash_flows_yield_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CashFlowsYieldTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/cash_flows_yield");

    private static final Date START = new Date(15, Month.March, 2024);
    private static final Date END = new Date(15, Month.March, 2028);

    private final String name;
    private Date savedDate;

    public CashFlowsYieldTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<Object[]> cases() {
        final List<Object[]> cases = new ArrayList<>();
        for (final String name : REFERENCE.caseNames()) {
            cases.add(new Object[] {name});
        }
        return cases;
    }

    @Before
    public void saveSettings() {
        savedDate = new Settings().evaluationDate();
    }

    @After
    public void restoreSettings() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Leg coupons(final boolean exCoupon) {
        final Schedule schedule = new Schedule(START, END, new Period(6, TimeUnit.Months), new Target(),
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward,
                false);
        final FixedRateLeg leg = new FixedRateLeg(schedule, new Actual365Fixed()).withNotionals(100.0)
                .withCouponRates(0.04)
                .withPaymentAdjustment(BusinessDayConvention.Following);
        if (exCoupon) {
            leg.withExCouponPeriod(new Period(7, TimeUnit.Days), new NullCalendar(),
                    BusinessDayConvention.Unadjusted, false);
        }
        return leg.Leg();
    }

    private static Leg leg(final String name) {
        if (name.equals("empty")) {
            return new Leg();
        }
        if (name.equals("amounts")) {
            final Leg leg = new Leg();
            leg.add(new SimpleCashFlow(-20.0, new Date(1, Month.September, 2025)));
            leg.add(new SimpleCashFlow(60.0, new Date(16, Month.March, 2026)));
            leg.add(new SimpleCashFlow(80.0, END));
            return leg;
        }
        final Leg leg = coupons(name.equals("ex-coupon"));
        leg.add(new Redemption(100.0, END));
        return leg;
    }

    private static InterestRate rate(final String name) {
        return switch (name) {
            case "30/360 semiannual" -> new InterestRate(0.05, new Thirty360(Thirty360.Convention.BondBasis),
                    Compounding.Compounded, Frequency.Semiannual);
            case "30/360 US annual negative" -> new InterestRate(-0.01, new Thirty360(Thirty360.Convention.USA),
                    Compounding.Compounded, Frequency.Annual);
            case "act/act ISMA semiannual" -> new InterestRate(0.045,
                    new ActualActual(ActualActual.Convention.ISMA), Compounding.Compounded, Frequency.Semiannual);
            case "act/365 continuous" -> new InterestRate(0.03, new Actual365Fixed(), Compounding.Continuous,
                    Frequency.Annual);
            case "act/360 simple" -> new InterestRate(0.04, new Actual360(), Compounding.Simple, Frequency.Annual);
            case "act/365 simple then quarterly" -> new InterestRate(0.06, new Actual365Fixed(),
                    Compounding.SimpleThenCompounded, Frequency.Quarterly);
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static Map<String, DoubleSupplier> cashFlows(final Leg l, final InterestRate y, final Boolean include,
            final Date s, final Date n) {
        final DoubleUnaryOperator yield = factor -> CashFlows.yield(l, factor * CashFlows.npv(l, y, include, s, n),
                y.dayCounter(), y.compounding(), y.frequency(), include, s, n);
        final Map<String, DoubleSupplier> f = new TreeMap<>();
        f.put("npv", () -> CashFlows.npv(l, y, include, s, n));
        f.put("bps", () -> CashFlows.bps(l, y, include, s, n));
        f.put("simple duration", () -> CashFlows.duration(l, y, Duration.Simple, include, s, n));
        f.put("modified duration", () -> CashFlows.duration(l, y, Duration.Modified, include, s, n));
        f.put("macaulay duration", () -> CashFlows.duration(l, y, Duration.Macaulay, include, s, n));
        f.put("convexity", () -> CashFlows.convexity(l, y, include, s, n));
        f.put("basis point value", () -> CashFlows.basisPointValue(l, y, include, s, n));
        f.put("yield value of a basis point", () -> CashFlows.yieldValueBasisPoint(l, y, include, s, n));
        f.put("yield", () -> yield.applyAsDouble(1.01));
        f.put("yield for a price of the wrong sign", () -> yield.applyAsDouble(-1.01));
        return f;
    }

    /** The functions without the choice of flows and of the npv date. */
    private static Map<String, DoubleSupplier> instanceFunctions(final Leg l, final InterestRate y, final Date s) {
        final CashFlows c = CashFlows.getInstance();
        final DoubleUnaryOperator yield = factor -> c.irr(l, factor * c.npv(l, y, s), y.dayCounter(), y.compounding(),
                y.frequency(), s, 1.0e-10, 100, 0.05);
        final Map<String, DoubleSupplier> f = new TreeMap<>();
        f.put("npv", () -> c.npv(l, y, s));
        f.put("bps", () -> c.bps(l, y, s));
        f.put("simple duration", () -> c.duration(l, y, Duration.Simple, s));
        f.put("modified duration", () -> c.duration(l, y, Duration.Modified, s));
        f.put("macaulay duration", () -> c.duration(l, y, Duration.Macaulay, s));
        f.put("convexity", () -> c.convexity(l, y, s));
        f.put("yield value of a basis point", () -> c.yieldValueBasisPoint(l, y, s));
        f.put("yield", () -> yield.applyAsDouble(1.01));
        f.put("yield for a price of the wrong sign", () -> yield.applyAsDouble(-1.01));
        return f;
    }

    private static Map<String, DoubleSupplier> bondFunctions(final Bond b, final InterestRate y, final Date s) {
        final Map<String, DoubleSupplier> f = new TreeMap<>();
        f.put("clean price", () -> BondFunctions.cleanPrice(b, y, s));
        f.put("dirty price", () -> BondFunctions.dirtyPrice(b, y, s));
        f.put("bps", () -> BondFunctions.bps(b, y, s));
        f.put("simple duration", () -> BondFunctions.duration(b, y, Duration.Simple, s));
        f.put("modified duration", () -> BondFunctions.duration(b, y, Duration.Modified, s));
        f.put("macaulay duration", () -> BondFunctions.duration(b, y, Duration.Macaulay, s));
        f.put("convexity", () -> BondFunctions.convexity(b, y, s));
        f.put("basis point value", () -> BondFunctions.basisPointValue(b, y, s));
        f.put("yield value of a basis point", () -> BondFunctions.yieldValueBasisPoint(b, y, s));
        f.put("yield", () -> BondFunctions.yield(b,
                new BondFunctions.Price(97.0, BondFunctions.Price.Type.Clean), y.dayCounter(), y.compounding(),
                y.frequency(), s));
        f.put("yield for a price of the wrong sign", () -> BondFunctions.yield(b,
                new BondFunctions.Price(-97.0, BondFunctions.Price.Type.Dirty), y.dayCounter(), y.compounding(),
                y.frequency(), s));
        return f;
    }

    private static Handle<YieldTermStructure> curve(final Date s) {
        return new Handle<YieldTermStructure>(new FlatForward(s, 0.03, new Actual365Fixed()));
    }

    private static Map<String, DoubleSupplier> curveFunctions(final Leg l, final Date s, final Date n) {
        final CashFlows c = CashFlows.getInstance();
        final Map<String, DoubleSupplier> f = new TreeMap<>();
        f.put("npv", () -> c.npv(l, curve(s), s, n));
        f.put("bps", () -> c.bps(l, curve(s), s, n));
        f.put("atm rate", () -> c.atmRate(l, curve(s), s, n, 0, 0.0));
        return f;
    }

    private static Map<String, DoubleSupplier> engine(final Bond b, final Date s) {
        b.setPricingEngine(new DiscountingBondEngine(curve(s)));
        final Map<String, DoubleSupplier> f = new TreeMap<>();
        f.put("npv", b::NPV);
        f.put("settlement value", b::settlementValue);
        return f;
    }

    private static String value(final DoubleSupplier f) {
        final double x;
        try {
            x = f.getAsDouble();
        } catch (final LibraryException e) {
            return "error";
        } catch (final ArithmeticException e) {
            // what the solvers throw
            return e.getMessage().startsWith("unable to bracket root") ? "no root" : e.getMessage();
        }
        return Double.isNaN(x) ? "nan" : Double.isInfinite(x) ? (x > 0.0 ? "inf" : "-inf") : Double.toString(x);
    }

    private static void compare(final String group, final Map<String, DoubleSupplier> functions, final JSONObject cpp,
            final List<String> differences) {
        for (final Map.Entry<String, DoubleSupplier> f : functions.entrySet()) {
            final Object expected = cpp.get(f.getKey());
            final String actual = value(f.getValue());
            final boolean equal;
            if (expected instanceof String || !Character.isDigit(actual.charAt(actual.length() - 1))) {
                equal = actual.equals(expected.toString());
            } else {
                equal = Tolerance.tight(Double.parseDouble(actual), ((Number) expected).doubleValue());
            }
            if (!equal) {
                differences.add(group + " " + f.getKey() + ": " + actual + ", C++ " + expected);
            }
        }
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(new Date(in.getLong("evaluation")));
        final String legName = in.getString("leg");
        final Leg leg = leg(legName);
        final InterestRate rate = rate(in.getString("rate"));
        final int include = in.getInt("include");
        final Date settlement = in.getLong("settlement") == 0L ? new Date() : new Date(in.getLong("settlement"));
        final Date npvDate = in.getLong("npv") == 0L ? new Date() : new Date(in.getLong("npv"));

        final List<String> differences = new ArrayList<>();
        final JSONObject yields = cpp.getJSONObject("cash flows");
        compare("cash flows", cashFlows(leg, rate, include < 0 ? null : Boolean.valueOf(include == 1), settlement,
                npvDate), yields, differences);
        if (include < 0 && npvDate.isNull()) {
            compare("instance", instanceFunctions(leg, rate, settlement), yields, differences);
        }
        if (cpp.has("curve")) {
            compare("curve", curveFunctions(leg, settlement, npvDate.isNull() ? settlement : npvDate),
                    cpp.getJSONObject("curve"), differences);
        }
        if (cpp.has("bond")) {
            final Bond bond = new Bond(2, new Target(), START, coupons(legName.equals("ex-coupon")));
            compare("bond", bondFunctions(bond, rate, settlement), cpp.getJSONObject("bond"), differences);
            compare("bond engine", engine(bond, settlement), cpp.getJSONObject("bond engine"), differences);
        }
        assertEquals(List.of(), differences);
    }
}
