/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2018 StatPro Italia srl
 Copyright (C) 2021, 2022 Ralf Konrad Eckel

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.callablebonds;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.callablebonds.BlackCallableFixedRateBondEngine;
import org.jquantlib.experimental.callablebonds.BlackCallableZeroCouponBondEngine;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.CallableZeroCouponBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.experimental.callablebonds.TreeCallableZeroCouponBondEngine;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Port of {@code test-suite/callablebonds.cpp}, with the data and tolerances of C++.
 */
public class CallableBondTest {

    private static final Calendar CALENDAR = new Target();
    private static final DayCounter DC = new Actual365Fixed();
    private static final DayCounter THIRTY_360 = new Thirty360(Thirty360.Convention.BondBasis);
    private static final BusinessDayConvention ROLLING = BusinessDayConvention.ModifiedFollowing;
    private static final int TIME_STEPS = 240;

    /** The C++ {@code Globals}: dates and a flat curve that starts at settlement. */
    private static class Vars {
        final Date today;
        final Date settlement;
        Handle<YieldTermStructure> termStructure;
        HullWhite model;

        Vars() {
            this(new Settings().evaluationDate(), 2);
        }

        Vars(final Date today, final int settlementDays) {
            this.today = today;
            new Settings().setEvaluationDate(today);
            settlement = CALENDAR.advance(today, settlementDays, TimeUnit.Days);
        }

        Vars curve(final double rate) {
            return curve(new Handle<Quote>(new SimpleQuote(rate)));
        }

        Vars curve(final Handle<Quote> rate) {
            termStructure = new Handle<YieldTermStructure>(new FlatForward(settlement, rate, DC));
            model = new HullWhite(termStructure);
            return this;
        }

        Date issueDate() {
            return CALENDAR.adjust(today.sub(100));
        }

        Date years(final int n) {
            return CALENDAR.advance(issueDate(), n, TimeUnit.Years);
        }

        Date maturityDate() {
            return years(10);
        }

        Schedule schedule() {
            return new MakeSchedule().from(issueDate()).to(maturityDate()).withCalendar(CALENDAR)
                    .withFrequency(Frequency.Semiannual).withConvention(ROLLING)
                    .withRule(DateGeneration.Rule.Backward).schedule();
        }

        CallableZeroCouponBond zeroBond(final double faceAmount, final CallabilitySchedule callabilities) {
            return new CallableZeroCouponBond(3, faceAmount, CALENDAR, maturityDate(), THIRTY_360, ROLLING, 100.0,
                    issueDate(), callabilities);
        }

        CallableFixedRateBond fixedBond(final double faceAmount, final Schedule schedule, final double coupon,
                final CallabilitySchedule callabilities) {
            return new CallableFixedRateBond(3, faceAmount, schedule, new double[] { coupon }, THIRTY_360, ROLLING,
                    100.0, issueDate(), callabilities);
        }

        PricingEngine treeEngine() {
            return new TreeCallableFixedRateBondEngine(model, TIME_STEPS, termStructure);
        }

        double discountFromSettlement(final Date date, final Date bondSettlement) {
            return termStructure.currentLink().discount(date) / termStructure.currentLink().discount(bondSettlement);
        }
    }

    private static Callability exercise(final Callability.Type type, final double cleanPrice, final Date date) {
        return new Callability(new Callability.Price(cleanPrice, Callability.Price.Type.Clean), type, date);
    }

    /** One exercise each two years: calls in the even years, puts in the odd ones. */
    private static void addExercises(final CallabilitySchedule to, final Vars vars, final Callability.Type type,
            final double cleanPrice) {
        for (int i = type == Callability.Type.Call ? 2 : 1; i < 10; i += 2) {
            to.add(exercise(type, cleanPrice, vars.years(i)));
        }
    }

    private static CallabilitySchedule schedule(final Callability... callabilities) {
        final CallabilitySchedule result = new CallabilitySchedule();
        for (final Callability c : callabilities) {
            result.add(c);
        }
        return result;
    }

    /** What C++ gives for a case of the probe. */
    private static JSONObject expected(final String name) {
        return (JSONObject) ReferenceReader.load("experimental/callablebonds").getCase(name).expectedRaw();
    }

    @Test
    public void testInterplay() {
        final Vars vars = new Vars().curve(0.03);
        final PricingEngine engine =
                new TreeCallableZeroCouponBondEngine(vars.model, TIME_STEPS, vars.termStructure);
        final Callability.Type call = Callability.Type.Call;
        final Callability.Type put = Callability.Type.Put;
        final Callability lateCall = exercise(call, 100.0, vars.years(8));
        final Callability latePut = exercise(put, 100.0, vars.years(8));

        // an early out-of-the-money call prevents a later in-the-money put, and the other way round
        final Callability[] outCall =
                { exercise(call, 100.0, vars.years(4)), exercise(put, 1000.0, vars.years(6)) };
        final Callability[] inPut = { exercise(put, 100.0, vars.years(4)), exercise(call, 10.0, vars.years(6)) };
        final Callability[][] cases = { outCall, { outCall[0], outCall[1], lateCall }, inPut,
                { inPut[0], inPut[1], latePut } };

        for (int i = 0; i < cases.length; ++i) {
            final CallableZeroCouponBond bond = vars.zeroBond(100.0, schedule(cases[i]));
            bond.setPricingEngine(engine);
            final Callability first = cases[i][0];
            final double expected = first.price().amount()
                    * vars.discountFromSettlement(first.date(), bond.settlementDate());
            assertTight("case " + (i + 1), expected, bond.settlementValue(), 1.0e-2);
        }
    }

    @Test
    public void testConsistency() {
        final Vars vars = new Vars().curve(0.032);
        final Schedule schedule = vars.schedule();
        final FixedRateBond bond = new FixedRateBond(3, 100.0, schedule, new double[] { 0.05 }, THIRTY_360);
        bond.setPricingEngine(new DiscountingBondEngine(vars.termStructure));

        final CallabilitySchedule callabilities = new CallabilitySchedule();
        addExercises(callabilities, vars, Callability.Type.Call, 110.0);
        final CallabilitySchedule puttabilities = new CallabilitySchedule();
        addExercises(puttabilities, vars, Callability.Type.Put, 90.0);

        final CallableFixedRateBond callable = vars.fixedBond(100.0, schedule, 0.05, callabilities);
        callable.setPricingEngine(vars.treeEngine());
        final CallableFixedRateBond puttable = vars.fixedBond(100.0, schedule, 0.05, puttabilities);
        puttable.setPricingEngine(vars.treeEngine());

        assertTrue(bond.cleanPrice() + " > " + callable.cleanPrice(), bond.cleanPrice() > callable.cleanPrice());
        assertTrue(bond.cleanPrice() + " < " + puttable.cleanPrice(), bond.cleanPrice() < puttable.cleanPrice());
    }

    @Test
    public void testObservability() {
        final SimpleQuote observable = new SimpleQuote(0.03);
        final Vars vars = new Vars().curve(new Handle<Quote>(observable));

        final CallabilitySchedule callabilities = new CallabilitySchedule();
        addExercises(callabilities, vars, Callability.Type.Call, 110.0);
        addExercises(callabilities, vars, Callability.Type.Put, 90.0);
        final CallableZeroCouponBond bond = vars.zeroBond(100.0, callabilities);
        bond.setPricingEngine(vars.treeEngine());

        final double originalValue = bond.NPV();
        observable.setValue(0.04);
        assertNotEquals("not notified of the change of the rate", originalValue, bond.NPV(), 0.0);
    }

    @Test
    public void testDegenerate() {
        final Vars vars = new Vars().curve(0.034);
        final Schedule schedule = vars.schedule();
        final ZeroCouponBond zeroCouponBond =
                new ZeroCouponBond(3, CALENDAR, 100.0, vars.maturityDate(), ROLLING);
        final FixedRateBond couponBond = new FixedRateBond(3, 100.0, schedule, new double[] { 0.05 }, THIRTY_360);
        zeroCouponBond.setPricingEngine(new DiscountingBondEngine(vars.termStructure));
        couponBond.setPricingEngine(new DiscountingBondEngine(vars.termStructure));

        // calls and puts that are never exercised
        final CallabilitySchedule worthless = new CallabilitySchedule();
        addExercises(worthless, vars, Callability.Type.Call, 10000.0);
        addExercises(worthless, vars, Callability.Type.Put, 0.0);

        for (final CallabilitySchedule callabilities : List.of(new CallabilitySchedule(), worthless)) {
            final String at = callabilities.size() + " exercise dates";
            final CallableZeroCouponBond bond1 = vars.zeroBond(100.0, callabilities);
            final CallableFixedRateBond bond2 = vars.fixedBond(100.0, schedule, 0.05, callabilities);
            bond1.setPricingEngine(vars.treeEngine());
            bond2.setPricingEngine(vars.treeEngine());
            assertTight("zero-coupon bond, " + at, zeroCouponBond.cleanPrice(), bond1.cleanPrice(), 1.0e-4);
            assertTight("fixed-rate bond, " + at, couponBond.cleanPrice(), bond2.cleanPrice(), 1.0e-4);
        }
    }

    @Test
    public void testCached() {
        final Vars vars = new Vars(new Date(3, Month.June, 2004), 3).curve(0.032);
        final Schedule schedule = vars.schedule();

        final CallabilitySchedule callabilities = new CallabilitySchedule();
        addExercises(callabilities, vars, Callability.Type.Call, 110.0);
        final CallabilitySchedule puttabilities = new CallabilitySchedule();
        addExercises(puttabilities, vars, Callability.Type.Put, 100.0);
        final CallabilitySchedule all = new CallabilitySchedule();
        addExercises(all, vars, Callability.Type.Call, 110.0);
        addExercises(all, vars, Callability.Type.Put, 100.0);

        final double[] stored = { 110.60975477, 115.16559362, 110.97509625 };
        final List<CallabilitySchedule> schedules = List.of(callabilities, puttabilities, all);
        final String[] names = { "callable_cleanPrice", "puttable_cleanPrice", "mixed_cleanPrice" };
        final JSONObject cpp = expected("testCached");
        final ReferenceCheck check = new ReferenceCheck();
        for (int i = 0; i < stored.length; ++i) {
            final CallableFixedRateBond bond = vars.fixedBond(10000.0, schedule, 0.05, schedules.get(i));
            bond.setPricingEngine(vars.treeEngine());
            assertEquals("bond " + (i + 1), stored[i], bond.cleanPrice(), 1.0e-8);
            check.value(names[i], cpp.get(names[i]), bond::cleanPrice);
        }
        check.assertNoDifference();
    }

    @Test
    public void testSnappingExerciseDate2ClosestCouponDate() {
        // https://github.com/lballabio/QuantLib/issues/930#issuecomment-853886024
        final Date today = new Date(18, Month.May, 2021);
        new Settings().setEvaluationDate(today);

        final Calendar calendar = new UnitedStates(UnitedStates.Market.FederalReserve);
        final DayCounter accrualDC = new Thirty360(Thirty360.Convention.USA);
        final Frequency frequency = Frequency.Semiannual;
        final Handle<YieldTermStructure> termStructure =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.02, DC));
        final Date issueDate = new Date(20, Month.May, 2021).sub(2 * 366);
        final Schedule schedule = new MakeSchedule().from(issueDate).to(new Date(14, Month.February, 2026))
                .withFrequency(frequency).withCalendar(calendar).withConvention(BusinessDayConvention.Unadjusted)
                .withTerminationDateConvention(BusinessDayConvention.Unadjusted).backwards().endOfMonth(false)
                .schedule();
        final double[] coupons = new double[schedule.size() - 1];
        Arrays.fill(coupons, 0.05);

        final JSONArray cpp = expected("testSnappingExerciseDate2ClosestCouponDate").getJSONArray("npv_pairs");
        final ReferenceCheck check = new ReferenceCheck();
        int row = 0;
        double prevOAS = 0.0266;
        for (int i = -10; i < 11; ++i) {
            final Date callDate = new Date(14, Month.February, 2022).add(i);
            if (!calendar.isBusinessDay(callDate)) {
                continue;
            }
            final CallableFixedRateBond callable = new CallableFixedRateBond(2, 100.0, schedule, coupons, accrualDC,
                    BusinessDayConvention.Following, 100.0, issueDate,
                    schedule(exercise(Callability.Type.Call, 100.0, callDate)));
            callable.setPricingEngine(new TreeCallableFixedRateBondEngine(
                    new HullWhite(termStructure, 1.0e-12, 0.003), 40, new Handle<YieldTermStructure>()));

            final FixedRateBond fixedRateBond = new FixedRateBond(2, 100.0, schedule.until(callDate), coupons,
                    accrualDC, BusinessDayConvention.Following, 100.0, issueDate);
            fixedRateBond.setPricingEngine(new DiscountingBondEngine(termStructure));
            assertEquals("price, call on " + callDate, fixedRateBond.NPV(), callable.NPV(), 1.0e-10);
            final JSONObject prices = cpp.getJSONObject(row++);
            check.date("call date " + i, prices.get("callDate_serial"), () -> callDate);
            check.value("callable bond, call on " + callDate, prices.get("npv_callable"), callable::NPV);
            check.value("fixed-rate bond, call on " + callDate, prices.get("npv_fixed"), fixedRateBond::NPV);

            final double oas = callable.OAS(callable.cleanPrice() - 2.0, termStructure, accrualDC,
                    Compounding.Continuous, frequency);
            assertTrue("change of the OAS, call on " + callDate + ": " + prevOAS + " to " + oas,
                    prevOAS - oas >= 0.00005);
            prevOAS = oas;
        }
        assertEquals("number of call dates", cpp.length(), row);
        check.assertNoDifference();
    }

    @Test
    public void testUnexercisableCallability() {
        final Vars vars = new Vars(new Date(3, Month.June, 2004), 3).curve(0.032);
        final Schedule schedule = vars.schedule();
        final PricingEngine engine = vars.treeEngine();
        final Date couponDate = schedule.date(8);

        for (final Callability.Type type : new Callability.Type[] { Callability.Type.Call, Callability.Type.Put }) {
            final boolean call = type == Callability.Type.Call;
            final Callability onCouponDate = exercise(type, call ? 100.0 : 110.0, couponDate);
            final CallableFixedRateBond expected = vars.fixedBond(10000.0, schedule, 0.05, schedule(onCouponDate));
            expected.setPricingEngine(engine);

            for (int days = 1; days <= 7; ++days) {
                final Callability unreachable = new Callability(
                        new Callability.Price(call ? 200.0 : 0.0, Callability.Price.Type.Dirty), type,
                        couponDate.sub(days));
                final CallableFixedRateBond bond =
                        vars.fixedBond(10000.0, schedule, 0.05, schedule(unreachable, onCouponDate));
                bond.setPricingEngine(engine);
                assertEquals("unexercisable " + type + " on " + unreachable.date(), expected.cleanPrice(),
                        bond.cleanPrice(), 1.0e-10);
            }
        }
    }

    @Test
    public void testBlackEngine() {
        final Vars vars = new Vars(new Date(20, Month.September, 2022), 3).curve(0.03);
        final CallableZeroCouponBond bond =
                vars.zeroBond(10000.0, schedule(exercise(Callability.Type.Call, 100.0, vars.years(4))));
        bond.setPricingEngine(new BlackCallableZeroCouponBondEngine(
                new Handle<Quote>(new SimpleQuote(0.3)), vars.termStructure));
        assertEquals("price", 74.54521578, bond.cleanPrice(), 1.0e-4);
        final ReferenceCheck check = new ReferenceCheck();
        check.value("price", expected("testBlackEngine").get("cleanPrice"), bond::cleanPrice);
        check.assertNoDifference();
    }

    @Test
    public void testImpliedVol() {
        final Vars vars = new Vars().curve(0.03);
        final Schedule schedule = vars.schedule();
        final CallableFixedRateBond bond = vars.fixedBond(10000.0, schedule, 0.01,
                schedule(exercise(Callability.Type.Call, 100.0, schedule.date(8))));

        for (final Callability.Price.Type type : new Callability.Price.Type[] { Callability.Price.Type.Dirty,
                Callability.Price.Type.Clean }) {
            final double volatility = bond.impliedVolatility(new Callability.Price(78.50, type), vars.termStructure,
                    1.0e-8, 200, 1.0e-4, 1.0);
            bond.setPricingEngine(new BlackCallableFixedRateBondEngine(
                    new Handle<Quote>(new SimpleQuote(volatility)), vars.termStructure));
            assertTight(type + " price", 78.50, type == Callability.Price.Type.Dirty ? bond.dirtyPrice() : bond.cleanPrice(), 1.0e-4);
        }
    }

    @Test
    public void testBlackEngineDeepInTheMoney() {
        final Vars vars = new Vars(new Date(20, Month.September, 2022), 3).curve(0.05);
        final Schedule schedule = vars.schedule();
        final Date callabilityDate = schedule.date(6);
        final double strike = 50.0;
        final CallableFixedRateBond bond = vars.fixedBond(10000.0, schedule, 0.0,
                schedule(exercise(Callability.Type.Call, strike, callabilityDate)));
        bond.setPricingEngine(new BlackCallableFixedRateBondEngine(
                new Handle<Quote>(new SimpleQuote(1.0e-10)), vars.termStructure));
        assertTight("price", strike * vars.discountFromSettlement(callabilityDate, bond.settlementDate()), bond.cleanPrice(), 1.0e-8);
        final ReferenceCheck check = new ReferenceCheck();
        check.value("price", expected("testBlackEngineDeepInTheMoney").get("calculated_cleanPrice"),
                bond::cleanPrice);
        check.assertNoDifference();
    }

    @Test
    public void testCallableFixedRateBondWithArbitrarySchedule() {
        final Vars vars = new Vars(new Date(10, Month.January, 2020), 2).curve(0.03);
        final List<Date> dates = List.of(new Date(20, Month.February, 2020), new Date(15, Month.August, 2020),
                new Date(25, Month.September, 2021), new Date(27, Month.January, 2022));
        final CallableFixedRateBond bond = new CallableFixedRateBond(2, 100.0,
                new Schedule(dates, CALENDAR, BusinessDayConvention.Unadjusted), new double[] { 0.06 }, DC, ROLLING,
                100.0, vars.issueDate(), schedule(exercise(Callability.Type.Call, 100.0, dates.get(2))));
        bond.setPricingEngine(vars.treeEngine());
        // the C++ test only asks for a price
        final ReferenceCheck check = new ReferenceCheck();
        check.value("price", expected("testCallableFixedRateBondWithArbitrarySchedule").get("cleanPrice"),
                bond::cleanPrice);
        check.assertNoDifference();
    }

    @Test
    public void testCallableBondOasWithDifferentNotinals() {
        final Vars vars = new Vars(new Date(10, Month.January, 2020), 2).curve(0.03);
        final Schedule schedule = vars.schedule();
        final CallabilitySchedule callabilities = new CallabilitySchedule();
        for (final Date date : schedule.after(schedule.date(schedule.size() - 5))
                .until(schedule.date(schedule.size() - 2)).dates()) {
            callabilities.add(exercise(Callability.Type.Call, 100.0, date));
        }

        final double[] oas = new double[2];
        final double[] price = new double[2];
        for (int i = 0; i < 2; ++i) {
            final CallableFixedRateBond bond = new CallableFixedRateBond(2, i == 0 ? 100.0 : 25.0, schedule,
                    new double[] { 0.055 }, DC, ROLLING, 100.0, vars.issueDate(), callabilities);
            bond.setPricingEngine(vars.treeEngine());
            oas[i] = bond.OAS(96.0, vars.termStructure, DC, Compounding.Compounded, Frequency.Semiannual);
            price[i] = bond.cleanPriceOAS(0.03, vars.termStructure, DC, Compounding.Compounded,
                    Frequency.Semiannual);
        }
        assertEquals("OAS", oas[0], oas[1], 0.0);
        assertEquals("price given the OAS", price[0], price[1], 0.0);
    }

    @Test
    public void testOasContinuityThroughExCouponWindow() {
        // https://github.com/lballabio/QuantLib/issues/2236
        final Date today = new Date(31, Month.January, 2024);
        new Settings().setEvaluationDate(today);

        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;
        final Period exCouponPeriod = new Period(14, TimeUnit.Days);
        final Handle<YieldTermStructure> termStructure =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.04, THIRTY_360));
        final HullWhite model = new HullWhite(termStructure);
        final Schedule schedule = new MakeSchedule().from(today).to(new Date(31, Month.January, 2029))
                .withFrequency(Frequency.Quarterly).withCalendar(new UnitedStates(UnitedStates.Market.NYSE))
                .withConvention(unadjusted).withTerminationDateConvention(unadjusted).backwards().endOfMonth(true)
                .schedule();

        final Date firstPaymentDate = schedule.date(1);
        final Date sweepEnd = firstPaymentDate.add(7);
        double maxOas = -Double.MAX_VALUE;
        double minOas = Double.MAX_VALUE;
        for (Date callDate = firstPaymentDate.sub(exCouponPeriod).sub(7); callDate.le(sweepEnd);
                callDate = callDate.add(1)) {
            final CallableFixedRateBond bond = new CallableFixedRateBond(0, 100.0, schedule, new double[] { 0.06 },
                    THIRTY_360, unadjusted, 100.0, today,
                    schedule(exercise(Callability.Type.Call, 100.0, callDate)), exCouponPeriod, new NullCalendar(),
                    unadjusted, false);
            bond.setPricingEngine(new TreeCallableFixedRateBondEngine(model, 100, termStructure));
            final double oas = 10000.0
                    * bond.OAS(100.0, termStructure, THIRTY_360, Compounding.Compounded, Frequency.Quarterly);
            maxOas = Math.max(maxOas, oas);
            minOas = Math.min(minOas, oas);
        }
        assertTrue("OAS between " + minOas + " and " + maxOas, maxOas - minOas <= 50.0);
    }

    @Test
    public void testEffectiveDurationAndConvexity() {
        final Date settlementDate = new Date(30, Month.November, 2023);
        new Settings().setEvaluationDate(settlementDate);
        final Date effectiveDate = new Date(20, Month.May, 2021);
        final Date maturityDate = new Date(1, Month.June, 2029);
        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;
        final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final DayCounter dayCount = new Thirty360(Thirty360.Convention.ISDA);
        final Schedule schedule = new Schedule(effectiveDate, maturityDate, new Period(6, TimeUnit.Months), calendar,
                unadjusted, unadjusted, DateGeneration.Rule.Backward, true, new Date(1, Month.December, 2021));
        final Callability.Type call = Callability.Type.Call;
        final CallableFixedRateBond bond = new CallableFixedRateBond(2, 100.0, schedule, new double[] { 0.04875 },
                dayCount, unadjusted, 100.0, effectiveDate,
                schedule(exercise(call, 102.438, new Date(1, Month.June, 2024)),
                        exercise(call, 101.219, new Date(1, Month.June, 2025)),
                        exercise(call, 100.0, new Date(1, Month.June, 2026)),
                        exercise(call, 100.0, new Date(1, Month.June, 2029))));
        final Handle<YieldTermStructure> flatRate =
                new Handle<YieldTermStructure>(new FlatForward(2, calendar, 0.05, dayCount));
        final int gridSteps = (int) (maturityDate.sub(settlementDate) / 30);
        bond.setPricingEngine(
                new TreeCallableFixedRateBondEngine(new HullWhite(flatRate, 0.03, 0.012), gridSteps));

        final Compounding compounded = Compounding.Compounded;
        final Frequency semiannual = Frequency.Semiannual;
        final double oas = bond.OAS(70.926, flatRate, dayCount, compounded, semiannual, settlementDate);
        final double shift = 0.001;
        final double duration = bond.effectiveDuration(oas, flatRate, dayCount, compounded, semiannual, shift);
        final double convexity = bond.effectiveConvexity(oas, flatRate, dayCount, compounded, semiannual, shift);

        final double accrued = bond.accruedAmount(settlementDate);
        final double clean = bond.cleanPriceOAS(oas, flatRate, dayCount, compounded, semiannual, settlementDate);
        final double dirty = clean + accrued;
        final double up = accrued
                + bond.cleanPriceOAS(oas + shift, flatRate, dayCount, compounded, semiannual, settlementDate);
        final double down = accrued
                + bond.cleanPriceOAS(oas - shift, flatRate, dayCount, compounded, semiannual, settlementDate);

        // C++ gives the tolerance in percent
        final double expectedDuration = (down - up) / (2.0 * dirty * shift);
        final double expectedConvexity = (down + up - 2.0 * dirty) / (dirty * shift * shift);
        assertTight("duration", expectedDuration, duration, 1.0e-6 * Math.abs(expectedDuration));
        assertTight("convexity", expectedConvexity, convexity, 1.0e-6 * Math.abs(expectedConvexity));
        assertTrue("not per unit of the clean price",
                Math.abs(duration - (down - up) / (2.0 * clean * shift)) > 0.01);
    }
}
