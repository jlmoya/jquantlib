/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Port of {@code test-suite/bermudanswaption.cpp}. The prices are compared with those of C++ in the reference
 * {@code instruments/bermudan_swaption}, which has all digits of the ones that are stored in the C++ test.
 */
public class BermudanSwaptionTest {

    /** {@code CommonVars} of C++ on a given date. */
    private static final class CommonVars {
        final Date today;
        final Date settlement;
        final Calendar calendar;
        final int startYears = 1;
        final int length = 5;
        final VanillaSwap.Type type = VanillaSwap.Type.Payer;
        final double nominal = 1000.0;
        final BusinessDayConvention fixedConvention = BusinessDayConvention.Unadjusted;
        final BusinessDayConvention floatingConvention = BusinessDayConvention.ModifiedFollowing;
        final Frequency fixedFrequency = Frequency.Annual;
        final Frequency floatingFrequency = Frequency.Semiannual;
        final DayCounter fixedDayCount = new Thirty360(Thirty360.Convention.BondBasis);
        final IborIndex index;
        final RelinkableHandle<YieldTermStructure> termStructure;

        CommonVars(final Date evalDate, final Date settle, final double flatRate) {
            this.termStructure = new RelinkableHandle<YieldTermStructure>();
            this.index = new Euribor6M(termStructure);
            this.calendar = index.fixingCalendar();
            this.today = evalDate;
            this.settlement = settle;
            new Settings().setEvaluationDate(today);
            this.termStructure.linkTo(
                    new FlatForward(settlement, flatRate, new Actual365Fixed()));
        }

        VanillaSwap makeSwap(final double fixedRate) {
            final Date start = calendar.advance(settlement,
                    new Period(startYears, TimeUnit.Years));
            final Date maturity = calendar.advance(start,
                    new Period(length, TimeUnit.Years));
            final Schedule fixedSchedule = new Schedule(
                    start, maturity, new Period(fixedFrequency), calendar,
                    fixedConvention, fixedConvention,
                    DateGeneration.Rule.Forward, false);
            final Schedule floatSchedule = new Schedule(
                    start, maturity, new Period(floatingFrequency), calendar,
                    floatingConvention, floatingConvention,
                    DateGeneration.Rule.Forward, false);
            final VanillaSwap swap = new VanillaSwap(
                    type, nominal,
                    fixedSchedule, fixedRate, fixedDayCount,
                    floatSchedule, index, 0.0, index.dayCounter());
            swap.setPricingEngine(new DiscountingSwapEngine(termStructure));
            return swap;
        }
    }

    private static CommonVars in2002() {
        return new CommonVars(new Date(15, Month.February, 2002), new Date(19, Month.February, 2002), 0.04875825);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) ReferenceReader.load("instruments/bermudan_swaption").getCase(name).expectedRaw();
    }

    /** One exercise at the start of each fixed coupon. */
    private static Date[] exerciseDates(final Leg fixedLeg) {
        return fixedLeg.stream().map(coupon -> ((Coupon) coupon).accrualStartDate()).toArray(Date[]::new);
    }

    /** The reference of the coupons that are in use: at par or indexed. */
    private static JSONObject cached(final String name) {
        return expected(IborCoupon.Settings.getInstance().usingAtParCoupons() ? name : name + "_indexed_coupons");
    }

    private static double npv(final Swaption swaption, final PricingEngine engine) {
        swaption.setPricingEngine(engine);
        return swaption.NPV();
    }

    @Test
    public void testCachedValues() {
        final CommonVars vars = in2002();
        final JSONObject cpp = cached("cached_hw");
        final ReferenceCheck check = new ReferenceCheck();
        final double atmRate = vars.makeSwap(0.0).fairRate();
        final HullWhite model = new HullWhite(vars.termStructure, 0.048696, 0.0058904);
        final PricingEngine treeEngine = new TreeSwaptionEngine(model, 50);
        final PricingEngine fdmEngine = new FdHullWhiteSwaptionEngine(model);

        final Date[] dates = exerciseDates(vars.makeSwap(atmRate).fixedLeg());
        final Date[] earlierDates = new Date[dates.length];
        for (int i = 0; i < dates.length; i++) {
            earlierDates[i] = vars.calendar.adjust(dates[i].sub(10));
        }
        final String[] names = { "itm", "atm", "otm" };
        final double[] multipliers = { 0.8, 1.0, 1.2 };
        for (int i = 0; i < names.length; i++) {
            final VanillaSwap swap = vars.makeSwap(multipliers[i] * atmRate);
            final Swaption swaption = new Swaption(swap, new BermudanExercise(dates));
            final Swaption earlier = new Swaption(swap, new BermudanExercise(earlierDates));
            check.value(names[i] + "_tree", cpp.get(names[i] + "_tree"), () -> npv(swaption, treeEngine));
            check.value(names[i] + "_fdm", cpp.get(names[i] + "_fdm"), () -> npv(swaption, fdmEngine));
            check.value(names[i] + "_tree_shifted", cpp.get(names[i] + "_tree_shifted"),
                    () -> npv(earlier, treeEngine));
        }
        check.assertNoDifference();
    }

    @Test
    public void testCachedG2Values() {
        final CommonVars vars = new CommonVars(new Date(15, Month.September, 2016),
                new Date(19, Month.September, 2016), 0.04875825);
        final JSONObject cpp = cached("cached_g2");
        final ReferenceCheck check = new ReferenceCheck();
        final double atmRate = vars.makeSwap(0.0).fairRate();
        check.value("atm_rate", cpp.get("atm_rate"), () -> atmRate);

        final G2 model = new G2(vars.termStructure, 0.1, 0.01, 0.2, 0.013, -0.5);
        final PricingEngine fdmEngine =
                new FdG2SwaptionEngine(model, 50, 75, 75, 0, 1.0e-3, FdmSchemeDesc.Hundsdorfer());
        final PricingEngine treeEngine = new TreeSwaptionEngine(model, 50);
        for (int i = 0; i < 5; i++) {
            final VanillaSwap swap = vars.makeSwap((0.5 + 0.25 * i) * atmRate);
            final Swaption swaption = new Swaption(swap, new BermudanExercise(exerciseDates(swap.fixedLeg())));
            check.value("fdm " + i, cpp.getJSONArray("fdm").get(i), () -> npv(swaption, fdmEngine));
            check.value("tree " + i, cpp.getJSONArray("tree").get(i), () -> npv(swaption, treeEngine));
        }
        check.assertNoDifference();
    }

    /** The tree snaps the exercise dates to the coupon dates, so that its price stays near that of the grid. */
    @Test
    public void testTreeEngineTimeSnapping() {
        final Date today = new Date(8, Month.July, 2021);
        new Settings().setEvaluationDate(today);
        final RelinkableHandle<YieldTermStructure> termStructure =
                new RelinkableHandle<>(new FlatForward(today, 0.02, new Actual365Fixed()));
        final IborIndex index = new Euribor3M(termStructure);
        final Date effectiveDate = new Date(15, Month.May, 2025);

        final HullWhite model = new HullWhite(termStructure);
        final PricingEngine fdEngine = new FdHullWhiteSwaptionEngine(model);
        final PricingEngine treeEngine = new TreeSwaptionEngine(model, 14 * 4 * 4);
        for (int i = -10; i <= 10; i++) {
            final Date callDate = new Date(15, Month.May, 2030).add(i);
            if (index.fixingCalendar().isBusinessDay(callDate)) {
                final VanillaSwap swap = new MakeVanillaSwap(new Period(10, TimeUnit.Years), index, 0.05)
                        .withEffectiveDate(effectiveDate)
                        .withNominal(10000.00)
                        .withType(VanillaSwap.Type.Payer)
                        .value();
                final Swaption swaption =
                        new Swaption(swap, new BermudanExercise(new Date[] { effectiveDate, callDate }));
                assertEquals("call on " + callDate, npv(swaption, fdEngine), npv(swaption, treeEngine), 1.0);
            }
        }
    }

    @Test
    public void testBermudanOISSwaptionWithHW() {
        final CommonVars vars = in2002();
        final JSONObject cpp = expected("overnight");
        final ReferenceCheck check = new ReferenceCheck();
        final double atmRate = vars.makeSwap(0.0).fairRate();
        final PricingEngine engine =
                new FdHullWhiteSwaptionEngine(new HullWhite(vars.termStructure, 0.048696, 0.0058904));

        final String[] names = { "itm_hw", "atm_hw", "otm_hw" };
        final double[] multipliers = { 0.8, 1.0, 1.2 };
        double previous = Double.POSITIVE_INFINITY;
        for (int i = 0; i < names.length; i++) {
            final double value = overnight(vars, multipliers[i] * atmRate, RateAveraging.Type.Compound, 0, engine);
            check.value(names[i], cpp.get(names[i]), () -> value);
            assertTrue(names[i] + ": " + value, value > 0.0 && value < previous);
            previous = value;

            final VanillaSwap vanilla = vars.makeSwap(multipliers[i] * atmRate);
            final double vanillaValue =
                    npv(new Swaption(vanilla, new BermudanExercise(exerciseDates(vanilla.fixedLeg()))), engine);
            assertTight(names[i] + ", vanilla swap", vanillaValue, value, 0.05 * vanillaValue);
        }
        check.assertNoDifference();
    }

    @Test
    public void testBermudanOISSwaptionWithG2() {
        final CommonVars vars = in2002();
        final ReferenceCheck check = new ReferenceCheck();
        final double atmRate = vars.makeSwap(0.0).fairRate();
        final PricingEngine engine = new FdG2SwaptionEngine(new G2(vars.termStructure));

        final double value = overnight(vars, atmRate, RateAveraging.Type.Compound, 0, engine);
        check.value("atm_g2", expected("overnight").get("atm_g2"), () -> value);
        check.assertNoDifference();

        final VanillaSwap vanilla = vars.makeSwap(atmRate);
        final double vanillaValue =
                npv(new Swaption(vanilla, new BermudanExercise(exerciseDates(vanilla.fixedLeg()))), engine);
        assertTight("vanilla swap", vanillaValue, value, 0.05 * vanillaValue);
    }

    @Test
    public void testBermudanOISSwaptionPreservesFeatures() {
        final CommonVars vars = in2002();
        final JSONObject cpp = expected("overnight");
        final ReferenceCheck check = new ReferenceCheck();
        final double atmRate = vars.makeSwap(0.0).fairRate();
        final PricingEngine engine =
                new FdHullWhiteSwaptionEngine(new HullWhite(vars.termStructure, 0.048696, 0.0058904));

        final double compound = overnight(vars, atmRate, RateAveraging.Type.Compound, 0, engine);
        final double simple = overnight(vars, atmRate, RateAveraging.Type.Simple, 0, engine);
        final double lockout = overnight(vars, atmRate, RateAveraging.Type.Compound, 5, engine);
        check.value("simple_hw", cpp.get("simple_hw"), () -> simple);
        check.value("lockout_hw", cpp.get("lockout_hw"), () -> lockout);
        check.assertNoDifference();

        assertTrue("simple " + simple + ", compound " + compound, Math.abs(compound - simple) >= 0.001 * compound);
        assertTrue("lockout " + lockout + ", plain " + compound, Math.abs(lockout - compound) >= 1e-8 * compound);
    }

    private static double overnight(final CommonVars vars, final double fixedRate, final RateAveraging.Type averaging,
            final int lockoutDays, final PricingEngine engine) {
        final VanillaSwap vanilla = vars.makeSwap(fixedRate);
        final OvernightIndexedSwap swap = new OvernightIndexedSwap(vars.type, vars.nominal, vanilla.fixedSchedule(),
                fixedRate, vars.fixedDayCount, vanilla.floatingSchedule(), new Eonia(vars.termStructure), 0.0, 0,
                vars.floatingConvention, new Calendar(), false, averaging, Constants.NULL_NATURAL, lockoutDays, false);
        swap.setPricingEngine(new DiscountingSwapEngine(vars.termStructure));
        final Exercise exercise = new BermudanExercise(exerciseDates(swap.fixedLeg()));
        return npv(new Swaption(swap, exercise), engine);
    }
}
