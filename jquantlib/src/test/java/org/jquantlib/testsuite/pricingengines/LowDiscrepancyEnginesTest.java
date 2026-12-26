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

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.barrieroption.MakeMCDoubleBarrierEngine;
import org.jquantlib.experimental.mcbasket.MakeMCAmericanPathEngine;
import org.jquantlib.experimental.mcbasket.MakeMCPathBasketEngine;
import org.jquantlib.experimental.mcbasket.PathMultiAssetOption;
import org.jquantlib.experimental.mcbasket.PathPayoff;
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
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.barrier.MakeMCBarrierEngine;
import org.jquantlib.pricingengines.basket.MCEuropeanBasketEngineLowDiscrepancy;
import org.jquantlib.pricingengines.basket.MakeMCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MakeMCEuropeanBasketEngine;
import org.jquantlib.pricingengines.cliquet.MakeMCPerformanceEngine;
import org.jquantlib.pricingengines.forward.MCVarianceSwapEngine.MakeMCVarianceSwapEngine;
import org.jquantlib.pricingengines.lookback.MakeMCLookbackEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanEngineLowDiscrepancy;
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
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

/** The Monte Carlo engines with Sobol numbers, against C++. */
public class LowDiscrepancyEnginesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/low_discrepancy_engines");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual360();
    private final EuropeanExercise european = new EuropeanExercise(TODAY.add(360));
    private final PlainVanillaPayoff put = new PlainVanillaPayoff(Option.Type.Put, 105.0);
    private final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private Date savedDate;
    private GeneralizedBlackScholesProcess bs;
    private StochasticProcessArray both;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        bs = process(100.0, 0.02, 0.05, 0.2);
        both = new StochasticProcessArray(List.of(bs, process(95.0, 0.02, 0.05, 0.3)),
                new Matrix(new double[][] {{1.0, 0.4}, {0.4, 1.0}}));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private GeneralizedBlackScholesProcess process(final double spot, final double q, final double r,
            final double vol) {
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spot)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), q, dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), r, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), vol, dc)));
    }

    private static String suffix(final boolean antithetic) {
        return antithetic ? " antithetic" : "";
    }

    private void compareWithError(final String name, final Instrument instrument) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check.value(name, cpp.get("NPV"), instrument::NPV);
        check.value(name + ", error estimate", cpp.get("error"), instrument::errorEstimate);
    }

    private void compare(final String name, final Instrument option) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check.value(name, cpp.get("NPV"), option::NPV);
        check.error(name + " error estimate", cpp.get("error"), option::errorEstimate);
    }

    /** The probability of an early exercise too, and the error estimate where C++ gives one. */
    private void compareEarly(final String name, final Instrument option) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check.value(name, cpp.get("NPV"), option::NPV);
        check.value(name + ", exercise probability", cpp.get("exerciseProbability"),
                () -> (Double) option.result("exerciseProbability"));
        if (cpp.get("error") instanceof String) {
            check.error(name + ", error estimate", cpp.get("error"), option::errorEstimate);
        } else {
            check.value(name + ", error estimate", cpp.get("error"), option::errorEstimate);
        }
    }

    /** A tolerance is refused for Sobol numbers, whichever of the two is asked for first. */
    private void refusal(final String name, final Runnable tolerance, final Runnable toleranceFirst) {
        final Object cpp = ((JSONObject) REFERENCE.getCase("refusals").expectedRaw()).get(name);
        check.error(name, cpp, tolerance);
        check.error(name + ", tolerance first", cpp, toleranceFirst);
    }

    @Test
    public void barrierOptions() {
        final GeneralizedBlackScholesProcess process = process(100.0, 0.02, 0.05, 0.2);
        for (final boolean biased : new boolean[] {false, true}) {
            for (final boolean antithetic : new boolean[] {false, true}) {
                for (final BarrierType type : new BarrierType[] {BarrierType.DownOut, BarrierType.UpIn}) {
                    final boolean up = type == BarrierType.UpIn;
                    final BarrierOption option = new BarrierOption(type, up ? 115.0 : 90.0, 1.0,
                            new PlainVanillaPayoff(Option.Type.Call, 100.0), new EuropeanExercise(TODAY.add(360)));
                    option.setPricingEngine(new MakeMCBarrierEngine(process).withLowDiscrepancy().withSteps(6)
                            .withBrownianBridge().withAntitheticVariate(antithetic).withBias(biased)
                            .withSamples(1023).withSeed(5).value());
                    compare("barrier " + (up ? "up-in" : "down-out") + (biased ? " biased" : "")
                            + (antithetic ? " antithetic" : ""), option);
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void digitalOptions() {
        for (final boolean bridge : new boolean[] {false, true}) {
            final VanillaOption option = new VanillaOption(new CashOrNothingPayoff(Option.Type.Put, 100.0, 15.0),
                    new AmericanExercise(TODAY, TODAY.add(180)));
            option.setPricingEngine(new MakeMCDigitalEngine(process(105.0, 0.2, 0.1, 0.2)).withLowDiscrepancy()
                    .withStepsPerYear(24).withBrownianBridge(bridge).withSamples(1023).withSeed(1).value());
            compare("digital" + (bridge ? " with bridge" : ""), option);
        }
        check.assertNoDifference();
    }

    @Test
    public void europeanOptions() {
        final VanillaOption option = new VanillaOption(put, european);
        final BasketOption basket = new BasketOption(new MaxBasketPayoff(call), european);
        for (final boolean a : new boolean[] {false, true}) {
            option.setPricingEngine(new MCEuropeanEngineLowDiscrepancy(bs, 4, McSimulation.NULL_SAMPLES, true, a, 1023,
                    McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 42));
            compare("european" + suffix(a), option);
            option.setPricingEngine(new MakeMCEuropeanEngine(bs).withLowDiscrepancy().withSteps(4)
                    .withBrownianBridge().withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("european" + suffix(a), option);
            basket.setPricingEngine(new MCEuropeanBasketEngineLowDiscrepancy(both, 3, McSimulation.NULL_SAMPLES, false,
                    a, 1023, McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 42));
            compare("basket" + suffix(a), basket);
            basket.setPricingEngine(new MakeMCEuropeanBasketEngine(both).withLowDiscrepancy().withSteps(3)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("basket" + suffix(a), basket);
        }
        refusal("european", () -> new MakeMCEuropeanEngine(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCEuropeanEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        refusal("basket",
                () -> new MakeMCEuropeanBasketEngine(both).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCEuropeanBasketEngine(both).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    private MakeMCAmericanEngine american(final boolean antithetic) {
        return new MakeMCAmericanEngine(bs).withAntitheticVariate(antithetic).withSamples(1023).withSeed(42);
    }

    @Test
    public void americanOptions() {
        final VanillaOption early = new VanillaOption(put, new AmericanExercise(TODAY, TODAY.add(360)));
        final VanillaOption some = new VanillaOption(put,
                new BermudanExercise(new Date[] {TODAY.add(100), TODAY.add(230), TODAY.add(360)}));
        for (final boolean a : new boolean[] {false, true}) {
            for (final boolean control : new boolean[] {false, true}) {
                early.setPricingEngine(american(a).withLowDiscrepancy().withSteps(8).withControlVariate(control)
                        .withCalibrationSamples(511).value());
                compareEarly("american" + (control ? " control" : "") + suffix(a), early);
            }
            early.setPricingEngine(american(a).withLowDiscrepancy().withLowDiscrepancyCalibration(false).withSteps(8)
                    .withCalibrationSamples(511).withSeedCalibration(7).value());
            compareEarly("american pseudo-random calibration" + suffix(a), early);
            early.setPricingEngine(american(a).withLowDiscrepancyCalibration(true).withSteps(8)
                    .withCalibrationSamples(511).value());
            compareEarly("american pseudo-random pricing" + suffix(a), early);
            some.setPricingEngine(american(a).withLowDiscrepancy().withStepsPerYear(7)
                    .withAntitheticVariateCalibration(!a).value());
            compareEarly("bermudan" + suffix(a), some);
        }
        refusal("american", () -> new MakeMCAmericanEngine(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCAmericanEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        refusal("american pseudo-random calibration",
                () -> new MakeMCAmericanEngine(bs).withLowDiscrepancyCalibration(false).withLowDiscrepancy()
                        .withAbsoluteTolerance(0.01),
                () -> new MakeMCAmericanEngine(bs).withLowDiscrepancyCalibration(false).withAbsoluteTolerance(0.01)
                        .withLowDiscrepancy());
        check.same("american pseudo-random pricing",
                ((JSONObject) REFERENCE.getCase("refusals").expectedRaw()).get("american pseudo-random pricing"), () -> {
                    new MakeMCAmericanEngine(bs).withLowDiscrepancyCalibration(true).withAbsoluteTolerance(0.01);
                    new MakeMCAmericanEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancyCalibration(true);
                    return "no exception";
                });
        check.assertNoDifference();
    }

    @Test
    public void americanBasketOptions() {
        final BasketOption early = new BasketOption(new MaxBasketPayoff(call),
                new AmericanExercise(TODAY, TODAY.add(360)));
        final BasketOption some = new BasketOption(new MaxBasketPayoff(call),
                new BermudanExercise(new Date[] {TODAY.add(100), TODAY.add(230), TODAY.add(360)}));
        for (final boolean a : new boolean[] {false, true}) {
            early.setPricingEngine(new MakeMCAmericanBasketEngine(both).withLowDiscrepancy().withSteps(5)
                    .withAntitheticVariate(a).withSamples(1023).withCalibrationSamples(511).withSeed(42).value());
            compareEarly("american basket" + suffix(a), early);
            some.setPricingEngine(new MakeMCAmericanBasketEngine(both).withLowDiscrepancy().withStepsPerYear(7)
                    .withAntitheticVariate(a).withSamples(1023).withCalibrationSamples(511).withSeed(42).value());
            compareEarly("bermudan basket" + suffix(a), some);
        }
        refusal("american basket",
                () -> new MakeMCAmericanBasketEngine(both).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCAmericanBasketEngine(both).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), rate, dc));
    }

    @Test
    public void europeanOptionsOnOtherProcesses() {
        final GjrGarchProcess garch = new GjrGarchProcess(flat(0.05), flat(0.02), quote(100.0), 0.0001, 2.0e-6, 0.024,
                0.93, 0.059, 0.1, 365.0);
        final HestonProcess heston = new HestonProcess(flat(0.05), flat(0.02), quote(100.0), 0.06, 1.5, 0.05, 0.4,
                -0.6);
        final HullWhiteForwardProcess hullWhite = new HullWhiteForwardProcess(flat(0.05), 0.05, 0.01);
        hullWhite.setForwardMeasureTime(dc.yearFraction(TODAY, TODAY.add(360)));
        final HybridHestonHullWhiteProcess hybrid = new HybridHestonHullWhiteProcess(heston, hullWhite, 0.2);
        final VanillaOption option = new VanillaOption(put, european);
        for (final boolean a : new boolean[] {false, true}) {
            option.setPricingEngine(new MakeMCEuropeanGJRGARCHEngine(garch).withLowDiscrepancy().withStepsPerYear(20)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("gjr-garch" + suffix(a), option);
            for (final boolean control : new boolean[] {false, true}) {
                option.setPricingEngine(new MakeMCHestonHullWhiteEngine(hybrid).withLowDiscrepancy().withSteps(6)
                        .withAntitheticVariate(a).withControlVariate(control).withSamples(1023).withSeed(42).value());
                compare("heston hull-white" + (control ? " control" : "") + suffix(a), option);
            }
        }
        refusal("gjr-garch",
                () -> new MakeMCEuropeanGJRGARCHEngine(garch).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCEuropeanGJRGARCHEngine(garch).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        refusal("heston hull-white",
                () -> new MakeMCHestonHullWhiteEngine(hybrid).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCHestonHullWhiteEngine(hybrid).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    @Test
    public void varianceSwapsAndPerformanceOptions() {
        // The realized variance depends on the path when the volatility has a smile. The local volatility is given: the
        // one of a Black surface has second differences that move the NPV by 1e-6 for the last digit of the spot.
        final Matrix vols = new Matrix(new double[][] {{0.24, 0.23, 0.22}, {0.21, 0.2, 0.2}, {0.2, 0.19, 0.2}});
        final GeneralizedBlackScholesProcess smile = new GeneralizedBlackScholesProcess(quote(100.0), flat(0.02),
                flat(0.05), bs.blackVolatility(),
                new Handle<LocalVolTermStructure>(new FixedLocalVolSurface(TODAY, new double[] {0.25, 1.0, 2.0},
                        new double[] {60.0, 100.0, 160.0}, vols, dc,
                        FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                        FixedLocalVolSurface.Extrapolation.ConstantExtrapolation)));
        final VarianceSwap swap = new VarianceSwap(Position.Long, 0.05, 1000.0, TODAY, TODAY.add(360));
        final CliquetOption cliquet = new CliquetOption(new PercentageStrikePayoff(Option.Type.Call, 1.05), european,
                List.of(TODAY.add(90), TODAY.add(180)));
        for (final boolean a : new boolean[] {false, true}) {
            swap.setPricingEngine(new MakeMCVarianceSwapEngine(smile).withLowDiscrepancy().withSteps(20)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("variance swap" + suffix(a), swap);
            cliquet.setPricingEngine(new MakeMCPerformanceEngine(bs).withLowDiscrepancy().withAntitheticVariate(a)
                    .withSamples(1023).withSeed(42).value());
            compare("performance" + suffix(a), cliquet);
        }
        refusal("variance swap",
                () -> new MakeMCVarianceSwapEngine(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCVarianceSwapEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        refusal("performance",
                () -> new MakeMCPerformanceEngine(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCPerformanceEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    @Test
    public void lookbackOptions() {
        final FloatingTypePayoff floatingCall = new FloatingTypePayoff(Option.Type.Call);
        final Instrument fixed = new ContinuousFixedLookbackOption(98.0, call, european);
        final Instrument floating = new ContinuousFloatingLookbackOption(98.0, floatingCall, european);
        final Instrument partialFixed = new ContinuousPartialFixedLookbackOption(TODAY.add(150), call, european);
        final Instrument partialFloating = new ContinuousPartialFloatingLookbackOption(98.0, 1.0, TODAY.add(150),
                floatingCall, european);
        for (final boolean a : new boolean[] {false, true}) {
            fixed.setPricingEngine(MakeMCLookbackEngine.fixed(bs).withLowDiscrepancy().withSteps(10)
                    .withBrownianBridge().withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("lookback fixed" + suffix(a), fixed);
            floating.setPricingEngine(MakeMCLookbackEngine.floating(bs).withLowDiscrepancy().withSteps(10)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("lookback floating" + suffix(a), floating);
            partialFixed.setPricingEngine(MakeMCLookbackEngine.partialFixed(bs).withLowDiscrepancy().withSteps(10)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("lookback partial fixed" + suffix(a), partialFixed);
            partialFloating.setPricingEngine(MakeMCLookbackEngine.partialFloating(bs).withLowDiscrepancy()
                    .withSteps(10).withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("lookback partial floating" + suffix(a), partialFloating);
        }
        refusal("lookback",
                () -> MakeMCLookbackEngine.fixed(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> MakeMCLookbackEngine.fixed(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    @Test
    public void doubleBarrierOptions() {
        for (final boolean a : new boolean[] {false, true}) {
            for (final DoubleBarrierType type : new DoubleBarrierType[] {DoubleBarrierType.KnockOut,
                    DoubleBarrierType.KnockIn}) {
                final DoubleBarrierOption option = new DoubleBarrierOption(type, 80.0, 125.0, 1.0, call, european);
                option.setPricingEngine(new MakeMCDoubleBarrierEngine(bs).withLowDiscrepancy().withSteps(12)
                        .withBrownianBridge().withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
                compare("double barrier " + (type == DoubleBarrierType.KnockIn ? "in" : "out") + suffix(a), option);
            }
        }
        refusal("double barrier",
                () -> new MakeMCDoubleBarrierEngine(bs).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCDoubleBarrierEngine(bs).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    /** Pays 1 when the first asset is above 100, and the average at the end; can be exercised into the best asset. */
    private static final class PathPayments extends PathPayoff {
        @Override
        public String name() {
            return "payments";
        }

        @Override
        public String description() {
            return "payments";
        }

        @Override
        public void value(final Matrix path, final List<Handle<YieldTermStructure>> forwardTermStructures,
                final Array payments, final Array exercises, final List<Array> states) {
            double sum = 0.0;
            for (int i = 0; i < path.columns(); ++i) {
                sum += path.get(0, i) + path.get(1, i);
                payments.set(i, path.get(0, i) > 100.0 ? 1.0 : 0.0);
                if (exercises.size() > 0) {
                    exercises.set(i, Math.max(Math.max(path.get(0, i), path.get(1, i)) - 105.0, 0.0));
                }
                if (!states.isEmpty()) {
                    states.set(i, new Array(new double[] {path.get(0, i) / 100.0, path.get(1, i) / 100.0}));
                }
            }
            final int last = path.columns() - 1;
            payments.set(last, payments.get(last) + Math.max(sum / (2.0 * path.columns()) - 100.0, 0.0));
        }

        @Override
        public int basisSystemDimension() {
            return 2;
        }
    }

    private static PathMultiAssetOption pathOption() {
        return new PathMultiAssetOption() {
            @Override
            public PathPayoff pathPayoff() {
                return new PathPayments();
            }

            @Override
            public List<Date> fixingDates() {
                return List.of(TODAY.add(90), TODAY.add(180), TODAY.add(270), TODAY.add(360));
            }
        };
    }

    @Test
    public void payoffsOfAPath() {
        final PathMultiAssetOption option = pathOption();
        for (final boolean a : new boolean[] {false, true}) {
            option.setPricingEngine(new MakeMCPathBasketEngine(both).withLowDiscrepancy().withSteps(4)
                    .withAntitheticVariate(a).withSamples(1023).withSeed(42).value());
            compare("path basket" + suffix(a), option);
            option.setPricingEngine(new MakeMCAmericanPathEngine(both).withLowDiscrepancy().withSteps(4)
                    .withAntitheticVariate(a).withSamples(1023).withCalibrationSamples(511).withSeed(42).value());
            compare("american path" + suffix(a), option);
        }
        refusal("path basket",
                () -> new MakeMCPathBasketEngine(both).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCPathBasketEngine(both).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        refusal("american path",
                () -> new MakeMCAmericanPathEngine(both).withLowDiscrepancy().withAbsoluteTolerance(0.01),
                () -> new MakeMCAmericanPathEngine(both).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }

    @Test
    public void payoffsOfAPathWithPseudoRandomNumbers() {
        final PathMultiAssetOption option = pathOption();
        for (final boolean a : new boolean[] {false, true}) {
            option.setPricingEngine(new MakeMCPathBasketEngine(both).withStepsPerYear(6).withAntitheticVariate(a)
                    .withSamples(500).withSeed(42).value());
            compareWithError("path basket pseudo-random" + suffix(a), option);
            option.setPricingEngine(new MakeMCAmericanPathEngine(both).withStepsPerYear(6).withAntitheticVariate(a)
                    .withSamples(500).withCalibrationSamples(300).withSeed(42).value());
            compareWithError("american path pseudo-random" + suffix(a), option);
        }
        check.assertNoDifference();
    }

    @Test
    public void noTolerance() {
        final GeneralizedBlackScholesProcess process = process(100.0, 0.02, 0.05, 0.2);
        final Object barrier = REFERENCE.getCase("barrier tolerance").expectedRaw();
        final Object digital = REFERENCE.getCase("digital tolerance").expectedRaw();
        check.error("barrier", barrier,
                () -> new MakeMCBarrierEngine(process).withLowDiscrepancy().withAbsoluteTolerance(0.01));
        check.error("barrier, tolerance first", barrier,
                () -> new MakeMCBarrierEngine(process).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.error("digital", digital,
                () -> new MakeMCDigitalEngine(process).withLowDiscrepancy().withAbsoluteTolerance(0.01));
        check.error("digital, tolerance first", digital,
                () -> new MakeMCDigitalEngine(process).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }
}
