/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.interpolations.factories.MixedLinearCubic;
import org.jquantlib.math.interpolations.factories.MonotonicLogCubic;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.yieldcurves.SimpleZeroYield;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.Traits;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Yield curves from {@link IterativeBootstrap} against C++: the arguments of the bootstrap, helpers that are expired,
 * invalid or in the way of each other, solutions that start from the previous one, moving evaluation dates, and negative
 * rates for each kind of curve. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/iterative_bootstrap_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class IterativeBootstrapReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/iterative_bootstrap");

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final double NONE = Constants.NULL_REAL;
    private static final double[] NORMAL = {0.010, 0.012, 0.015, 0.018, 0.021, 0.024, 0.028, 0.032};
    private static final double[] HIGHER = {0.011, 0.014, 0.018, 0.022, 0.026, 0.029, 0.033, 0.036};
    private static final double[] NEGATIVE = {-0.006, -0.0055, -0.005, -0.004, -0.003, -0.002, 0.001, 0.005};
    private static final double[] HUGE = {0.9, 0.8, 0.7, 0.6, 0.5, 0.45, 0.4, 0.35};

    private final String name;
    private final JSONArray expected;
    private final DayCounter act365 = new Actual365Fixed();
    private final ReferenceCheck check = new ReferenceCheck();
    private int step = 0;

    public IterativeBootstrapReferenceTest(final String name) {
        this.name = name;
        this.expected = REFERENCE.getCase(name).expectedArray();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    /** Quotes of deposits over 1, 3 and 6 months and of swaps over 1, 2, 3, 5 and 10 years. */
    private static final class Market {
        private final List<SimpleQuote> quotes = new ArrayList<>();
        private final List<RateHelper> helpers = new ArrayList<>();

        Market(final double... rates) {
            final IborIndex index = new Euribor6M();
            final int[] tenors = {1, 3, 6, 1, 2, 3, 5, 10};
            for (int i = 0; i < rates.length; ++i) {
                quotes.add(new SimpleQuote(rates[i]));
                final Handle<Quote> quote = new Handle<>(quotes.get(i));
                helpers.add(i < 3
                        ? new DepositRateHelper(quote, new Period(tenors[i], TimeUnit.Months), 2, new Target(),
                                BusinessDayConvention.ModifiedFollowing, true, new Actual360())
                        : new SwapRateHelper(quote, new Period(tenors[i], TimeUnit.Years), new Target(),
                                Frequency.Annual, BusinessDayConvention.Unadjusted,
                                new Thirty360(Thirty360.Convention.BondBasis), index));
            }
        }

        void set(final double[] rates) {
            for (int i = 0; i < rates.length; ++i) {
                quotes.get(i).setValue(rates[i]);
            }
        }

        RateHelper[] array() {
            return helpers.toArray(new RateHelper[0]);
        }
    }

    private static Handle<Quote> quote(final double rate) {
        return new Handle<>(new SimpleQuote(rate));
    }

    private static RateHelper expired(final int day) {
        return new DepositRateHelper(quote(0.02), new Date(day, 6, 2015), new Euribor3M());
    }

    private PiecewiseYieldCurve<?, ?, ?> curve(final Class<? extends Traits> traits, final Date date,
            final RateHelper[] helpers, final Interpolator interpolator, final IterativeBootstrap bootstrap) {
        return new PiecewiseYieldCurve<>(traits, interpolator.getClass(), IterativeBootstrap.class, date, helpers,
                act365, interpolator, bootstrap);
    }

    private PiecewiseYieldCurve<?, ?, ?> curve(final RateHelper... helpers) {
        return curve(Discount.class, TODAY, helpers, new LogLinear(), new IterativeBootstrap());
    }

    /** Compares the nodes of the curve, or the error, with the next step of the reference. */
    private void next(final PiecewiseYieldCurve<?, ?, ?> curve) {
        final JSONObject cpp = expected.getJSONObject(step);
        final String what = "step " + step++;
        if (cpp.has("throws")) {
            check.same(what, cpp.getString("throws"), () -> {
                try {
                    curve.dates();
                    return "no error";
                } catch (final LibraryException e) {
                    return e.getMessage();
                }
            });
            return;
        }
        check.values(what + ", data", cpp.get("data"), curve::data);
        check.dates(what + ", dates", cpp.get("dates"), () -> Arrays.asList(curve.dates()));
        check.date(what + ", last date", cpp.get("maxDate"), curve::maxDate);
    }

    @Test
    public void againstCpp() {
        final String kind = name.substring(name.indexOf('_') + 1);
        try {
            if (name.startsWith("arguments_")) {
                final IterativeBootstrap bootstrap = bootstrap(kind);
                final Market market = new Market(NORMAL);
                final var curve = curve(Discount.class, TODAY, market.array(), new LogLinear(), bootstrap);
                next(curve);
                market.set(HIGHER);
                next(curve);
            } else if (name.startsWith("helpers_")) {
                next(withHelpers(kind));
            } else if (name.startsWith("date_")) {
                evaluationDates("moving_curve".equals(kind));
            } else {
                rates(kind);
            }
        } catch (final LibraryException e) {
            check.same("construction", expected.getJSONObject(step++).optString("throws", "no error"), e::getMessage);
        }
        check.same("steps", expected.length(), () -> step);
        check.assertNoDifference();
    }

    private static IterativeBootstrap bootstrap(final String arguments) {
        return switch (arguments) {
            case "none" -> new IterativeBootstrap();
            case "accuracy" -> new IterativeBootstrap(1e-4);
            case "bounds" -> new IterativeBootstrap(NONE, 0.5, 1.1);
            case "bounds_too_narrow" -> new IterativeBootstrap(NONE, 0.99, 1.0);
            case "bounds_extended" -> new IterativeBootstrap(NONE, 0.99, 1.0, 5, 1.5, 1.2);
            case "bounds_fallback" -> new IterativeBootstrap(NONE, 0.98, 1.0, 2, 1.1, 1.05, true, 7, 100);
            case "few_evaluations" -> new IterativeBootstrap(NONE, NONE, NONE, 1, 2.0, 2.0, false, 10, 4);
            case "few_evaluations_fallback" -> new IterativeBootstrap(NONE, NONE, NONE, 1, 2.0, 2.0, true, 10, 4);
            case "max_factor" -> new IterativeBootstrap(NONE, NONE, NONE, 2, 0.5, 2.0);
            case "min_factor" -> new IterativeBootstrap(NONE, NONE, NONE, 2, 2.0, 0.5);
            default -> throw new IllegalArgumentException(arguments);
        };
    }

    private PiecewiseYieldCurve<?, ?, ?> withHelpers(final String kind) {
        final Market market = new Market(NORMAL);
        final List<RateHelper> helpers = market.helpers;
        switch (kind) {
            case "none" -> helpers.clear();
            case "expired" -> Collections.addAll(helpers, expired(8), expired(9));
            case "all_expired" -> {
                return curve(expired(8), expired(9));
            }
            case "too_few" -> {
                return curve(ZeroYield.class, TODAY, new RateHelper[] {new Market(0.01).helpers.get(0), expired(8)},
                        new MixedLinearCubic(1, MixedLinearCubicInterpolation.Behavior.ShareRanges,
                                DerivativeApprox.Spline, true, BoundaryCondition.SecondDerivative, 0.0,
                                BoundaryCondition.SecondDerivative, 0.0),
                        new IterativeBootstrap());
            }
            case "same_pillar" -> helpers.add(new Market(0.01, 0.012).helpers.get(1));
            case "unsorted" -> {
                Collections.swap(helpers, 0, 6);
                Collections.swap(helpers, 2, 3);
            }
            case "invalid_quote" -> market.quotes.get(4).reset();
            case "does_not_extend" -> helpers.set(3, new FraRateHelper(quote(0.02), 3, new Euribor6M(),
                    Pillar.Choice.CustomDate, new Date(18, 2, 2016), true));
            case "pillar_before_the_end" -> {
                return curve(helpers.get(0), helpers.get(1), helpers.get(2),
                        new FraRateHelper(quote(0.02), 6, new Euribor6M(), Pillar.Choice.CustomDate,
                                new Date(1, 9, 2016), true),
                        new FraRateHelper(quote(0.02), 12, new Euribor6M()));
            }
            default -> throw new IllegalArgumentException(kind);
        }
        return curve(market.array());
    }

    private void evaluationDates(final boolean moving) {
        final Market market = new Market(NORMAL);
        final PiecewiseYieldCurve<?, ?, ?> curve = moving
                ? new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class, 0,
                        new Target(), market.array(), act365)
                : curve(market.array());
        for (final int days : new int[] {0, 1, 40, -7}) {
            new Settings().setEvaluationDate(TODAY.add(days));
            next(curve);
        }
    }

    private void rates(final String kind) {
        final Class<? extends Traits> traits = switch (kind.substring(0, kind.indexOf('_'))) {
            case "discount" -> Discount.class;
            case "zero" -> ZeroYield.class;
            case "forward" -> ForwardRate.class;
            default -> SimpleZeroYield.class;
        };
        final Interpolator interpolator = switch (kind.substring(kind.indexOf('_') + 1)) {
            case "linear" -> new Linear();
            case "loglinear" -> new LogLinear();
            case "logcubic" -> new MonotonicLogCubic();
            case "cubic" -> new Cubic();
            default -> new BackwardFlat();
        };
        final Market market = new Market(NORMAL);
        final var curve = curve(traits, TODAY, market.array(), interpolator, new IterativeBootstrap());
        for (final double[] quotes : List.of(NORMAL, HIGHER, HUGE, NORMAL, NEGATIVE)) {
            market.set(quotes);
            next(curve);
        }
        next(curve(traits, TODAY, new Market(NEGATIVE).array(), interpolator, new IterativeBootstrap()));
    }
}
