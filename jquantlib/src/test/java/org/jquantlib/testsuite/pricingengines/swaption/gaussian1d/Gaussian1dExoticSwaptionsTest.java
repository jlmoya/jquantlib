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

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine.CalibrationBasketType;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dFloatFloatSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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

import java.util.Arrays;

/**
 * Non-standard and float-float swaptions in a Gaussian one-factor model, against C++. The reference comes from
 * {@code migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_exotic_swaptions_probe.cpp}.
 */
public class Gaussian1dExoticSwaptionsTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Calendar CALENDAR = new Target();
    private static final double[] NONE = {};

    private final ReferenceReader reference =
            ReferenceReader.load("pricingengines/swaption/gaussian1d_exotic_swaptions");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private Handle<YieldTermStructure> curve;
    private Gaussian1dModel model;
    private Euribor euribor;
    private SwapIndex cms8;
    private SwapSpreadIndex spread;
    private Schedule annual;
    private Schedule semiannual;
    private Exercise bermudan;
    private Exercise rebated;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        curve = flat(0.03);
        model = new Gsr(curve, Arrays.asList(TODAY.add(years(1)), TODAY.add(years(3))),
                new double[] {0.010, 0.012, 0.014}, 0.02, 15.0);
        euribor = new Euribor(new Period(6, TimeUnit.Months), curve);
        cms8 = new EuriborSwapIsdaFixA(years(8), curve);
        spread = new SwapSpreadIndex("spread", cms8, new EuriborSwapIsdaFixA(years(2), curve), 1.5, -1.2);
        annual = schedule(12);
        semiannual = schedule(6);
        bermudan = new BermudanExercise(new Date[] {TODAY.sub(30), TODAY.clone(),
                CALENDAR.advance(TODAY, 1, TimeUnit.Years), CALENDAR.advance(TODAY, 2, TimeUnit.Years),
                CALENDAR.advance(TODAY, 3, TimeUnit.Years)});
        rebated = new RebatedExercise(bermudan, Arrays.asList(0.0, 1.0, 0.5, 0.2, -0.3), 5, CALENDAR,
                BusinessDayConvention.Following);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static double[] all(final int n, final double value) {
        final double[] result = new double[n];
        Arrays.fill(result, value);
        return result;
    }

    private static Schedule schedule(final int months) {
        final Date start = CALENDAR.advance(CALENDAR.advance(TODAY, 1, TimeUnit.Years), 2, TimeUnit.Days);
        return new Schedule(start, CALENDAR.advance(start, 4, TimeUnit.Years), new Period(months, TimeUnit.Months),
                CALENDAR, BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }

    private NonstandardSwap nonstandard(final VanillaSwap.Type type) {
        return new NonstandardSwap(type, new double[] {100, 80, 60, 40},
                new double[] {100, 100, 80, 80, 60, 60, 40, 40}, annual, all(4, 0.031),
                new Thirty360(Thirty360.Convention.European), semiannual, euribor, 1.1, 0.001, new Actual360(), true,
                true);
    }

    private FloatFloatSwap floatFloat(final VanillaSwap.Type type, final String legs) {
        final InterestRateIndex first = legs.equals("cms") ? cms8 : spread;
        final InterestRateIndex second = legs.equals("two spreads") ? spread : euribor;
        final boolean isSpread = !legs.equals("cms");
        return new FloatFloatSwap(type, new double[] {100, 80, 60, 40},
                new double[] {100, 100, 80, 80, 60, 60, 40, 40}, annual, first,
                new Thirty360(Thirty360.Convention.European), semiannual, second, new Actual360(), true, true,
                all(4, isSpread ? 2.0 : 0.9), all(4, 0.001), isSpread ? all(4, 0.035) : NONE,
                isSpread ? all(4, 0.012) : NONE, NONE, all(8, 0.002), NONE, all(8, 0.005));
    }

    private void compareProbabilities(final String what, final Object cpp, final Object calculated,
                                      final boolean spreadPayer) {
        final JSONArray expected = (JSONArray) cpp;
        if (expected.length() > 0) {
            // One ulp in mean reversion moves the C++ spread payer probabilities by up to 6.585e-12 relative.
            check.values(what, expected, spreadPayer ? 3.3e-12 : 1e-12, () -> (double[]) calculated);
        } else {
            check.same(what, "none", () -> calculated == null ? "none" : "some");
        }
    }

    @Test
    public void valuesAndProbabilities() {
        for (final String name : reference.caseNames()) {
            if (name.startsWith("error/")) {
                continue;
            }
            final JSONObject inputs = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final VanillaSwap.Type type = inputs.getBoolean("payer") ? VanillaSwap.Type.Payer
                    : VanillaSwap.Type.Receiver;
            final int tail = inputs.getInt("tail");
            final boolean more = inputs.getBoolean("more");
            final Exercise exercise = more ? rebated : bermudan;
            final Handle<Quote> oas = more ? new Handle<Quote>(new SimpleQuote(0.004)) : new Handle<Quote>();
            final Handle<YieldTermStructure> discount = more ? flat(0.02) : new Handle<YieldTermStructure>();

            for (int i = 0; i < 3; ++i) {
                final String what = name + " " + i;
                final Object probabilities;
                if (inputs.has("legs")) {
                    final FloatFloatSwaption swaption = new FloatFloatSwaption(
                            floatFloat(type, inputs.getString("legs")), exercise);
                    swaption.setPricingEngine(new Gaussian1dFloatFloatSwaptionEngine(model, 16, 5.0, tail > 0,
                            tail > 1, oas, discount, inputs.getBoolean("include_today"),
                            Gaussian1dFloatFloatSwaptionEngine.Probabilities.values()[i]));
                    check.value(what, cpp.getJSONArray("value").get(i), swaption::NPV);
                    check.value(what + " underlying", cpp.getJSONArray("underlying").get(i),
                            () -> (Double) swaption.additionalResults().get("underlyingValue"));
                    probabilities = swaption.additionalResults().get("probabilities");
                } else {
                    final NonstandardSwaption swaption = new NonstandardSwaption(nonstandard(type), exercise);
                    swaption.setPricingEngine(new Gaussian1dNonstandardSwaptionEngine(model, 24, 5.0, tail > 0,
                            tail > 1, oas, discount, Gaussian1dNonstandardSwaptionEngine.Probabilities.values()[i]));
                    check.value(what, cpp.getJSONArray("value").get(i), swaption::NPV);
                    probabilities = swaption.additionalResults().get("probabilities");
                }
                compareProbabilities(what + " probabilities", cpp.getJSONArray("probabilities").get(i),
                        probabilities, type == VanillaSwap.Type.Payer && inputs.optString("legs").equals("spread"));
            }
        }
        check.assertNoDifference();
    }

    private void refused(final String name, final Runnable action) {
        check.error(name, reference.getCase("error/" + name).expectedRaw(), action);
    }

    private void swap(final String name, final double[] nominal1, final double[] nominal2, final double[] gearing1,
            final double[] gearing2, final double[] cap1, final double[] cap2, final double[] floor1,
            final double[] floor2) {
        refused(name, () -> new FloatFloatSwap(VanillaSwap.Type.Payer, nominal1, nominal2, annual, euribor,
                new Actual360(), semiannual, euribor, new Actual360(), false, false, gearing1, NONE, cap1, floor1,
                gearing2, NONE, cap2, floor2));
    }

    @Test
    public void swapsRefuseTheSameAsCpp() {
        final double[] four = all(4, 1.0);
        final double[] eight = all(8, 1.0);
        final double[] three = all(3, 1.0);
        swap("nominal1", three, eight, NONE, NONE, NONE, NONE, NONE, NONE);
        swap("nominal2", four, three, NONE, NONE, NONE, NONE, NONE, NONE);
        swap("gearing1", four, eight, three, NONE, NONE, NONE, NONE, NONE);
        swap("gearing2", four, eight, NONE, three, NONE, NONE, NONE, NONE);
        swap("cap1", four, eight, NONE, NONE, three, NONE, NONE, NONE);
        swap("cap2", four, eight, NONE, NONE, NONE, three, NONE, NONE);
        swap("floor1", four, eight, NONE, NONE, NONE, NONE, three, NONE);
        swap("floor2", four, eight, NONE, NONE, NONE, NONE, NONE, three);
        final double none = Constants.NULL_REAL;
        final double[] lateFour = {none, none, 0.0525, 0.05};
        final double[] earlyFour = {0.0525, 0.05, none, 0.05};
        final double[] lateEight = all(8, none);
        final double[] earlyEight = all(8, 0.0475);
        lateEight[5] = 0.0325;
        earlyEight[7] = none;
        swap("cap1 late", four, eight, NONE, NONE, lateFour, NONE, NONE, NONE);
        swap("cap1 early", four, eight, NONE, NONE, earlyFour, NONE, NONE, NONE);
        swap("cap2 late", four, eight, NONE, NONE, NONE, lateEight, NONE, NONE);
        swap("cap2 early", four, eight, NONE, NONE, NONE, earlyEight, NONE, NONE);
        swap("floor1 late", four, eight, NONE, NONE, NONE, NONE, lateFour, NONE);
        swap("floor1 early", four, eight, NONE, NONE, NONE, NONE, earlyFour, NONE);
        swap("floor2 late", four, eight, NONE, NONE, NONE, NONE, NONE, lateEight);
        swap("floor2 early", four, eight, NONE, NONE, NONE, NONE, NONE, earlyEight);
        final BMAIndex bma = new BMAIndex(curve);
        refused("index1", () -> new FloatFloatSwap(VanillaSwap.Type.Payer, four, eight, annual, bma, new Actual360(),
                semiannual, euribor, new Actual360(), false, false, NONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE));
        refused("index2", () -> new FloatFloatSwap(VanillaSwap.Type.Payer, four, eight, annual, euribor,
                new Actual360(), semiannual, bma, new Actual360(), false, false, NONE, NONE, NONE, NONE, NONE, NONE,
                NONE, NONE));
        check.assertNoDifference();
    }

    @Test
    public void swaptionsRefuseTheSameAsCpp() {
        final SwaptionVolatilityStructure surface = new ConstantSwaptionVolatility(0, CALENDAR,
                BusinessDayConvention.Following, 0.2, new Actual365Fixed());
        final PricingEngine discounting = new DiscountingSwapEngine(curve);
        final Settlement.Type physical = Settlement.Type.Physical;
        final Settlement.Method otc = Settlement.Method.PhysicalOTC;
        final Settlement.Method parYieldCurve = Settlement.Method.ParYieldCurve;

        final NonstandardSwap first = nonstandard(VanillaSwap.Type.Payer);
        final Gaussian1dNonstandardSwaptionEngine firstEngine = new Gaussian1dNonstandardSwaptionEngine(model);
        final NonstandardSwaption nonstandard = new NonstandardSwaption(first, bermudan, physical, otc);
        final Runnable basket = () -> nonstandard.calibrationBasket(cms8, surface, CalibrationBasketType.Naive);
        refused("nonstandard/basket without engine", basket);
        nonstandard.setPricingEngine(discounting);
        refused("nonstandard/basket with another engine", basket);
        refused("nonstandard/another engine", nonstandard::NPV);
        final NonstandardSwaption wrong = new NonstandardSwaption(first, bermudan, physical, parYieldCurve);
        wrong.setPricingEngine(firstEngine);
        refused("nonstandard/basket with wrong settlement",
                () -> wrong.calibrationBasket(cms8, surface, CalibrationBasketType.Naive));
        final NonstandardSwaption cash = new NonstandardSwaption(first, bermudan, Settlement.Type.Cash,
                parYieldCurve);
        cash.setPricingEngine(firstEngine);
        refused("nonstandard/par yield curve", cash::NPV);
        ((NonstandardSwaption.ArgumentsImpl) firstEngine.getArguments()).swap = null;
        refused("nonstandard/no swap", () -> firstEngine.getArguments().validate());

        final FloatFloatSwap second = floatFloat(VanillaSwap.Type.Payer, "cms");
        final Gaussian1dFloatFloatSwaptionEngine secondEngine = new Gaussian1dFloatFloatSwaptionEngine(model);
        final FloatFloatSwaption floatFloat = new FloatFloatSwaption(second, bermudan, physical, otc);
        final Runnable secondBasket = () -> floatFloat.calibrationBasket(cms8, surface, CalibrationBasketType.Naive);
        refused("float float/basket without engine", secondBasket);
        floatFloat.setPricingEngine(discounting);
        refused("float float/basket with another engine", secondBasket);
        refused("float float/another engine", floatFloat::NPV);
        final FloatFloatSwaption secondWrong = new FloatFloatSwaption(second, bermudan, physical, parYieldCurve);
        secondWrong.setPricingEngine(secondEngine);
        refused("float float/basket with wrong settlement",
                () -> secondWrong.calibrationBasket(cms8, surface, CalibrationBasketType.Naive));
        final FloatFloatSwaption secondCash = new FloatFloatSwaption(second, bermudan, Settlement.Type.Cash,
                parYieldCurve);
        secondCash.setPricingEngine(secondEngine);
        refused("float float/par yield curve", secondCash::NPV);
        ((FloatFloatSwaption.ArgumentsImpl) secondEngine.getArguments()).swap = null;
        refused("float float/no swap", () -> secondEngine.getArguments().validate());
        check.assertNoDifference();
    }
}
