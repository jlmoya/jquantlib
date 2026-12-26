/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.ImpliedTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedPiecewiseForwardSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedPiecewiseZeroSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSpreadDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseSpreadYieldCurve;
import org.jquantlib.termstructures.yieldcurves.UltimateForwardTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The curves that are built on another one: what they take from it, and when they take it again. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/derived_curves_probe.cpp}.
 */
public class DerivedCurvesReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date SETTLEMENT = new Date(18, Month.September, 2015);
    private static final String PREFIX = "could not notify one or more observers: ";

    private final Settings settings = new Settings();
    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    @Test
    public void curvesFollowTheOneTheyAreBuiltOn() {
        final ReferenceReader reference = ReferenceReader.load("termstructures/yield/derived_curves");
        for (final String name : reference.caseNames()) {
            settings.setEvaluationDate(TODAY.clone());
            follow(name, reference.getCase(name));
        }
        assertEquals(54, reference.caseNames().size());
        check.assertNoDifference();
    }

    private void follow(final String name, final ReferenceReader.Case cpp) {
        final boolean flag = cpp.inputs().getBoolean("extrapolates");
        final Date date = settings.evaluationDate();
        final Set<Observer> existing = Collections.newSetFromMap(new IdentityHashMap<>());
        existing.addAll(date.getObservers());
        final YieldTermStructure base = base(cpp.inputs().getString("base"));
        extrapolate(base, flag);
        final SimpleQuote[] spreads = { new SimpleQuote(0.001), new SimpleQuote(0.0035), new SimpleQuote(0.002) };
        final YieldTermStructure curve = derived(cpp.inputs().getString("curve"),
                new Handle<YieldTermStructure>(base), spreads);
        // Capture only registrations made during construction, including the deposit helpers' private indexes.
        final List<Observer> subscriptions = date.getObservers().stream().filter(o -> !existing.contains(o)).toList();

        final Set<Boolean> seen = new TreeSet<>();
        final Observer listener = () -> seen.add(curve.allowsExtrapolation());
        final List<Runnable> changes = List.of(
                () -> { },
                () -> extrapolate(base, !flag),
                base::notifyObservers,
                () -> extrapolate(curve, flag),
                () -> spreads[0].setValue(0.0015),
                () -> extrapolate(base, flag),
                () -> settings.setEvaluationDate(TODAY.add(7)));
        curve.addObserver(listener);
        try {
            checkSteps(name, cpp.expectedArray(), changes, curve, seen);
        } finally {
            // C++ destroys each case's observers before resetting the date for the next case.
            curve.deleteObserver(listener);
            for (final Observer observer : subscriptions) {
                date.deleteObserver(observer);
                if (observer instanceof final IborIndex index) {
                    IndexManager.getInstance().notifier(index.name()).deleteObserver(index);
                    index.forwardingTermStructure().deleteObserver(index);
                }
            }
        }
    }

    private void checkSteps(final String name, final JSONArray steps, final List<Runnable> changes,
            final YieldTermStructure curve, final Set<Boolean> seen) {
        final String[] names = { "built", "base_told", "base_moves", "curve_told", "spread_moves", "base_told_again",
                "next_week" };
        assertEquals(names.length, steps.length());
        for (int i = 0; i < names.length; ++i) {
            final JSONObject step = steps.getJSONObject(i);
            assertEquals(names[i], step.getString("step"));
            final String what = name + " " + names[i];
            seen.clear();
            String refused = "null";
            try {
                changes.get(i).run();
            } catch (final LibraryException e) {
                assertTrue(what + ": " + e.getMessage(), e.getMessage().startsWith(PREFIX));
                refused = cause(e);
            }
            final String message = refused;
            check.same(what + " refused", step.get("refused").toString(), () -> message);
            check.same(what + " seen", step.getJSONArray("seen").toString(), () -> new JSONArray(seen).toString());
            state(what, step, curve);
        }
    }

    private void state(final String what, final JSONObject cpp, final YieldTermStructure c) {
        check.same(what + " extrapolates", cpp.get("extrapolates"), c::allowsExtrapolation);
        check.date(what + " reference", cpp.get("reference"), c::referenceDate);
        check.date(what + " max date", cpp.get("max_date"), c::maxDate);
        check.value(what + " max time", cpp.get("max_time"), c::maxTime);
        check.same(what + " day counter", cpp.get("day_counter"), () -> c.dayCounter().name());
        if (cpp.getString("calendar").startsWith("no calendar")) {
            check.error(what + " calendar", cpp.get("calendar"), () -> c.calendar().name());
        } else {
            check.same(what + " calendar", cpp.get("calendar"), () -> c.calendar().name());
        }
        if (cpp.get("settlement_days") instanceof String) {
            check.error(what + " settlement days", cpp.get("settlement_days"), c::settlementDays);
        } else {
            check.same(what + " settlement days", cpp.get("settlement_days"), c::settlementDays);
        }
        discount(what + " within", cpp.get("within"), c, 1.5);
        discount(what + " beyond", cpp.get("beyond"), c, 9.25);
    }

    private void discount(final String what, final Object cpp, final YieldTermStructure c, final double t) {
        if (cpp instanceof String) {
            check.error(what, cpp, () -> c.discount(t));
        } else {
            check.value(what, cpp, () -> c.discount(t));
        }
    }

    private static String cause(final LibraryException e) {
        String message = e.getMessage();
        while (message.startsWith(PREFIX)) {
            message = message.substring(PREFIX.length());
        }
        return message;
    }

    private static void extrapolate(final YieldTermStructure curve, final boolean flag) {
        if (flag) {
            curve.enableExtrapolation();
        } else {
            curve.disableExtrapolation();
        }
    }

    private static Date inYears(final int n) {
        return SETTLEMENT.add(new Period(n, TimeUnit.Years));
    }

    private static YieldTermStructure base(final String name) {
        return switch (name) {
            // ends after five years
            case "zero" -> new InterpolatedZeroCurve<>(Linear.class,
                    new Date[] { SETTLEMENT.clone(), inYears(1), inYears(5) }, new double[] { 0.025, 0.028, 0.033 },
                    new Actual365Fixed(), new UnitedKingdom());
            // never ends, and starts two days after the evaluation date
            case "flat" -> new FlatForward(2, new Target(), 0.03, new Actual360());
            // has another idea of its last time than its day counter
            case "longer" -> new AbstractYieldTermStructure(SETTLEMENT.clone(), new Actual365Fixed()) {
                @Override
                protected double discountImpl(final double t) {
                    return JQuantMath.exp(-0.03 * t);
                }

                @Override
                public Date maxDate() {
                    return inYears(5);
                }

                @Override
                public double maxTime() {
                    return 7.0;
                }
            };
            default -> throw new AssertionError(name);
        };
    }

    @SuppressWarnings("unchecked")
    private static YieldTermStructure derived(final String name, final Handle<YieldTermStructure> base,
            final SimpleQuote[] spreads) {
        final Handle<Quote>[] quotes = new Handle[spreads.length];
        for (int i = 0; i < spreads.length; ++i) {
            quotes[i] = new Handle<Quote>(spreads[i]);
        }
        final Date[] dates = { inYears(1), inYears(3), inYears(8) };
        return switch (name) {
            case "implied" -> new ImpliedTermStructure<>(base, SETTLEMENT.add(new Period(6, TimeUnit.Months)));
            case "implied_moving" -> new ImpliedTermStructure<>(base, 5, new Target());
            case "forward_spreaded" -> new ForwardSpreadedTermStructure(base, quotes[0]);
            case "zero_spreaded" ->
                new ZeroSpreadedTermStructure(base, quotes[0], Compounding.Compounded, Frequency.Annual);
            case "ultimate_forward" ->
                new UltimateForwardTermStructure(base, quotes[0], quotes[1], new Period(2, TimeUnit.Years), 0.1);
            case "piecewise_zero_spreaded" ->
                new InterpolatedPiecewiseZeroSpreadedTermStructure(base, quotes, dates, new Linear());
            case "piecewise_forward_spreaded" ->
                new InterpolatedPiecewiseForwardSpreadedTermStructure(base, quotes, dates, new Linear());
            case "spread_discount" -> new InterpolatedSpreadDiscountCurve<>(LogLinear.class, base,
                    new Date[] { SETTLEMENT.clone(), inYears(1), inYears(8) }, new double[] { 1.0, 0.99, 0.95 },
                    new LogLinear());
            case "piecewise_spread" -> new PiecewiseSpreadYieldCurve<>(LogLinear.class, IterativeBootstrap.class,
                    base, new RateHelper[] { deposit(quotes[0], 6), deposit(quotes[1], 24) }, new LogLinear());
            default -> throw new AssertionError(name);
        };
    }

    private static RateHelper deposit(final Handle<Quote> rate, final int months) {
        return new DepositRateHelper(rate, new Period(months, TimeUnit.Months), 2, new Target(),
                BusinessDayConvention.Following, false, new Actual360());
    }
}
