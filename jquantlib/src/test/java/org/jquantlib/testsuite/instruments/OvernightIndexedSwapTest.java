/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Aonia;
import org.jquantlib.indexes.ibor.Corra;
import org.jquantlib.indexes.ibor.Destr;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.FedFunds;
import org.jquantlib.indexes.ibor.Kofr;
import org.jquantlib.indexes.ibor.Nzocr;
import org.jquantlib.indexes.ibor.Saron;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.indexes.ibor.Swestr;
import org.jquantlib.indexes.ibor.Tonar;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Rounding;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.LogCubic;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.interpolations.factories.MonotonicLogCubic;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.Flag;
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
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

/** Port of {@code test-suite/overnightindexedswap.cpp}, with the data and tolerances of C++. */
public class OvernightIndexedSwapTest {

    private static final Period[] LENGTHS = { years(1), years(2), years(5), years(10), years(20) };
    private static final double[] SPREADS = { -0.001, -0.01, 0.0, 0.01, 0.001 };

    private record Datum(int settlementDays, Period term, double rate) {
        Datum(final int settlementDays, final int n, final TimeUnit unit, final double rate) {
            this(settlementDays, new Period(n, unit), rate);
        }

        Handle<Quote> quote() {
            return new Handle<>(new SimpleQuote(rate));
        }
    }

    /** The deposits of C++ with a term of at most two days: its test does not use the others. */
    private static final Datum[] DEPOSITS = {
        new Datum(0, 1, TimeUnit.Days, 0.01 * 1.10),
        new Datum(1, 1, TimeUnit.Days, 0.01 * 1.10)
    };

    private static final Datum[] ESTR_SWAPS = {
        new Datum(2,  1, TimeUnit.Weeks, 0.01 * 1.245),
        new Datum(2,  2, TimeUnit.Weeks, 0.01 * 1.269),
        new Datum(2,  3, TimeUnit.Weeks, 0.01 * 1.277),
        new Datum(2,  1, TimeUnit.Months, 0.01 * 1.281),
        new Datum(2,  2, TimeUnit.Months, 0.01 * 1.18),
        new Datum(2,  3, TimeUnit.Months, 0.01 * 1.143),
        new Datum(2,  4, TimeUnit.Months, 0.01 * 1.125),
        new Datum(2,  5, TimeUnit.Months, 0.01 * 1.116),
        new Datum(2,  6, TimeUnit.Months, 0.01 * 1.111),
        new Datum(2,  7, TimeUnit.Months, 0.01 * 1.109),
        new Datum(2,  8, TimeUnit.Months, 0.01 * 1.111),
        new Datum(2,  9, TimeUnit.Months, 0.01 * 1.117),
        new Datum(2, 10, TimeUnit.Months, 0.01 * 1.129),
        new Datum(2, 11, TimeUnit.Months, 0.01 * 1.141),
        new Datum(2, 12, TimeUnit.Months, 0.01 * 1.153),
        new Datum(2, 15, TimeUnit.Months, 0.01 * 1.218),
        new Datum(2, 18, TimeUnit.Months, 0.01 * 1.308),
        new Datum(2, 21, TimeUnit.Months, 0.01 * 1.407),
        new Datum(2,  2, TimeUnit.Years, 0.01 * 1.510),
        new Datum(2,  3, TimeUnit.Years, 0.01 * 1.916),
        new Datum(2,  4, TimeUnit.Years, 0.01 * 2.254),
        new Datum(2,  5, TimeUnit.Years, 0.01 * 2.523),
        new Datum(2,  6, TimeUnit.Years, 0.01 * 2.746),
        new Datum(2,  7, TimeUnit.Years, 0.01 * 2.934),
        new Datum(2,  8, TimeUnit.Years, 0.01 * 3.092),
        new Datum(2,  9, TimeUnit.Years, 0.01 * 3.231),
        new Datum(2, 10, TimeUnit.Years, 0.01 * 3.380),
        new Datum(2, 11, TimeUnit.Years, 0.01 * 3.457),
        new Datum(2, 12, TimeUnit.Years, 0.01 * 3.544),
        new Datum(2, 15, TimeUnit.Years, 0.01 * 3.702),
        new Datum(2, 20, TimeUnit.Years, 0.01 * 3.703),
        new Datum(2, 25, TimeUnit.Years, 0.01 * 3.541),
        new Datum(2, 30, TimeUnit.Years, 0.01 * 3.369)
    };

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period days(final int n) {
        return new Period(n, TimeUnit.Days);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static void assertRefused(final String text, final org.junit.function.ThrowingRunnable action) {
        final String message = assertThrows(LibraryException.class, action).getMessage();
        assertTrue(message, message.contains(text));
    }

    private static final class CommonVars {
        final Date today = new Date(5, Month.February, 2009);
        final double nominal = 100.0;
        final RelinkableHandle<YieldTermStructure> estrTermStructure = new RelinkableHandle<>();
        final OvernightIndex estrIndex = new Estr(estrTermStructure);
        final Calendar calendar = estrIndex.fixingCalendar();
        final Date settlement;

        CommonVars() {
            new Settings().setEvaluationDate(today);
            settlement = calendar.advance(today, days(2), BusinessDayConvention.Following);
            estrTermStructure.linkTo(new FlatForward(today, 0.05, new Actual365Fixed()));
        }

        OvernightIndexedSwap makeSwap(final Period length, final double fixedRate, final double spread,
                final boolean telescopicValueDates) {
            return makeSwap(length, fixedRate, spread, telescopicValueDates, settlement, 0,
                    RateAveraging.Type.Compound);
        }

        OvernightIndexedSwap makeSwap(final Period length, final double fixedRate, final double spread,
                final boolean telescopicValueDates, final Date effectiveDate, final int paymentLag,
                final RateAveraging.Type averagingMethod) {
            return makeSwap(length, fixedRate, spread, telescopicValueDates, effectiveDate, paymentLag,
                    averagingMethod, null);
        }

        OvernightIndexedSwap makeSwap(final Period length, final double fixedRate, final double spread,
                final boolean telescopicValueDates, final Date effectiveDate, final int paymentLag,
                final RateAveraging.Type averagingMethod, final Integer roundingPrecision) {
            return new MakeOIS(length, estrIndex)
                    .withFixedRate(fixedRate)
                    .withEffectiveDate(effectiveDate)
                    .withOvernightLegSpread(spread)
                    .withNominal(nominal)
                    .withPaymentLag(paymentLag)
                    .withDiscountingTermStructure(estrTermStructure)
                    .withTelescopicValueDates(telescopicValueDates)
                    .withAveragingMethod(averagingMethod)
                    .withRoundingPrecision(roundingPrecision)
                    .value();
        }

        OvernightIndexedSwap makeSwapWithLookback(final Period length, final double fixedRate,
                final int paymentLag, final int lookbackDays, final int lockoutDays,
                final boolean applyObservationShift, final boolean telescopicValueDates) {
            return new MakeOIS(length, estrIndex, fixedRate, days(0))
                    .withEffectiveDate(settlement)
                    .withNominal(nominal)
                    .withPaymentLag(paymentLag)
                    .withDiscountingTermStructure(estrTermStructure)
                    .withLookbackDays(lookbackDays)
                    .withLockoutDays(lockoutDays)
                    .withObservationShift(applyObservationShift)
                    .withTelescopicValueDates(telescopicValueDates)
                    .value();
        }
    }

    private static OISRateHelper estrHelper(final Datum datum, final OvernightIndex estr,
            final boolean telescopicValueDates, final int paymentLag, final RateAveraging.Type averagingMethod,
            final int lookbackDays, final int lockoutDays, final boolean applyObservationShift,
            final FloatingRateCouponPricer pricer) {
        return new OISRateHelper(datum.settlementDays, datum.term, datum.quote(), estr,
                new Handle<YieldTermStructure>(), telescopicValueDates, paymentLag, BusinessDayConvention.Following,
                Frequency.Annual, new Calendar(), days(0), quote(0.0), Pillar.Choice.LastRelevantDate, new Date(),
                averagingMethod, null, null, new Calendar(), lookbackDays, lockoutDays, applyObservationShift, pricer,
                DateGeneration.Rule.Backward, new Calendar(), BusinessDayConvention.ModifiedFollowing);
    }

    private static PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> logLinearDiscountCurve(
            final Date today, final List<RateHelper> helpers) {
        return new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                IterativeBootstrap.class, today, helpers.toArray(new RateHelper[0]), new Actual365Fixed());
    }

    private static PiecewiseYieldCurve<ForwardRate, BackwardFlat, IterativeBootstrap> flatForwardsCurve(
            final Date today, final List<RateHelper> helpers) {
        return new PiecewiseYieldCurve<ForwardRate, BackwardFlat, IterativeBootstrap>(ForwardRate.class,
                BackwardFlat.class, IterativeBootstrap.class, today, helpers.toArray(new RateHelper[0]),
                new Actual365Fixed());
    }

    private static void checkBootstrap(final boolean telescopicValueDates, final RateAveraging.Type averagingMethod,
            final double tolerance) {
        final CommonVars vars = new CommonVars();
        final int paymentLag = 2;
        final List<RateHelper> helpers = new ArrayList<>();
        final IborIndex euribor3m = new Euribor3M();
        final OvernightIndex estr = new Estr();
        for (final Datum datum : DEPOSITS) {
            helpers.add(new DepositRateHelper(datum.quote(), datum.term, datum.settlementDays,
                    euribor3m.fixingCalendar(), euribor3m.businessDayConvention(), euribor3m.endOfMonth(),
                    euribor3m.dayCounter()));
        }
        for (final Datum datum : ESTR_SWAPS) {
            helpers.add(estrHelper(datum, estr, telescopicValueDates, paymentLag, averagingMethod,
                    Constants.NULL_NATURAL, 0, false, null));
        }
        vars.estrTermStructure.linkTo(logLinearDiscountCurve(vars.today, helpers));

        for (final Datum datum : ESTR_SWAPS) {
            // telescopic value dates in the bootstrap against non telescopic ones here
            final OvernightIndexedSwap swap = vars.makeSwap(datum.term, 0.0, 0.0, false, vars.settlement, paymentLag,
                    averagingMethod);
            assertEquals("curve inconsistency: " + datum.term, datum.rate, swap.fairRate(), tolerance);
        }
    }

    @Test
    public void testFairRate() {
        final CommonVars vars = new CommonVars();
        for (final Period length : LENGTHS) {
            for (final double spread : SPREADS) {
                final String what = length + ", spread " + spread;
                final double fairRate = vars.makeSwap(length, 0.0, spread, false).fairRate();
                assertEquals("fair rates: " + what, fairRate, vars.makeSwap(length, 0.0, spread, true).fairRate(),
                        1.0e-10);
                final OvernightIndexedSwap swap = vars.makeSwap(length, fairRate, spread, false);
                assertEquals("implied rate, non telescopic: " + what, 0.0, swap.NPV(), 1.0e-10);
                assertEquals("implied rate, telescopic: " + what, 0.0,
                        vars.makeSwap(length, swap.fairRate(), spread, true).NPV(), 1.0e-10);
            }
        }
    }

    @Test
    public void testFairSpread() {
        final CommonVars vars = new CommonVars();
        for (final Period length : LENGTHS) {
            for (final double rate : new double[] { 0.04, 0.05, 0.06, 0.07 }) {
                final String what = length + ", rate " + rate;
                final double fairSpread = vars.makeSwap(length, rate, 0.0, false).fairSpread();
                assertEquals("fair spreads: " + what, fairSpread, vars.makeSwap(length, rate, 0.0, true).fairSpread(),
                        1.0e-10);
                assertEquals("implied spread, non telescopic: " + what, 0.0,
                        vars.makeSwap(length, rate, fairSpread, false).NPV(), 1.0e-10);
                assertEquals("implied spread, telescopic: " + what, 0.0,
                        vars.makeSwap(length, rate, fairSpread, true).NPV(), 1.0e-10);
            }
        }
    }

    @Test
    public void testCachedValue() {
        final CommonVars vars = new CommonVars();
        final double flat = 0.05;
        vars.estrTermStructure.linkTo(new FlatForward(vars.settlement, flat, new Actual360()));
        final double fixedRate = Math.exp(flat) - 1;
        final double cachedNPV = 0.001730450147;
        assertEquals("non telescopic value dates", cachedNPV,
                vars.makeSwap(years(1), fixedRate, 0.0, false).NPV(), 1.0e-11);
        assertEquals("telescopic value dates", cachedNPV,
                vars.makeSwap(years(1), fixedRate, 0.0, true).NPV(), 1.0e-11);
    }

    @Test
    public void testBaseBootstrap() {
        checkBootstrap(false, RateAveraging.Type.Compound, 1.0e-8);
    }

    @Test
    public void testBootstrapWithArithmeticAverage() {
        checkBootstrap(false, RateAveraging.Type.Simple, 1.0e-8);
    }

    @Test
    public void testBootstrapWithTelescopicDates() {
        checkBootstrap(true, RateAveraging.Type.Compound, 1.0e-8);
    }

    /** The tolerance is that of C++: the approximation leaves out the convexity correction. */
    @Test
    public void testBootstrapWithTelescopicDatesAndArithmeticAverage() {
        checkBootstrap(true, RateAveraging.Type.Simple, 1.0e-5);
    }

    @Test
    public void testBootstrapWithCustomPricer() {
        final CommonVars vars = new CommonVars();
        final int paymentLag = 2;
        final FloatingRateCouponPricer pricer = new ArithmeticAveragedOvernightIndexedCouponPricer(0.02, 0.15, true);
        final OvernightIndex estr = new Estr();
        final List<RateHelper> helpers = new ArrayList<>();
        for (final Datum datum : ESTR_SWAPS) {
            helpers.add(estrHelper(datum, estr, false, paymentLag, RateAveraging.Type.Simple, Constants.NULL_NATURAL,
                    0, false, pricer));
        }
        vars.estrTermStructure.linkTo(logLinearDiscountCurve(vars.today, helpers));

        for (final Datum datum : ESTR_SWAPS) {
            final OvernightIndexedSwap swap = vars.makeSwap(datum.term, 0.0, 0.0, false, vars.settlement, paymentLag,
                    RateAveraging.Type.Simple);
            CashFlows.setCouponPricer(swap.overnightLeg(), pricer);
            assertEquals("curve inconsistency: " + datum.term, datum.rate, swap.fairRate(), 1.0e-8);
        }
    }

    private static void checkBootstrapWithLookback(final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift, final boolean telescopicValueDates, final int paymentLag) {
        final CommonVars vars = new CommonVars();
        final OvernightIndex estr = new Estr();
        final List<RateHelper> helpers = new ArrayList<>();
        for (final Datum datum : ESTR_SWAPS) {
            helpers.add(estrHelper(datum, estr, telescopicValueDates, paymentLag, RateAveraging.Type.Compound,
                    lookbackDays, lockoutDays, applyObservationShift, null));
        }
        vars.estrTermStructure.linkTo(flatForwardsCurve(vars.today, helpers));

        for (final Datum datum : ESTR_SWAPS) {
            final OvernightIndexedSwap swap = vars.makeSwapWithLookback(datum.term, 0.0, paymentLag, lookbackDays,
                    lockoutDays, applyObservationShift, telescopicValueDates);
            assertEquals("curve inconsistency: " + datum.term, datum.rate, swap.fairRate(), 1e-8);
        }
    }

    @Test
    public void testBootstrapWithLookbackDays() {
        checkBootstrapWithLookback(2, 0, false, false, 2);
        assertRefused("Telescopic formula cannot be applied", () -> checkBootstrapWithLookback(2, 0, false, true, 2));
    }

    @Test
    public void testBootstrapWithLookbackDaysAndShift() {
        checkBootstrapWithLookback(2, 0, true, false, 2);
        checkBootstrapWithLookback(2, 0, true, true, 2);
    }

    @Test
    public void testBootstrapWithLockoutDays() {
        checkBootstrapWithLookback(2, 2, false, false, 0);
        assertRefused("Telescopic formula cannot be applied", () -> checkBootstrapWithLookback(2, 2, false, true, 0));
    }

    @Test
    public void testBootstrapWithLockoutDaysAndShift() {
        checkBootstrapWithLookback(2, 2, true, false, 0);
        checkBootstrapWithLookback(2, 2, true, true, 0);
    }

    @Test
    public void testSeasonedSwaps() {
        final CommonVars vars = new CommonVars();
        final Date effectiveDate = new Date(2, Month.February, 2009);
        // fake fixing values
        vars.estrIndex.addFixing(new Date(2, Month.February, 2009), 0.0010);
        vars.estrIndex.addFixing(new Date(3, Month.February, 2009), 0.0011);
        vars.estrIndex.addFixing(new Date(4, Month.February, 2009), 0.0012);
        vars.estrIndex.addFixing(new Date(5, Month.February, 2009), 0.0013);

        for (final Period length : LENGTHS) {
            for (final double spread : SPREADS) {
                assertEquals("telescopic value dates: " + length + ", spread " + spread,
                        vars.makeSwap(length, 0.0, spread, false, effectiveDate, 0, RateAveraging.Type.Compound).NPV(),
                        vars.makeSwap(length, 0.0, spread, true, effectiveDate, 0, RateAveraging.Type.Compound).NPV(),
                        1.0e-10);
            }
        }
    }

    /** The bootstrap failed in version 1.16. */
    @Test
    public void testBootstrapRegression() {
        final Datum[] data = {
            new Datum(0,  1, TimeUnit.Days, 0.0066),
            new Datum(2,  1, TimeUnit.Weeks, 0.006445),
            new Datum(2,  2, TimeUnit.Weeks, 0.006455),
            new Datum(2,  3, TimeUnit.Weeks, 0.00645),
            new Datum(2,  1, TimeUnit.Months, 0.00675),
            new Datum(2,  2, TimeUnit.Months, 0.007),
            new Datum(2,  3, TimeUnit.Months, 0.00724),
            new Datum(2,  4, TimeUnit.Months, 0.007533),
            new Datum(2,  5, TimeUnit.Months, 0.00785),
            new Datum(2,  6, TimeUnit.Months, 0.00814),
            new Datum(2,  9, TimeUnit.Months, 0.00889),
            new Datum(2,  1, TimeUnit.Years, 0.00967),
            new Datum(2,  2, TimeUnit.Years, 0.01221),
            new Datum(2,  3, TimeUnit.Years, 0.01413),
            new Datum(2,  4, TimeUnit.Years, 0.01555),
            new Datum(2,  5, TimeUnit.Years, 0.01672),
            new Datum(2, 10, TimeUnit.Years, 0.02005),
            new Datum(2, 12, TimeUnit.Years, 0.0208),
            new Datum(2, 15, TimeUnit.Years, 0.02152),
            new Datum(2, 20, TimeUnit.Years, 0.02215),
            new Datum(2, 25, TimeUnit.Years, 0.02233),
            new Datum(2, 30, TimeUnit.Years, 0.02234),
            new Datum(2, 40, TimeUnit.Years, 0.02233)
        };
        new Settings().setEvaluationDate(new Date(21, Month.February, 2017));

        final OvernightIndex index = new FedFunds();
        final RateHelper[] helpers = new RateHelper[data.length];
        helpers[0] = new DepositRateHelper(data[0].rate, data[0].term, index.fixingDays(), index.fixingCalendar(),
                index.businessDayConvention(), index.endOfMonth(), index.dayCounter());
        for (int i = 1; i < data.length; ++i) {
            helpers[i] = new OISRateHelper(data[i].settlementDays, data[i].term, data[i].quote(), index,
                    new Handle<YieldTermStructure>(), false, 2, BusinessDayConvention.Following, Frequency.Annual,
                    new Calendar(), days(0), quote(0.0),
                    // this bootstrap fails with the default choice LastRelevantDate
                    Pillar.Choice.MaturityDate, new Date(), RateAveraging.Type.Compound);
        }
        final YieldTermStructure curve = new PiecewiseYieldCurve<Discount, LogCubic, IterativeBootstrap>(
                Discount.class, LogCubic.class, IterativeBootstrap.class, 0,
                new UnitedStates(UnitedStates.Market.GOVERNMENTBOND), helpers, new Actual365Fixed(),
                new MonotonicLogCubic());
        curve.discount(1.0);
    }

    /** The bootstrap failed in version 1.31. */
    @Test
    public void test131BootstrapRegression() {
        new Settings().setEvaluationDate(new Date(11, Month.December, 2012));
        final OvernightIndex estr = new Estr();
        final RateHelper[] helpers = {
            new OISRateHelper(2, new Period(1, TimeUnit.Weeks), quote(0.070 / 100), estr),
            new OISRateHelper(new Date(16, Month.January, 2013), new Date(13, Month.February, 2013),
                    quote(0.046 / 100), estr)
        };
        final PiecewiseYieldCurve<ForwardRate, BackwardFlat, IterativeBootstrap> curve =
                new PiecewiseYieldCurve<ForwardRate, BackwardFlat, IterativeBootstrap>(ForwardRate.class,
                        BackwardFlat.class, IterativeBootstrap.class, 0, new Target(), helpers, new Actual365Fixed());
        assertEquals(3, curve.nodes().size());
    }

    @Test
    public void testBootstrapWithDifferentCalendars() {
        final Date today = new Date(10, Month.April, 2025);
        new Settings().setEvaluationDate(today);
        final Datum[] data = {
            new Datum(2, 1, TimeUnit.Years, 0.037755),
            new Datum(2, 2, TimeUnit.Years, 0.034115),
            new Datum(2, 3, TimeUnit.Years, 0.033417)
        };
        final OvernightIndex index = new Sofr();
        final Calendar calendar = new UnitedStates(UnitedStates.Market.FederalReserve);
        final List<RateHelper> helpers = new ArrayList<>();
        for (final Datum datum : data) {
            helpers.add(new OISRateHelper(datum.settlementDays, datum.term, datum.quote(), index,
                    new Handle<YieldTermStructure>(), false, 0, BusinessDayConvention.Following, Frequency.Annual,
                    calendar, days(0), quote(0.0), Pillar.Choice.LastRelevantDate, new Date(),
                    RateAveraging.Type.Compound, null, null, calendar, Constants.NULL_NATURAL, 0, false, null,
                    DateGeneration.Rule.Backward, calendar, BusinessDayConvention.ModifiedFollowing));
        }
        // Good Friday; holiday for SOFR but not for Federal Reserve
        assertEquals(new Date(14, Month.April, 2028), helpers.get(2).maturityDate());
        // end of last fixing
        assertEquals(new Date(17, Month.April, 2028), helpers.get(2).latestRelevantDate());

        assertEquals(4, flatForwardsCurve(today, helpers).nodes().size());
    }

    @Test
    public void testConstructorsAndNominals() {
        final CommonVars vars = new CommonVars();
        final Date spot = vars.calendar.advance(vars.today, days(2));
        final double nominal = 100000.0;
        final double[] constant = { nominal };
        final double[] amortizing = { nominal, nominal / 2 };

        final Schedule schedule = schedule(vars, spot, Frequency.Annual);
        final OvernightIndexedSwap ois1 = new OvernightIndexedSwap(VanillaSwap.Type.Payer, nominal, schedule, 0.03,
                new Actual360(), vars.estrIndex);
        checkSchedules(ois1, years(1), Frequency.Annual);
        assertEquals(nominal, ois1.nominal(), 0.0);
        checkNominals(ois1, constant, constant, constant);

        final OvernightIndexedSwap ois2 = new OvernightIndexedSwap(VanillaSwap.Type.Payer, amortizing, schedule, 0.03,
                new Actual360(), vars.estrIndex);
        checkSchedules(ois2, years(1), Frequency.Annual);
        assertRefused("nominal is not constant", ois2::nominal);
        checkNominals(ois2, amortizing, amortizing, amortizing);

        final Schedule overnightSchedule = schedule(vars, spot, Frequency.Semiannual);
        final OvernightIndexedSwap ois3 = new OvernightIndexedSwap(VanillaSwap.Type.Payer, nominal, schedule, 0.03,
                new Actual360(), overnightSchedule, vars.estrIndex, 0.0, 0, BusinessDayConvention.Following,
                new Calendar(), false, RateAveraging.Type.Compound);
        checkSchedules(ois3, months(6), Frequency.Semiannual);
        assertEquals(nominal, ois3.nominal(), 0.0);
        checkNominals(ois3, constant, constant, constant);

        final double[] overnightNominals = { nominal, nominal, nominal / 2, nominal / 2 };
        final OvernightIndexedSwap ois4 = new OvernightIndexedSwap(VanillaSwap.Type.Payer, amortizing, schedule, 0.03,
                new Actual360(), overnightNominals, overnightSchedule, vars.estrIndex);
        checkSchedules(ois4, months(6), Frequency.Semiannual);
        assertRefused("nominal is not constant", ois4::nominal);
        assertRefused("different nominals", ois4::nominals);
        assertArrayEquals(amortizing, ois4.fixedNominals(), 0.0);
        assertArrayEquals(overnightNominals, ois4.overnightNominals(), 0.0);
    }

    private static Schedule schedule(final CommonVars vars, final Date spot, final Frequency frequency) {
        return new MakeSchedule().from(spot).to(vars.calendar.advance(spot, years(2))).withCalendar(vars.calendar)
                .withFrequency(frequency).schedule();
    }

    private static void checkSchedules(final OvernightIndexedSwap swap, final Period overnightTenor,
            final Frequency paymentFrequency) {
        assertEquals(years(1), swap.fixedSchedule().tenor());
        assertEquals(overnightTenor, swap.overnightSchedule().tenor());
        assertEquals(paymentFrequency, swap.paymentFrequency());
    }

    private static void checkNominals(final OvernightIndexedSwap swap, final double[] nominals,
            final double[] fixedNominals, final double[] overnightNominals) {
        assertArrayEquals(nominals, swap.nominals(), 0.0);
        assertArrayEquals(fixedNominals, swap.fixedNominals(), 0.0);
        assertArrayEquals(overnightNominals, swap.overnightNominals(), 0.0);
    }

    /** A flat curve that moves with the evaluation date. */
    private static YieldTermStructure floatingFlatRate(final double rate) {
        return new FlatForward(0, new NullCalendar(), rate, new Actual360());
    }

    @Test
    public void testNotifications() {
        final CommonVars vars = new CommonVars();
        final Date spot = vars.calendar.advance(vars.today, days(2));
        final RelinkableHandle<YieldTermStructure> forecast = new RelinkableHandle<>(floatingFlatRate(0.02));
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>(floatingFlatRate(0.02));

        final OvernightIndexedSwap ois = new OvernightIndexedSwap(VanillaSwap.Type.Payer, 100000.0,
                schedule(vars, spot, Frequency.Annual), 0.03, new Actual360(), new Estr(forecast));
        ois.setPricingEngine(new DiscountingSwapEngine(discount));
        ois.NPV();

        final Flag flag = new Flag();
        ois.addObserver(flag);
        flag.lower();
        forecast.linkTo(floatingFlatRate(0.03));
        assertTrue("OIS was not notified of curve change", flag.isUp());
    }

    @Test
    public void testMakeOISDefaultSettlementDays() {
        final Date today = new Date(12, Month.May, 2025);
        new Settings().setEvaluationDate(today);

        final Map<String, OvernightIndex> indices = new LinkedHashMap<>();
        indices.put("SONIA", new Sonia());
        indices.put("CORRA", new Corra());
        indices.put("EONIA", new Eonia());
        indices.put("ESTR", new Estr());
        indices.put("FedFunds", new FedFunds());
        indices.put("SOFR", new Sofr());
        indices.put("AONIA", new Aonia());
        indices.put("TONAR", new Tonar());
        indices.put("SARON", new Saron());
        indices.put("NZOCR", new Nzocr());
        indices.put("DESTR", new Destr());
        indices.put("SWESTR", new Swestr());
        indices.put("KOFR", new Kofr());

        indices.forEach((name, index) -> {
            final int defaultDays = name.equals("SONIA") ? 0 : name.equals("CORRA") ? 1 : 2;
            assertEquals(name, today.add(days(defaultDays)),
                    new MakeOIS(months(6), index, 0.01).value().startDate());

            final int settlementDays = name.equals("CORRA") ? 2 : 1;
            assertEquals(name + ", manual override", today.add(days(settlementDays)),
                    new MakeOIS(months(6), index, 0.01).withSettlementDays(settlementDays).value().startDate());
        });

        // a Saturday: the settlement days are counted from it, not from the Monday
        new Settings().setEvaluationDate(new Date(10, Month.May, 2025));
        assertEquals(new Date(12, Month.May, 2025),
                new MakeOIS(months(6), indices.get("SONIA"), 0.01).value().startDate());
        assertEquals(new Date(12, Month.May, 2025),
                new MakeOIS(months(6), indices.get("CORRA"), 0.01).value().startDate());
        assertEquals(new Date(13, Month.May, 2025),
                new MakeOIS(months(6), indices.get("EONIA"), 0.01).value().startDate());
    }

    /**
     * Issue 2453 of QuantLib: the schedule was rolled back from 18 instead of 17 December 2028 and began with a stub.
     */
    @Test
    public void testMakeOisEndOfMonthRegression2453() {
        new Settings().setEvaluationDate(new Date(16, Month.December, 2025));
        final OvernightIndex aonia = new Aonia(new Handle<YieldTermStructure>(
                new FlatForward(0, new NullCalendar(), 0.03, new Actual365Fixed())));
        final OvernightIndexedSwap swap =
                new MakeOIS(years(3), aonia).withSettlementDays(1).withEndOfMonth(true).value();
        assertEquals(new Date(17, Month.December, 2025), swap.overnightSchedule().date(0));
        assertEquals(new Date(17, Month.December, 2026), swap.overnightSchedule().date(1));
    }

    @Test
    public void testNonstandardSwapConversionPreservesObservationConventions() {
        final Date today = new Date(30, Month.June, 2025);
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(today, 0.03, new Actual360()));
        final OvernightIndex sofr = new Sofr(curve);
        final Calendar calendar = sofr.fixingCalendar();
        final Date start = calendar.advance(today, years(1));
        final Date end = calendar.advance(start, years(2));
        final Schedule schedule = new Schedule(start, end, months(6), calendar,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);

        final OvernightIndexedSwap source = new OvernightIndexedSwap(VanillaSwap.Type.Payer, 1.0, schedule, 0.03,
                new Actual360(), sofr, 0.0, 2, BusinessDayConvention.Following, calendar, true,
                RateAveraging.Type.Compound, 5, 2, true);
        final NonstandardSwap converted = new NonstandardSwap(source);
        final OvernightIndexedCoupon sourceCoupon = (OvernightIndexedCoupon) source.overnightLeg().get(0);
        final OvernightIndexedCoupon convertedCoupon = (OvernightIndexedCoupon) converted.floatingLeg().get(0);

        assertEquals(sourceCoupon.fixingDays(), convertedCoupon.fixingDays());
        assertEquals(sourceCoupon.lockoutDays(), convertedCoupon.lockoutDays());
        assertEquals(sourceCoupon.applyObservationShift(), convertedCoupon.applyObservationShift());
        assertEquals(sourceCoupon.valueDates(), convertedCoupon.valueDates());
        assertEquals(sourceCoupon.fixingDates(), convertedCoupon.fixingDates());

        final OvernightIndexedSwap simpleSource = new OvernightIndexedSwap(VanillaSwap.Type.Payer, 1.0, schedule,
                0.03, new Actual360(), sofr, 0.0, 2, BusinessDayConvention.Following, calendar, false,
                RateAveraging.Type.Simple);
        final NonstandardSwap simpleConverted = new NonstandardSwap(simpleSource);
        assertEquals(RateAveraging.Type.Simple,
                ((OvernightIndexedCoupon) simpleConverted.floatingLeg().get(0)).averagingMethod());

        final DiscountingSwapEngine engine = new DiscountingSwapEngine(curve);
        source.setPricingEngine(engine);
        converted.setPricingEngine(engine);
        simpleSource.setPricingEngine(engine);
        simpleConverted.setPricingEngine(engine);
        assertEquals(source.NPV(), converted.NPV(), 1.0e-12);
        assertEquals(simpleSource.NPV(), simpleConverted.NPV(), 1.0e-12);
    }

    @Test
    public void testSettlementDaysEffectiveDateConflict() {
        final Date today = new Date(5, Month.February, 2009);
        new Settings().setEvaluationDate(today);
        final OvernightIndex index = new Estr(new Handle<YieldTermStructure>(
                new FlatForward(today, 0.05, new Actual365Fixed())));
        final Date effectiveDate = new Date(9, Month.February, 2009);

        assertRefused("cannot set both", () -> new MakeOIS(years(5), index, 0.03).withSettlementDays(2)
                .withEffectiveDate(effectiveDate).value());
        assertRefused("cannot set both", () -> new MakeOIS(years(5), index, 0.03).withEffectiveDate(effectiveDate)
                .withSettlementDays(2).value());

        assertFalse(new MakeOIS(years(5), index, 0.03).withSettlementDays(2).value().startDate().isNull());
        assertEquals(effectiveDate,
                new MakeOIS(years(5), index, 0.03).withEffectiveDate(effectiveDate).value().startDate());
        assertFalse(new MakeOIS(years(5), index, 0.03).value().startDate().isNull());
    }

    @Test
    public void testRoundingPrecision() {
        final CommonVars vars = new CommonVars();
        final int precision = 6;
        final double fixedRate = 0.03;
        final Period length = years(2);
        final RateAveraging.Type compound = RateAveraging.Type.Compound;

        final OvernightIndexedSwap plainSwap = vars.makeSwap(length, fixedRate, 0.0, false);
        final OvernightIndexedSwap roundedSwap = vars.makeSwap(length, fixedRate, 0.0, false, vars.settlement, 0,
                compound, precision);
        assertEquals(Integer.valueOf(precision), roundedSwap.roundingPrecision());
        assertNull(plainSwap.roundingPrecision());

        final Rounding round = new Rounding.ClosestRounding(precision);
        boolean anyRoundingApplied = false;
        for (int i = 0; i < roundedSwap.overnightLeg().size(); i++) {
            final Coupon rounded = (Coupon) roundedSwap.overnightLeg().get(i);
            final Coupon plain = (Coupon) plainSwap.overnightLeg().get(i);
            assertEquals("the projected rate is not affected by the rounding", plain.rate(), rounded.rate(), 1.0e-15);
            assertEquals("the amount is that of the rounded rate",
                    rounded.nominal() * round.operator(rounded.rate()) * rounded.accrualPeriod(), rounded.amount(),
                    1.0e-10);
            anyRoundingApplied |= rounded.amount() != plain.amount();
        }
        assertTrue("rounding precision was not propagated to the overnight leg", anyRoundingApplied);

        double expectedNPV = 0.0;
        for (final CashFlow cf : roundedSwap.overnightLeg()) {
            expectedNPV += cf.amount() * vars.estrTermStructure.currentLink().discount(cf.date());
        }
        assertEquals("overnight-leg NPV", expectedNPV, roundedSwap.overnightLegNPV(), 1.0e-10);

        final OvernightIndexedSwap atmSwap = vars.makeSwap(length, Constants.NULL_REAL, 0.0, false, vars.settlement,
                0, compound, precision);
        assertEquals("ATM swap with rounding", 0.0, atmSwap.NPV(), 1.0e-10);

        final List<OvernightIndexedSwap> constructed = List.of(
                new OvernightIndexedSwap(VanillaSwap.Type.Payer, vars.nominal, roundedSwap.fixedSchedule(), fixedRate,
                        new Actual360(), roundedSwap.overnightSchedule(), vars.estrIndex, 0.0, 0,
                        BusinessDayConvention.Following, new Calendar(), false, compound, Constants.NULL_NATURAL, 0,
                        false, precision),
                new OvernightIndexedSwap(VanillaSwap.Type.Payer, vars.nominal, roundedSwap.overnightSchedule(),
                        fixedRate, new Actual360(), vars.estrIndex, 0.0, 0, BusinessDayConvention.Following,
                        new Calendar(), false, compound, Constants.NULL_NATURAL, 0, false, precision),
                new OvernightIndexedSwap(VanillaSwap.Type.Payer, new double[] { vars.nominal },
                        roundedSwap.overnightSchedule(), fixedRate, new Actual360(), vars.estrIndex, 0.0, 0,
                        BusinessDayConvention.Following, new Calendar(), false, compound, Constants.NULL_NATURAL, 0,
                        false, precision));
        for (final OvernightIndexedSwap swap : constructed) {
            for (int i = 0; i < swap.overnightLeg().size(); i++) {
                assertEquals("constructor and MakeOIS", roundedSwap.overnightLeg().get(i).amount(),
                        swap.overnightLeg().get(i).amount(), 0.0);
            }
        }
    }

    @Test
    public void testSpotDateFromNonBusinessEvaluationDate() {
        final Date today = new Date(20, Month.June, 2026); // Saturday
        new Settings().setEvaluationDate(today);
        final OvernightIndex index = new Estr();
        assertEquals(index.fixingCalendar().advance(today, days(2)),
                new MakeOIS(years(1), index).withFixedRate(0.03).withSettlementDays(2).value().startDate());
    }

    @Test
    public void testSettlementCalendar() {
        // 3 July 2026 is a holiday in the United States only
        final Date today = new Date(2, Month.July, 2026);
        new Settings().setEvaluationDate(today);
        final OvernightIndex index = new Estr();
        final Calendar settlementCalendar =
                new JointCalendar(new Target(), new UnitedStates(UnitedStates.Market.SETTLEMENT));
        final Date expectedStart = settlementCalendar.advance(today, days(2));
        assertEquals(expectedStart, new MakeOIS(years(1), index).withFixedRate(0.03).withSettlementDays(2)
                .withSettlementCalendar(settlementCalendar).value().startDate());
        assertNotEquals(index.fixingCalendar().advance(today, days(2)), expectedStart);
    }
}
