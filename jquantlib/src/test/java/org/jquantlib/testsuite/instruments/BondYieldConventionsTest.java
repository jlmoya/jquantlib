/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/**
 * Yields that are simple in the first or in the last period only: port of the cases that v1.44.1 added to
 * {@code test-suite/bonds.cpp} (lines 1899-2184), with their tolerances.
 */
public class BondYieldConventionsTest {

    private static final BusinessDayConvention UNADJUSTED = BusinessDayConvention.Unadjusted;
    private static final Compounding STC = Compounding.SimpleThenCompounded;
    private static final Compounding CTS = Compounding.CompoundedThenSimple;
    private static final Frequency SEMIANNUAL = Frequency.Semiannual;

    // the bond of the two tests of a final coupon period
    private final Date issue = new Date(1, Month.June, 2016);
    private final Date maturity = new Date(1, Month.June, 2026);
    private final Date settlement = new Date(5, Month.March, 2026);
    private final double couponRate = 0.02125;
    private final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISMA);
    private final Schedule schedule = new Schedule(issue, maturity, new Period(SEMIANNUAL), new NullCalendar(),
            UNADJUSTED, UNADJUSTED, DateGeneration.Rule.Backward, false);
    private final Bond.Price cleanPrice = clean(100.185);

    private static Bond.Price clean(final double amount) {
        return new Bond.Price(amount, Bond.Price.Type.Clean);
    }

    /** The risk measures against central finite differences of the same dirty price. */
    private static void checkSensitivities(final Bond bond, final DayCounter dayCounter, final Date settlement,
            final double rate, final Compounding compounding) {
        final double shift = 1.0e-4;
        final DoubleUnaryOperator dirtyPrice = y -> BondFunctions.dirtyPrice(bond,
                new InterestRate(y, dayCounter, compounding, SEMIANNUAL), settlement);

        final double price = dirtyPrice.applyAsDouble(rate);
        final double priceUp = dirtyPrice.applyAsDouble(rate + shift);
        final double priceDown = dirtyPrice.applyAsDouble(rate - shift);
        final double expectedDuration = -(priceUp - priceDown) / (2.0 * shift * price);
        final double expectedConvexity = (priceUp - 2.0 * price + priceDown) / (shift * shift * price);

        final InterestRate yield = new InterestRate(rate, dayCounter, compounding, SEMIANNUAL);
        assertEquals(compounding + " modified duration", expectedDuration,
                BondFunctions.duration(bond, yield, Duration.Modified, settlement), 1.0e-7);
        assertEquals(compounding + " convexity", expectedConvexity,
                BondFunctions.convexity(bond, yield, settlement), 1.0e-5);
    }

    @Test
    public void testYieldInFinalCouponPeriod() {
        // The last coupon and the redemption are paid together. The one period left is both the first and the last, so
        // that both conventions give the same simple yield, 1.349867886% also in Excel and Bloomberg.
        final Bond bond = new FixedRateBond(0, 100.0, schedule, new double[] {couponRate}, dayCounter, UNADJUSTED,
                100.0, issue);
        for (final Compounding compounding : new Compounding[] {STC, CTS}) {
            assertEquals(compounding.toString(), 0.013498678862, BondFunctions.yield(bond, cleanPrice, dayCounter,
                    compounding, SEMIANNUAL, settlement), 1.0e-9);
        }
    }

    @Test
    public void testYieldInFinalCouponPeriodWithLateRedemption() {
        // The redemption is paid three days after the last coupon, and these days are a period of their own.
        final Leg leg = new FixedRateLeg(schedule, dayCounter).withNotionals(100.0).withCouponRates(couponRate)
                .withPaymentAdjustment(UNADJUSTED).Leg();
        final Date redemptionDate = maturity.add(3);
        leg.add(new Redemption(100.0, redemptionDate));
        final Bond bond = new Bond(0, new NullCalendar(), 100.0, redemptionDate, issue, leg);

        final double yieldSTC = BondFunctions.yield(bond, cleanPrice, dayCounter, STC, SEMIANNUAL, settlement);
        assertEquals("simple-then-compounded yield", 0.013059382713, yieldSTC, 1.0e-9);
        final double yieldCTS = BondFunctions.yield(bond, cleanPrice, dayCounter, CTS, SEMIANNUAL, settlement);
        assertEquals("compounded-then-simple yield", 0.013079316928, yieldCTS, 1.0e-9);

        checkSensitivities(bond, dayCounter, settlement, yieldSTC, STC);
        checkSensitivities(bond, dayCounter, settlement, yieldCTS, CTS);

        // after the last coupon only the redemption is left
        final Date afterFinalCoupon = new Date(2, Month.June, 2026);
        final double lateSTC = BondFunctions.yield(bond, clean(99.99), dayCounter, STC, SEMIANNUAL,
                afterFinalCoupon);
        assertEquals("simple-then-compounded yield after the final coupon", 0.018251825183, lateSTC, 1.0e-9);
        final double lateCTS = BondFunctions.yield(bond, clean(99.99), dayCounter, CTS, SEMIANNUAL,
                afterFinalCoupon);
        assertTight("compounded-then-simple yield with one interval remaining", lateSTC, lateCTS, 1.0e-12);
    }

    /** A first coupon of a full year, and semiannual coupons after it. */
    private static List<Date> longFirstCouponDates() {
        return List.of(new Date(1, Month.January, 2026), new Date(1, Month.January, 2027),
                new Date(1, Month.July, 2027), new Date(1, Month.January, 2028), new Date(1, Month.July, 2028),
                new Date(1, Month.January, 2029));
    }

    /**
     * The accrued interest, the clean prices, the way back from them to the yield of 5%, and the risk measures. The
     * first guess of the solver is not the solution.
     */
    private static void checkLongFirstCouponBond(final Bond bond, final DayCounter dayCounter, final Date settlement,
            final double expectedAccrued, final double expectedPriceSTC, final double expectedPriceCTS) {
        assertEquals("accrued interest", expectedAccrued, BondFunctions.accruedAmount(bond, settlement), 1.0e-8);
        for (final Compounding compounding : new Compounding[] {STC, CTS}) {
            final double expectedPrice = compounding == STC ? expectedPriceSTC : expectedPriceCTS;
            assertTight(compounding + " price", expectedPrice, BondFunctions.cleanPrice(bond,
                    new InterestRate(0.05, dayCounter, compounding, SEMIANNUAL), settlement), 1.0e-8);
            assertEquals(compounding + " yield", 0.05, BondFunctions.yield(bond, clean(expectedPrice), dayCounter,
                    compounding, SEMIANNUAL, settlement, 1.0e-10, 100, 0.02), 1.0e-9);
            checkSensitivities(bond, dayCounter, settlement, 0.05, compounding);
        }
    }

    @Test
    public void testYieldWithLongFirstCoupon() {
        final Date issue = new Date(1, Month.January, 2026);
        final Bond bond = new FixedRateBond(0, 100.0, new Schedule(longFirstCouponDates()), new double[] {0.05},
                dayCounter, UNADJUSTED, 100.0, issue);

        // At the first coupon date the flows are worth 105. It is w = 2 periods away, so that the prices are
        // 105 / (1 + w*y/2) and 105 * (1 + y/2)^(-w).
        checkLongFirstCouponBond(bond, dayCounter, issue, 0.0, 100.0, 99.9405116002);

        // 90 days later w is 2*275/365: without a tenor the schedule gives no periods to the day counter.
        checkLongFirstCouponBond(bond, dayCounter, new Date(1, Month.April, 2026), 1.2328767123, 99.9552420996,
                99.9320683103);
    }

    @Test
    public void testYieldWithLongFirstCouponAndQuasiPeriods() {
        final Date issue = new Date(1, Month.January, 2026);
        final Schedule schedule = new Schedule(longFirstCouponDates(), new NullCalendar(), UNADJUSTED, UNADJUSTED,
                new Period(SEMIANNUAL), DateGeneration.Rule.Backward, false, List.of(false, true, true, true, true));
        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISMA, schedule);
        final Bond bond = new FixedRateBond(0, 100.0, schedule, new double[] {0.05}, dayCounter, UNADJUSTED, 100.0,
                issue);

        // With the periods of the schedule w is 2*(1 - 90/362).
        checkLongFirstCouponBond(bond, dayCounter, new Date(1, Month.April, 2026), 1.2430939227, 99.9549891444,
                99.9320607612);
    }
}
