/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.SuperSharePayoff;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.pricingengines.BachelierCalculator;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.barrier.MakeMCBarrierEngine;
import org.jquantlib.pricingengines.basket.FdndimBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.MakeMCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MakeMCEuropeanBasketEngine;
import org.jquantlib.pricingengines.cliquet.MakeMCPerformanceEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanBSEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.JumpDiffusionEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCAmericanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCDigitalEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanGJRGARCHEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanHestonEngine;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.GjrGarchProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.Merton76Process;
import org.jquantlib.processes.StochasticProcess1D;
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
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.junit.Before;
import org.junit.Test;

/**
 * What the pricing engines, their builders and the Black formulas refuse, with the words of C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/engine_messages_probe.cpp}.
 */
public class EngineMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/engine_messages");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final Handle<Quote> spot = quote(100.0);
    private final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private final Exercise exercise = new EuropeanExercise(TODAY.add(365));
    private Handle<YieldTermStructure> rate;
    private Handle<YieldTermStructure> dividend;
    private Handle<BlackVolTermStructure> vol;
    private GeneralizedBlackScholesProcess process;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        rate = new Handle<>(new FlatForward(TODAY, 0.03, dc));
        dividend = new Handle<>(new FlatForward(TODAY, 0.01, dc));
        vol = new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), 0.2, dc));
        process = new BlackScholesMertonProcess(spot, dividend, rate, vol);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    /** Compares a value, or the message where C++ refuses. */
    private void compare(final Map<String, DoubleSupplier> cases) {
        cases.forEach((name, calculated) -> {
            final Object expected = REFERENCE.getCase(name).expectedRaw();
            if (expected instanceof String) {
                check.error(name, expected, calculated::getAsDouble);
            } else {
                check.value(name, expected, calculated);
            }
        });
        check.assertNoDifference();
    }

    @Test
    public void blackFormulas() {
        final Option.Type c = Option.Type.Call;
        final PlainVanillaPayoff call = new PlainVanillaPayoff(c, 0.04);
        final double price = BlackFormula.blackFormula(call, 0.05, 0.25, 0.9, 0.01);
        final double guess = Double.NaN;
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("implied/displaced", () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01));
        cases.put("implied/guess", () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1));
        cases.put("implied/accuracy",
                () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1, 1.0e-12));
        cases.put("implied/iterations",
                () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, price, 0.9, 0.01, 0.1, 1.0e-12, 2));
        cases.put("implied/plain", () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, 0.012));
        cases.put("implied/discounted", () -> BlackFormula.blackFormulaImpliedStdDev(call, 0.05, 0.012, 0.9));
        cases.put("black/stdDev", () -> BlackFormula.blackFormula(c, 0.04, 0.05, -0.25));
        cases.put("black/discount", () -> BlackFormula.blackFormula(c, 0.04, 0.05, 0.25, 0.0));
        cases.put("bachelier/stdDev", () -> BlackFormula.bachelierBlackFormula(c, 0.04, 0.05, -0.25));
        cases.put("implied/price", () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, -0.0125));
        cases.put("implied/discount first",
                () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, -0.01, -1.0));
        cases.put("implied/negative guess",
                () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, 0.012, 1.0, -0.1));
        cases.put("approximation/price",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximation(c, 0.04, 0.05, -0.5));
        cases.put("chambers/atm price",
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(c, 0.04, 0.05, 0.012, -0.5, 1.0, 0.0));
        cases.put("rs/price",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(c, 0.04, 0.05, -0.5, 1.0, 0.0));
        cases.put("rs/strike",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(c, -0.04, 0.05, 0.5, 1.0, 0.01));
        cases.put("lirs/price", () -> BlackFormula.blackFormulaImpliedStdDevLiRS(c, 0.04, 0.05, -0.5, 1.0, 0.0,
                guess, 1.0, 1.0e-6, 100));
        cases.put("lirs/call price", () -> BlackFormula.blackFormulaImpliedStdDevLiRS(Option.Type.Put, 0.08, 0.05,
                0.01, 1.0, 0.0, 0.2, 1.0, 1.0e-6, 100));
        cases.put("lirs/iterations", () -> BlackFormula.blackFormulaImpliedStdDevLiRS(c, 0.04, 0.05, 0.012, 1.0, 0.0,
                0.2, 1.0, 1.0e-14, 1));
        cases.put("calculator/percentage strike",
                () -> new BlackCalculator(new PercentageStrikePayoff(c, 1.1), 100.0, 0.2, 1.0).value());
        cases.put("calculator/super share",
                () -> new BlackCalculator(new SuperSharePayoff(90.0, 110.0, 1.0), 100.0, 0.2, 1.0).value());
        cases.put("bachelier calculator/percentage strike",
                () -> new BachelierCalculator(new PercentageStrikePayoff(c, 1.1), 100.0, 20.0, 1.0).value());
        compare(cases);
    }

    private double european(final PricingEngine engine) {
        final EuropeanOption option = new EuropeanOption(payoff, exercise);
        option.setPricingEngine(engine);
        return option.NPV();
    }

    @Test
    public void engines() {
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("asian/seasoned", () -> {
            final ContinuousAveragingAsianOption option =
                    new ContinuousAveragingAsianOption(AverageType.Geometric, TODAY.sub(30), payoff, exercise);
            option.setPricingEngine(new AnalyticContinuousGeometricAveragePriceAsianEngine(process));
            return option.NPV();
        });
        cases.put("basket/five assets", () -> {
            final BasketOption option = new BasketOption(new AverageBasketPayoff(payoff, 5), exercise);
            final Matrix correlation = new Matrix(5, 5);
            for (int i = 0; i < 5; ++i) {
                correlation.set(i, i, 1.0);
            }
            option.setPricingEngine(
                    new FdndimBlackScholesVanillaEngine(Collections.nCopies(5, process), correlation, 5, 5));
            return option.NPV();
        });
        for (final int iterations : new int[] { 1, 3 }) {
            cases.put("jump diffusion/" + iterations, () -> european(new JumpDiffusionEngine(
                    new Merton76Process(spot, dividend, rate, vol, quote(2.0), quote(-0.05), quote(0.1)), 1.0e-6,
                    iterations)));
        }
        cases.put("heston/integration order",
                () -> AnalyticHestonEngine.Integration.gaussLaguerre(193).numberOfEvaluations());
        cases.put("simulation/neither", () -> european(new MakeMCEuropeanEngine(process).withSteps(1).value()));
        cases.put("simulation/samples", () -> european(new MakeMCEuropeanEngine(process).withSteps(1)
                .withAbsoluteTolerance(0.001).withMaxSamples(4000).withSeed(42).value()));
        compare(cases);
    }

    /** The builders have no common type. */
    private static Object call(final Object builder, final String method, final Class<?> type, final Object value) {
        try {
            return builder.getClass().getMethod(method, type).invoke(builder, value);
        } catch (final InvocationTargetException e) {
            throw (RuntimeException) e.getCause();
        } catch (final ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void build(final Object builder) {
        try {
            builder.getClass().getMethod("value").invoke(builder);
        } catch (final InvocationTargetException e) {
            throw (RuntimeException) e.getCause();
        } catch (final ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void builder(final String name, final Supplier<Object> builder) {
        final JSONArray expected = REFERENCE.getCase("builder/" + name).expectedArray();
        check.error(name + ", no steps", expected.get(0), () -> build(builder.get()));
        check.error(name + ", both kinds of steps", expected.get(1), () -> build(
                call(call(builder.get(), "withSteps", int.class, 10), "withStepsPerYear", int.class, 10)));
        check.error(name + ", samples after tolerance", expected.get(2), () -> call(
                call(builder.get(), "withAbsoluteTolerance", double.class, 0.1), "withSamples", int.class, 100));
        check.error(name + ", tolerance after samples", expected.get(3), () -> call(
                call(builder.get(), "withSamples", int.class, 100), "withAbsoluteTolerance", double.class, 0.1));
    }

    @Test
    public void builders() {
        final HestonProcess heston = new HestonProcess(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5);
        final StochasticProcessArray processes = new StochasticProcessArray(
                List.<StochasticProcess1D>of(process, process),
                new Matrix(new double[][] { { 1.0, 0.5 }, { 0.5, 1.0 } }));
        final GjrGarchProcess garch =
                new GjrGarchProcess(rate, dividend, spot, 0.0001, 1.0e-6, 0.9, 0.05, 0.05, 0.0, 252.0);
        builder("european", () -> new MakeMCEuropeanEngine(process));
        builder("american", () -> new MakeMCAmericanEngine(process));
        builder("digital", () -> new MakeMCDigitalEngine(process));
        builder("heston", () -> new MakeMCEuropeanHestonEngine(heston));
        builder("garch", () -> new MakeMCEuropeanGJRGARCHEngine(garch));
        builder("barrier", () -> new MakeMCBarrierEngine(process));
        builder("basket", () -> new MakeMCEuropeanBasketEngine(processes));
        builder("american basket", () -> new MakeMCAmericanBasketEngine(processes));
        builder("forward", () -> new MakeMCForwardEuropeanBSEngine(process));
        builder("forward heston", () -> new MakeMCForwardEuropeanHestonEngine(heston));
        check.error("performance", REFERENCE.getCase("builder/performance").expectedRaw(),
                () -> new MakeMCPerformanceEngine(process).withSamples(100).withAbsoluteTolerance(0.1));
        check.assertNoDifference();
    }
}
