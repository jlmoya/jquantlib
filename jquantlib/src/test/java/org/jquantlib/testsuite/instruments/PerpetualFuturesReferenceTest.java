/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.experimental.futures.DiscountingPerpetualFuturesEngine;
import org.jquantlib.experimental.futures.DiscountingPerpetualFuturesEngine.InterpolationType;
import org.jquantlib.experimental.futures.PerpetualFutures;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Perpetual futures against C++ for every payoff, funding type and funding unit. Reference:
 * {@code migration-harness/cpp/probes/instruments/perpetual_futures_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class PerpetualFuturesReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/perpetual_futures");
    private static final Date TODAY = new Date(15, Month.January, 2027);

    private final String name;

    public PerpetualFuturesReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Handle<YieldTermStructure> curve(final double r1, final double r2) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { TODAY, TODAY.add(new Period(80, TimeUnit.Years)) }, new double[] { r1, r2 },
                new Actual365Fixed()));
    }

    private static double npv(final PerpetualFutures trade, final double maxT, final double[] times,
            final double[] rates, final double[] diffs) {
        trade.setPricingEngine(new DiscountingPerpetualFuturesEngine(curve(0.03, 0.04), curve(0.01, 0.02),
                new Handle<Quote>(new SimpleQuote(10000.0)), times, rates, diffs, InterpolationType.PiecewiseConstant,
                maxT));
        return trade.NPV();
    }

    /** A trade made with the default arguments of the constructor. */
    private static PerpetualFutures shorter(final String name) {
        final PerpetualFutures.PayoffType linear = PerpetualFutures.PayoffType.Linear;
        final PerpetualFutures.FundingType previous = PerpetualFutures.FundingType.FundingWithPreviousSpot;
        final Period fiveDays = new Period(5, TimeUnit.Days);
        return switch (name) {
            case "defaults" -> new PerpetualFutures(linear);
            case "defaults, funding type" -> new PerpetualFutures(linear, previous);
            case "defaults, funding type and frequency" -> new PerpetualFutures(linear, previous, fiveDays);
            case "defaults, funding type, frequency and calendar" ->
                    new PerpetualFutures(linear, previous, fiveDays, new Target());
            default -> throw new AssertionError(name);
        };
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final double cpp = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getDouble("npv");
        final double java;
        if (name.startsWith("defaults")) {
            java = npv(shorter(name), 1.0, new double[] { 0.0 }, new double[] { 0.001 }, new double[] { 0.0001 });
        } else {
            final int length = in.getInt("length");
            final double maxT = in.getDouble("max_t");
            final double k = in.getDouble("rate");
            final PerpetualFutures trade = new PerpetualFutures(
                    PerpetualFutures.PayoffType.valueOf(in.getString("payoff")),
                    PerpetualFutures.FundingType.valueOf(in.getString("funding")),
                    new Period(length, TimeUnit.values()[in.getInt("unit")]),
                    in.getBoolean("target") ? new Target() : new NullCalendar(),
                    new ActualActual(ActualActual.Convention.ISDA));
            java = length == 0
                    ? npv(trade, maxT, new double[] { 0.0 }, new double[] { k }, new double[] { 0.1 * k })
                    : npv(trade, maxT, new double[] { 0.0, maxT / 3.0, maxT / 2.0 },
                            new double[] { k, 1.2 * k, 0.9 * k }, new double[] { 0.1 * k, 0.2 * k, 0.15 * k });
        }
        assertTrue("value " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }
}
