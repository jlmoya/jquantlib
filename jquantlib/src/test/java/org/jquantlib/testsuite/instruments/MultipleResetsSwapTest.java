/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeMultipleResetsSwap;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/** Port of {@code test-suite/multipleresetsswap.cpp}. */
public class MultipleResetsSwapTest {

    /**
     * Mirrors C++ {@code multipleresetsswap.cpp::CommonVars}.
     */
    private static final class CommonVars {
        final Date today;
        final Calendar calendar;
        final DayCounter dayCount;
        final RelinkableHandle<YieldTermStructure> termStructure;
        final IborIndex euribor3m;

        CommonVars() {
            calendar = new Target();
            today = calendar.adjust(new Date(15, Month.January, 2024));
            new Settings().setEvaluationDate(today);
            dayCount = new Actual365Fixed();
            termStructure = new RelinkableHandle<YieldTermStructure>();
            termStructure.linkTo(Utilities.flatRate(today, 0.05, dayCount));
            euribor3m = new Euribor3M(termStructure);
            euribor3m.addFixing(new Date(11, Month.January, 2024), 0.05);
        }

        MultipleResetsSwap makeSwap(final double fixedRate,
                                    final RateAveraging.Type method) {
            return new MakeMultipleResetsSwap(
                    new Period(2, TimeUnit.Years), euribor3m, 2)
                    .withFixedRate(fixedRate)
                    .withSettlementDays(0)
                    .withNominal(1.0e6)
                    .withAveragingMethod(method)
                    .value();
        }

        MultipleResetsSwap makeSwap(final double fixedRate) {
            return makeSwap(fixedRate, RateAveraging.Type.Compound);
        }
    }

    /**
     * Port of C++ {@code multipleresetsswap.cpp::testFairRate}.
     */
    @Test
    public void testFairRate() {
        QL.info("Testing fair rate of multiple-resets swap...");

        final CommonVars vars = new CommonVars();

        final MultipleResetsSwap swap = vars.makeSwap(0.06);

        final double fair = swap.fairRate();
        // BOOST_REQUIRE(fair != Null<Rate>())
        if (Double.isNaN(fair)) {
            fail("fairRate() returned NaN");
        }

        // Rebuilding at the fair rate must give zero NPV.
        final MultipleResetsSwap fairSwap = vars.makeSwap(fair);
        if (Math.abs(fairSwap.NPV()) > 1.0e-8) {
            fail("rebuilt-at-fair-rate swap NPV not zero: " + fairSwap.NPV());
        }

        // Cross-check: fixed-leg NPV + floating-leg NPV equals total NPV.
        final double npvCheck = swap.fixedLegNPV() + swap.floatingLegNPV();
        if (Math.abs(npvCheck - swap.NPV()) > 1.0e-10) {
            fail("fixedLegNPV + floatingLegNPV != NPV:"
                    + " sum=" + npvCheck + " NPV=" + swap.NPV()
                    + " diff=" + (npvCheck - swap.NPV()));
        }

        // Omitting withFixedRate triggers auto-computation; NPV must be zero.
        final MultipleResetsSwap autoFair = new MakeMultipleResetsSwap(
                new Period(2, TimeUnit.Years), vars.euribor3m, 2)
                .withSettlementDays(0)
                .withNominal(1.0e6)
                .value();
        if (Math.abs(autoFair.NPV()) > 1.0e-8) {
            fail("auto-fair (no withFixedRate) NPV not zero: " + autoFair.NPV());
        }
    }

    /**
     * Port of C++ {@code multipleresetsswap.cpp::testConsistencyWithLeg}.
     */
    @Test
    public void testConsistencyWithLeg() {
        QL.info("Testing that multiple-resets swap NPV is consistent with legs NPV...");

        final CommonVars vars = new CommonVars();

        for (final VanillaSwap.Type type :
                new VanillaSwap.Type[] { VanillaSwap.Type.Payer, VanillaSwap.Type.Receiver }) {
            final MultipleResetsSwap swap = new MakeMultipleResetsSwap(
                    new Period(2, TimeUnit.Years), vars.euribor3m, 2)
                    .withFixedRate(0.05)
                    .withSettlementDays(0)
                    .withNominal(1.0e6)
                    .withType(type)
                    .value();

            final double legSum = swap.fixedLegNPV() + swap.floatingLegNPV();
            if (Math.abs(legSum - swap.NPV()) > 1.0e-10) {
                fail("type=" + type + ": fixedLegNPV + floatingLegNPV != NPV:"
                        + " sum=" + legSum + " NPV=" + swap.NPV()
                        + " diff=" + (legSum - swap.NPV()));
            }
        }
    }

    /**
     * Port of C++ {@code multipleresetsswap.cpp::testAveragingVsCompounding}.
     *
     * <p>Verifies the compounded-fixings fair rate differs (non-trivially)
     * from the simple-averaged fair rate — the two conventions should not
     * agree for the same instrument.
     */
    @Test
    public void testAveragingVsCompounding() {
        QL.info("Testing averaging vs compounding in multiple-resets swaps...");

        final CommonVars vars = new CommonVars();

        final double fixedRate = 0.05;
        final MultipleResetsSwap swapCompound =
                vars.makeSwap(fixedRate, RateAveraging.Type.Compound);
        final MultipleResetsSwap swapAverage =
                vars.makeSwap(fixedRate, RateAveraging.Type.Simple);

        if (Math.abs(swapCompound.fairRate() - swapAverage.fairRate()) <= 1.0e-10) {
            fail("compounded fair rate equals averaged fair rate "
                    + "(should differ): compound=" + swapCompound.fairRate()
                    + " average=" + swapAverage.fairRate());
        }
    }

    /** Port of C++ {@code multipleresetsswap.cpp::testPaymentLagPreservedOnConversion}. */
    @Test
    public void testPaymentLagPreservedOnConversion() {
        final CommonVars vars = new CommonVars();
        final MultipleResetsSwap baseSwap = vars.makeSwap(0.05);
        final int paymentLag = 3;
        final MultipleResetsSwap laggedSwap = new MultipleResetsSwap(VanillaSwap.Type.Payer, 1.0e6,
                baseSwap.fixedSchedule(), 0.05, baseSwap.fixedDayCount(), baseSwap.fullResetSchedule(),
                vars.euribor3m, baseSwap.resetsPerCoupon(), 0.0, RateAveraging.Type.Compound, null, paymentLag,
                vars.calendar);

        final NonstandardSwap converted = new NonstandardSwap(laggedSwap);
        assertEquals(paymentLag, converted.paymentLag());
        assertEquals(vars.calendar, converted.paymentCalendar());
        assertEquals(laggedSwap.fixedLeg().size(), converted.fixedLeg().size());
        assertEquals(laggedSwap.floatingLeg().size(), converted.floatingLeg().size());
        for (int i = 0; i < converted.fixedLeg().size(); ++i) {
            assertEquals(laggedSwap.fixedLeg().get(i).date(), converted.fixedLeg().get(i).date());
        }
        for (int i = 0; i < converted.floatingLeg().size(); ++i) {
            assertEquals(laggedSwap.floatingLeg().get(i).date(), converted.floatingLeg().get(i).date());
        }
    }

    /**
     * Port of C++ {@code multipleresetsswap.cpp::testRateHelper}.
     *
     * <p>Builds a {@link PiecewiseYieldCurve}&lt;{@link Discount},
     * {@link LogLinear}&gt; from
     * {@link MultipleResetsSwapRateHelper}s quoting a flat 5% input rate at
     * 1Y / 2Y / 3Y tenors; verifies that the bootstrapped curve, when
     * re-fed through fresh check-swaps, produces fair rates within
     * {@code 1.0e-6} of the original input.
     *
     * <p>The C++ test uses tolerance {@code 1.0e-6} (loose, but
     * appropriate for a bootstrapped curve evaluated through the
     * forward-Ibor-fixings of a multiple-resets swap — not a tight
     * analytic identity).
     */
    @Test
    public void testRateHelper() {
        QL.info("Testing bootstrapping using multiple-resets swap helpers...");

        final CommonVars vars = new CommonVars();

        // Build a flat curve from multiple-resets swap quotes at 1Y, 2Y, 3Y.
        // A flat 5% input should bootstrap to a flat 5% output.
        final double inputRate = 0.05;
        final Period[] tenors = {
                new Period(1, TimeUnit.Years),
                new Period(2, TimeUnit.Years),
                new Period(3, TimeUnit.Years)
        };

        final List<RateHelper> helpers = new ArrayList<>();
        for (final Period tenor : tenors) {
            helpers.add(new MultipleResetsSwapRateHelper(
                    0, tenor,
                    new Handle<Quote>(new SimpleQuote(inputRate)),
                    vars.euribor3m, 2));
        }
        final RateHelper[] helperArray = helpers.toArray(new RateHelper[0]);

        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve =
                new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                        Discount.class, LogLinear.class, IterativeBootstrap.class,
                        vars.today, helperArray, vars.dayCount);

        final RelinkableHandle<YieldTermStructure> bootstrapped =
                new RelinkableHandle<YieldTermStructure>();
        bootstrapped.linkTo(curve);
        final IborIndex indexOnCurve = new Euribor3M(bootstrapped);
        indexOnCurve.addFixing(new Date(11, Month.January, 2024), 0.05);

        final double tolerance = 1.0e-6;
        for (final Period tenor : tenors) {
            final MultipleResetsSwap check = new MakeMultipleResetsSwap(
                    tenor, indexOnCurve, 2)
                    .withFixedRate(0.0)
                    .withSettlementDays(0)
                    .withNominal(1.0e6)
                    .withDiscountingTermStructure(bootstrapped)
                    .value();
            final double implied = check.fairRate();
            if (Math.abs(implied - inputRate) > tolerance) {
                fail("tenor=" + tenor + ": bootstrapped fair rate does not "
                        + "match input quote: implied=" + implied
                        + " input=" + inputRate
                        + " diff=" + (implied - inputRate)
                        + " tol=" + tolerance);
            }
        }
    }

    @Test
    public void testRateHelperSwap() {
        final CommonVars vars = new CommonVars();
        final MultipleResetsSwapRateHelper helper = new MultipleResetsSwapRateHelper(0,
                new Period(2, TimeUnit.Years), new Handle<Quote>(new SimpleQuote(0.05)), vars.euribor3m, 2);

        final MultipleResetsSwap swap = helper.swap();
        assertEquals(helper.earliestDate(), swap.startDate());
        assertEquals(4, swap.floatingLeg().size());

        new Settings().setEvaluationDate(vars.calendar.advance(vars.today, new Period(1, TimeUnit.Years)));
        assertNotSame(swap, helper.swap());
        assertEquals(helper.earliestDate(), helper.swap().startDate());
    }

    @Test
    public void testMaturityOnHoliday() {
        final CommonVars vars = new CommonVars();
        final Period years = new Period(4, TimeUnit.Years);

        // Four years from 15 January 2024 is Saturday, 15 January 2028: no stub
        final MultipleResetsSwap swap = new MakeMultipleResetsSwap(years, vars.euribor3m, 2).withFixedRate(0.05)
                .withSettlementDays(0).value();
        assertEquals(8, swap.floatingLeg().size());
        assertEquals(8, swap.fixedLeg().size());
        assertEquals(vars.today, swap.fixedSchedule().startDate());
        assertEquals(vars.today, swap.floatingSchedule().startDate());
        assertEquals(new Date(17, Month.January, 2028), swap.maturityDate());

        // With one reset per coupon no error is raised, so a stub would go unnoticed
        final MultipleResetsSwap single = new MakeMultipleResetsSwap(years, vars.euribor3m, 1).withFixedRate(0.05)
                .withSettlementDays(0).value();
        assertEquals(16, single.floatingLeg().size());
        assertEquals(16, single.fixedLeg().size());
        assertEquals(vars.today, single.fixedSchedule().startDate());
        assertEquals(new Date(15, Month.April, 2024), single.fixedSchedule().at(1));
    }

    /**
     * The last reset starts on Monday, October 10th, 2016, since the 8th is a Saturday, so its fixing forecasts Euribor
     * until January 10th, 2017; that is one day after the end of the swap. The curve must reach that date, or the
     * bootstrap fails since the helper's pillar is too early.
     */
    @Test
    public void testRateHelperLastRelevantDate() {
        final Date today = new Date(6, Month.January, 2016);
        new Settings().setEvaluationDate(today.clone());

        final IborIndex euribor3m = new Euribor3M();
        final MultipleResetsSwapRateHelper helper = new MultipleResetsSwapRateHelper(2,
                new Period(1, TimeUnit.Years), new Handle<Quote>(new SimpleQuote(0.02)), euribor3m, 2);

        final MultipleResetsCoupon lastCoupon = (MultipleResetsCoupon) helper.swap().floatingLeg().last();
        final Date lastFixingEndDate =
                euribor3m.maturityDate(euribor3m.valueDate(lastCoupon.fixingDates().getLast()));
        assertTrue("latest relevant date " + helper.latestRelevantDate() + ", end of the last fixing period "
                + lastFixingEndDate, helper.latestRelevantDate().ge(lastFixingEndDate));
        assertEquals(helper.swap().maturityDate(), helper.maturityDate());

        final YieldTermStructure curve = new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, today, new RateHelper[] {helper},
                new Actual365Fixed());
        curve.discount(1.0); // does not throw
    }
}
