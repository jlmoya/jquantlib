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

/*
 Copyright (C) 2013 Peter Caspers
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dJamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Swaptions on Ibor and overnight rates in the {@link Gsr} model, against a simulation of Hull-White and against other
 * engines. The cases that v1.44.1 added to test-suite/gsr.cpp (helpers in lines 66-428, cases from line 757 on), with
 * their inputs and limits.
 */
public class GsrSwaptionsTest {

    private static final Date TODAY = new Date(30, Month.June, 2025);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final VanillaSwap.Type PAYER = VanillaSwap.Type.Payer;
    private static final RateAveraging.Type COMPOUND = RateAveraging.Type.Compound;
    private static final int OWN = Constants.NULL_NATURAL;
    private static final double REVERSION = 0.03;

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Schedule schedule(final Date start, final Date end, final Period tenor, final Calendar calendar) {
        return new Schedule(start, end, tenor, calendar, BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Forward, false);
    }

    /** Zero rates that rise from {@code first} by {@code rise} in the long run. */
    private static Handle<YieldTermStructure> curve(final double first, final double rise, final double speed,
            final int years) {
        final Date[] dates = new Date[years + 1];
        final double[] rates = new double[years + 1];
        dates[0] = TODAY.clone();
        rates[0] = first;
        for (int i = 1; i <= years; ++i) {
            dates[i] = TODAY.add(years(i));
            rates[i] = first + rise * (1.0 - Math.exp(-i / speed));
        }
        return new Handle<YieldTermStructure>(new ZeroCurve(dates, rates, new Actual365Fixed()));
    }

    private static Gsr gsr(final Handle<YieldTermStructure> curve, final double volatility) {
        return new Gsr(curve, List.of(), new double[] { volatility }, REVERSION, 12.0);
    }

    /** As QL_CHECK_CLOSE: the difference in per cent of each of the two numbers. */
    private static void assertClose(final double a, final double b, final double percentage) {
        final double difference = Math.abs(a - b);
        assertTrue(a + " and " + b + " differ by more than " + percentage + " per cent",
                difference <= percentage / 100.0 * Math.min(Math.abs(a), Math.abs(b)));
    }

    private static OvernightIndexedCoupon overnightCoupon(final CashFlow cashFlow) {
        assertTrue("expected overnight coupon", cashFlow instanceof OvernightIndexedCoupon);
        return (OvernightIndexedCoupon) cashFlow;
    }

    //
    // Independent constant-parameter Hull-White reference. The Monte Carlo side does not use Gsr bonds, numeraires or
    // its state process. Here x is the zero-mean Ornstein-Uhlenbeck state under the risk-neutral measure.
    //

    private static double hullWhiteDiscountBond(final YieldTermStructure curve, final double t, final Date maturityDate,
            final double x, final double reversion, final double volatility) {
        final double maturity = curve.timeFromReference(maturityDate);
        final double b = (1.0 - Math.exp(-reversion * (maturity - t))) / reversion;
        final double decay = 1.0 - Math.exp(-reversion * t);
        final double shift = volatility * volatility / (2.0 * reversion * reversion) * decay * decay;
        final double variance =
                volatility * volatility / (4.0 * reversion) * (1.0 - Math.exp(-2.0 * reversion * t));
        return curve.discount(maturity) / curve.discount(t) * Math.exp(-b * x - b * shift - b * b * variance);
    }

    private static double conditionalFloatingRate(final YieldTermStructure curve, final FloatingRateCoupon coupon,
            final double expiry, final double x, final double reversion, final double volatility) {
        final Date first;
        final Date last;
        final double rateAccrualTime;
        if (coupon instanceof final OvernightIndexedCoupon c) {
            final boolean shifted = c.applyObservationShift() && c.fixingDays() > 0;
            final List<Date> accrual = shifted ? c.valueDates() : c.interestDates();
            rateAccrualTime = c.index().dayCounter().yearFraction(accrual.getFirst(), accrual.getLast());
            first = c.valueDates().getFirst();
            last = c.valueDates().getLast();
        } else {
            final IborCoupon c = (IborCoupon) coupon;
            rateAccrualTime = c.spanningTimeIndexMaturity();
            first = c.fixingValueDate();
            last = c.fixingMaturityDate();
        }
        return (hullWhiteDiscountBond(curve, expiry, first, x, reversion, volatility)
                / hullWhiteDiscountBond(curve, expiry, last, x, reversion, volatility) - 1.0) / rateAccrualTime;
    }

    private static double discountedEuropeanSwaptionPayoff(final YieldTermStructure discountCurve,
            final FixedVsFloatingSwap swap, final Date expiry, final double expiryTime, final double x,
            final double pathDiscount, final double reversion, final double volatility) {
        double fixedLegNpv = 0.0;
        for (final CashFlow cashFlow : swap.fixedLeg()) {
            final FixedRateCoupon coupon = (FixedRateCoupon) cashFlow;
            assertTrue("fixed coupon starts before exercise", coupon.accrualStartDate().ge(expiry));
            fixedLegNpv += coupon.amount()
                    * hullWhiteDiscountBond(discountCurve, expiryTime, coupon.date(), x, reversion, volatility);
        }

        final YieldTermStructure forwardingCurve = swap.iborIndex().termStructure().currentLink();
        double floatingLegNpv = 0.0;
        for (final CashFlow cashFlow : swap.floatingLeg()) {
            final FloatingRateCoupon coupon = (FloatingRateCoupon) cashFlow;
            assertTrue("floating coupon starts before exercise", coupon.accrualStartDate().ge(expiry));
            final double rate =
                    conditionalFloatingRate(forwardingCurve, coupon, expiryTime, x, reversion, volatility);
            // A delayed coupon is projected at exercise and discounted from its actual payment date, consistently
            // with the Gsr engine. This deliberately excludes post-exercise payment-delay convexity.
            final double amount =
                    coupon.nominal() * coupon.accrualPeriod() * (coupon.gearing() * rate + coupon.spread());
            floatingLegNpv += amount
                    * hullWhiteDiscountBond(discountCurve, expiryTime, coupon.date(), x, reversion, volatility);
        }

        final double payerNpv = floatingLegNpv - fixedLegNpv;
        return pathDiscount * Math.max(swap.type() == PAYER ? payerNpv : -payerNpv, 0.0);
    }

    private static double hullWhiteMonteCarloEuropeanSwaption(final YieldTermStructure curve, final double reversion,
            final double volatility, final FixedVsFloatingSwap swap, final Date expiry) {
        final int samplePairs = 65536;
        final double expiryTime = curve.timeFromReference(expiry);
        // x_T and the integral of x over [0,T] are sampled jointly from their exact Gaussian distribution, avoiding a
        // time-discretisation error in both the state and the path discount factor.
        final double decay = 1.0 - Math.exp(-reversion * expiryTime);
        final double decay2 = 1.0 - Math.exp(-2.0 * reversion * expiryTime);
        final double varianceX = volatility * volatility / (2.0 * reversion) * decay2;
        final double varianceIntegral = volatility * volatility / (reversion * reversion)
                * (expiryTime - 2.0 * decay / reversion + decay2 / (2.0 * reversion));
        final double covariance = volatility * volatility / (2.0 * reversion * reversion) * decay * decay;
        final double stdDevX = Math.sqrt(varianceX);
        final double integralLoading = covariance / stdDevX;
        final double residualStdDev = Math.sqrt(varianceIntegral - integralLoading * integralLoading);

        final SobolRsg sobol = new SobolRsg(2, 42, SobolRsg.DirectionIntegers.JoeKuoD7);
        final InverseCumulativeNormal inverseNormal = new InverseCumulativeNormal();
        final double discount = curve.discount(expiryTime);
        double sum = 0.0;
        for (int i = 0; i < samplePairs; ++i) {
            final double[] sequence = sobol.nextSequence().value();
            final double z1 = inverseNormal.op(sequence[0]);
            final double z2 = inverseNormal.op(sequence[1]);
            final double x = stdDevX * z1;
            final double integral = integralLoading * z1 + residualStdDev * z2;
            sum += discountedEuropeanSwaptionPayoff(curve, swap, expiry, expiryTime, x,
                    discount * Math.exp(-integral - 0.5 * varianceIntegral), reversion, volatility);
            sum += discountedEuropeanSwaptionPayoff(curve, swap, expiry, expiryTime, -x,
                    discount * Math.exp(integral - 0.5 * varianceIntegral), reversion, volatility);
        }
        return sum / (2.0 * samplePairs);
    }

    private static void checkAgainstMonteCarlo(final Handle<YieldTermStructure> curve, final FixedVsFloatingSwap swap,
            final Date expiry) {
        final double volatility = 0.009;
        final Swaption swaption = new Swaption(swap, new EuropeanExercise(expiry));
        swaption.setPricingEngine(new Gaussian1dSwaptionEngine(gsr(curve, volatility), 128, 8.0));
        final double expected =
                hullWhiteMonteCarloEuropeanSwaption(curve.currentLink(), REVERSION, volatility, swap, expiry);
        assertTrue("the simulation is worth nothing", expected > 0.0);
        assertEquals("Gsr swaption against Monte Carlo", expected, swaption.NPV(), 2.0e-6);
    }

    @Test
    public void testGsrIborSwaptionAgainstMonteCarlo() {
        final Calendar calendar = new Target();
        final Handle<YieldTermStructure> curve = curve(0.02, 0.015, 4.0, 15);
        final IborIndex index = new Euribor6M(curve);
        final Date expiry = calendar.adjust(TODAY.add(years(2)));
        final Date start = calendar.advance(expiry, 2, TimeUnit.Days);
        final Date end = calendar.advance(start, years(5));
        final Schedule fixedSchedule = schedule(start, end, years(1), calendar);
        final Schedule floatingSchedule = schedule(start, end, new Period(6, TimeUnit.Months), calendar);
        final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
        final VanillaSwap probe = new VanillaSwap(PAYER, 1.0, fixedSchedule, 0.0, thirty, floatingSchedule, index, 0.0,
                new Actual360());
        probe.setPricingEngine(new DiscountingSwapEngine(curve));
        checkAgainstMonteCarlo(curve, new VanillaSwap(PAYER, 1.0, fixedSchedule, probe.fairRate(), thirty,
                floatingSchedule, index, 0.0, new Actual360()), expiry);
    }

    private static void checkGsrSofrSwaptionAgainstMonteCarlo(final int paymentLag, final int lookbackDays,
            final boolean applyObservationShift) {
        final Handle<YieldTermStructure> curve = curve(0.02, 0.015, 4.0, 15);
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final Date expiry = calendar.adjust(TODAY.add(years(2)));
        final Date start = calendar.advance(expiry, 10, TimeUnit.Days);
        final Date end = calendar.advance(start, years(5));
        final Schedule schedule = schedule(start, end, years(1), calendar);
        final OvernightIndexedSwap probe = new OvernightIndexedSwap(PAYER, 1.0, schedule, 0.0, new Actual360(), sofr,
                0.0, paymentLag, FOLLOWING, calendar, false, COMPOUND, lookbackDays, 0, applyObservationShift);
        probe.setPricingEngine(new DiscountingSwapEngine(curve));
        final OvernightIndexedSwap swap = new OvernightIndexedSwap(PAYER, 1.0, schedule, probe.fairRate(),
                new Actual360(), sofr, 0.0, paymentLag, FOLLOWING, calendar, false, COMPOUND, lookbackDays, 0,
                applyObservationShift);
        final OvernightIndexedCoupon firstCoupon = overnightCoupon(swap.overnightLeg().getFirst());
        assertTrue("observation period must start after exercise",
                firstCoupon.valueDates().getFirst().gt(expiry));
        final Date expectedRateStart = lookbackDays == OWN ? firstCoupon.accrualStartDate()
                : calendar.advance(firstCoupon.accrualStartDate(), -lookbackDays, TimeUnit.Days);
        assertEquals(expectedRateStart, firstCoupon.valueDates().getFirst());
        assertEquals(calendar.advance(firstCoupon.accrualEndDate(), paymentLag, TimeUnit.Days, FOLLOWING),
                firstCoupon.date());
        checkAgainstMonteCarlo(curve, swap, expiry);
    }

    @Test
    public void testGsrSofrSwaptionAgainstMonteCarlo() {
        checkGsrSofrSwaptionAgainstMonteCarlo(0, OWN, false);
    }

    @Test
    public void testGsrSofrPaymentLagSwaptionAgainstMonteCarlo() {
        checkGsrSofrSwaptionAgainstMonteCarlo(2, OWN, false);
    }

    @Test
    public void testGsrSofrObservationLagSwaptionAgainstMonteCarlo() {
        checkGsrSofrSwaptionAgainstMonteCarlo(0, 5, true);
    }

    @Test
    public void testGsrSofrPaymentAndObservationLagSwaptionAgainstMonteCarlo() {
        checkGsrSofrSwaptionAgainstMonteCarlo(2, 5, true);
    }

    //
    // the ways to observe the fixings
    //

    private static OvernightIndexedSwap observed(final Schedule schedule, final VanillaSwap.Type type,
            final DayCounter fixedDayCounter, final OvernightIndex sofr, final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift) {
        return new OvernightIndexedSwap(type, 1.0, schedule, 0.03, fixedDayCounter, sofr, 0.0, 0, FOLLOWING,
                sofr.fixingCalendar(), false, COMPOUND, lookbackDays, lockoutDays, applyObservationShift);
    }

    private static double value(final FixedVsFloatingSwap swap, final Exercise exercise, final PricingEngine engine) {
        final Swaption swaption = new Swaption(swap, exercise);
        swaption.setPricingEngine(engine);
        return swaption.NPV();
    }

    @Test
    public void testSofrSwaptionObservationConventions() {
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> curve = curve(0.02, 0.015, 3.0, 12);
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final PricingEngine engine = new Gaussian1dSwaptionEngine(gsr(curve, 0.008), 128, 8.0);

        // The exercise date sits two business days before the accrual start, as it does for a real SOFR swaption, so a
        // lookback puts the coupon's first value date on or before the exercise date.
        for (final int gapDays : new int[] { 2, 5 }) {
            final Date expiry = calendar.adjust(TODAY.add(years(2)));
            final Date start = calendar.advance(expiry, gapDays, TimeUnit.Days);
            final Schedule schedule = schedule(start, calendar.advance(start, years(5)), years(1), calendar);
            final Exercise exercise = new EuropeanExercise(expiry);

            // Plain compounding and lookback with observation shift both telescope exactly, so both must price.
            final OvernightIndexedSwap shiftedSwap = observed(schedule, PAYER, dc, sofr, 5, 0, true);
            final OvernightIndexedCoupon shiftedCoupon = overnightCoupon(shiftedSwap.overnightLeg().getFirst());
            final Date firstValueDate = shiftedCoupon.valueDates().getFirst();
            assertTrue(firstValueDate.lt(shiftedCoupon.accrualStartDate()));
            // The lookback is what this test is about: it must reach back past the exercise date, which is the case
            // the projection has to handle.
            assertTrue(firstValueDate.le(expiry));

            final double plainValue = value(observed(schedule, PAYER, dc, sofr, OWN, 0, false), exercise, engine);
            final double shiftedValue = value(shiftedSwap, exercise, engine);
            assertTrue(plainValue > 0.0);
            assertTrue(shiftedValue > 0.0);
            // the lookback moves the underlying forward, so the prices must differ
            assertTrue(Math.abs(shiftedValue - plainValue) > 1.0e-8);

            // Lookback without observation shift and lockout do not telescope exactly; they are approximated by the
            // same endpoint ratio rather than refused, so the engine must still return a finite, positive value.
            for (final double v : new double[] {
                    value(observed(schedule, PAYER, dc, sofr, 5, 0, false), exercise, engine),
                    value(observed(schedule, PAYER, dc, sofr, 5, 2, true), exercise, engine) }) {
                assertTrue(Double.isFinite(v));
                assertTrue(v > 0.0);
            }
        }
    }

    /**
     * Under an observation shift the coupon divides its compounded factor by the year fraction over the shifted value
     * dates, while its amount multiplies by the contractual accrual period. The engine must keep that adjustment,
     * otherwise the underlying of the swaption drifts from the forward swap on periods whose shifted interval has
     * another length. Put-call parity ties the underlying of the engine to the value of the DiscountingSwapEngine.
     */
    @Test
    public void testSofrSwaptionObservationShiftNormalization() {
        final DayCounter dc = new Actual360();
        final Handle<YieldTermStructure> curve = curve(0.02, 0.015, 3.0, 12);
        final YieldTermStructure discounts = curve.currentLink();
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final PricingEngine engine = new Gaussian1dSwaptionEngine(gsr(curve, 0.008), 128, 8.0);
        final int lookback = 5;
        final Period threeMonths = new Period(3, TimeUnit.Months);

        // Use a single 3M period whose observation-shift window is holiday-asymmetric (tau != accrualPeriod), so the
        // normalization error does not cancel across coupons. Place the exercise a few weeks before the accrual start
        // so the first value date stays after expiry (no pre-expiry stub in the check).
        Date expiry = null;
        Schedule schedule = null;
        double bugMagnitude = 0.0;
        for (int week = 26; week < 130 && schedule == null; ++week) {
            final Date s = calendar.advance(TODAY, week, TimeUnit.Weeks);
            final Date e = calendar.advance(s, threeMonths);
            final Date ex = calendar.advance(s, -3, TimeUnit.Weeks);
            final Schedule candidate = schedule(s, e, threeMonths, calendar);
            final OvernightIndexedCoupon c = overnightCoupon(
                    observed(candidate, PAYER, dc, sofr, lookback, 0, true).overnightLeg().getFirst());
            final Date first = c.valueDates().getFirst();
            final Date last = c.valueDates().getLast();
            final double ap = c.accrualPeriod();
            final double tau = dc.yearFraction(first, last);
            if (Math.abs(ap - tau) > 1.0e-3 && first.gt(ex)) {
                final double cfm1 = discounts.discount(first) / discounts.discount(last) - 1.0;
                bugMagnitude = Math.abs(cfm1 * (1.0 - ap / tau) * discounts.discount(c.date()));
                expiry = ex;
                schedule = candidate;
            }
        }
        assertFalse("no such period", schedule == null);
        // the chosen period must actually exercise the bug, else the test is vacuous
        assertTrue(bugMagnitude > 5.0e-5);

        final Exercise exercise = new EuropeanExercise(expiry);
        final OvernightIndexedSwap forwardSwap = observed(schedule, PAYER, dc, sofr, lookback, 0, true);
        forwardSwap.setPricingEngine(new DiscountingSwapEngine(curve));

        // Put-call parity: payer - receiver = value of the forward payer swap. The wrong normalization misses this by
        // about bugMagnitude, so require a tight match.
        final double parity = value(observed(schedule, PAYER, dc, sofr, lookback, 0, true), exercise, engine)
                - value(observed(schedule, VanillaSwap.Type.Receiver, dc, sofr, lookback, 0, true), exercise, engine);
        assertEquals("observation-shifted underlying, bug magnitude " + bugMagnitude, forwardSwap.NPV(), parity,
                1.0e-5);
    }

    /**
     * A VanillaSwap always has Ibor coupons, also on an overnight index. The engine must project each of them from its
     * single fixing instead of compounding over the whole period.
     */
    @Test
    public void testOvernightIndexUnderlyingWithIborCoupons() {
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.03, dc));
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final Date expiry = calendar.adjust(TODAY.add(years(2)));
        final Date start = calendar.advance(expiry, 2, TimeUnit.Days);
        final Schedule schedule = schedule(start, calendar.advance(start, years(5)), years(1), calendar);
        final VanillaSwap payerSwap =
                new VanillaSwap(PAYER, 1.0, schedule, 0.03, dc, schedule, sofr, 0.0, dc);
        assertFalse(payerSwap.floatingLeg().getFirst() instanceof OvernightIndexedCoupon);

        // Build an otherwise identical one-day Ibor index. Both swaps contain the same Ibor coupons and must therefore
        // take the same path; a decision on the type of the index would compound over each annual period.
        final IborIndex oneDayIndex = new IborIndex("SOFR-like", new Period(1, TimeUnit.Days), sofr.fixingDays(),
                sofr.currency(), calendar, FOLLOWING, false, sofr.dayCounter(), curve);
        final VanillaSwap referenceSwap =
                new VanillaSwap(PAYER, 1.0, schedule, 0.03, dc, schedule, oneDayIndex, 0.0, dc);

        final Exercise exercise = new EuropeanExercise(expiry);
        final PricingEngine engine = new Gaussian1dSwaptionEngine(gsr(curve, 0.008), 128, 8.0);
        assertTight("Ibor coupons on SOFR", value(referenceSwap, exercise, engine), value(payerSwap, exercise, engine), 1.0e-10);
    }

    //
    // payment lag
    //

    private static double value(final NonstandardSwap swap, final Exercise exercise, final Gsr gsr,
            final Handle<YieldTermStructure> curve) {
        final NonstandardSwaption swaption = new NonstandardSwaption(swap, exercise);
        swaption.setPricingEngine(
                new Gaussian1dNonstandardSwaptionEngine(gsr, 128, 8.0, true, false, new Handle<Quote>(), curve));
        return swaption.NPV();
    }

    private static double[] twice(final double[] xs) {
        return Arrays.stream(xs).map(x -> 2.0 * x).toArray();
    }

    @Test
    public void testSofrSwaptionPaymentLag() {
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> curve = curve(0.025, 0.01, 3.0, 12);
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final Date expiry = calendar.adjust(TODAY.add(years(3)));
        final Date start = calendar.advance(expiry, 2, TimeUnit.Days);
        final Schedule schedule = schedule(start, calendar.advance(start, years(5)), years(1), calendar);

        final PricingEngine discountingEngine = new DiscountingSwapEngine(curve);
        final OvernightIndexedSwap probe =
                new OvernightIndexedSwap(PAYER, 1.0, schedule, 0.0, dc, sofr, 0.0, 2, FOLLOWING, calendar);
        probe.setPricingEngine(discountingEngine);
        final OvernightIndexedSwap swap = new OvernightIndexedSwap(PAYER, 1.0, schedule, probe.fairRate(), dc, sofr,
                0.0, 2, FOLLOWING, calendar);
        swap.setPricingEngine(discountingEngine);
        assertTight(0.0, swap.NPV(), 1.0e-12);

        for (final CashFlow cashFlow : swap.overnightLeg()) {
            final OvernightIndexedCoupon coupon = overnightCoupon(cashFlow);
            assertEquals(calendar.advance(coupon.accrualEndDate(), 2, TimeUnit.Days, FOLLOWING), coupon.date());
            assertTrue(coupon.date().gt(coupon.accrualEndDate()));
        }

        final Gsr gsr = gsr(curve, 0.008);
        final Exercise exercise = new EuropeanExercise(expiry);
        final double gaussian = value(swap, exercise, new Gaussian1dSwaptionEngine(gsr, 128, 8.0));
        final double gaussianJamshidian = value(swap, exercise, new Gaussian1dJamshidianSwaptionEngine(gsr));
        assertClose(gaussianJamshidian, gaussian, 0.2);

        // Conversion to a NonstandardSwap must preserve the payment lag, and the nonstandard Gaussian engine must
        // reproduce the standard engine.
        final NonstandardSwap nonstandardSwap = new NonstandardSwap(swap);
        nonstandardSwap.setPricingEngine(discountingEngine);
        assertEquals(2, nonstandardSwap.paymentLag());
        assertTight(swap.NPV(), nonstandardSwap.NPV(), 1.0e-12);
        assertClose(value(nonstandardSwap, exercise, gsr, curve), gaussian, 0.2);

        // Exercise the same path with variable notionals and margins.
        final int coupons = schedule.size() - 1;
        final double[] fixedNominals = new double[coupons];
        final double[] floatingNominals = new double[coupons];
        final double[] fixedRates = new double[coupons];
        final double[] gearings = new double[coupons];
        final double[] spreads = new double[coupons];
        for (int i = 0; i < coupons; ++i) {
            fixedNominals[i] = 1.0 - 0.05 * i;
            floatingNominals[i] = 1.0 - 0.04 * i;
            fixedRates[i] = probe.fairRate();
            gearings[i] = 1.0;
            spreads[i] = 0.0001 * i;
        }
        final NonstandardSwap variableSwap = new NonstandardSwap(PAYER, fixedNominals, floatingNominals, schedule,
                fixedRates, dc, schedule, sofr, gearings, spreads, dc, false, false, FOLLOWING, 2, calendar);
        variableSwap.setPricingEngine(discountingEngine);
        assertTrue(Double.isFinite(variableSwap.NPV()));
        for (final CashFlow cashFlow : variableSwap.floatingLeg()) {
            final OvernightIndexedCoupon coupon = overnightCoupon(cashFlow);
            assertEquals(calendar.advance(coupon.accrualEndDate(), 2, TimeUnit.Days, FOLLOWING), coupon.date());
        }
        final double payerValue = value(variableSwap, exercise, gsr, curve);
        assertTrue(Double.isFinite(payerValue));
        assertTrue(payerValue >= 0.0);

        // Twice the nominals are worth twice as much, exactly; the two prices come from separate integrations, so the
        // check is relative but not at roundoff level.
        final NonstandardSwap scaledSwap = new NonstandardSwap(PAYER, twice(fixedNominals), twice(floatingNominals),
                schedule, fixedRates, dc, schedule, sofr, gearings, spreads, dc, false, false, FOLLOWING, 2, calendar);
        assertClose(value(scaledSwap, exercise, gsr, curve), 2.0 * payerValue, 1.0e-6);
    }
}
