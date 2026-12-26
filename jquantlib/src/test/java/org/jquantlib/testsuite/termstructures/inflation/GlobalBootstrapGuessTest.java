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

package org.jquantlib.testsuite.termstructures.inflation;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.EUHICPXT;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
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
 * Where the global bootstrap of a zero-inflation curve starts from, and the curve it finds, against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/inflation/inflation_global_bootstrap_guess_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class GlobalBootstrapGuessTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/inflation/global_bootstrap_guess");

    private final String name;
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();

    public GlobalBootstrapGuessTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        IndexManager.getInstance().clearHistories();
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    /** Keeps the curve data seen by the first valuation of each bootstrap, that is the initial guess. */
    private static final class Recorder extends ZeroCouponInflationSwapHelper {
        private PiecewiseZeroInflationCurve<Linear> curve;
        private boolean armed;
        private double[] guess;

        Recorder(final Handle<Quote> quote, final Date start, final Date end, final DayCounter dayCounter,
                final ZeroInflationIndex index, final CPI.InterpolationType interpolation) {
            super(quote, new Period(3, TimeUnit.Months), start, end, new Target(),
                    BusinessDayConvention.ModifiedFollowing, dayCounter, index, interpolation);
        }

        @Override
        public double impliedQuote() {
            if (armed) {
                armed = false;
                guess = curve.data().clone();
            }
            return super.impliedQuote();
        }
    }

    private static void check(final String message, final JSONArray expected, final double[] actual) {
        assertEquals(message + " size", expected.length(), actual.length);
        for (int i = 0; i < actual.length; ++i) {
            final double e = expected.getDouble(i);
            assertEquals(message + "[" + i + "]", e, actual[i], Math.max(1.0e-14, 1.0e-12 * Math.abs(e)));
        }
    }

    @Test
    public void startsWhereCppStarts() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final JSONObject in = reference.inputs();
        final Date today = new Date(in.getLong("today"));
        final DayCounter dayCounter = new Thirty360(Thirty360.Convention.BondBasis);
        new Settings().setEvaluationDate(today.clone());

        final ZeroInflationIndex index = new EUHICPXT();
        for (int month = 1; month <= 12; ++month) {
            index.addFixing(new Date(1, Month.valueOf(month), 2025), 126.0 + 0.2 * month, true);
        }

        final List<SimpleQuote> quotes = new ArrayList<>();
        final List<Recorder> recorders = new ArrayList<>();
        final JSONArray swaps = in.getJSONArray("swaps");
        for (int i = 0; i < swaps.length(); ++i) {
            final JSONObject swap = swaps.getJSONObject(i);
            final Date start = new Date(swap.getLong("start"));
            quotes.add(new SimpleQuote(swap.getDouble("rate")));
            recorders.add(new Recorder(new Handle<Quote>(quotes.get(i)), start,
                    start.add(new Period(swap.getInt("years"), TimeUnit.Years)), dayCounter, index,
                    in.getBoolean("linear") ? CPI.InterpolationType.Linear : CPI.InterpolationType.Flat));
        }
        final PiecewiseZeroInflationCurve<Linear> curve = new PiecewiseZeroInflationCurve<Linear>(Linear.class, today,
                new Date(in.getLong("base_date")), Frequency.Monthly, dayCounter,
                new ArrayList<ZeroCouponInflationSwapHelper>(recorders), 1.0e-12, new GlobalBootstrap<>(PiecewiseZeroInflationCurve.class));
        for (final Recorder r : recorders) {
            r.curve = curve;
        }

        final JSONArray steps = (JSONArray) reference.expectedRaw();
        for (int i = 0; i < steps.length(); ++i) {
            final JSONObject expected = steps.getJSONObject(i);
            final String step = expected.getString("step");
            final double shift = switch (step) {
                case "first" -> 0.0;
                case "quotes_moved" -> 0.0025;
                case "quotes_moved_again" -> -0.0040;
                default -> throw new IllegalArgumentException(step);
            };
            for (final SimpleQuote q : quotes) {
                q.setValue(q.value() + shift);
            }
            for (final Recorder r : recorders) {
                r.armed = true;
            }
            final double[] data = curve.data();
            check(step + " guess", expected.getJSONArray("guess"), recorders.get(recorders.size() - 1).guess);
            final Date[] dates = curve.dates();
            final JSONArray serials = expected.getJSONArray("dates");
            assertEquals(step + " dates", serials.length(), dates.length);
            for (int j = 0; j < dates.length; ++j) {
                assertEquals(step + " date[" + j + "]", serials.getLong(j), dates[j].serialNumber());
            }
            assertEquals(step + " max date", expected.getLong("max_date"), curve.maxDate().serialNumber());
            check(step + " data", expected.getJSONArray("data"), data);
        }
    }
}
