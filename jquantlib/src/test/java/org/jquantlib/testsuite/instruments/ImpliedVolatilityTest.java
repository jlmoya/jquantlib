/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Business252;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.exoticoptions.SoftBarrierOption;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.DividendVanillaOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@code impliedVolatility()} of the options with a Black-Scholes process against the C++ probe
 * {@code instruments/v143_implied_volatility}: with and without dividends, for each exercise type, with the default and
 * with given limits of the solver, and what C++ refuses.
 */
public class ImpliedVolatilityTest {

    private static final Date TODAY = new Date(17, Month.May, 2023);
    private static final Date MATURITY = in(10);
    private static final PlainVanillaPayoff CALL = new PlainVanillaPayoff(Option.Type.Call, 105.0);
    private static final PlainVanillaPayoff PUT = new PlainVanillaPayoff(Option.Type.Put, 98.0);

    private final ReferenceReader reference = ReferenceReader.load("instruments/v143_implied_volatility");
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final DividendSchedule dividends = new DividendSchedule();
    private GeneralizedBlackScholesProcess process;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        dividends.add(new FixedDividend(1.5, in(2)));
        dividends.add(new FixedDividend(2.0, in(7)));
        process = new GeneralizedBlackScholesProcess(new Handle<Quote>(new SimpleQuote(100.0)),
                zero(new Actual365Fixed(), 0.01, 0.015, 0.03), zero(new Actual360(), 0.02, 0.035, 0.04),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(TODAY, new Target(), 0.9, new Business252(new Target()))));
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Date in(final int months) {
        return TODAY.add(new Period(months, TimeUnit.Months));
    }

    private static Handle<YieldTermStructure> zero(final DayCounter dc, final double... rates) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { TODAY, in(6), in(36) }, rates, dc));
    }

    @Test
    public void testAgainstCpp() {
        final List<String> failures = new ArrayList<>();
        for (final String name : reference.caseNames()) {
            final double target = reference.getCase(name).inputs().getDouble("target");
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final double calculated;
            try {
                calculated = impliedVolatility(name, target);
            } catch (final RuntimeException e) {
                final String refused = expected.optString("refused", "no exception");
                // the texts of the solver contain rounded numbers
                final boolean same = refused.startsWith("root not bracketed") || refused.startsWith("maximum number")
                        ? e.getMessage().startsWith(refused.substring(0, 14)) : refused.equals(e.getMessage());
                if (!same) {
                    failures.add(name + ": C++ " + refused + ", here " + e);
                }
                continue;
            }
            if (expected.has("refused")) {
                failures.add(name + ": C++ refuses (" + expected.getString("refused") + "), here " + calculated);
            } else {
                final double e = expected.getDouble("volatility");
                if (!(Math.abs(calculated - e) <= 1.0e-12 * e)) {
                    failures.add(String.format("%s: C++ %.17g, here %.17g, relative %.1e", name, e, calculated,
                            Math.abs(calculated / e - 1.0)));
                }
            }
        }
        assertEquals(String.join("\n", failures), 0, failures.size());
    }

    @Test
    public void discreteDividendOptionUsesVanillaEngines() {
        for ( final String style : List.of("bermudan", "american", "european") ) {
            final Exercise exercise = switch ( style ) {
                case "bermudan" -> new BermudanExercise(new Date[] {in(4), MATURITY});
                case "american" -> new AmericanExercise(TODAY, MATURITY);
                default -> new EuropeanExercise(MATURITY);
            };
            for ( final String side : List.of("call", "put") ) {
                for ( final String variant : List.of("", "accuracy", "limits", "none") ) {
                    final String key = "vanilla_dividends/" + side + "/" + style
                            + (variant.isEmpty() ? "" : "/" + variant);
                    final ReferenceReader.Case entry = reference.getCase(key);
                    final double expected = ((JSONObject) entry.expectedRaw()).getDouble("volatility");
                    final boolean empty = variant.equals("none");
                    final DividendVanillaOption option = new DividendVanillaOption(side.equals("call") ? CALL : PUT,
                            exercise, empty ? List.of() : List.of(in(2), in(7)), empty ? List.of() : List.of(1.5, 2.0));
                    final double target = entry.inputs().getDouble("target");
                    assertEquals(key, expected, of(option, empty ? "" : variant, target), 1.0e-12 * expected);
                    assertEquals(key, expected, withDividends(option, variant, target), 1.0e-12 * expected);
                }
            }
        }
    }

    /** @param name kind / payoff or barrier / exercise [ / variant of the call ] */
    private double impliedVolatility(final String name, final double target) {
        final String[] part = name.split("/");
        final String variant = part.length > 3 ? part[3] : "";
        final Exercise exercise = switch (part[2]) {
            case "european" -> new EuropeanExercise(MATURITY);
            case "american" -> new AmericanExercise(TODAY, MATURITY);
            case "bermudan" -> new BermudanExercise(new Date[] { in(4), MATURITY });
            case "expired" -> new EuropeanExercise(TODAY.sub(1));
            default -> throw new IllegalArgumentException(name);
        };
        return switch (part[0]) {
            case "vanilla" -> of(new VanillaOption(part[1].equals("call") ? CALL : PUT, exercise), variant, target);
            case "vanilla_dividends" -> withDividends(
                    new VanillaOption(part[1].equals("call") ? CALL : PUT, exercise), variant, target);
            case "barrier" -> of(barrier(part[1], exercise), variant, target);
            case "barrier_dividends" -> withDividends(barrier(part[1], exercise), variant, target);
            case "double_barrier" -> of(new DoubleBarrierOption(
                    part[1].equals("knock_in") ? DoubleBarrierType.KnockIn : DoubleBarrierType.KnockOut, 80.0, 130.0,
                    0.0, CALL, exercise), variant, target);
            case "soft_barrier" -> of(new SoftBarrierOption(
                    part[1].equals("down_in") ? BarrierType.DownIn : BarrierType.DownOut, 80.0, 90.0, CALL, exercise),
                    variant, target);
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static BarrierOption barrier(final String type, final Exercise exercise) {
        return switch (type) {
            case "down_in" -> new BarrierOption(BarrierType.DownIn, 85.0, 2.0, CALL, exercise);
            case "down_out" -> new BarrierOption(BarrierType.DownOut, 85.0, 2.0, CALL, exercise);
            case "up_in" -> new BarrierOption(BarrierType.UpIn, 120.0, 2.0, CALL, exercise);
            case "up_out" -> new BarrierOption(BarrierType.UpOut, 120.0, 2.0, CALL, exercise);
            default -> throw new IllegalArgumentException(type);
        };
    }

    private double of(final VanillaOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process);
            case "accuracy" -> option.impliedVolatility(target, process, 1.0e-9);
            case "evaluations" -> option.impliedVolatility(target, process, 1.0e-9, 4);
            case "limits" -> option.impliedVolatility(target, process, 1.0e-6, 60, 0.05, 1.5);
            case "outside" -> option.impliedVolatility(target, process, 1.0e-4, 100, 2.0, 3.0);
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private double of(final BarrierOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process);
            case "accuracy" -> option.impliedVolatility(target, process, 1.0e-9);
            case "evaluations" -> option.impliedVolatility(target, process, 1.0e-9, 4);
            case "limits" -> option.impliedVolatility(target, process, 1.0e-6, 60, 0.05, 1.5);
            case "outside" -> option.impliedVolatility(target, process, 1.0e-4, 100, 2.0, 3.0);
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private double of(final DoubleBarrierOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process);
            case "accuracy" -> option.impliedVolatility(target, process, 1.0e-9);
            case "evaluations" -> option.impliedVolatility(target, process, 1.0e-9, 4);
            case "limits" -> option.impliedVolatility(target, process, 1.0e-6, 60, 0.05, 1.5);
            case "outside" -> option.impliedVolatility(target, process, 1.0e-4, 100, 2.0, 3.0);
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private double of(final SoftBarrierOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process);
            case "accuracy" -> option.impliedVolatility(target, process, 1.0e-9);
            case "evaluations" -> option.impliedVolatility(target, process, 1.0e-9, 4);
            case "limits" -> option.impliedVolatility(target, process, 1.0e-6, 60, 0.05, 1.5);
            case "outside" -> option.impliedVolatility(target, process, 1.0e-4, 100, 2.0, 3.0);
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private double withDividends(final VanillaOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process, dividends);
            case "accuracy" -> option.impliedVolatility(target, process, dividends, 1.0e-9);
            case "limits" -> option.impliedVolatility(target, process, dividends, 1.0e-6, 60, 0.05, 1.5);
            case "none" -> option.impliedVolatility(target, process, new DividendSchedule());
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private double withDividends(final BarrierOption option, final String variant, final double target) {
        return switch (variant) {
            case "" -> option.impliedVolatility(target, process, dividends);
            case "accuracy" -> option.impliedVolatility(target, process, dividends, 1.0e-9);
            case "limits" -> option.impliedVolatility(target, process, dividends, 1.0e-6, 60, 0.05, 1.5);
            case "none" -> option.impliedVolatility(target, process, new DividendSchedule());
            default -> throw new IllegalArgumentException(variant);
        };
    }
}
