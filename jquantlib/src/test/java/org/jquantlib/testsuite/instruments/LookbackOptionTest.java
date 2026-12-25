/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.ContinuousFixedLookbackOption;
import org.jquantlib.instruments.ContinuousFloatingLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFixedLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.TypePayoff;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousFloatingLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousPartialFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousPartialFloatingLookbackEngine;
import org.jquantlib.pricingengines.lookback.MakeMCLookbackEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/** Port of {@code test-suite/lookbackoptions.cpp}, with the data and tolerances of C++. */
public class LookbackOptionTest {

    private static final double TOL = 1.0e-4;

    /** A single C++ {@code LookbackOptionData} row. */
    private static final class Data {
        final Option.Type type;
        final double strike;
        final double minmax;
        final double s;        // spot
        final double q;        // dividend
        final double r;        // risk-free rate
        final double t;        // time to maturity (years)
        final double v;        // volatility
        final double l;        // lambda (partial-time)
        final double t1;       // time to start/end of lookback period
        final double result;
        Data(final Option.Type type, final double strike, final double minmax,
             final double s, final double q, final double r,
             final double t, final double v,
             final double l, final double t1, final double result) {
            this.type = type;     this.strike = strike; this.minmax = minmax;
            this.s = s;           this.q = q;           this.r = r;
            this.t = t;           this.v = v;
            this.l = l;           this.t1 = t1;         this.result = result;
        }
    }

    private static BlackScholesMertonProcess makeProcess(
            final Date today, final double s, final double q, final double r, final double v,
            final DayCounter dc) {
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(s));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(q)), dc,
                        Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(r)), dc,
                        Compounding.Continuous, Frequency.Annual));
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(today, new NullCalendar(),
                        new Handle<Quote>(new SimpleQuote(v)), dc));
        return new BlackScholesMertonProcess(spot, qTS, rTS, volTS);
    }

    private static Date today() {
        final Date today = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        return today;
    }

    /**
     * Mirrors C++ {@code timeToDays(t)}: takes a time-in-years and returns a
     * Date-offset count of days. Uses 360 to match Actual/360 day counter.
     */
    private static int timeToDays(final double t) {
        return (int) Math.round(t * 360);
    }

    @Test
    public void testAnalyticContinuousFloatingLookback() {
        // data from "Option Pricing Formulas", Haug, 1998, pg.61-62
        final Data[] values = {
            new Data(Option.Type.Call, 0, 100, 120.0, 0.06, 0.10, 0.50, 0.30, 0, 0, 25.3533),
            new Data(Option.Type.Call, 0, 100, 100.0, 0.00, 0.05, 1.00, 0.30, 0, 0, 23.7884),
            new Data(Option.Type.Call, 0, 100, 100.0, 0.00, 0.05, 0.20, 0.30, 0, 0, 10.7190),
            new Data(Option.Type.Call, 0, 100, 110.0, 0.00, 0.05, 0.20, 0.30, 0, 0, 14.4597),
            new Data(Option.Type.Put, 0, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 15.3526),
            new Data(Option.Type.Put, 0, 110, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 16.8468),
            new Data(Option.Type.Put, 0, 120, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 21.0645),
        };

        final DayCounter dc = new Actual360();
        final Date today = today();

        for (final Data d : values) {
            final BlackScholesMertonProcess process = makeProcess(today, d.s, d.q, d.r, d.v, dc);
            final Exercise exercise = new EuropeanExercise(today.add(timeToDays(d.t)));
            final TypePayoff payoff = new FloatingTypePayoff(d.type);
            final ContinuousFloatingLookbackOption option =
                    new ContinuousFloatingLookbackOption(d.minmax, payoff, exercise);
            option.setPricingEngine(new AnalyticContinuousFloatingLookbackEngine(process));

            final double npv = option.NPV();
            assertEquals("type=" + d.type + " s=" + d.s + " minmax=" + d.minmax
                    + " r=" + d.r + " t=" + d.t + " v=" + d.v,
                    d.result, npv, TOL);
        }
    }

    @Test
    public void testAnalyticContinuousFixedLookback() {
        // data from "Option Pricing Formulas", Haug, 1998, pg.63-64
        final Data[] values = {
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 13.2687),
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 18.9263),
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 24.9857),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 8.5126),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 14.1702),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 20.2296),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 4.3908),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 9.8905),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 15.8512),
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 18.3241),
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 26.0731),
            new Data(Option.Type.Call, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 34.7116),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 13.8000),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 21.5489),
            new Data(Option.Type.Call, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 30.1874),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 9.5445),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 17.2965),
            new Data(Option.Type.Call, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 25.9002),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 0.6899),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 4.4448),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 8.9213),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 3.3917),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 8.3177),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 13.1579),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.10, 0, 0, 8.1478),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.20, 0, 0, 13.0739),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 0.50, 0.30, 0, 0, 17.9140),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 1.0534),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 6.2813),
            new Data(Option.Type.Put, 95, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 12.2376),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 3.8079),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 10.1294),
            new Data(Option.Type.Put, 100, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 16.3889),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.10, 0, 0, 8.3321),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.20, 0, 0, 14.6536),
            new Data(Option.Type.Put, 105, 100, 100.0, 0.00, 0.10, 1.00, 0.30, 0, 0, 20.9130),
        };

        final DayCounter dc = new Actual360();
        final Date today = today();

        for (final Data d : values) {
            final BlackScholesMertonProcess process = makeProcess(today, d.s, d.q, d.r, d.v, dc);
            final Exercise exercise = new EuropeanExercise(today.add(timeToDays(d.t)));
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(d.type, d.strike);
            final ContinuousFixedLookbackOption option =
                    new ContinuousFixedLookbackOption(d.minmax, payoff, exercise);
            option.setPricingEngine(new AnalyticContinuousFixedLookbackEngine(process));

            final double npv = option.NPV();
            assertEquals("type=" + d.type + " s=" + d.s + " strike=" + d.strike
                    + " r=" + d.r + " t=" + d.t + " v=" + d.v,
                    d.result, npv, TOL);
        }
    }

    @Test
    public void testAnalyticContinuousPartialFloatingLookback() {
        // data from "Option Pricing Formulas, Second Edition", Haug, 2006, pg.146
        final Data[] values = {
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.25, 8.6524),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.5, 9.2128),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.75, 9.5567),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.25, 10.5751),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.5, 11.2601),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.75, 11.6804),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.25, 13.3402),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.5, 14.5121),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.75, 15.314),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.25, 16.3047),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.5, 17.737),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.75, 18.7171),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.25, 17.9831),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.5, 19.6618),
            new Data(Option.Type.Call, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.75, 20.8493),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.25, 21.9793),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.5, 24.0311),
            new Data(Option.Type.Call, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.75, 25.4825),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.25, 2.7189),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.5, 3.4639),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.1, 1, 0.75, 4.1912),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.25, 3.3231),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.5, 4.2336),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.1, 1, 0.75, 5.1226),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.25, 7.9153),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.5, 9.5825),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.2, 1, 0.75, 11.0362),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.25, 9.6743),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.5, 11.7119),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.2, 1, 0.75, 13.4887),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.25, 13.4719),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.5, 16.1495),
            new Data(Option.Type.Put, 0, 90, 90, 0, 0.06, 1, 0.3, 1, 0.75, 18.4071),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.25, 16.4657),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.5, 19.7383),
            new Data(Option.Type.Put, 0, 110, 110, 0, 0.06, 1, 0.3, 1, 0.75, 22.4976),
        };

        final DayCounter dc = new Actual360();
        final Date today = today();

        for (final Data d : values) {
            final BlackScholesMertonProcess process = makeProcess(today, d.s, d.q, d.r, d.v, dc);
            final Date matDate = today.add(timeToDays(d.t));
            final Date lookbackEnd = today.add(timeToDays(d.t1));
            final Exercise exercise = new EuropeanExercise(matDate);
            final TypePayoff payoff = new FloatingTypePayoff(d.type);
            final ContinuousPartialFloatingLookbackOption option =
                    new ContinuousPartialFloatingLookbackOption(d.minmax, d.l, lookbackEnd, payoff, exercise);
            option.setPricingEngine(new AnalyticContinuousPartialFloatingLookbackEngine(process));

            final double npv = option.NPV();
            assertEquals("type=" + d.type + " s=" + d.s + " minmax=" + d.minmax
                    + " l=" + d.l + " t1=" + d.t1,
                    d.result, npv, TOL);
        }
    }

    @Test
    public void testAnalyticContinuousPartialFixedLookback() {
        // data from "Option Pricing Formulas, Second Edition", Haug, 2006, pg.148
        final Data[] values = {
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.25, 20.2845),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.5, 19.6239),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.75, 18.6244),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.25, 4.0432),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.5, 3.958),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.75, 3.7015),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.25, 27.5385),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.5, 25.8126),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.75, 23.4957),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.25, 11.4895),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.5, 10.8995),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.75, 9.8244),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.25, 35.4578),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.5, 32.7172),
            new Data(Option.Type.Call, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.75, 29.1473),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.25, 19.725),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.5, 18.4025),
            new Data(Option.Type.Call, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.75, 16.2976),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.25, 0.4973),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.5, 0.4632),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.1, 0, 0.75, 0.3863),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.25, 12.6978),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.5, 10.9492),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.1, 0, 0.75, 9.1555),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.25, 4.5863),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.5, 4.1925),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.2, 0, 0.75, 3.5831),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.25, 19.0255),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.5, 16.9433),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.2, 0, 0.75, 14.6505),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.25, 9.9348),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.5, 9.1111),
            new Data(Option.Type.Put, 90, 0, 100, 0, 0.06, 1, 0.3, 0, 0.75, 7.9267),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.25, 25.2112),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.5, 22.8217),
            new Data(Option.Type.Put, 110, 0, 100, 0, 0.06, 1, 0.3, 0, 0.75, 20.0566),
        };

        final DayCounter dc = new Actual360();
        final Date today = today();

        for (final Data d : values) {
            final BlackScholesMertonProcess process = makeProcess(today, d.s, d.q, d.r, d.v, dc);
            final Date matDate = today.add(timeToDays(d.t));
            final Date lookbackStart = today.add(timeToDays(d.t1));
            final Exercise exercise = new EuropeanExercise(matDate);
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(d.type, d.strike);
            final ContinuousPartialFixedLookbackOption option =
                    new ContinuousPartialFixedLookbackOption(lookbackStart, payoff, exercise);
            option.setPricingEngine(new AnalyticContinuousPartialFixedLookbackEngine(process));

            final double npv = option.NPV();
            assertEquals("type=" + d.type + " strike=" + d.strike + " s=" + d.s
                    + " t=" + d.t + " t1=" + d.t1,
                    d.result, npv, TOL);
        }
    }

    /** The Monte Carlo engines against the analytic ones. */
    @Test
    public void testMonteCarloLookback() {
        final double tolerance = 0.1;
        final DayCounter dc = new Actual360();
        final Date today = today();

        final double strike = 90.0;
        final double t = 1.0;
        final double t1 = 0.25;

        final Date exDate = today.add(timeToDays(t));
        final Exercise exercise = new EuropeanExercise(exDate);

        // C++ uses spot=100, q=0, r=0.06, vol=0.1 (Black-Scholes-Merton).
        final BlackScholesMertonProcess process = makeProcess(today, 100.0, 0.0, 0.06, 0.1, dc);

        final Option.Type[] types = { Option.Type.Call, Option.Type.Put };

        for (final Option.Type type : types) {
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);

            // ---- Partial Fixed ----
            final Date lookbackStart = today.add(timeToDays(t1));
            final ContinuousPartialFixedLookbackOption partialFixed =
                    new ContinuousPartialFixedLookbackOption(lookbackStart, payoff, exercise);
            partialFixed.setPricingEngine(
                    new AnalyticContinuousPartialFixedLookbackEngine(process));
            final double pfAnalytical = partialFixed.NPV();
            final PricingEngine pfMcEngine = MakeMCLookbackEngine.partialFixed(process)
                    .withSteps(2000)
                    .withAntitheticVariate()
                    .withSeed(1L)
                    .withAbsoluteTolerance(tolerance)
                    .value();
            partialFixed.setPricingEngine(pfMcEngine);
            final double pfMc = partialFixed.NPV();
            assertTrue("Partial Fixed type=" + type
                    + " analytical=" + pfAnalytical + " mc=" + pfMc,
                    Math.abs(pfAnalytical - pfMc) <= tolerance);

            // ---- Fixed ----
            final double minMax = 100.0;
            final ContinuousFixedLookbackOption fixed =
                    new ContinuousFixedLookbackOption(minMax, payoff, exercise);
            fixed.setPricingEngine(new AnalyticContinuousFixedLookbackEngine(process));
            final double fAnalytical = fixed.NPV();
            final PricingEngine fMcEngine = MakeMCLookbackEngine.fixed(process)
                    .withSteps(2000)
                    .withAntitheticVariate()
                    .withSeed(1L)
                    .withAbsoluteTolerance(tolerance)
                    .value();
            fixed.setPricingEngine(fMcEngine);
            final double fMc = fixed.NPV();
            assertTrue("Fixed type=" + type
                    + " analytical=" + fAnalytical + " mc=" + fMc,
                    Math.abs(fAnalytical - fMc) <= tolerance);

            // ---- Partial Floating ----
            final double lambda = 1.0;
            final Date lookbackEnd = today.add(timeToDays(t1));
            final TypePayoff floatingPayoff = new FloatingTypePayoff(type);
            final ContinuousPartialFloatingLookbackOption partialFloating =
                    new ContinuousPartialFloatingLookbackOption(minMax, lambda, lookbackEnd,
                            floatingPayoff, exercise);
            partialFloating.setPricingEngine(
                    new AnalyticContinuousPartialFloatingLookbackEngine(process));
            final double pflAnalytical = partialFloating.NPV();
            final PricingEngine pflMcEngine = MakeMCLookbackEngine.partialFloating(process)
                    .withSteps(2000)
                    .withAntitheticVariate()
                    .withSeed(1L)
                    .withAbsoluteTolerance(tolerance)
                    .value();
            partialFloating.setPricingEngine(pflMcEngine);
            final double pflMc = partialFloating.NPV();
            assertTrue("Partial Floating type=" + type
                    + " analytical=" + pflAnalytical + " mc=" + pflMc,
                    Math.abs(pflAnalytical - pflMc) <= tolerance);

            // ---- Floating ----
            final ContinuousFloatingLookbackOption floating =
                    new ContinuousFloatingLookbackOption(minMax, floatingPayoff, exercise);
            floating.setPricingEngine(new AnalyticContinuousFloatingLookbackEngine(process));
            final double flAnalytical = floating.NPV();
            final PricingEngine flMcEngine = MakeMCLookbackEngine.floating(process)
                    .withSteps(2000)
                    .withAntitheticVariate()
                    .withSeed(1L)
                    .withAbsoluteTolerance(tolerance)
                    .value();
            floating.setPricingEngine(flMcEngine);
            final double flMc = floating.NPV();
            assertTrue("Floating type=" + type
                    + " analytical=" + flAnalytical + " mc=" + flMc,
                    Math.abs(flAnalytical - flMc) <= tolerance);
        }
    }
}
