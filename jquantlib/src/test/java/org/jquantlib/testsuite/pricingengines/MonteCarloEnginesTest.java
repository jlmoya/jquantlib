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

package org.jquantlib.testsuite.pricingengines;

import static org.junit.Assert.assertThrows;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.CliquetOption;
import org.jquantlib.instruments.ContinuousFixedLookbackOption;
import org.jquantlib.instruments.ContinuousFloatingLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFixedLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.MakeMCBarrierEngine;
import org.jquantlib.pricingengines.basket.MakeMCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MakeMCEuropeanBasketEngine;
import org.jquantlib.pricingengines.cliquet.MakeMCPerformanceEngine;
import org.jquantlib.pricingengines.forward.MCVarianceSwapEngine;
import org.jquantlib.pricingengines.lookback.MakeMCLookbackEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCAmericanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCDigitalEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanGJRGARCHEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCHestonHullWhiteEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.GjrGarchProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.function.Consumer;

/** Values and error estimates of the Monte Carlo engines with a fixed seed and few samples, against C++. */
public class MonteCarloEnginesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/monte_carlo_engines");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final Date end = TODAY.add(365);
    private final EuropeanExercise european = new EuropeanExercise(end);
    private final Exercise american = new AmericanExercise(TODAY, end);
    private final Exercise bermudan = new BermudanExercise(new Date[] {TODAY.add(100), TODAY.add(230), end});
    private final PlainVanillaPayoff put = new PlainVanillaPayoff(Option.Type.Put, 105.0);
    private final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private Date savedDate;
    private Handle<YieldTermStructure> r;
    private Handle<YieldTermStructure> q;
    private GeneralizedBlackScholesProcess bs;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        r = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.05, dc));
        q = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, dc));
        bs = process(100.0, 0.25);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private GeneralizedBlackScholesProcess process(final double spot, final double vol) {
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spot)), q, r,
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), vol, dc)));
    }

    private static String suffix(final boolean antithetic) {
        return antithetic ? " antithetic" : "";
    }

    private void compare(final String name, final Instrument instrument, final PricingEngine engine) {
        final JSONArray cpp = REFERENCE.getCase(name).expectedArray();
        instrument.setPricingEngine(engine);
        check.value(name, cpp.get(0), instrument::NPV);
        check.value(name + ", error estimate", cpp.get(1), instrument::errorEstimate);
    }

    private void compareEarly(final String name, final Instrument instrument, final PricingEngine engine) {
        compare(name, instrument, engine);
        check.value(name + ", exercise probability", REFERENCE.getCase(name).expectedArray().get(2),
                () -> (Double) instrument.additionalResults().get("exerciseProbability"));
    }

    private void forBoth(final Consumer<Boolean> comparison) {
        comparison.accept(false);
        comparison.accept(true);
        check.assertNoDifference();
    }

    @Test
    public void europeanOptions() {
        final VanillaOption option = new VanillaOption(put, european);
        forBoth(a -> {
            compare("european" + suffix(a), option, new MakeMCEuropeanEngine(bs).withSteps(4)
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
            compare("european bridge" + suffix(a), option, new MakeMCEuropeanEngine(bs).withStepsPerYear(5)
                    .withBrownianBridge().withAntitheticVariate(a).withSamples(500).withSeed(42).value());
        });
    }

    @Test
    public void digitalOptions() {
        final VanillaOption option = new VanillaOption(new CashOrNothingPayoff(Option.Type.Put, 95.0, 15.0), american);
        forBoth(a -> compare("digital" + suffix(a), option, new MakeMCDigitalEngine(bs).withSteps(6)
                .withAntitheticVariate(a).withSamples(500).withSeed(42).value()));
    }

    @Test
    public void barrierOptions() {
        final BarrierOption option = new BarrierOption(BarrierType.DownOut, 85.0, 1.0, call, european);
        forBoth(a -> {
            compare("barrier" + suffix(a), option, new MakeMCBarrierEngine(bs).withSteps(6)
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
            compare("barrier biased" + suffix(a), option, new MakeMCBarrierEngine(bs).withSteps(6).withBias()
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
        });
    }

    @Test
    public void americanOptions() {
        final VanillaOption option = new VanillaOption(put, american);
        forBoth(a -> {
            for (final boolean control : new boolean[] {false, true}) {
                compareEarly("american" + (control ? " control" : "") + suffix(a), option,
                        new MakeMCAmericanEngine(bs).withSteps(8).withAntitheticVariate(a)
                                .withControlVariate(control).withSamples(500).withCalibrationSamples(300)
                                .withSeed(42).value());
            }
            compareEarly("american digital control" + suffix(a),
                    new VanillaOption(new CashOrNothingPayoff(Option.Type.Put, 95.0, 15.0), american),
                    new MakeMCAmericanEngine(bs).withSteps(8).withAntitheticVariate(a).withControlVariate(true)
                            .withSamples(500).withCalibrationSamples(300).withSeed(42).value());
            compareEarly("bermudan" + suffix(a), new VanillaOption(put, bermudan), new MakeMCAmericanEngine(bs)
                    .withStepsPerYear(7).withAntitheticVariate(a).withAntitheticVariateCalibration(!a)
                    .withSeedCalibration(7).withPolynomialOrder(3)
                    .withBasisSystem(LsmBasisSystem.PolynomialType.Laguerre).withSamples(500).withSeed(42).value());
        });
    }

    @Test
    public void cliquetOptions() {
        final CliquetOption option = new CliquetOption(new PercentageStrikePayoff(Option.Type.Call, 1.05), european,
                List.of(TODAY.add(90), TODAY.add(180)));
        forBoth(a -> compare("performance" + suffix(a), option, new MakeMCPerformanceEngine(bs)
                .withAntitheticVariate(a).withSamples(500).withSeed(42).value()));
    }

    @Test
    public void varianceSwaps() {
        final VarianceSwap swap = new VarianceSwap(Position.Long, 0.04, 1000.0, TODAY, end);
        forBoth(a -> compare("variance swap" + suffix(a), swap,
                new MCVarianceSwapEngine.MakeMCVarianceSwapEngine(bs).withSteps(20).withAntitheticVariate(a)
                        .withSamples(500).withSeed(42).value()));
    }

    @Test
    public void lookbackOptions() {
        final FloatingTypePayoff floating = new FloatingTypePayoff(Option.Type.Call);
        final Date middle = TODAY.add(150);
        forBoth(a -> {
            compare("lookback fixed" + suffix(a), new ContinuousFixedLookbackOption(98.0, call, european),
                    MakeMCLookbackEngine.fixed(bs).withSteps(10).withAntitheticVariate(a).withSamples(500)
                            .withSeed(42).value());
            compare("lookback floating" + suffix(a), new ContinuousFloatingLookbackOption(98.0, floating, european),
                    MakeMCLookbackEngine.floating(bs).withSteps(10).withAntitheticVariate(a).withSamples(500)
                            .withSeed(42).value());
            compare("lookback partial fixed" + suffix(a),
                    new ContinuousPartialFixedLookbackOption(middle, call, european),
                    MakeMCLookbackEngine.partialFixed(bs).withSteps(10).withAntitheticVariate(a).withSamples(500)
                            .withSeed(42).value());
            compare("lookback partial floating" + suffix(a),
                    new ContinuousPartialFloatingLookbackOption(98.0, 1.0, middle, floating, european),
                    MakeMCLookbackEngine.partialFloating(bs).withSteps(10).withAntitheticVariate(a)
                            .withSamples(500).withSeed(42).value());
        });
    }

    @Test
    public void basketOptions() {
        final StochasticProcessArray both = new StochasticProcessArray(List.of(bs, process(95.0, 0.3)),
                new Matrix(new double[][] {{1.0, 0.4}, {0.4, 1.0}}));
        final BasketOption option = new BasketOption(new MaxBasketPayoff(call), european);
        forBoth(a -> {
            compare("basket" + suffix(a), option, new MakeMCEuropeanBasketEngine(both).withSteps(3)
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
            compareEarly("american basket" + suffix(a), new BasketOption(new MaxBasketPayoff(call), american),
                    new MakeMCAmericanBasketEngine(both).withSteps(5).withAntitheticVariate(a).withSamples(500)
                            .withCalibrationSamples(300).withSeed(42).value());
            compareEarly("bermudan basket" + suffix(a), new BasketOption(new MaxBasketPayoff(call), bermudan),
                    new MakeMCAmericanBasketEngine(both).withStepsPerYear(7).withAntitheticVariate(a)
                            .withSamples(500).withCalibrationSamples(300).withSeed(42).value());
            option.setPricingEngine(new MakeMCEuropeanBasketEngine(both).withSteps(3).withBrownianBridge()
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
            check.same("basket bridge" + suffix(a), REFERENCE.getCase("basket bridge" + suffix(a)).expectedRaw(),
                    () -> assertThrows(RuntimeException.class, option::NPV).getMessage());
        });
    }

    @Test
    public void otherProcesses() {
        final VanillaOption option = new VanillaOption(put, european);
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final GjrGarchProcess garch =
                new GjrGarchProcess(r, q, spot, 0.0001, 2.0e-6, 0.024, 0.93, 0.059, 0.1, 365.0);
        final HullWhiteForwardProcess hullWhite = new HullWhiteForwardProcess(r, 0.05, 0.01);
        hullWhite.setForwardMeasureTime(dc.yearFraction(TODAY, end));
        final HybridHestonHullWhiteProcess hybrid = new HybridHestonHullWhiteProcess(
                new HestonProcess(r, q, spot, 0.06, 1.5, 0.05, 0.4, -0.6), hullWhite, 0.2);
        forBoth(a -> {
            compare("gjr-garch" + suffix(a), option, new MakeMCEuropeanGJRGARCHEngine(garch).withStepsPerYear(20)
                    .withAntitheticVariate(a).withSamples(500).withSeed(42).value());
            for (final boolean control : new boolean[] {false, true}) {
                compare("heston hull-white" + (control ? " control" : "") + suffix(a), option,
                        new MakeMCHestonHullWhiteEngine(hybrid).withSteps(6).withAntitheticVariate(a)
                                .withControlVariate(control).withSamples(500).withSeed(42).value());
            }
        });
    }
}
