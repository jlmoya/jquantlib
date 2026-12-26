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

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CmsLeg;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.AssetSwap;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.CmsRateBond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of the C++ test-suite/assetswap.cpp.
 *
 * <p>
 * C++ writes the same checks out for each of eight bonds; here the bonds come from {@link #specializedBonds()} and
 * {@link #genericBonds()}, in the order of the C++ file.
 */
public class AssetSwapTest {

    private static final double TOLERANCE = 1.0e-13;

    private static final int SETTLEMENT_DAYS = 3;
    private static final int FIXING_DAYS = 2;
    private static final double FACE_AMOUNT = 100.0;
    private static final double SPREAD = 0.0;
    private static final double NON_NULL_SPREAD = 0.003;

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final BusinessDayConvention UNADJUSTED = BusinessDayConvention.Unadjusted;

    private static final int FLOATING_BOND_2 = 3;

    private final Calendar bondCalendar = new Target();

    private Handle<YieldTermStructure> termStructure;
    private IborIndex iborIndex;
    private SwapIndex swapIndex;
    private FloatingRateCouponPricer pricer;
    private FloatingRateCouponPricer cmsPricer;

    public AssetSwapTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Before
    public void setUp() {
        final Date today = date(24, Month.April, 2007);
        new Settings().setEvaluationDate(today);
        termStructure = new Handle<YieldTermStructure>(new FlatForward(today, 0.05, new Actual365Fixed()));

        iborIndex = new Euribor(new Period(Frequency.Semiannual), termStructure);
        swapIndex = new SwapIndex("EuriborSwapIsdaFixA", new Period(10, TimeUnit.Years), 2, iborIndex.currency(),
                iborIndex.fixingCalendar(), new Period(Frequency.Annual), UNADJUSTED, iborIndex.dayCounter(),
                iborIndex);
        iborIndex.addFixing(date(27, Month.March, 2007), 0.0402);
        iborIndex.addFixing(date(22, Month.March, 2007), 0.04013);
        swapIndex.addFixing(date(18, Month.August, 2006), 0.04158);
        swapIndex.addFixing(date(4, Month.May, 2006), 0.04217);

        pricer = new BlackIborCouponPricer();
        final SwaptionVolatilityStructure volatility =
                new ConstantSwaptionVolatility(today, new NullCalendar(), FOLLOWING, 0.2, new Actual365Fixed());
        cmsPricer = new AnalyticHaganPricer(new Handle<SwaptionVolatilityStructure>(volatility),
                GFunctionFactory.YieldCurveModel.Standard, new Handle<Quote>(new SimpleQuote(0.01)));
    }

    @Test
    public void testConsistency() {
        final Bond bond = specializedBonds()[0];
        final Estr overnight = new Estr(termStructure);
        final Schedule overnightSchedule = new Schedule(bond.settlementDate(), bond.maturityDate(),
                new Period(6, TimeUnit.Months), overnight.fixingCalendar(), overnight.businessDayConvention(),
                overnight.businessDayConvention(), DateGeneration.Rule.Backward, false);
        final Date today = new Settings().evaluationDate().clone();

        for (final boolean isPar : new boolean[] { true, false }) {
            checkConsistency(bond, iborIndex, null, isPar, today, bond.settlementDate());
            checkConsistency(bond, overnight, overnightSchedule, isPar, today);
        }
    }

    /** The fair price and the fair spread must close the swap, whatever date the NPV refers to. */
    private void checkConsistency(final Bond bond, final IborIndex index, final Schedule schedule,
            final boolean isPar, final Date... npvDates) {
        final double bondPrice = 95.0;
        final AssetSwap swap =
                new AssetSwap(true, bond, bondPrice, index, SPREAD, schedule, index.dayCounter(), isPar);
        swap.setPricingEngine(
                new DiscountingSwapEngine(termStructure, true, bond.settlementDate(), npvDates[0]));
        final double fairCleanPrice = swap.fairCleanPrice();
        final double fairSpread = swap.fairSpread();

        for (final Date npvDate : npvDates) {
            final String what = index.name() + ", par " + isPar + ", NPV date " + npvDate + ": ";
            final PricingEngine engine =
                    new DiscountingSwapEngine(termStructure, true, bond.settlementDate(), npvDate);
            swap.setPricingEngine(engine);
            assertEquals(what + "fair clean price", fairCleanPrice, swap.fairCleanPrice(), TOLERANCE);
            assertTight(what + "fair spread", fairSpread, swap.fairSpread(), TOLERANCE);

            final AssetSwap atFairPrice =
                    new AssetSwap(true, bond, fairCleanPrice, index, SPREAD, schedule, index.dayCounter(), isPar);
            atFairPrice.setPricingEngine(engine);
            assertEquals(what + "NPV at the fair price", 0.0, atFairPrice.NPV(), TOLERANCE);
            assertEquals(what + "price at the fair price", fairCleanPrice, atFairPrice.fairCleanPrice(), TOLERANCE);
            assertTight(what + "spread at the fair price", SPREAD, atFairPrice.fairSpread(), TOLERANCE);

            final AssetSwap atFairSpread =
                    new AssetSwap(true, bond, bondPrice, index, fairSpread, schedule, index.dayCounter(), isPar);
            atFairSpread.setPricingEngine(engine);
            assertEquals(what + "NPV at the fair spread", 0.0, atFairSpread.NPV(), TOLERANCE);
            assertEquals(what + "price at the fair spread", bondPrice, atFairSpread.fairCleanPrice(), TOLERANCE);
            assertTight(what + "spread at the fair spread", fairSpread, atFairSpread.fairSpread(), TOLERANCE);
        }
    }

    @Test
    public void testImpliedValue() {
        checkImpliedValue(specializedBonds());
    }

    @Test
    public void testGenericBondImplied() {
        checkImpliedValue(genericBonds());
    }

    private void checkImpliedValue(final Bond[] bonds) {
        final double tolerance = usingAtParCoupons() ? 1.0e-13 : 1.0e-2;
        for (int i = 0; i < bonds.length; i++) {
            final double price = bonds[i].cleanPrice();
            assertEquals("bond " + i, price, assetSwap(bonds[i], price, SPREAD, true).fairCleanPrice(), tolerance);
        }
        assertTight("current coupon", 0.04013 + 0.0025, bonds[FLOATING_BOND_2].nextCouponRate(), TOLERANCE);
    }

    @Test
    public void testMarketASWSpread() {
        checkMarketSpread(specializedBonds());
    }

    @Test
    public void testMASWWithGenericBond() {
        checkMarketSpread(genericBonds());
    }

    private void checkMarketSpread(final Bond[] bonds) {
        final double[] marketPrices = { 89.22, 99.98, 101.64, 101.248, 88.45, 94.08, 70.436, 35.160 };
        final double tolerance = usingAtParCoupons() ? 1.0e-13 : 1.0e-4;
        for (int i = 0; i < bonds.length; i++) {
            final double fullPrice = marketPrices[i] + bonds[i].accruedAmount();
            final double parSpread = assetSwap(bonds[i], marketPrices[i], SPREAD, true).fairSpread();
            final double marketSpread = assetSwap(bonds[i], marketPrices[i], SPREAD, false).fairSpread();
            assertEquals("bond " + i, 100 * parSpread / fullPrice, marketSpread, tolerance);
        }
    }

    @Test
    public void testZSpread() {
        checkZSpread(specializedBonds());
    }

    @Test
    public void testZSpreadWithGenericBond() {
        checkZSpread(genericBonds());
    }

    private void checkZSpread(final Bond[] bonds) {
        for (int i = 0; i < bonds.length; i++) {
            final double price = BondFunctions.cleanPrice(bonds[i], termStructure.currentLink(), SPREAD,
                    Compounding.Continuous, i == 2 || i == 3 ? Frequency.Semiannual : Frequency.Annual,
                    bonds[i].settlementDate());
            assertEquals("bond " + i, bonds[i].cleanPrice(), price, TOLERANCE);
        }
    }

    @Test
    public void testSpecializedBondVsGenericBond() {
        final Bond[] generic = genericBonds();
        final Bond[] specialized = specializedBonds();
        for (int i = 0; i < generic.length; i++) {
            assertEquals("clean price of bond " + i, generic[i].cleanPrice(), specialized[i].cleanPrice(), TOLERANCE);
            assertEquals("dirty price of bond " + i, generic[i].cleanPrice() + generic[i].accruedAmount(),
                    specialized[i].cleanPrice() + specialized[i].accruedAmount(), TOLERANCE);
        }
    }

    @Test
    public void testSpecializedBondVsGenericBondUsingAsw() {
        final double[] marketPrices = { 91.832, 102.178, 101.33, 101.26, 87.02, 94.35, 72.277, 72.277 };
        final Bond[] generic = genericBonds();
        final Bond[] specialized = specializedBonds();
        for (int i = 0; i < generic.length; i++) {
            assertEquals("fair clean price of bond " + i,
                    assetSwap(generic[i], generic[i].cleanPrice(), NON_NULL_SPREAD, true).fairCleanPrice(),
                    assetSwap(specialized[i], specialized[i].cleanPrice(), NON_NULL_SPREAD, true).fairCleanPrice(),
                    TOLERANCE);
            assertTight("fair spread of bond " + i, assetSwap(generic[i], marketPrices[i], SPREAD, true).fairSpread(), assetSwap(specialized[i], marketPrices[i], SPREAD, true).fairSpread(), TOLERANCE);
        }
    }

    private static boolean usingAtParCoupons() {
        return IborCoupon.Settings.getInstance().usingAtParCoupons();
    }

    private AssetSwap assetSwap(final Bond bond, final double cleanPrice, final double spread, final boolean isPar) {
        final AssetSwap swap =
                new AssetSwap(true, bond, cleanPrice, iborIndex, spread, null, iborIndex.dayCounter(), isPar);
        swap.setPricingEngine(new DiscountingSwapEngine(termStructure));
        return swap;
    }

    private Bond[] specializedBonds() {
        final Array none = new Array(0);
        final Schedule[] schedules = schedules();
        return withPricers(
                new FixedRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[0], new double[] { 0.04 }, actualActual(),
                        FOLLOWING, 100.0, date(4, Month.January, 2005)),
                new FixedRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[1], new double[] { 0.05 }, bondBasis(),
                        FOLLOWING, 100.0, date(5, Month.February, 2005)),
                new FloatingRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[2], iborIndex, new Actual360(),
                        FOLLOWING, FIXING_DAYS, one(1.0), one(0.0056), none, none, false, 100.0,
                        date(29, Month.September, 2003)),
                new FloatingRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[3], iborIndex, new Actual360(),
                        MODIFIED, FIXING_DAYS, one(1.0), one(0.0025), none, none, false, 100.0,
                        date(24, Month.September, 2004)),
                new CmsRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[4], swapIndex, bondBasis(), FOLLOWING,
                        FIXING_DAYS, one(1.0), one(0.0), one(0.055), one(0.025), false, 100.0,
                        date(22, Month.August, 2005)),
                new CmsRateBond(SETTLEMENT_DAYS, FACE_AMOUNT, schedules[5], swapIndex, bondBasis(), FOLLOWING,
                        FIXING_DAYS, one(0.84), one(0.0), none, none, false, 100.0, date(6, Month.May, 2005)),
                new ZeroCouponBond(SETTLEMENT_DAYS, bondCalendar, FACE_AMOUNT, date(20, Month.December, 2015),
                        FOLLOWING, 100.0, date(19, Month.December, 1985)),
                new ZeroCouponBond(SETTLEMENT_DAYS, bondCalendar, FACE_AMOUNT, date(17, Month.February, 2028),
                        FOLLOWING, 100.0, date(17, Month.February, 1998)));
    }

    private Bond[] genericBonds() {
        final Schedule[] schedules = schedules();
        return withPricers(
                genericBond(new FixedRateLeg(schedules[0], actualActual()).withNotionals(FACE_AMOUNT)
                        .withCouponRates(0.04).Leg(), schedules[0], FOLLOWING),
                genericBond(new FixedRateLeg(schedules[1], bondBasis()).withNotionals(FACE_AMOUNT)
                        .withCouponRates(0.05).Leg(), schedules[1], FOLLOWING),
                genericBond(new IborLeg(schedules[2], iborIndex).withNotionals(FACE_AMOUNT)
                        .withPaymentDayCounter(new Actual360()).withFixingDays(FIXING_DAYS).withSpreads(0.0056)
                        .inArrears(false).Leg(), schedules[2], FOLLOWING),
                genericBond(new IborLeg(schedules[3], iborIndex).withNotionals(FACE_AMOUNT)
                        .withPaymentDayCounter(new Actual360()).withPaymentAdjustment(MODIFIED)
                        .withFixingDays(FIXING_DAYS).withSpreads(0.0025).inArrears(false).Leg(), schedules[3],
                        MODIFIED),
                genericBond(new CmsLeg(schedules[4], swapIndex).withNotionals(FACE_AMOUNT)
                        .withPaymentDayCounter(bondBasis()).withFixingDays(FIXING_DAYS).withCaps(0.055)
                        .withFloors(0.025).inArrears(false).Leg(), schedules[4], FOLLOWING),
                genericBond(new CmsLeg(schedules[5], swapIndex).withNotionals(FACE_AMOUNT)
                        .withPaymentDayCounter(bondBasis()).withFixingDays(FIXING_DAYS).withGearings(0.84)
                        .inArrears(false).Leg(), schedules[5], FOLLOWING),
                genericBond(new Leg(), date(19, Month.December, 1985), date(20, Month.December, 2015), FOLLOWING),
                genericBond(new Leg(), date(17, Month.February, 1998), date(17, Month.February, 2028), FOLLOWING));
    }

    private Bond genericBond(final Leg leg, final Schedule schedule, final BusinessDayConvention convention) {
        return genericBond(leg, schedule.startDate(), schedule.endDate(), convention);
    }

    private Bond genericBond(final Leg leg, final Date start, final Date maturity,
            final BusinessDayConvention convention) {
        leg.add(new SimpleCashFlow(100.0, bondCalendar.adjust(maturity, convention)));
        return new Bond(SETTLEMENT_DAYS, bondCalendar, FACE_AMOUNT, maturity, start, leg);
    }

    private Bond[] withPricers(final Bond... bonds) {
        for (int i = 0; i < bonds.length; i++) {
            bonds[i].setPricingEngine(new DiscountingBondEngine(termStructure));
            if (i == 2 || i == 3) {
                CashFlows.setCouponPricer(bonds[i].cashflows(), pricer);
            } else if (i == 4 || i == 5) {
                CashFlows.setCouponPricer(bonds[i].cashflows(), cmsPricer);
            }
        }
        return bonds;
    }

    /** Schedules of the two fixed, two floating and two CMS bonds. */
    private Schedule[] schedules() {
        return new Schedule[] {
            schedule(date(4, Month.January, 2005), date(4, Month.January, 2037), Frequency.Annual, UNADJUSTED),
            schedule(date(5, Month.February, 2005), date(5, Month.February, 2019), Frequency.Annual, UNADJUSTED),
            schedule(date(29, Month.September, 2003), date(29, Month.September, 2013), Frequency.Semiannual,
                    UNADJUSTED),
            schedule(date(24, Month.September, 2004), date(24, Month.September, 2018), Frequency.Semiannual,
                    MODIFIED),
            schedule(date(22, Month.August, 2005), date(22, Month.August, 2020), Frequency.Annual, UNADJUSTED),
            schedule(date(6, Month.May, 2005), date(6, Month.May, 2015), Frequency.Annual, UNADJUSTED) };
    }

    private Schedule schedule(final Date start, final Date maturity, final Frequency frequency,
            final BusinessDayConvention convention) {
        return new Schedule(start, maturity, new Period(frequency), bondCalendar, convention, convention,
                DateGeneration.Rule.Backward, false);
    }

    private static Array one(final double value) {
        return new Array(new double[] { value });
    }

    private static DayCounter actualActual() {
        return new ActualActual(ActualActual.Convention.ISDA);
    }

    private static DayCounter bondBasis() {
        return new Thirty360(Thirty360.Convention.BondBasis);
    }

    private static Date date(final int day, final Month month, final int year) {
        return new Date(day, month, year);
    }
}
