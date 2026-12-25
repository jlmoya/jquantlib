/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.DoubleSupplier;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscretizedSwap;
import org.jquantlib.pricingengines.swap.DiscretizedSwap.CouponAdjustment;
import org.jquantlib.pricingengines.swap.TreeVanillaSwapEngine;
import org.jquantlib.pricingengines.swaption.DiscretizedSwaption;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Swaps and Bermudan swaptions on a short-rate tree: payments of today with every setting for them, coupons that are
 * already fixed, missing fixings, engines with a time grid of their own, and models that change. Reference:
 * {@code migration-harness/cpp/probes/instruments/tree_swap_probe.cpp}.
 */
public class TreeSwapReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/tree_swap");

    private final Settings settings = new Settings();
    private final DayCounter dc = new Actual365Fixed();
    private final List<String> failures = new ArrayList<>();
    private int values;
    private Date savedDate;
    private Boolean savedInclusion;
    private Date today;
    private Handle<YieldTermStructure> curve;
    private IborIndex index;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        savedInclusion = settings.includeTodaysCashFlows();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
        settings.setIncludeTodaysCashFlows(savedInclusion);
        IndexManager.getInstance().clearHistories();
    }

    private void check(final String name, final Object expected, final DoubleSupplier f) {
        values++;
        Object actual;
        try {
            actual = f.getAsDouble();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        final boolean equal;
        if (expected instanceof Number && actual instanceof Number) {
            // for a nominal of 1: the values are differences of legs of that size
            equal = Tolerance.tight(1.0 + ((Number) actual).doubleValue() / 1000.0,
                    1.0 + ((Number) expected).doubleValue() / 1000.0);
        } else {
            equal = expected.equals(actual);
        }
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void checkTimes(final String name, final JSONArray expected, final List<Double> actual) {
        check(name + "/times", expected.length(), actual::size);
        for (int i = 0; i < Math.min(expected.length(), actual.size()); i++) {
            final int n = i;
            check(name + "/times/" + i, expected.get(i), () -> actual.get(n));
        }
    }

    private void moveTo(final Date date) {
        today = date;
        settings.setEvaluationDate(date);
        IndexManager.getInstance().clearHistories();
        curve = new Handle<YieldTermStructure>(new FlatForward(date, 0.04, dc));
        index = new Euribor6M(curve);
    }

    private VanillaSwap swap(final VanillaSwap.Type type, final Frequency fixedFrequency,
            final DayCounter fixedDayCount, final BusinessDayConvention fixedConvention) {
        final Calendar cal = index.fixingCalendar();
        final Date start = new Date(15, Month.June, 2022);
        final Date end = start.add(new Period(4, TimeUnit.Years));
        final Schedule fixed = new Schedule(start, end, new Period(fixedFrequency), cal, fixedConvention,
                fixedConvention, DateGeneration.Rule.Forward, false);
        final Schedule floating = new Schedule(start, end, new Period(6, TimeUnit.Months), cal,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
        return new VanillaSwap(type, 1000.0, fixed, 0.045, fixedDayCount, floating, index, 0.002,
                index.dayCounter());
    }

    private static double npv(final VanillaSwap swap, final PricingEngine engine) {
        swap.setPricingEngine(engine);
        return swap.NPV();
    }

    private double adjusted(final VanillaSwap.ArgumentsImpl arguments, final ShortRateModel model,
            final List<Double> times, final CouponAdjustment fixed, final CouponAdjustment floating, final int n) {
        final CouponAdjustment[] fixedAdjustments = new CouponAdjustment[arguments.fixedPayDates.size() + n];
        final CouponAdjustment[] floatingAdjustments = new CouponAdjustment[arguments.floatingPayDates.size()];
        Arrays.fill(fixedAdjustments, fixed);
        Arrays.fill(floatingAdjustments, floating);
        final DiscretizedSwap asset =
                new DiscretizedSwap(arguments, today, dc, fixedAdjustments, floatingAdjustments);
        asset.initialize(model.tree(new TimeGrid(times, 20)), Collections.max(times));
        asset.rollback(0.0);
        return asset.presentValue();
    }

    @Test
    public void swaps() {
        for (final int day : new int[] {45091, 45092, 45093, 45127}) {
            for (final int include : new int[] {-1, 0, 1}) {
                for (final boolean fixings : new boolean[] {true, false}) {
                    final String name = "swap/" + day + "/" + include + "/" + (fixings ? "fixings" : "none");
                    final JSONObject e = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                    moveTo(new Date(day));
                    settings.setIncludeTodaysCashFlows(include < 0 ? null : include == 1);
                    if (fixings) {
                        index.addFixing(new Date(13, Month.December, 2022), 0.031);
                        index.addFixing(new Date(13, Month.June, 2023), 0.037);
                    }
                    final VanillaSwap swap = swap(include == 0 ? VanillaSwap.Type.Receiver : VanillaSwap.Type.Payer,
                            Frequency.Annual, new Thirty360(Thirty360.Convention.BondBasis),
                            BusinessDayConvention.ModifiedFollowing);
                    final HullWhite hullWhite = new HullWhite(curve, 0.05, 0.008);
                    final Vasicek vasicek = new Vasicek(0.04, 0.05, 0.045, 0.008, 0.0);
                    final VanillaSwap.ArgumentsImpl arguments = new VanillaSwap.ArgumentsImpl();
                    swap.setupArguments(arguments);
                    final List<Double> times = new DiscretizedSwap(arguments, today, dc).mandatoryTimes();
                    checkTimes(name, e.getJSONArray("times"), times);
                    check(name + "/steps", e.get("steps"),
                            () -> npv(swap, new TreeVanillaSwapEngine(hullWhite, 40)));
                    check(name + "/grid", e.get("grid"),
                            () -> npv(swap, new TreeVanillaSwapEngine(hullWhite, new TimeGrid(times, 25))));
                    check(name + "/vasicek", e.get("vasicek"),
                            () -> npv(swap, new TreeVanillaSwapEngine(vasicek, 30, curve)));
                    check(name + "/post", e.get("post"), () -> adjusted(arguments, hullWhite, times,
                            CouponAdjustment.post, CouponAdjustment.post, 0));
                    check(name + "/post and pre", e.get("post and pre"), () -> adjusted(arguments, hullWhite, times,
                            CouponAdjustment.post, CouponAdjustment.pre, 0));
                    check(name + "/wrong size", e.get("wrong size"), () -> adjusted(arguments, hullWhite, times,
                            CouponAdjustment.pre, CouponAdjustment.pre, 1));
                }
            }
        }
        checkFailures();
    }

    private void checkFailures() {
        assertEquals(failures.size() + " of " + values + " differ: " + failures, 0, failures.size());
    }

    @Test
    public void swaptions() {
        settings.setIncludeTodaysCashFlows(null);
        final DayCounter[] dayCounts =
                {new Thirty360(Thirty360.Convention.BondBasis), new ActualActual(ActualActual.Convention.ISMA)};
        for (final Date date : List.of(new Date(10, Month.June, 2022), new Date(20, Month.July, 2023))) {
            for (final int shift : new int[] {-9, -5, -2, 0, 3}) {
                for (int d = 0; d < dayCounts.length; d++) {
                    final String name = "swaption/" + date.serialNumber() + "/" + shift + "/" + d;
                    final JSONObject e = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                    moveTo(date);
                    index.addFixing(new Date(13, Month.June, 2023), 0.037);
                    index.addFixing(new Date(13, Month.June, 2022), 0.021);
                    final VanillaSwap swap = swap(VanillaSwap.Type.Payer, d == 0 ? Frequency.Annual
                            : Frequency.Semiannual, dayCounts[d],
                            d == 0 ? BusinessDayConvention.Unadjusted : BusinessDayConvention.ModifiedFollowing);
                    final List<Date> exercises = new ArrayList<>();
                    for (final CashFlow c : swap.fixedLeg()) {
                        final Date exercise = ((Coupon) c).accrualStartDate().add(shift);
                        if (exercise.gt(today)) {
                            exercises.add(exercise);
                        }
                    }
                    final SimpleQuote quote = new SimpleQuote(0.04);
                    final Handle<YieldTermStructure> moving = new Handle<YieldTermStructure>(
                            new FlatForward(today, new Handle<Quote>(quote), dc));
                    final HullWhite model = new HullWhite(moving, 0.05, 0.008);
                    final Swaption swaption =
                            new Swaption(swap, new BermudanExercise(exercises.toArray(new Date[0])));
                    swaption.setPricingEngine(new TreeSwaptionEngine(model, 40));
                    check(name + "/steps", e.get("steps"), swaption::NPV);
                    final Swaption.ArgumentsImpl arguments = new Swaption.ArgumentsImpl();
                    arguments.swap = swap;
                    arguments.exercise = new BermudanExercise(exercises.toArray(new Date[0]));
                    final List<Double> times = new DiscretizedSwaption(arguments, today, dc).mandatoryTimes();
                    checkTimes(name, e.getJSONArray("times"), times);
                    final TimeGrid grid = new TimeGrid(times, 25);
                    swaption.setPricingEngine(new TreeSwaptionEngine(model, grid));
                    check(name + "/grid", e.get("grid"), swaption::NPV);
                    final VanillaSwap onGrid = swap(VanillaSwap.Type.Payer, d == 0 ? Frequency.Annual
                            : Frequency.Semiannual, dayCounts[d],
                            d == 0 ? BusinessDayConvention.Unadjusted : BusinessDayConvention.ModifiedFollowing);
                    onGrid.setPricingEngine(new TreeVanillaSwapEngine(model, grid));
                    check(name + "/swap on the grid", e.get("swap on the grid"), onGrid::NPV);
                    quote.setValue(0.03);
                    check(name + "/grid, another curve", e.get("grid, another curve"), swaption::NPV);
                    check(name + "/swap, another curve", e.get("swap, another curve"), onGrid::NPV);
                }
            }
        }
        checkFailures();
    }
}
