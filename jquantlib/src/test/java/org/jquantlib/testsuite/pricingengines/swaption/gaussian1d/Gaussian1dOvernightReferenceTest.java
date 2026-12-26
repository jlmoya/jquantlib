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

package org.jquantlib.testsuite.pricingengines.swaption.gaussian1d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dJamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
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
 * The Gaussian engines for swaptions on swaps with an overnight leg, or with payments after the end of a period.
 * Reference: {@code migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_overnight_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class Gaussian1dOvernightReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/swaption/gaussian1d_overnight");

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final int OWN = Constants.NULL_NATURAL;
    private static final Map<String, VanillaSwap.Type> TYPES =
            Map.of("payer", VanillaSwap.Type.Payer, "receiver", VanillaSwap.Type.Receiver);

    /** What is said about the overnight leg. */
    private record Terms(OvernightIndex index, double spread, int lag, int lookback, int lockout, boolean shift,
            boolean telescopic, RateAveraging.Type averaging) {

        Terms(final OvernightIndex index, final double spread, final int lag, final int lookback, final int lockout,
                final boolean shift) {
            this(index, spread, lag, lookback, lockout, shift, false, RateAveraging.Type.Compound);
        }
    }

    /** Shows what the calibration baskets are fitted to. */
    private static final class OpenEngine extends Gaussian1dNonstandardSwaptionEngine {

        OpenEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs,
                final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation, final Handle<Quote> oas,
                final Handle<YieldTermStructure> discountCurve) {
            super(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve);
        }

        double exercisedInto(final Date expiry, final double y) {
            return underlyingNpv(expiry, y);
        }
    }

    private final String name;
    private final ReferenceCheck check = new ReferenceCheck();
    /** What the port has for each case: a map with "npv" and perhaps "probabilities", or an array. */
    private final Map<String, Supplier<Object>> port = new HashMap<>();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
    private Date savedDate;

    private Handle<YieldTermStructure> curve;
    private Handle<YieldTermStructure> other;
    private Gaussian1dModel model;
    private OvernightIndex sofr;
    private Calendar calendar;
    private Schedule year;
    private Schedule half;
    private Schedule quarter;
    private List<Date> dates;
    private Exercise european;
    private Exercise bermudan;

    public Gaussian1dOvernightReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames().stream().filter(c -> !c.startsWith("jamshidian/")).toList();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = zeros(0.02, 0.04);
        other = zeros(0.015, 0.03);
        model = new Gsr(curve, List.of(new Date(16, Month.September, 2017)), new double[] { 0.012, 0.009 }, 0.02, 9.0);
        sofr = new Sofr(curve);
        calendar = sofr.fixingCalendar();
        year = schedule(12, 20, calendar, MODIFIED);
        half = schedule(6, 20, calendar, MODIFIED);
        quarter = schedule(3, 20, calendar, MODIFIED);
        dates = List.of(new Date(16, Month.September, 2016), new Date(18, Month.September, 2017),
                new Date(18, Month.September, 2018));
        european = new EuropeanExercise(dates.get(0));
        bermudan = new BermudanExercise(dates.toArray(new Date[0]));

        final Map<String, Terms> terms = new LinkedHashMap<>();
        terms.put("plain", new Terms(sofr, 0.0, 0, OWN, 0, false));
        terms.put("spread", new Terms(sofr, 0.002, 0, OWN, 0, false));
        terms.put("lag", new Terms(sofr, 0.0, 2, OWN, 0, false));
        terms.put("lookback", new Terms(sofr, 0.0, 0, 5, 0, false));
        terms.put("lookback, shift", new Terms(sofr, 0.0, 0, 5, 0, true));
        terms.put("lookback, shift, lockout, lag", new Terms(sofr, 0.0, 2, 5, 2, true));
        terms.put("telescopic", new Terms(sofr, 0.0, 0, OWN, 0, false, true, RateAveraging.Type.Compound));
        terms.put("averaged", new Terms(sofr, 0.0, 0, OWN, 0, false, false, RateAveraging.Type.Simple));
        terms.put("other curve", new Terms(new Sofr(other), 0.0, 2, OWN, 0, false));
        terms.put("no curve", new Terms(new Sofr(new Handle<YieldTermStructure>()), 0.0, 2, OWN, 0, false));
        standard(terms);
        stepped();
        jamshidian(terms);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final Supplier<Object> calculated = port.get(name);
        assertNotNull("no case of this name in the test", calculated);
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof final JSONObject expected && expected.has("error")) {
            check.error(name, expected.getString("error"), calculated::get);
        } else if (cpp instanceof final JSONObject expected) {
            final Map<?, ?> actual = (Map<?, ?>) calculated.get();
            assertEquals("results", expected.keySet(), actual.keySet());
            check.value("npv", expected.get("npv"), () -> (Double) actual.get("npv"));
            if (expected.has("probabilities")) {
                check.values("probabilities", expected.get("probabilities"),
                        () -> (double[]) actual.get("probabilities"));
            }
        } else {
            check.values(name, (JSONArray) cpp, () -> (double[]) calculated.get());
        }
        check.assertNoDifference();
    }

    private void given(final String name, final Supplier<Object> calculated) {
        assertEquals("two cases of this name: " + name, null, port.put(name, calculated));
    }

    private static Handle<YieldTermStructure> zeros(final double first, final double last) {
        return new Handle<YieldTermStructure>(new ZeroCurve(
                new Date[] { TODAY.clone(), TODAY.add(new Period(2, TimeUnit.Years)),
                        TODAY.add(new Period(10, TimeUnit.Years)) },
                new double[] { first, 0.5 * (first + last), last }, new Actual365Fixed()));
    }

    private static Schedule schedule(final int months, final int day, final Calendar calendar,
            final BusinessDayConvention convention) {
        return new Schedule(new Date(day, Month.September, 2016), new Date(day, Month.September, 2019),
                new Period(months, TimeUnit.Months), calendar, convention, convention, DateGeneration.Rule.Forward,
                false);
    }

    private OvernightIndexedSwap overnight(final Terms t, final VanillaSwap.Type type) {
        return new OvernightIndexedSwap(type, 100.0, year, 0.032, new Actual360(), half, t.index, t.spread, t.lag,
                FOLLOWING, calendar, t.telescopic, t.averaging, t.lookback, t.lockout, t.shift);
    }

    private static Object results(final Instrument option) {
        final Map<String, Object> result = new HashMap<>();
        result.put("npv", option.NPV());
        final Object probabilities = option.additionalResults().get("probabilities");
        if (probabilities != null) {
            result.put("probabilities", probabilities);
        }
        return result;
    }

    private void standard(final Map<String, Terms> terms) {
        TYPES.forEach((typeName, type) -> terms.forEach((termsName, t) -> {
            final String end = "/" + typeName + "/" + termsName;
            given("standard/european" + end, () -> {
                final Swaption option = new Swaption(overnight(t, type), european);
                option.setPricingEngine(new Gaussian1dSwaptionEngine(model, 8, 5.0));
                return results(option);
            });
            given("standard/bermudan" + end, () -> {
                final Swaption option = new Swaption(overnight(t, type), bermudan);
                option.setPricingEngine(new Gaussian1dSwaptionEngine(model, 8, 5.0, true, false, other,
                        Gaussian1dSwaptionEngine.Probabilities.Digital));
                return results(option);
            });
            given("converted" + end, () -> {
                final NonstandardSwaption option =
                        new NonstandardSwaption(new NonstandardSwap(overnight(t, type)), bermudan);
                option.setPricingEngine(new Gaussian1dNonstandardSwaptionEngine(model, 8, 5.0));
                return results(option);
            });
        }));
    }

    /** With steps, gearings and, if {@code exchange}, payments of capital, which come between the coupons. */
    private NonstandardSwap steps(final VanillaSwap.Type type, final boolean exchange, final int lag) {
        return new NonstandardSwap(type, new double[] { 100.0, 80.0, 60.0 },
                new double[] { 100.0, 100.0, 80.0, 80.0, 60.0, 60.0 }, year, new double[] { 0.025, 0.03, 0.035 },
                thirty, half, sofr, new double[] { 1.0, 1.0, 0.9, 0.9, 1.1, 1.1 },
                new double[] { 0.001, 0.001, 0.001, 0.001, 0.001, 0.001 }, new Actual360(), exchange, exchange,
                FOLLOWING, lag, calendar);
    }

    private void stepped() {
        final Exercise rebated =
                new RebatedExercise(bermudan, List.of(0.01, -0.005, 0.0075), 5, calendar, FOLLOWING);
        TYPES.forEach((typeName, type) -> {
            for (final boolean exchange : new boolean[] { false, true }) {
                final Handle<Quote> spread =
                        exchange ? new Handle<Quote>(new SimpleQuote(0.02)) : new Handle<Quote>();
                final Handle<YieldTermStructure> discount = exchange ? other : new Handle<YieldTermStructure>();
                for (final int lag : new int[] { 0, 2 }) {
                    given("stepped/" + typeName + (exchange ? "/exchanges/" : "/simple/") + lag, () -> {
                        final NonstandardSwaption option =
                                new NonstandardSwaption(steps(type, exchange, lag), exchange ? rebated : bermudan);
                        option.setPricingEngine(new Gaussian1dNonstandardSwaptionEngine(model, 8, 5.0, true, true,
                                spread, discount, Gaussian1dNonstandardSwaptionEngine.Probabilities.Naive));
                        return results(option);
                    });
                }
                given("underlying/" + typeName + (exchange ? "/exchanges" : "/simple"), () -> {
                    final NonstandardSwaption option =
                            new NonstandardSwaption(steps(type, exchange, 2), bermudan);
                    final OpenEngine engine = new OpenEngine(model, 8, 5.0, true, false, spread, discount);
                    option.setPricingEngine(engine);
                    option.NPV();
                    final List<Double> values = new ArrayList<>();
                    for (final Date d : dates) {
                        for (final double y : new double[] { -1.5, 0.0, 2.0 }) {
                            values.add(engine.exercisedInto(d, y));
                        }
                    }
                    return values.stream().mapToDouble(Double::doubleValue).toArray();
                });
            }
        });
    }

    private void jamshidian(final String name, final Supplier<FixedVsFloatingSwap> swap, final Date expiry) {
        given("jamshidian/" + name, () -> {
            final Swaption option = new Swaption(swap.get(), new EuropeanExercise(expiry));
            option.setPricingEngine(new Gaussian1dJamshidianSwaptionEngine(model));
            return results(option);
        });
    }

    private void jamshidian(final Map<String, Terms> terms) {
        final IborIndex euribor = new Euribor6M(curve);
        final Terms lagged = terms.get("lag");
        TYPES.forEach((typeName, type) -> {
            terms.forEach((termsName, t) -> jamshidian(typeName + "/" + termsName, () -> overnight(t, type),
                    dates.get(0)));
            jamshidian(typeName + "/on a start", () -> overnight(lagged, type), new Date(20, Month.September, 2016));
            jamshidian(typeName + "/in the first period", () -> overnight(lagged, type),
                    new Date(21, Month.September, 2016));
            jamshidian(typeName + "/in the second period", () -> overnight(lagged, type), dates.get(2));
            for (final int lag : new int[] { 0, 3 }) {
                jamshidian(typeName + "/quarterly/" + lag, () -> new OvernightIndexedSwap(type, 100.0, half, 0.032,
                        new Actual360(), quarter, sofr, 0.0, lag, FOLLOWING, calendar), dates.get(1));
            }
            // Two periods end on a weekend; without adjusted dates they are paid after their end.
            for (final BusinessDayConvention c : List.of(BusinessDayConvention.Unadjusted, FOLLOWING)) {
                jamshidian(typeName + "/ibor/" + (c == FOLLOWING ? "following" : "unadjusted"),
                        () -> new VanillaSwap(type, 100.0, schedule(12, 18, new Target(), c), 0.032, thirty,
                                schedule(6, 18, new Target(), c), euribor, 0.0, new Actual360(), FOLLOWING),
                        dates.get(0));
            }
        });
    }
}
