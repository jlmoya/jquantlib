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
package org.jquantlib.testsuite.termstructures.credit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve.Config;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve.Flavor;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.jquantlib.util.Observer;
import org.jquantlib.util.Pair;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The constructors of {@link PiecewiseDefaultCurve}, what it does when a quote, a jump or the evaluation date changes,
 * and the options and failures of its bootstrap. Expected values:
 * {@code migration-harness/cpp/probes/termstructures/credit/piecewise_default_curve_probe.cpp}.
 */
public class PiecewiseDefaultCurveTest {

    private static final Date TODAY = new Date(17, Month.June, 2026);
    private static final List<Date> JUMP_DATES =
            List.of(new Date(1, Month.September, 2026), new Date(1, Month.June, 2028));

    private final ReferenceReader reference =
            ReferenceReader.load("termstructures/credit/piecewise_default_curve");
    private final CppComparison comparison = new CppComparison();
    private final List<SimpleQuote> quotes = new ArrayList<>();
    private final List<SimpleQuote> jumpQuotes = new ArrayList<>();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    /** The helpers of a market with these spreads, whose quotes the test keeps. */
    private List<DefaultProbabilityHelper> market(final double[] spreads, final int[] months) {
        final Handle<YieldTermStructure> discount =
                new Handle<>(new FlatForward(0, new WeekendsOnly(), 0.03, new Actual365Fixed()));
        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        quotes.clear();
        for (int i = 0; i < spreads.length; i++) {
            quotes.add(new SimpleQuote(spreads[i]));
            helpers.add(new SpreadCdsHelper(new Handle<Quote>(quotes.get(i)), new Period(months[i], TimeUnit.Months), 0,
                    new WeekendsOnly(), Frequency.Quarterly, BusinessDayConvention.Following,
                    DateGeneration.Rule.CDS2015, new Actual360(), 0.4, discount, true, true, null, null, true,
                    CreditDefaultSwap.PricingModel.Midpoint));
        }
        return helpers;
    }

    private List<DefaultProbabilityHelper> market(final double... spreads) {
        return market(spreads.length == 0 ? new double[] {0.01, 0.0105, 0.012, 0.013, 0.0145} : spreads,
                new int[] {6, 12, 36, 60, 120});
    }

    private List<Handle<Quote>> jumps(final double... values) {
        final List<Handle<Quote>> handles = new ArrayList<>();
        jumpQuotes.clear();
        for (final double value : values) {
            jumpQuotes.add(new SimpleQuote(value));
            handles.add(new Handle<Quote>(jumpQuotes.getLast()));
        }
        return handles;
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private void compare(final String what, final JSONObject cpp, final Supplier<PiecewiseDefaultCurve<?>> supplier) {
        final PiecewiseDefaultCurve<?> curve;
        final List<Pair<Date, Double>> nodes;
        try {
            curve = supplier.get();
            nodes = curve.nodes();
        } catch (final LibraryException e) {
            comparison.same(what + ": error", comparable(e.getMessage()), comparable(cpp.optString("error")));
            return;
        }
        if (cpp.has("error")) {
            comparison.same(what + ": error", "none", cpp.getString("error"));
            return;
        }
        comparison.same(what + ": reference date", curve.referenceDate().serialNumber(),
                cpp.getLong("reference_date"));
        comparison.same(what + ": max date", curve.maxDate().serialNumber(), cpp.getLong("max_date"));
        comparison.same(what + ": nodes", nodes.size(), cpp.getJSONArray("dates").length());
        for (int i = 0; i < nodes.size(); i++) {
            comparison.same(what + ": date " + i, nodes.get(i).first().serialNumber(),
                    cpp.getJSONArray("dates").getLong(i));
            comparison.tight(what + ": data " + i, nodes.get(i).second(), cpp.getJSONArray("data").getDouble(i));
            comparison.tight(what + ": time " + i, curve.times()[i], cpp.getJSONArray("times").getDouble(i));
        }
        final double[] times = {0.0, 0.3, 1.0, 2.2, 5.0, 12.0};
        for (int i = 0; i < times.length; i++) {
            comparison.tight(what + ": survival at " + times[i], curve.survivalProbability(times[i], true),
                    cpp.getJSONArray("survival").getDouble(i));
            comparison.tight(what + ": density at " + times[i], curve.defaultDensity(times[i], true),
                    cpp.getJSONArray("density").getDouble(i));
            comparison.tight(what + ": hazard at " + times[i], curve.hazardRate(times[i], true),
                    cpp.getJSONArray("hazard").getDouble(i));
        }
        for (int i = 0; i < curve.jumpDates().size(); i++) {
            comparison.same(what + ": jump date " + i, curve.jumpDates().get(i).serialNumber(),
                    cpp.getJSONArray("jump_dates").getLong(i));
            comparison.tight(what + ": jump time " + i, curve.jumpTimes().get(i),
                    cpp.getJSONArray("jump_times").getDouble(i));
        }
    }

    /** Dates print without the ordinal suffix here, and the solvers do not print their numbers. */
    private static String comparable(final String message) {
        return message.replaceAll("(\\d)(st|nd|rd|th),", "$1,").replaceAll("root not bracketed: .*", "root not bracketed")
                .replaceAll("evaluations \\(\\d+\\)", "evaluations").replaceAll("last improvement .*", "last improvement");
    }

    private interface Case {
        <I extends Interpolator> void run(String name, Flavor flavor, Class<I> interpolator);
    }

    private static void forEachCurve(final Case c) {
        c.run("hazard_backward_flat", Flavor.HAZARD_RATE, BackwardFlat.class);
        c.run("hazard_linear", Flavor.HAZARD_RATE, Linear.class);
        c.run("hazard_cubic", Flavor.HAZARD_RATE, Cubic.class);
        c.run("survival_log_linear", Flavor.SURVIVAL_PROBABILITY, LogLinear.class);
        c.run("survival_linear", Flavor.SURVIVAL_PROBABILITY, Linear.class);
        c.run("density_backward_flat", Flavor.DEFAULT_DENSITY, BackwardFlat.class);
        c.run("density_linear", Flavor.DEFAULT_DENSITY, Linear.class);
    }

    /** Compares the curve before and after a change, of which it must notify its observers. */
    private void change(final String name, final String after, final PiecewiseDefaultCurve<?> curve,
            final Runnable change) {
        final JSONObject cpp = expected(name);
        compare(name + ": before", cpp.getJSONObject("before"), () -> curve);
        final boolean[] notified = {false};
        final Observer flag = () -> notified[0] = true;
        curve.addObserver(flag);
        change.run();
        comparison.same(name + ": notified", notified[0], cpp.getBoolean("notified"));
        compare(name + ": " + after, cpp.getJSONObject(after), () -> curve);
        curve.deleteObserver(flag);
    }

    @Test
    public void aQuoteChanges() {
        forEachCurve(new Case() {
            @Override
            public <I extends Interpolator> void run(final String name, final Flavor flavor, final Class<I> type) {
                change("reference_date_" + name, "requoted",
                        new PiecewiseDefaultCurve<>(flavor, type, TODAY, market(), new Actual365Fixed()),
                        () -> quotes.get(2).setValue(0.0123));
            }
        });
        comparison.verify();
    }

    /** The jumps fall on the ends of the years of the first reference date, also after that has moved. */
    @Test
    public void theEvaluationDateMoves() {
        forEachCurve(new Case() {
            @Override
            public <I extends Interpolator> void run(final String name, final Flavor flavor, final Class<I> type) {
                change("settlement_days_" + name, "moved",
                        new PiecewiseDefaultCurve<>(flavor, type, 2, new WeekendsOnly(), market(),
                                new Actual365Fixed(), jumps(0.9995, 0.999), List.of()),
                        () -> new Settings().setEvaluationDate(new Date(5, Month.January, 2027)));
                new Settings().setEvaluationDate(TODAY);
            }
        });
        comparison.verify();
    }

    @Test
    public void aJumpChanges() {
        forEachCurve(new Case() {
            @Override
            public <I extends Interpolator> void run(final String name, final Flavor flavor, final Class<I> type) {
                change("jumps_" + name, "jumped",
                        new PiecewiseDefaultCurve<>(flavor, type, TODAY, market(), new Actual365Fixed(),
                                jumps(0.999, 0.998), JUMP_DATES),
                        () -> jumpQuotes.get(0).setValue(0.9995));
            }
        });
        comparison.verify();
    }

    @Test
    public void optionsOfTheBootstrap() {
        final double none = Double.NaN;
        final Actual365Fixed dc = new Actual365Fixed();
        final Cubic spline = new Cubic(CubicInterpolation.DerivativeApprox.Spline, false,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0);
        final List<DefaultProbabilityHelper> flat = market(0.01, 0.0101, 0.0103, 0.0104, 0.0106);
        final JSONObject interpolator = expected("interpolator");
        for (final String accuracy : new String[] {"", "accuracy"}) {
            final Config config = accuracy.isEmpty() ? new Config() : new Config(1e-5);
            final String first = accuracy.isEmpty() ? "reference_date" : accuracy;
            compare("spline: " + first, interpolator.getJSONObject(first),
                    () -> new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE, Cubic.class, TODAY, flat, dc, spline,
                            config));
            final String second = accuracy.isEmpty() ? "settlement_days" : accuracy + "_settlement_days";
            compare("spline: " + second, interpolator.getJSONObject(second),
                    () -> new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE, Cubic.class, 1, new WeekendsOnly(), flat, dc,
                            spline, config));
        }

        final List<DefaultProbabilityHelper> helpers = market();
        final JSONObject cpp = expected("bootstrap");
        final Map<String, Supplier<Config>> configs = new LinkedHashMap<>();
        configs.put("accuracy", () -> new Config(1e-4));
        configs.put("bounds", () -> new Config(none, 0.002, 0.1, 1, 2.0, 2.0, false, 10, 100));
        configs.put("bounds_too_narrow", () -> new Config(none, 0.002, 0.015, 1, 2.0, 2.0, false, 10, 100));
        configs.put("bounds_extended", () -> new Config(none, 0.002, 0.015, 4, 1.5, 1.2, false, 10, 100));
        configs.put("bounds_fallback", () -> new Config(none, 0.002, 0.015, 2, 1.1, 1.2, true, 7, 100));
        configs.put("few_evaluations", () -> new Config(none, none, none, 1, 2.0, 2.0, false, 10, 4));
        configs.put("max_factor", () -> new Config(none, none, none, 2, 0.5, 2.0, false, 10, 100));
        configs.put("min_factor", () -> new Config(none, none, none, 2, 2.0, 0.5, false, 10, 100));
        for (final Map.Entry<String, Supplier<Config>> config : configs.entrySet()) {
            compare(config.getKey(), cpp.getJSONObject(config.getKey()),
                    () -> new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE, BackwardFlat.class, TODAY, helpers, dc,
                            config.getValue().get()));
        }
        compare("settlement_days", cpp.getJSONObject("settlement_days"),
                () -> new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE, BackwardFlat.class, 3, new WeekendsOnly(),
                        helpers, dc, new Config(1e-4)));
        for (final String name : new String[] {"no_convergence", "no_convergence_fallback"}) {
            compare(name, cpp.getJSONObject(name),
                    () -> new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE, Cubic.class, TODAY, helpers, dc,
                            new Config(1e-300, none, none, 1, 2.0, 2.0, name.endsWith("fallback"), 10, 100)));
        }
        comparison.verify();
    }

    @Test
    public void frozen() {
        final PiecewiseDefaultCurve<BackwardFlat> curve = new PiecewiseDefaultCurve<>(Flavor.HAZARD_RATE,
                BackwardFlat.class, TODAY, market(), new Actual365Fixed());
        final JSONObject cpp = expected("frozen");
        compare("before", cpp.getJSONObject("before"), () -> curve);
        curve.freeze();
        quotes.get(4).setValue(0.0135);
        compare("frozen", cpp.getJSONObject("frozen"), () -> curve);
        curve.recalculate();
        compare("recalculated", cpp.getJSONObject("recalculated"), () -> curve);
        quotes.get(4).setValue(0.0155);
        compare("still frozen", cpp.getJSONObject("still_frozen"), () -> curve);
        curve.unfreeze();
        compare("unfrozen", cpp.getJSONObject("unfrozen"), () -> curve);
        comparison.verify();
    }

    @Test
    public void refusesAndRecovers() {
        final Flavor flat = Flavor.HAZARD_RATE;
        final Class<BackwardFlat> type = BackwardFlat.class;
        final Actual365Fixed dc = new Actual365Fixed();
        final JSONObject refused = expected("refused");
        compare("no helpers", refused.getJSONObject("no_helpers"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY, new ArrayList<DefaultProbabilityHelper>(), dc));
        compare("one expired", refused.getJSONObject("one_expired"),
                () -> new PiecewiseDefaultCurve<>(flat, type, new Date(22, Month.June, 2026),
                        market(new double[] {0.01, 0.012, 0.014}, new int[] {0, 12, 60}), dc));
        compare("all expired", refused.getJSONObject("all_expired"),
                () -> new PiecewiseDefaultCurve<>(flat, type, new Date(4, Month.January, 2047), market(), dc));
        compare("same pillar", refused.getJSONObject("same_pillar"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY,
                        market(new double[] {0.01, 0.02, 0.03}, new int[] {12, 36, 36}), dc));
        compare("not sorted", refused.getJSONObject("not_sorted"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY,
                        market(new double[] {0.02, 0.01}, new int[] {36, 12}), dc));
        final List<DefaultProbabilityHelper> invalid = market();
        quotes.get(1).setValue(Constants.NULL_REAL);
        compare("invalid quote", refused.getJSONObject("invalid_quote"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY, invalid, dc));
        final List<DefaultProbabilityHelper> impossible =
                market(new double[] {0.005, 0.0001}, new int[] {60, 72});
        compare("negative hazard", refused.getJSONObject("negative_hazard"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY, impossible, dc));
        compare("negative hazard, survival", refused.getJSONObject("negative_hazard_survival"),
                () -> new PiecewiseDefaultCurve<>(Flavor.SURVIVAL_PROBABILITY, LogLinear.class, TODAY, impossible, dc));

        compare("jump dates", refused.getJSONObject("jump_dates"),
                () -> new PiecewiseDefaultCurve<>(flat, type, TODAY, market(), dc, jumps(0.999, 0.999),
                        JUMP_DATES.subList(0, 1)));
        for (final double value : new double[] {1.01, Constants.NULL_REAL}) { // the second one is no value at all
            final String name = value == 1.01 ? "jump_value" : "jump_quote";
            compare(name, refused.getJSONObject(name),
                    () -> new PiecewiseDefaultCurve<>(flat, type, TODAY, market(), dc, jumps(0.999, value),
                            List.of()));
        }

        final JSONObject recovers = expected("recovers");
        final PiecewiseDefaultCurve<BackwardFlat> curve =
                new PiecewiseDefaultCurve<>(flat, type, TODAY, market(), dc);
        quotes.get(0).setValue(Constants.NULL_REAL);
        compare("invalid", recovers.getJSONObject("invalid"), () -> curve);
        quotes.get(0).setValue(0.01);
        compare("valid", recovers.getJSONObject("valid"), () -> curve);
        for (final SimpleQuote quote : quotes) {
            quote.setValue(0.05);
        }
        compare("bad guess", recovers.getJSONObject("bad_guess"), () -> curve);
        comparison.verify();
    }
}
