/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.AverageBMACoupon;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CappedFlooredCmsCoupon;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.NumericHaganPricer;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Arguments that a caller leaves out have the values of C++'s default arguments. The keys of the reference end with the
 * number of arguments given. Reference: {@code cpp/probes/cashflows/cash_flow_default_arguments_probe.cpp}.
 */
public class CashFlowDefaultArgumentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/cash_flow_default_arguments");

    private static final Compounding COMP = Compounding.Compounded;
    private static final Frequency FREQ = Frequency.Semiannual;
    private static final double PRICE = 101.0;

    private final Date today = new Date(15, Month.September, 2025);
    private final Date later = today.add(40);
    private final Date npvDate = today.add(60);
    private final Date pay = new Date(20, Month.March, 2026);
    private final Date start = new Date(16, Month.September, 2025);
    private final Date end = new Date(16, Month.March, 2026);
    private final Date refStart = new Date(1, Month.September, 2025);
    private final Date refEnd = new Date(1, Month.April, 2026);
    private final DayCounter dc = new Thirty360(Thirty360.Convention.BondBasis);
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private YieldTermStructure flat;
    private IborIndex euribor;
    private SwapIndex swapIndex;
    private Estr estr;
    private JSONObject cpp;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
        flat = new FlatForward(today, 0.03, new Actual365Fixed());
        final Handle<YieldTermStructure> curve = new Handle<>(flat);
        euribor = new Euribor6M(curve);
        swapIndex = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
        estr = new Estr(curve);
    }

    @After
    public void restoreSettings() {
        new Settings().setEvaluationDate(savedDate);
    }

    private void load(final String name) {
        cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private void value(final String name, final double calculated) {
        check.value(name, cpp.get(name), () -> calculated);
    }

    private void values(final String name, final double... calculated) {
        check.values(name, cpp.get(name), () -> calculated);
    }

    private void date(final String name, final Date calculated) {
        check.date(name, cpp.get(name), () -> calculated);
    }

    /** Numbers, dates, strings and booleans, one after the other. */
    private void state(final String name, final List<Object> calculated) {
        final JSONArray expected = cpp.getJSONArray(name);
        check.same(name + ", size", expected.length(), calculated::size);
        for (int i = 0; i < expected.length(); ++i) {
            final Object c = calculated.get(i);
            final String what = name + "[" + i + "]";
            if (c instanceof final Date d) {
                check.date(what, expected.get(i), () -> d);
            } else if (expected.isNull(i)) {
                check.same(what, true, () -> c.equals(Constants.NULL_REAL));
            } else if (c instanceof final Double x) {
                check.value(what, expected.get(i), () -> x);
            } else {
                check.same(what, expected.get(i), () -> c);
            }
        }
    }

    private static Leg fixedLeg() {
        final Date last = new Date(15, Month.March, 2028);
        final Leg leg = new FixedRateLeg(new Schedule(new Date(15, Month.March, 2024), last,
                new Period(6, TimeUnit.Months), new Target(), BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false)).withNotionals(100.0)
                        .withCouponRates(0.04, new Actual365Fixed()).Leg();
        leg.add(new Redemption(100.0, last));
        return leg;
    }

    @Test
    public void flowsAtTheEvaluationDate() {
        load("CashFlows, dates");
        final Leg leg = fixedLeg();
        check.same("isExpired", cpp.get("isExpired/1"), () -> CashFlows.isExpired(leg));
        check.same("previousCashFlow/1", cpp.get("previousCashFlow/1"), () -> CashFlows.previousCashFlow(leg));
        check.same("previousCashFlow/2", cpp.get("previousCashFlow/2"), () -> CashFlows.previousCashFlow(leg, false));
        check.same("nextCashFlow/1", cpp.get("nextCashFlow/1"), () -> CashFlows.nextCashFlow(leg));
        check.same("nextCashFlow/2", cpp.get("nextCashFlow/2"), () -> CashFlows.nextCashFlow(leg, true));
        date("previousCashFlowDate/1", CashFlows.previousCashFlowDate(leg));
        date("nextCashFlowDate/1", CashFlows.nextCashFlowDate(leg));
        value("previousCashFlowAmount/1", CashFlows.previousCashFlowAmount(leg));
        value("nextCashFlowAmount/1", CashFlows.nextCashFlowAmount(leg));
        value("previousCouponRate/1", CashFlows.previousCouponRate(leg));
        value("nextCouponRate/1", CashFlows.nextCouponRate(leg));
        value("nominal/1", CashFlows.nominal(leg));
        date("accrualStartDate/1", CashFlows.accrualStartDate(leg));
        date("accrualEndDate/1", CashFlows.accrualEndDate(leg));
        date("referencePeriodStart/1", CashFlows.referencePeriodStart(leg));
        date("referencePeriodEnd/1", CashFlows.referencePeriodEnd(leg));
        value("accrualPeriod/1", CashFlows.accrualPeriod(leg));
        value("accrualDays/1", CashFlows.accrualDays(leg));
        value("accruedPeriod/1", CashFlows.accruedPeriod(leg));
        value("accruedDays/1", CashFlows.accruedDays(leg));
        value("accruedAmount/1", CashFlows.accruedAmount(leg));
        check.assertNoDifference();
    }

    @Test
    public void functionsOfACurve() {
        load("CashFlows, curve");
        final Leg leg = fixedLeg();
        value("npv/3", CashFlows.npv(leg, flat, true));
        value("bps/3", CashFlows.bps(leg, flat, true));
        value("npv/4", CashFlows.npv(leg, flat, true, later));
        value("bps/4", CashFlows.bps(leg, flat, true, later));
        values("npvbps/2", CashFlows.npvbps(leg, flat));
        values("npvbps/3", CashFlows.npvbps(leg, flat, true));
        values("npvbps/4", CashFlows.npvbps(leg, flat, true, later));
        value("atmRate/4", CashFlows.atmRate(leg, flat, true, later));
        value("atmRate/5", CashFlows.atmRate(leg, flat, true, later, npvDate));
        value("npv, spread/5", CashFlows.npv(leg, flat, 0.01, COMP, FREQ));
        value("npv, spread/6", CashFlows.npv(leg, flat, 0.01, COMP, FREQ, true));
        value("npv, spread/7", CashFlows.npv(leg, flat, 0.01, COMP, FREQ, true, later));
        value("zSpread/5", CashFlows.zSpread(leg, PRICE, flat, COMP, FREQ));
        value("zSpread/6", CashFlows.zSpread(leg, PRICE, flat, COMP, FREQ, true));
        value("zSpread/7", CashFlows.zSpread(leg, PRICE, flat, COMP, FREQ, true, later));
        value("zSpread/9", CashFlows.zSpread(leg, PRICE, flat, COMP, FREQ, true, later, npvDate, 1.0e-4));
        value("zSpread/10", CashFlows.zSpread(leg, PRICE, flat, COMP, FREQ, true, later, npvDate, 1.0e-4, 50));
        check.assertNoDifference();
    }

    @Test
    public void functionsOfAYield() {
        load("CashFlows, yield");
        final Leg leg = fixedLeg();
        final InterestRate y = new InterestRate(0.05, dc, COMP, FREQ);
        final double r = 0.05;
        value("npv/2", CashFlows.npv(leg, y));
        value("npv/3", CashFlows.npv(leg, y, true));
        value("npv/4", CashFlows.npv(leg, y, true, later));
        value("npv/5", CashFlows.npv(leg, r, dc, COMP, FREQ));
        value("npv/6", CashFlows.npv(leg, r, dc, COMP, FREQ, true));
        value("npv/7", CashFlows.npv(leg, r, dc, COMP, FREQ, true, later));
        value("bps/2", CashFlows.bps(leg, y));
        value("bps/3", CashFlows.bps(leg, y, true));
        value("bps/4", CashFlows.bps(leg, y, true, later));
        value("bps/5", CashFlows.bps(leg, r, dc, COMP, FREQ));
        value("bps/6", CashFlows.bps(leg, r, dc, COMP, FREQ, true));
        value("bps/7", CashFlows.bps(leg, r, dc, COMP, FREQ, true, later));
        value("convexity/2", CashFlows.convexity(leg, y));
        value("convexity/3", CashFlows.convexity(leg, y, true));
        value("convexity/4", CashFlows.convexity(leg, y, true, later));
        value("convexity/5", CashFlows.convexity(leg, r, dc, COMP, FREQ));
        value("convexity/6", CashFlows.convexity(leg, r, dc, COMP, FREQ, true));
        value("convexity/7", CashFlows.convexity(leg, r, dc, COMP, FREQ, true, later));
        value("basisPointValue/2", CashFlows.basisPointValue(leg, y));
        value("basisPointValue/3", CashFlows.basisPointValue(leg, y, true));
        value("basisPointValue/4", CashFlows.basisPointValue(leg, y, true, later));
        value("basisPointValue/5", CashFlows.basisPointValue(leg, r, dc, COMP, FREQ));
        value("basisPointValue/6", CashFlows.basisPointValue(leg, r, dc, COMP, FREQ, true));
        value("basisPointValue/7", CashFlows.basisPointValue(leg, r, dc, COMP, FREQ, true, later));
        value("yieldValueBasisPoint/2", CashFlows.yieldValueBasisPoint(leg, y));
        value("yieldValueBasisPoint/3", CashFlows.yieldValueBasisPoint(leg, y, true));
        value("yieldValueBasisPoint/4", CashFlows.yieldValueBasisPoint(leg, y, true, later));
        value("yieldValueBasisPoint/5", CashFlows.yieldValueBasisPoint(leg, r, dc, COMP, FREQ));
        value("yieldValueBasisPoint/6", CashFlows.yieldValueBasisPoint(leg, r, dc, COMP, FREQ, true));
        value("yieldValueBasisPoint/7", CashFlows.yieldValueBasisPoint(leg, r, dc, COMP, FREQ, true, later));
        value("duration/3", CashFlows.duration(leg, y, Duration.Simple));
        value("duration/4", CashFlows.duration(leg, y, Duration.Simple, true));
        value("duration/5", CashFlows.duration(leg, y, Duration.Simple, true, later));
        value("duration/6", CashFlows.duration(leg, r, dc, COMP, FREQ, Duration.Macaulay));
        value("duration/7", CashFlows.duration(leg, r, dc, COMP, FREQ, Duration.Macaulay, true));
        value("duration/8", CashFlows.duration(leg, r, dc, COMP, FREQ, Duration.Macaulay, true, later));
        value("yield/5", CashFlows.yield(leg, PRICE, dc, COMP, FREQ));
        value("yield/6", CashFlows.yield(leg, PRICE, dc, COMP, FREQ, true));
        value("yield/7", CashFlows.yield(leg, PRICE, dc, COMP, FREQ, true, later));
        value("yield/9", CashFlows.yield(leg, PRICE, dc, COMP, FREQ, true, later, npvDate, 1.0e-4));
        value("yield/10", CashFlows.yield(leg, PRICE, dc, COMP, FREQ, true, later, npvDate, 1.0e-4, 50));
        check.assertNoDifference();
    }

    private static List<Object> floating(final FloatingRateCoupon c, final Object... more) {
        final List<Object> state = new ArrayList<>(List.of(c.gearing(), c.spread(), c.fixingDays(),
                c.referencePeriodStart(), c.referencePeriodEnd(), c.dayCounter().name(), c.isInArrears(),
                c.exCouponDate()));
        state.addAll(List.of(more));
        return state;
    }

    private static List<Object> capped(final CappedFlooredCoupon c) {
        return floating(c, c.cap(), c.floor());
    }

    @Test
    public void floatingRateCoupons() {
        load("FloatingRateCoupon");
        state("6", floating(new FloatingRateCoupon(pay, 100.0, start, end, 3, euribor)));
        state("7", floating(new FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0)));
        state("8", floating(new FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01)));
        state("10", floating(
                new FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, refStart, refEnd)));
        state("11", floating(
                new FloatingRateCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, refStart, refEnd, dc)));

        load("AverageBMACoupon");
        final BMAIndex bma = new BMAIndex(new Handle<>(flat));
        state("6", floating(new AverageBMACoupon(pay, 100.0, start, end, bma, 2.0)));
        state("9", floating(new AverageBMACoupon(pay, 100.0, start, end, bma, 2.0, 0.01, refStart, refEnd)));

        load("capped coupons");
        final IborCoupon ibor = new IborCoupon(pay, 100.0, start, end, 3, euribor);
        state("CappedFlooredCoupon/2", capped(new CappedFlooredCoupon(ibor, 0.05)));
        state("CappedFlooredIborCoupon/9",
                capped(new CappedFlooredIborCoupon(pay, 100.0, start, end, 3, euribor, 2.0, 0.01, 0.05)));
        state("CappedFlooredCmsCoupon/9",
                capped(new CappedFlooredCmsCoupon(pay, 100.0, start, end, 3, swapIndex, 2.0, 0.01, 0.05)));

        load("MultipleResetsCoupon");
        final Schedule resets = new Schedule(List.of(start, new Date(16, Month.December, 2025), end), new Target());
        multipleResets("6", new MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0));
        multipleResets("7", new MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01));
        multipleResets("8", new MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01, 0.02));
        multipleResets("10",
                new MultipleResetsCoupon(pay, 100.0, resets, 3, euribor, 2.0, 0.01, 0.02, refStart, refEnd));
        check.assertNoDifference();
    }

    private void multipleResets(final String name, final MultipleResetsCoupon c) {
        state(name, floating(c, c.rateSpread()));
    }

    private static List<Object> yoy(final CappedFlooredYoYInflationCoupon c) {
        return List.of(c.gearing(), c.spread(), c.referencePeriodStart(), c.referencePeriodEnd(), c.cap(), c.floor());
    }

    private static List<Object> cpi(final CPICoupon c) {
        return List.of(c.baseCPI(), c.baseDate(), c.referencePeriodStart(), c.referencePeriodEnd(), c.exCouponDate());
    }

    @Test
    public void inflationCoupons() {
        load("inflation coupons");
        final UKRPI rpi = new UKRPI();
        final YoYInflationIndex yy = new YoYInflationIndex(rpi);
        final CPI.InterpolationType flatCPI = CPI.InterpolationType.Flat;
        final Period lag = new Period(3, TimeUnit.Months);
        final YoYInflationCoupon underlying =
                new YoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0);
        state("YoYInflationCoupon/10", List.of(underlying.gearing(), underlying.spread()));
        state("2", yoy(new CappedFlooredYoYInflationCoupon(underlying, 0.05)));
        state("9", yoy(new CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc)));
        state("10", yoy(new CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0)));
        state("11", yoy(
                new CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01)));
        state("12", yoy(new CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01,
                0.05)));
        state("13", yoy(new CappedFlooredYoYInflationCoupon(pay, 100.0, start, end, 0, yy, lag, flatCPI, dc, 2.0, 0.01,
                0.05, 0.02)));
        final Date base = new Date(1, Month.June, 2025);
        state("CPICoupon with base CPI/12", cpi(
                new CPICoupon(250.0, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd)));
        state("CPICoupon with base date/10",
                cpi(new CPICoupon(base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01)));
        state("CPICoupon with base date/12",
                cpi(new CPICoupon(base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd)));
        state("CPICoupon with both/11",
                cpi(new CPICoupon(250.0, base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01)));
        state("CPICoupon with both/13", cpi(
                new CPICoupon(250.0, base, pay, 100.0, start, end, rpi, lag, flatCPI, dc, 0.01, refStart, refEnd)));
        check.assertNoDifference();
    }

    private void overnight(final String name, final OvernightIndexedCoupon c) {
        state(name, floating(c, c.fixingDates().size(), c.averagingMethod() == RateAveraging.Type.Compound,
                c.lockoutDays(), c.applyObservationShift(), c.compoundSpreadDaily(), c.rateComputationStartDate(),
                c.rateComputationEndDate(), c.rate()));
    }

    private void capped(final String name, final CappedFlooredOvernightIndexedCoupon c) {
        state(name, List.of(c.cap(), c.floor(), c.nakedOption(), c.dailyCapFloor()));
    }

    @Test
    public void overnightCoupons() {
        load("overnight coupons");
        final RateAveraging.Type simple = RateAveraging.Type.Simple;
        final RateAveraging.Type compound = RateAveraging.Type.Compound;
        final Date from = new Date(16, Month.October, 2025);
        final Date to = new Date(16, Month.April, 2026);
        final Date paid = new Date(20, Month.April, 2026);
        overnight("6", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0));
        overnight("7", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01));
        overnight("9", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd));
        overnight("10", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc));
        overnight("11",
                new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, true));
        overnight("12", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, true,
                simple));
        overnight("13", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false,
                compound, 5));
        overnight("14", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false,
                compound, 5, 2));
        overnight("15", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false,
                compound, 5, 2, true));
        overnight("19", new OvernightIndexedCoupon(paid, 100.0, from, to, estr, 2.0, 0.01, refStart, refEnd, dc, false,
                compound, 5, 2, true, true, new Date(17, Month.October, 2025), new Date(14, Month.April, 2026),
                new Date(10, Month.March, 2026)));

        final OvernightIndexedCoupon u = new OvernightIndexedCoupon(pay, 100.0, start, end, estr);
        capped("capped/1", new CappedFlooredOvernightIndexedCoupon(u));
        capped("capped/2", new CappedFlooredOvernightIndexedCoupon(u, 0.05));
        capped("capped/4", new CappedFlooredOvernightIndexedCoupon(u, 0.05, 0.01, true));
        check.assertNoDifference();
    }

    private double cmsRate(final FloatingRateCouponPricer pricer) {
        final CmsCoupon c = new CmsCoupon(new Date(16, Month.September, 2030), 100.0,
                new Date(16, Month.September, 2029), new Date(16, Month.September, 2030), 2, swapIndex);
        c.setPricer(pricer);
        return c.rate();
    }

    private double overnightRate(final FloatingRateCouponPricer pricer) {
        final OvernightIndexedCoupon c = new OvernightIndexedCoupon(pay, 100.0, start, end, estr);
        c.setPricer(pricer);
        return c.rate();
    }

    @Test
    public void pricers() {
        load("pricers");
        final Handle<SwaptionVolatilityStructure> vol = new Handle<>(new ConstantSwaptionVolatility(0, new Target(),
                BusinessDayConvention.Following, 0.2, new Actual365Fixed()));
        final Handle<Quote> reversion = new Handle<>(new SimpleQuote(0.02));
        final GFunctionFactory.YieldCurveModel model = GFunctionFactory.YieldCurveModel.Standard;
        value("NumericHaganPricer/4", cmsRate(new NumericHaganPricer(vol, model, reversion, 0.005)));
        value("NumericHaganPricer/5", cmsRate(new NumericHaganPricer(vol, model, reversion, 0.005, 0.5)));
        value("NumericHaganPricer/6", cmsRate(new NumericHaganPricer(vol, model, reversion, 0.005, 0.5, 1.0e-4)));
        final Handle<YieldTermStructure> other = new Handle<>(new FlatForward(today, 0.02, new Actual365Fixed()));
        value("LinearTsrPricer/3", cmsRate(new LinearTsrPricer(vol, reversion, other)));
        value("LinearTsrPricer/4", cmsRate(
                new LinearTsrPricer(vol, reversion, other, new LinearTsrPricer.Settings().withRateBound(0.01, 0.10))));
        value("withRateBound/1", cmsRate(
                new LinearTsrPricer(vol, reversion, other, new LinearTsrPricer.Settings().withRateBound(0.01))));
        value("withVegaRatio/0", cmsRate(
                new LinearTsrPricer(vol, reversion, other, new LinearTsrPricer.Settings().withVegaRatio())));
        value("withPriceThreshold/0", cmsRate(
                new LinearTsrPricer(vol, reversion, other, new LinearTsrPricer.Settings().withPriceThreshold())));
        value("withBSStdDevs/0", cmsRate(
                new LinearTsrPricer(vol, reversion, other, new LinearTsrPricer.Settings().withBSStdDevs())));

        final Handle<OptionletVolatilityStructure> none = new Handle<>();
        value("ArithmeticAveraged/1", overnightRate(new ArithmeticAveragedOvernightIndexedCouponPricer(0.05)));
        value("ArithmeticAveraged/2", overnightRate(new ArithmeticAveragedOvernightIndexedCouponPricer(0.05, 0.01)));
        value("ArithmeticAveraged/4",
                overnightRate(new ArithmeticAveragedOvernightIndexedCouponPricer(0.05, 0.01, true, none)));
        value("Compounding/1", overnightRate(new CompoundingOvernightIndexedCouponPricer(none)));
        check.assertNoDifference();
    }

    private static double[] amounts(final Leg leg) {
        return leg.stream().mapToDouble(CashFlow::amount).toArray();
    }

    private static Schedule schedule(final Date from, final int months) {
        return new Schedule(from, new Date(16, Month.October, 2027), new Period(months, TimeUnit.Months), new Target(),
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
    }

    @Test
    public void legs() {
        load("legs");
        final Schedule stub = new Schedule(new Date(16, Month.March, 2025), new Date(16, Month.September, 2027),
                new Period(1, TimeUnit.Years), new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
        values("FixedRateLeg::withCouponRates/3", amounts(new FixedRateLeg(stub).withNotionals(100.0)
                .withCouponRates(0.05, new Actual360(), COMP).Leg()));
        values("FixedRateLeg::withCouponRates, several/3", amounts(new FixedRateLeg(stub).withNotionals(100.0)
                .withCouponRates(new double[] {0.05, 0.06}, new Actual360(), COMP).Leg()));

        final Date from = new Date(16, Month.October, 2025);
        final Schedule years = schedule(from, 12);
        values("IborLeg::withIndexedCoupons/0",
                amounts(new IborLeg(years, euribor).withNotionals(100.0).withIndexedCoupons().Leg()));
        values("IborLeg::withAtParCoupons/0",
                amounts(new IborLeg(years, euribor).withNotionals(100.0).withAtParCoupons().Leg()));

        final Schedule half = schedule(from, 6);
        final OvernightIndexedCoupon shifted = (OvernightIndexedCoupon) new OvernightLeg(half, estr)
                .withNotionals(100.0).withLookbackDays(5).withObservationShift().leg().get(0);
        state("OvernightLeg::withObservationShift/0",
                List.of(shifted.applyObservationShift(), shifted.compoundSpreadDaily()));
        final OvernightIndexedCoupon compounded = (OvernightIndexedCoupon) new OvernightLeg(half, estr)
                .withNotionals(100.0).compoundingSpreadDaily().leg().get(0);
        state("OvernightLeg::compoundingSpreadDaily/0",
                List.of(compounded.applyObservationShift(), compounded.compoundSpreadDaily()));
        final CappedFlooredOvernightIndexedCoupon daily = (CappedFlooredOvernightIndexedCoupon) new OvernightLeg(half,
                estr).withNotionals(100.0).withCaps(0.05).withDailyCapFloor().leg().get(0);
        check.same("OvernightLeg::withDailyCapFloor/0", cpp.get("OvernightLeg::withDailyCapFloor/0"),
                daily::dailyCapFloor);
        check.assertNoDifference();
    }
}
