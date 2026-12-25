/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.instruments.Bond.Price;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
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
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Bonds, their legs and the discounting engine against C++ around the dates that matter: evaluation, settlement,
 * redemption and ex-coupon date. Reference: {@code migration-harness/cpp/probes/instruments/bond_settlement_probe.cpp}.
 */
public class BondSettlementReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/bond_settlement");
    private static final DayCounter DC = new Actual365Fixed();

    private final Date evaluationDate = new Settings().evaluationDate().clone();
    private final List<String> failures = new ArrayList<>();
    private final Set<String> compared = new HashSet<>();
    private JSONObject expected;

    @After
    public void restoreSettings() {
        new Settings().setIncludeReferenceDateEvents(false).setIncludeTodaysCashFlows(null)
                .setEvaluationDate(evaluationDate);
    }

    /** Compares one value, or expects the port to fail where C++ fails. */
    private void check(final String key, final DoubleSupplier f) {
        compared.add(key);
        final Object cpp = expected.get(key);
        Object java;
        try {
            java = f.getAsDouble();
        } catch (final LibraryException e) {
            java = "error";
        }
        final boolean same = cpp instanceof String || java instanceof String
                ? cpp.equals(java)
                : Tolerance.tight((Double) java, ((Number) cpp).doubleValue());
        if (!same) {
            failures.add(key + ": " + java + ", C++ " + cpp);
        }
    }

    private void checkDate(final String key, final Supplier<Date> f) {
        check(key, () -> f.get().serialNumber());
    }

    /** Every value of the reference has been compared, and all of them are the same. */
    private void finish(final String name) {
        assertEquals(name + ": keys compared", expected.keySet(), compared);
        assertTrue(name + ": " + failures.size() + " of " + compared.size() + " differ, " + failures,
                failures.isEmpty());
        compared.clear();
    }

    private static Schedule schedule(final Date from, final Date to, final Period tenor,
            final BusinessDayConvention convention) {
        return new Schedule(from, to, tenor, new Target(), convention, convention, DateGeneration.Rule.Backward,
                false);
    }

    private static Bond amortizing(final int settlementDays) {
        final Leg leg = new FixedRateLeg(schedule(new Date(15, Month.January, 2025), new Date(15, Month.January, 2030),
                new Period(6, TimeUnit.Months), BusinessDayConvention.Unadjusted),
                new Thirty360(Thirty360.Convention.BondBasis))
                .withNotionals(new double[] { 1000, 1000, 800, 800, 600, 600, 400, 400, 200, 200 })
                .withCouponRates(
                        new double[] { 0.03, 0.031, 0.032, 0.033, 0.034, 0.035, 0.036, 0.037, 0.038, 0.039 })
                .withPaymentAdjustment(BusinessDayConvention.Following)
                .withExCouponPeriod(new Period(3, TimeUnit.Days), new Target(), BusinessDayConvention.Preceding)
                .Leg();
        return new Bond(settlementDays, new Target(), new Date(10, Month.January, 2025), leg);
    }

    private static Bond bullet(final int settlementDays) {
        return new FixedRateBond(settlementDays, 100.0,
                schedule(new Date(15, Month.January, 2025), new Date(15, Month.January, 2030),
                        new Period(1, TimeUnit.Years), BusinessDayConvention.Unadjusted),
                new double[] { 0.04 }, new ActualActual(ActualActual.Convention.ISMA),
                BusinessDayConvention.Following, 101.0, new Date(15, Month.January, 2025));
    }

    private static YieldTermStructure curve(final Date reference) {
        return new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { reference, reference.add(new Period(2, TimeUnit.Years)),
                        reference.add(new Period(12, TimeUnit.Years)) },
                new double[] { 0.02, 0.035, 0.045 }, DC);
    }

    private void checkLeg(final Leg leg, final YieldTermStructure c, final Date today) {
        for (final Boolean flag : new Boolean[] { null, true, false }) {
            final String s = "leg/" + (flag == null ? "unset" : flag) + "/";
            final Date later = today.add(40);
            check(s + "npv", () -> CashFlows.npv(leg, c, flag, null, null));
            check(s + "bps", () -> CashFlows.bps(leg, c, flag, null, null));
            check(s + "npvbps/npv", () -> CashFlows.npvbps(leg, c, flag, null, null)[0]);
            check(s + "npvbps/bps", () -> CashFlows.npvbps(leg, c, flag, null, null)[1]);
            check(s + "npv/later", () -> CashFlows.npv(leg, c, flag, later, null));
            check(s + "bps/later", () -> CashFlows.bps(leg, c, flag, later, null));
            check(s + "atmRate", () -> CashFlows.atmRate(leg, c, flag));
            check(s + "atmRate/0", () -> CashFlows.atmRate(leg, c, flag, null, null, 0.0));
            check(s + "atmRate/later", () -> CashFlows.atmRate(leg, c, flag, later, later.add(20), 700.0));
            check(s + "isExpired", () -> CashFlows.isExpired(leg, flag) ? 1.0 : 0.0);
            check(s + "nominal", () -> CashFlows.nominal(leg, flag));
            check(s + "previousCouponRate", () -> CashFlows.previousCouponRate(leg, flag));
            check(s + "nextCouponRate", () -> CashFlows.nextCouponRate(leg, flag));
            check(s + "previousCashFlowAmount", () -> CashFlows.previousCashFlowAmount(leg, flag));
            check(s + "nextCashFlowAmount", () -> CashFlows.nextCashFlowAmount(leg, flag));
            checkDate(s + "previousCashFlowDate", () -> CashFlows.previousCashFlowDate(leg, flag));
            checkDate(s + "nextCashFlowDate", () -> CashFlows.nextCashFlowDate(leg, flag));
            checkDate(s + "accrualStartDate", () -> CashFlows.accrualStartDate(leg, flag));
            checkDate(s + "accrualEndDate", () -> CashFlows.accrualEndDate(leg, flag));
            checkDate(s + "referencePeriodStart", () -> CashFlows.referencePeriodStart(leg, flag));
            checkDate(s + "referencePeriodEnd", () -> CashFlows.referencePeriodEnd(leg, flag));
            check(s + "accrualPeriod", () -> CashFlows.accrualPeriod(leg, flag));
            check(s + "accrualDays", () -> CashFlows.accrualDays(leg, flag));
            check(s + "accruedPeriod", () -> CashFlows.accruedPeriod(leg, flag));
            check(s + "accruedDays", () -> CashFlows.accruedDays(leg, flag));
            check(s + "accruedAmount", () -> CashFlows.accruedAmount(leg, flag));
        }
    }

    private void checkBond(final String s, final Bond b, final YieldTermStructure c, final Date d) {
        final Compounding compounded = Compounding.Compounded;
        final Frequency semiannual = Frequency.Semiannual;
        final InterestRate y = new InterestRate(0.045, DC, compounded, semiannual);
        check(s + "notional", () -> b.notional(d));
        check(s + "isTradable", () -> BondFunctions.isTradable(b, d) ? 1.0 : 0.0);
        check(s + "accruedAmount", () -> b.accruedAmount(d));
        check(s + "nextCouponRate", () -> b.nextCouponRate(d));
        check(s + "previousCouponRate", () -> b.previousCouponRate(d));
        checkDate(s + "nextCashFlowDate", () -> b.nextCashFlowDate(d));
        checkDate(s + "previousCashFlowDate", () -> b.previousCashFlowDate(d));
        check(s + "nextCashFlowAmount", () -> BondFunctions.nextCashFlowAmount(b, d));
        check(s + "previousCashFlowAmount", () -> BondFunctions.previousCashFlowAmount(b, d));
        checkDate(s + "accrualStartDate", () -> BondFunctions.accrualStartDate(b, d));
        checkDate(s + "accrualEndDate", () -> BondFunctions.accrualEndDate(b, d));
        checkDate(s + "referencePeriodStart", () -> BondFunctions.referencePeriodStart(b, d));
        checkDate(s + "referencePeriodEnd", () -> BondFunctions.referencePeriodEnd(b, d));
        check(s + "accrualPeriod", () -> BondFunctions.accrualPeriod(b, d));
        check(s + "accrualDays", () -> BondFunctions.accrualDays(b, d));
        check(s + "accruedPeriod", () -> BondFunctions.accruedPeriod(b, d));
        check(s + "accruedDays", () -> BondFunctions.accruedDays(b, d));
        check(s + "curve/cleanPrice", () -> BondFunctions.cleanPrice(b, c, d));
        check(s + "curve/dirtyPrice", () -> BondFunctions.dirtyPrice(b, c, d));
        check(s + "curve/bps", () -> BondFunctions.bps(b, c, d));
        check(s + "curve/atmRate", () -> BondFunctions.atmRate(b, c, d));
        for (final int p : new int[] { 0, 98 }) {
            check(s + "curve/atmRate/clean" + p,
                    () -> BondFunctions.atmRate(b, c, d, new Price(p, Price.Type.Clean)));
            check(s + "curve/atmRate/dirty" + p,
                    () -> BondFunctions.atmRate(b, c, d, new Price(p, Price.Type.Dirty)));
        }
        check(s + "yield/cleanPrice", () -> b.cleanPrice(0.045, DC, compounded, semiannual, d));
        check(s + "yield/dirtyPrice", () -> b.dirtyPrice(0.045, DC, compounded, semiannual, d));
        check(s + "yield/continuous", () -> b.cleanPrice(0.045, DC, Compounding.Continuous, Frequency.Annual, d));
        check(s + "yield/simple", () -> b.cleanPrice(0.045, DC, Compounding.Simple, Frequency.Annual, d));
        check(s + "yield/bps", () -> BondFunctions.bps(b, y, d));
        check(s + "yield/duration", () -> BondFunctions.duration(b, y, Duration.Modified, d));
        check(s + "yield/simpleDuration", () -> BondFunctions.duration(b, y, Duration.Simple, d));
        check(s + "yield/convexity", () -> BondFunctions.convexity(b, y, d));
        check(s + "yield/basisPointValue", () -> BondFunctions.basisPointValue(b, y, d));
        check(s + "yield/yieldValueBasisPoint", () -> BondFunctions.yieldValueBasisPoint(b, y, d));
        check(s + "yield/fromClean",
                () -> b.yield(new Price(99.0, Price.Type.Clean), DC, compounded, semiannual, d, 1.0e-14, 100, 0.05));
        check(s + "yield/fromDirty",
                () -> b.yield(new Price(99.0, Price.Type.Dirty), DC, compounded, semiannual, d, 1.0e-14, 100, 0.03));
        check(s + "spread/cleanPrice", () -> BondFunctions.cleanPrice(b, c, 0.01, compounded, semiannual, d));
        check(s + "spread/dirtyPrice", () -> BondFunctions.dirtyPrice(b, c, 0.01, compounded, semiannual, d));
        check(s + "spread/zSpread", () -> BondFunctions.zSpread(b, new Price(97.0, Price.Type.Clean), c, compounded,
                semiannual, d, 1.0e-14, 100, 0.0));
    }

    private void checkEngine(final Bond b, final YieldTermStructure c) {
        final Settings settings = new Settings();
        final Boolean[] flags = { null, false, true };
        for (final boolean reference : new boolean[] { false, true }) {
            for (int todays = -1; todays <= 1; todays++) {
                for (int flag = -1; flag <= 1; flag++) {
                    settings.setIncludeReferenceDateEvents(reference);
                    settings.setIncludeTodaysCashFlows(flags[todays + 1]);
                    b.setPricingEngine(new DiscountingBondEngine(new Handle<YieldTermStructure>(c), flags[flag + 1]));
                    final String s = "engine/" + reference + "/" + todays + "/" + flag + "/";
                    check(s + "isExpired", () -> b.isExpired() ? 1.0 : 0.0);
                    check(s + "npv", b::NPV);
                    check(s + "settlementValue", b::settlementValue);
                    check(s + "dirtyPrice", b::dirtyPrice);
                    check(s + "cleanPrice", b::cleanPrice);
                    check(s + "yield",
                            () -> b.yield(DC, Compounding.Compounded, Frequency.Semiannual, 1.0e-14, 100));
                }
            }
        }
        settings.setIncludeReferenceDateEvents(false).setIncludeTodaysCashFlows(null);
    }

    @Test
    public void matchesCpp() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            if (in.isEmpty()) {
                continue;
            }
            final JSONObject all = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final Date today = new Date(in.getLong("today"));
            final int days = in.getInt("settlement_days");
            new Settings().setEvaluationDate(today);
            final Bond b = in.getString("bond").equals("bullet") ? bullet(days) : amortizing(days);
            final YieldTermStructure c = curve(today.sub(3));
            for (final boolean reference : new boolean[] { false, true }) {
                final JSONObject leg = (JSONObject) all.remove(reference ? "referenceDateEvents" : "default");
                if (leg != null) {
                    expected = leg;
                    new Settings().setIncludeReferenceDateEvents(reference);
                    checkLeg(b.cashflows(), c, today);
                    new Settings().setIncludeReferenceDateEvents(false);
                    finish(name + ", leg, includeReferenceDateEvents " + reference);
                }
            }
            expected = all;
            checkBond("", b, c, new Date());
            if (days == 2) {
                checkBond("later/", b, c, today.add(100));
            }
            checkEngine(b, c);
            finish(name);
        }
    }

    private static Leg floatingLeg(final Handle<Quote> forward) {
        final Euribor index = new Euribor(new Period(6, TimeUnit.Months), new Handle<YieldTermStructure>(
                new FlatForward(0, new Target(), forward, DC)));
        final Leg leg = new IborLeg(schedule(new Date(15, Month.June, 2026), new Date(15, Month.June, 2029),
                new Period(6, TimeUnit.Months), BusinessDayConvention.ModifiedFollowing), index)
                .withNotionals(100.0).Leg();
        CashFlows.setCouponPricer(leg, new BlackIborCouponPricer());
        return leg;
    }

    @Test
    public void followsItsCoupons() {
        expected = (JSONObject) REFERENCE.getCase("floater").expectedRaw();
        final Date today = new Date(17, Month.March, 2026);
        new Settings().setEvaluationDate(today);
        final SimpleQuote forward = new SimpleQuote(0.03);
        final Bond floater = new Bond(2, new Target(), new Date(), floatingLeg(new Handle<Quote>(forward)));
        floater.setPricingEngine(new DiscountingBondEngine(new Handle<YieldTermStructure>(curve(today))));
        check("before", floater::NPV);
        forward.setValue(0.04);
        check("after", floater::NPV);
        finish("floater");
    }

    @Test
    public void checksTheIssueDate() {
        expected = (JSONObject) REFERENCE.getCase("issueDate").expectedRaw();
        new Settings().setEvaluationDate(new Date(17, Month.March, 2026));
        final Leg leg = floatingLeg(new Handle<Quote>(new SimpleQuote(0.03)));
        final int size = leg.size();
        final Date firstPayment = leg.first().date().clone();
        final Leg flows = (Leg) leg.clone();
        flows.add(new Redemption(100.0, leg.last().date()));
        final Date d = new Date(1, Month.July, 2026);
        for (int shift = -1; shift <= 1; shift++) {
            final Date issue = firstPayment.add(shift);
            check("new/" + shift, () -> new Bond(2, new Target(), issue, leg).notional(d));
            check("old/" + shift, () -> new Bond(2, new Target(), 100.0, new Date(), issue, flows).notional(d));
        }
        finish("issueDate");
        assertEquals("the caller's leg", size, leg.size());
    }
}
