/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSimpleZeroCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Yield curves with jumps, interpolated and bootstrapped: discount factors, zero and forward rates. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/jumps_probe.cpp}.
 */
public class JumpsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/jumps");
    private static final Date TODAY = new Date(16, Month.September, 2026);
    private static final Date[] DATES = { TODAY, TODAY.add(90), TODAY.add(400), TODAY.add(1200) };
    private static final double[] DISCOUNTS = { 1.0, 0.99, 0.96, 0.88 };
    private static final double[] RATES = { 0.03, 0.032, 0.035, 0.04 };
    private static final DayCounter DC = new Actual365Fixed();
    private static final Calendar CALENDAR = new Target();

    private final Settings settings = new Settings();
    private final SimpleQuote first = new SimpleQuote(0.998);
    private final Handle<Quote>[] jumps = handles(first, new SimpleQuote(1.001));
    private final List<String> failures = new ArrayList<>();
    private int compared;
    private Date savedDate;
    private boolean savedNegativeRates;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        settings.setEvaluationDate(TODAY.clone());
        // C++ always lets the bootstrap look for negative rates
        savedNegativeRates = settings.isNegativeRates();
        settings.setNegativeRates(true);
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
        settings.setNegativeRates(savedNegativeRates);
    }

    @Test
    public void interpolatedCurves() {
        final InterpolatedDiscountCurve<LogLinear> plain =
                new InterpolatedDiscountCurve<>(LogLinear.class, DATES, DISCOUNTS, DC, CALENDAR);
        compare("discount/none", (JSONObject) REFERENCE.getCase("discount/none").expectedRaw(), plain);
        for (final String name : REFERENCE.caseNames()) {
            final String[] parts = name.split("/");
            if (parts.length == 2 && !parts[0].startsWith("piecewise") && !parts[1].equals("none")) {
                final Date[] dates = jumpDates(parts[1]);
                final YieldTermStructure curve = switch (parts[0]) {
                    case "discount" -> new InterpolatedDiscountCurve<>(LogLinear.class, DATES, DISCOUNTS, DC,
                            CALENDAR, jumps, dates);
                    case "zero" -> new InterpolatedZeroCurve<>(Linear.class, DATES, RATES, DC, CALENDAR,
                            jumps, dates);
                    case "forward" -> new InterpolatedForwardCurve<>(BackwardFlat.class, DATES, RATES, DC,
                            CALENDAR, jumps, dates);
                    default -> new InterpolatedSimpleZeroCurve<>(Linear.class, DATES, RATES, DC, CALENDAR,
                            jumps, dates);
                };
                compare(name, (JSONObject) REFERENCE.getCase(name).expectedRaw(), curve);
            }
        }
        compare("mismatch", REFERENCE.getCase("mismatch").expectedRaw(), () -> new InterpolatedDiscountCurve<>(
                LogLinear.class, DATES, DISCOUNTS, DC, CALENDAR, jumps, new Date[] { TODAY.add(60) }));
        check(21 * 92 + 1);
    }

    @Test
    public void bootstrappedCurves() {
        final RateHelper[] helpers = helpers();
        for (final String name : REFERENCE.caseNames()) {
            if (name.startsWith("piecewise")) {
                final String[] parts = name.split("/");
                final Date[] dates = jumpDates(parts[1]);
                final YieldTermStructure curve = switch (parts[0]) {
                    case "piecewiseDiscount" -> new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                            Discount.class, LogLinear.class, IterativeBootstrap.class, TODAY, helpers, DC, jumps, dates);
                    case "piecewiseZero" -> new PiecewiseYieldCurve<ZeroYield, Linear, IterativeBootstrap>(
                            ZeroYield.class, Linear.class, IterativeBootstrap.class, TODAY, helpers, DC, jumps, dates);
                    default -> new PiecewiseYieldCurve<ForwardRate, BackwardFlat, IterativeBootstrap>(
                            ForwardRate.class, BackwardFlat.class, IterativeBootstrap.class, TODAY, helpers, DC, jumps,
                            dates);
                };
                compare(name, (JSONObject) REFERENCE.getCase(name).expectedRaw(), curve);
            }
        }
        check(15 * 92);
    }

    @Test
    public void changedJumpsAndMovingCurve() {
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, 2, CALENDAR, helpers(), DC, jumps);
        final JSONObject expected = (JSONObject) REFERENCE.getCase("moving").expectedRaw();
        compare("before", expected.getJSONObject("before"), curve);
        compareJumps("jumpsBefore", expected.getJSONArray("jumpsBefore"), curve);
        first.setValue(0.97);
        compare("changedQuote", expected.getJSONObject("changedQuote"), curve);
        settings.setEvaluationDate(TODAY.add(40));
        compare("movedDate", expected.getJSONObject("movedDate"), curve);
        compareJumps("jumpsMoved", expected.getJSONArray("jumpsMoved"), curve);
        first.setValue(0.0);
        compare("zeroJump", expected.getJSONObject("zeroJump"), curve);
        first.reset();
        compare("invalidJump", expected.getJSONObject("invalidJump"), curve);
        check(5 * 92 + 8);
    }

    @SafeVarargs
    private static Handle<Quote>[] handles(final Quote... quotes) {
        @SuppressWarnings("unchecked")
        final Handle<Quote>[] result = new Handle[quotes.length];
        for (int i = 0; i < quotes.length; ++i) {
            result[i] = new Handle<>(quotes[i]);
        }
        return result;
    }

    private static Date[] jumpDates(final String name) {
        return switch (name) {
            case "given" -> new Date[] { TODAY.add(60), TODAY.add(471) };
            case "past" -> new Date[] { TODAY.sub(1), TODAY.add(106) };
            case "today" -> new Date[] { TODAY, TODAY.add(5000) };
            case "disordered" -> new Date[] { TODAY.add(471), TODAY.add(60) };
            default -> new Date[0];
        };
    }

    private static RateHelper[] helpers() {
        final List<RateHelper> result = new ArrayList<>();
        for (final int m : new int[] { 1, 3, 6 }) {
            result.add(new DepositRateHelper(new Handle<Quote>(new SimpleQuote(0.03 + 0.0005 * m)),
                    new Period(m, TimeUnit.Months), 2, CALENDAR, BusinessDayConvention.ModifiedFollowing, true,
                    new Actual360()));
        }
        for (final int y : new int[] { 1, 2, 3, 5 }) {
            result.add(new SwapRateHelper(new Handle<Quote>(new SimpleQuote(0.034 + 0.001 * y)),
                    new Period(y, TimeUnit.Years), CALENDAR, Frequency.Annual, BusinessDayConvention.Unadjusted,
                    new Thirty360(Thirty360.Convention.BondBasis), new Euribor(new Period(6, TimeUnit.Months))));
        }
        return result.toArray(new RateHelper[0]);
    }

    private void compare(final String name, final JSONObject expected, final YieldTermStructure c) {
        final Date reference = c.referenceDate();
        for (final String key : expected.keySet()) {
            if (key.equals("extrapolated")) {
                compare(name + "/" + key, expected.get(key), () -> c.discount(6.0, true));
                continue;
            }
            final String[] parts = key.split("/");
            final int days = Integer.parseInt(parts[1]);
            final Date d = reference.add(days);
            final double t = days / 365.0;
            final Supplier<Object> value = switch (parts[0]) {
                case "discount" -> () -> c.discount(d);
                case "zero" -> () -> c.zeroRate(d, DC, Compounding.Continuous).rate();
                case "forward" -> () -> c.forwardRate(d, d.add(30), new Actual360(), Compounding.Simple).rate();
                case "instantaneous" -> () -> c.forwardRate(d, d, new Actual360(), Compounding.Continuous).rate();
                case "discountTime" -> () -> c.discount(t);
                case "zeroTime" -> () -> c.zeroRate(t, Compounding.Compounded, Frequency.Annual, false).rate();
                default -> () -> c.forwardRate(t, t + 0.1, Compounding.Continuous).rate();
            };
            compare(name + "/" + key, expected.get(key), value);
        }
    }

    private void compareJumps(final String name, final JSONArray expected, final PiecewiseYieldCurve<?, ?, ?> curve) {
        for (int i = 0; i < 2; ++i) {
            final int n = i;
            compare(name + "/date" + i, expected.get(i), () -> curve.jumpDates()[n].serialNumber());
            compare(name + "/time" + i, expected.get(i + 2), () -> curve.jumpTimes()[n]);
        }
    }

    private void compare(final String name, final Object expected, final Supplier<Object> value) {
        compared++;
        Object actual;
        try {
            actual = value.get();
        } catch (final LibraryException e) {
            actual = "error";
        }
        // These rates come from discount factors 1e-4 years apart: the last bit of one moves them by 2e-12, or 8e-11 of
        // their size.
        final boolean loose = name.contains("instantaneous") || name.matches(".*/zero(Time)?/0");
        final boolean same;
        if (expected instanceof Number e && actual instanceof Number a) {
            same = loose ? Tolerance.loose(a.doubleValue(), e.doubleValue())
                    : Tolerance.tight(a.doubleValue(), e.doubleValue());
        } else {
            same = expected.equals(actual);
        }
        if (!same) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void check(final int expectedValues) {
        assertEquals(expectedValues, compared);
        assertEquals(failures.size() + " of " + compared + " differ: " + failures, 0, failures.size());
    }
}
