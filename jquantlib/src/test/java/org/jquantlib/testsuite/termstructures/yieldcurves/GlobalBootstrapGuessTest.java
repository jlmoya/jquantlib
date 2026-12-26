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

package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.AdditionalBootstrapVariables;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.FuturesRateHelper;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.yieldcurves.MultiCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseSpreadYieldCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SimpleQuoteVariables;
import org.jquantlib.termstructures.yieldcurves.SimpleZeroYield;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.ReferenceReader;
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
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Where the global bootstrap starts from, and the curve it finds, against C++: the first time, after the quotes change,
 * after the evaluation date moves and after an instrument expires. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/global_bootstrap_guess_probe.cpp}.
 */
@RunWith(Parameterized.class)
@SuppressWarnings({ "unchecked", "rawtypes" })
public class GlobalBootstrapGuessTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/global_bootstrap_guess");

    private static final double ACCURACY = 1.0e-12;
    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final Calendar CALENDAR = new Target();
    private static final DayCounter DAY_COUNTER = new Actual365Fixed();

    private final String name;
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final boolean savedAtPar = IborCoupon.Settings.getInstance().usingAtParCoupons();

    public GlobalBootstrapGuessTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedEvaluationDate);
        if (savedAtPar) {
            IborCoupon.Settings.getInstance().createAtParCoupons();
        } else {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
    }

    /** Levenberg-Marquardt that keeps the point each minimization starts from. */
    private static final class Recorder extends OptimizationMethod {
        private final LevenbergMarquardt lm = new LevenbergMarquardt(ACCURACY, ACCURACY, ACCURACY);
        private final List<Array> guesses = new ArrayList<>();

        @Override
        public EndCriteria.Type minimize(final Problem p, final EndCriteria endCriteria) {
            guesses.add(p.currentValue().clone());
            return lm.minimize(p, endCriteria);
        }
    }

    /** SimpleQuoteVariables that keeps what it is told about the curve. */
    private static final class Variables implements AdditionalBootstrapVariables {
        private final SimpleQuoteVariables variables;
        private boolean valid;

        Variables(final List<SimpleQuote> quotes) {
            variables = new SimpleQuoteVariables(quotes, List.of(0.01, 0.02), List.of(Constants.NULL_REAL, 0.0));
        }

        @Override
        public Array initialize(final boolean validData) {
            valid = validData;
            return variables.initialize(validData);
        }

        @Override
        public void update(final Array x) {
            variables.update(x);
        }
    }

    /** A guess of the caller, that keeps what it is told about the curve. */
    private static final class Guess implements GlobalBootstrap.InitialGuess {
        private final boolean discounts;
        private final List<double[]> times = new ArrayList<>();
        private final List<double[]> data = new ArrayList<>();

        Guess(final boolean discounts) {
            this.discounts = discounts;
        }

        @Override
        public Array evaluate(final double[] t, final double[] d) {
            times.add(t.clone());
            data.add(d.clone());
            final double[] result = new double[t.length - 1];
            for (int i = 0; i < result.length; ++i) {
                result[i] = discounts ? Math.exp(-0.03 * t[i + 1]) : 0.03 + 0.001 * i;
            }
            return new Array(result);
        }
    }

    private static final class Market {
        private final List<SimpleQuote> quotes = new ArrayList<>();
        private final List<RateHelper> helpers = new ArrayList<>();

        Market(final double shift, final Handle<YieldTermStructure> discount) {
            for (final int months : new int[] { 1, 3 }) {
                helpers.add(new DepositRateHelper(quote(0.02 + shift + 0.001 * months),
                        new Period(months, TimeUnit.Months), 2, CALENDAR, BusinessDayConvention.ModifiedFollowing,
                        true, new Actual360()));
            }
            // expires on June 18th, whatever the evaluation date
            helpers.add(new FuturesRateHelper(quote(100.0 - 100.0 * (0.027 + shift)), new Date(18, Month.March, 2026),
                    3, CALENDAR, BusinessDayConvention.ModifiedFollowing, true, new Actual360()));
            for (final int years : new int[] { 2, 5 }) {
                helpers.add(new SwapRateHelper(quote(0.028 + shift + 0.001 * years), new Period(years, TimeUnit.Years),
                        CALENDAR, Frequency.Annual, BusinessDayConvention.Unadjusted,
                        new Thirty360(Thirty360.Convention.BondBasis), new Euribor6M(), new Handle<Quote>(),
                        new Period(0, TimeUnit.Days), discount));
            }
        }

        private Handle<Quote> quote(final double value) {
            quotes.add(new SimpleQuote(value));
            return new Handle<Quote>(quotes.get(quotes.size() - 1));
        }

        RateHelper[] instruments() {
            return helpers.toArray(new RateHelper[0]);
        }

        void move(final double shift) {
            for (int i = 0; i < quotes.size(); ++i) {
                final SimpleQuote q = quotes.get(i);
                q.setValue(q.value() + (i == 2 ? -100.0 * shift : shift));
            }
        }
    }

    private static PiecewiseYieldCurve curve(final String traits, final boolean moving, final Market market,
            final GlobalBootstrap bootstrap) {
        final Class<?> classT = switch (traits) {
            case "discount" -> Discount.class;
            case "zero" -> ZeroYield.class;
            case "forward" -> ForwardRate.class;
            case "simple_zero" -> SimpleZeroYield.class;
            default -> throw new IllegalArgumentException(traits);
        };
        final Interpolator interpolator = switch (traits) {
            case "discount" -> new LogLinear();
            case "forward" -> new BackwardFlat();
            default -> new Linear();
        };
        final Handle<Quote>[] jumps = new Handle[0];
        return moving
                ? new PiecewiseYieldCurve(classT, interpolator.getClass(), GlobalBootstrap.class, 2, CALENDAR,
                        market.instruments(), DAY_COUNTER, jumps, new Date[0], ACCURACY, interpolator, bootstrap)
                : new PiecewiseYieldCurve(classT, interpolator.getClass(), GlobalBootstrap.class,
                        CALENDAR.advance(TODAY, 2, TimeUnit.Days), market.instruments(), DAY_COUNTER, jumps,
                        new Date[0], ACCURACY, interpolator, bootstrap);
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = a.get(i);
        }
        return values;
    }

    private static void check(final String message, final double expected, final double actual) {
        assertEquals(message, expected, actual, Math.max(1.0e-14, 1.0e-12 * Math.abs(expected)));
    }

    private static void check(final String message, final JSONArray expected, final double[] actual) {
        assertEquals(message + " size", expected.length(), actual.length);
        for (int i = 0; i < actual.length; ++i) {
            check(message + "[" + i + "]", expected.getDouble(i), actual[i]);
        }
    }

    private static void check(final String message, final JSONObject expected, final PiecewiseYieldCurve curve) {
        final Date[] dates = curve.dates();
        final JSONArray serials = expected.getJSONArray("dates");
        assertEquals(message + " dates", serials.length(), dates.length);
        for (int i = 0; i < dates.length; ++i) {
            assertEquals(message + " date[" + i + "]", serials.getLong(i), dates[i].serialNumber());
        }
        check(message + " data", expected.getJSONArray("data"), curve.data());
        assertEquals(message + " max date", expected.getLong("max_date"), curve.maxDate().serialNumber());
    }

    private static void moveTo(final String step, final Market market) {
        switch (step) {
            case "first" -> { }
            case "quotes_moved" -> market.move(0.0025);
            case "next_day" -> new Settings().setEvaluationDate(TODAY.add(1));
            case "future_expired" -> new Settings().setEvaluationDate(new Date(1, Month.July, 2026));
            case "quotes_moved_again" -> market.move(-0.005);
            default -> throw new IllegalArgumentException(step);
        }
    }

    @Test
    public void startsWhereCppStarts() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final JSONObject in = reference.inputs();
        final JSONArray steps = (JSONArray) reference.expectedRaw();
        final Recorder recorder = new Recorder();
        if (in.getBoolean("multi")) {
            checkMultiCurve(steps, recorder);
            return;
        }

        final Market market = new Market(0.0, new Handle<YieldTermStructure>());
        final boolean moving = in.getBoolean("moving");
        Variables variables = null;
        Guess given = null;
        final PiecewiseYieldCurve curve;
        if (in.getBoolean("variables")) {
            final List<SimpleQuote> quotes = List.of(new SimpleQuote(0.5), new SimpleQuote(0.5));
            variables = new Variables(quotes);
            final GlobalBootstrap.AdditionalPenalties penalties = (times, data) -> new Array(new double[] {
                    quotes.get(0).value() - 0.1 * data[data.length - 1], quotes.get(1).value() - 0.05 });
            curve = curve("discount", moving, market, new GlobalBootstrap(PiecewiseYieldCurve.class, ACCURACY, recorder,
                    null, null, null, null, penalties, variables));
        } else if (in.getBoolean("guess")) {
            given = new Guess(in.getString("traits").equals("discount"));
            curve = curve(in.getString("traits"), moving, market,
                    new GlobalBootstrap(PiecewiseYieldCurve.class, ACCURACY, recorder, null, null, given));
        } else {
            final GlobalBootstrap bootstrap =
                    new GlobalBootstrap(PiecewiseYieldCurve.class, ACCURACY, recorder, null, null);
            if (in.getString("traits").equals("spread")) {
                final Handle<YieldTermStructure> base = new Handle<YieldTermStructure>(new FlatForward(
                        CALENDAR.advance(TODAY, 2, TimeUnit.Days), 0.025, DAY_COUNTER));
                curve = new PiecewiseSpreadYieldCurve(LogLinear.class, GlobalBootstrap.class, base,
                        market.instruments(), new LogLinear(), bootstrap);
            } else {
                curve = curve(in.getString("traits"), moving, market, bootstrap);
            }
        }
        curve.enableExtrapolation();

        for (int i = 0; i < steps.length(); ++i) {
            final JSONObject expected = steps.getJSONObject(i);
            final String step = expected.getString("step");
            moveTo(step, market);
            curve.data();
            assertEquals(step + " bootstraps", i + 1, recorder.guesses.size());
            check(step + " guess", expected.getJSONArray("guess"), values(recorder.guesses.get(i)));
            if (variables != null) {
                assertEquals(step + " valid", expected.getBoolean("valid"), variables.valid);
            }
            if (given != null) {
                final JSONObject told = expected.getJSONObject("given");
                assertEquals(step + " guesses", i + 1, given.times.size());
                check(step + " given times", told.getJSONArray("times"), given.times.get(i));
                check(step + " given data", told.getJSONArray("data"), given.data.get(i));
            }
            check(step, expected, curve);
        }
    }

    private static void checkMultiCurve(final JSONArray steps, final Recorder recorder) {
        final RelinkableHandle<YieldTermStructure> discountHandle = new RelinkableHandle<YieldTermStructure>();
        final RelinkableHandle<YieldTermStructure> forecastHandle = new RelinkableHandle<YieldTermStructure>();
        final Market discountMarket = new Market(-0.005, new Handle<YieldTermStructure>());
        final Market forecastMarket = new Market(0.0, discountHandle);
        final PiecewiseYieldCurve discount = curve("discount", true, discountMarket,
                new GlobalBootstrap(PiecewiseYieldCurve.class, ACCURACY));
        final PiecewiseYieldCurve forecast = curve("zero", true, forecastMarket,
                new GlobalBootstrap(PiecewiseYieldCurve.class, ACCURACY));
        final MultiCurve curves =
                new MultiCurve(recorder, new EndCriteria(1000, 10, ACCURACY, ACCURACY, ACCURACY));
        curves.addBootstrappedCurve(discountHandle, discount);
        curves.addBootstrappedCurve(forecastHandle, forecast);

        for (int i = 0; i < steps.length(); ++i) {
            final JSONObject expected = steps.getJSONObject(i);
            final String step = expected.getString("step");
            moveTo(step, discountMarket);
            discount.data();
            forecast.data();
            assertEquals(step + " bootstraps", i + 1, recorder.guesses.size());
            check(step + " guess", expected.getJSONArray("guess"), values(recorder.guesses.get(i)));
            check(step + " discount", expected.getJSONObject("discount"), discount);
            check(step + " forecast", expected.getJSONObject("forecast"), forecast);
        }
    }
}
