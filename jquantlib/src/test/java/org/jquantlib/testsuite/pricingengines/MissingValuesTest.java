/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import static org.jquantlib.math.Constants.NULL_REAL;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.exoticoptions.PartialBarrier;
import org.jquantlib.experimental.exoticoptions.PartialTimeBarrierOption;
import org.jquantlib.experimental.exoticoptions.SoftBarrierOption;
import org.jquantlib.experimental.varianceoption.VarianceOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.RichardsonExtrapolation;
import org.jquantlib.math.distributions.StochasticCollocationInvCDF;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMultiStrikeMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmCEV1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmSimpleProcess1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Predefined1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierEngine;
import org.jquantlib.pricingengines.barrier.AnalyticPartialTimeBarrierOptionEngine;
import org.jquantlib.pricingengines.barrier.AnalyticSoftBarrierEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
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
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * A missing number is {@code NULL_REAL}; a number that went wrong is something else. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/missing_values_probe.cpp}.
 */
public class MissingValuesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/missing_values");
    private static final double NAN = Double.NaN;
    private static final Date TODAY = new Date(16, 9, 2015);

    private final Map<String, Supplier<Object>> cases = new LinkedHashMap<>();
    private final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private Exercise exercise;
    private GeneralizedBlackScholesProcess process;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        exercise = new EuropeanExercise(TODAY.add(365));
        final Actual365Fixed dc = new Actual365Fixed();
        process = new GeneralizedBlackScholesProcess(new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.05, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY.clone(), new NullCalendar(), 0.25, dc)));
    }

    private void compare() {
        final ReferenceCheck check = new ReferenceCheck();
        cases.forEach((name, calculation) -> {
            final Object expected = REFERENCE.getCase(name).expectedRaw();
            if (expected instanceof String && !"valid".equals(expected)) {
                check.error(name, expected, calculation::get);
            } else if (expected instanceof String) {
                check.same(name, expected, calculation::get);
            } else if (expected instanceof JSONArray) {
                check.values(name, numbers((JSONArray) expected), () -> (double[]) calculation.get());
            } else {
                check.value(name, number(expected), () -> (Double) calculation.get());
            }
        });
        check.assertNoDifference();
    }

    /** What is not a number in C++ is null in a reference. */
    private static Object number(final Object cpp) {
        return cpp == JSONObject.NULL ? "NaN" : cpp;
    }

    private static JSONArray numbers(final JSONArray cpp) {
        final JSONArray r = new JSONArray();
        cpp.forEach(x -> r.put(number(x)));
        return r;
    }

    private static double[] grid(final Fdm1dMesher mesher) {
        final double[] r = new double[3 * mesher.size()];
        for (int i = 0; i < mesher.size(); i++) {
            r[3 * i] = mesher.location(i);
            r[3 * i + 1] = mesher.dplus(i);
            r[3 * i + 2] = mesher.dminus(i);
        }
        return r;
    }

    private double[] mesh(final double xMin, final double xMax, final double point, final double density) {
        return grid(new FdmBlackScholesMesher(5, process, 1.0, 100.0, xMin, xMax, 0.0001, 1.5, point, density));
    }

    private double[] strikes(final double point, final double density) {
        return grid(new FdmBlackScholesMultiStrikeMesher(5, process, 1.0, new double[] {90.0, 100.0, 120.0}, 0.0001,
                1.5, point, density));
    }

    private static double[] concentrating(final double point, final double density) {
        return grid(new Concentrating1dMesher(0.0, 1.0, 4, point, density, false));
    }

    @Test
    public void meshers() {
        cases.put("Black-Scholes, all missing", () -> mesh(NULL_REAL, NULL_REAL, NULL_REAL, NULL_REAL));
        cases.put("Black-Scholes, lower bound", () -> mesh(4.0, NULL_REAL, 100.0, 0.1));
        cases.put("Black-Scholes, upper bound", () -> mesh(NULL_REAL, 5.0, 90.0, 0.1));
        cases.put("Black-Scholes, lower bound is not a number", () -> mesh(NAN, NULL_REAL, NULL_REAL, NULL_REAL));
        cases.put("Black-Scholes, point is not a number", () -> mesh(NULL_REAL, NULL_REAL, NAN, NAN));
        cases.put("Black-Scholes, no density", () -> mesh(NULL_REAL, NULL_REAL, 100.0, NULL_REAL));
        cases.put("several strikes, no point", () -> strikes(NULL_REAL, NULL_REAL));
        cases.put("several strikes, point", () -> strikes(100.0, 0.1));
        cases.put("CEV, no point",
                () -> grid(new FdmCEV1dMesher(5, 1.0, 0.3, 0.6, 1.0, 1.0e-4, 1.5, NULL_REAL, NULL_REAL)));
        final OrnsteinUhlenbeckProcess ou = new OrnsteinUhlenbeckProcess(1.0, 0.2, 0.1, 0.0);
        cases.put("simple process, no point",
                () -> grid(new FdmSimpleProcess1dMesher(5, ou, 1.0, 10, 0.0001, NULL_REAL)));
        cases.put("simple process, point", () -> grid(new FdmSimpleProcess1dMesher(5, ou, 1.0, 10, 0.0001, 0.6)));
        cases.put("simple process, point is not a number",
                () -> grid(new FdmSimpleProcess1dMesher(5, ou, 1.0, 1, 0.0001, NAN)));
        cases.put("uniform", () -> grid(new Uniform1dMesher(0.0, 1.0, 3)));
        cases.put("predefined", () -> grid(new Predefined1dMesher(new double[] {0.0, 0.25, 1.0})));
        cases.put("concentrating, nothing", () -> concentrating(NULL_REAL, NULL_REAL));
        cases.put("concentrating, point is not a number", () -> concentrating(NAN, 0.1));
        cases.put("concentrating, density is not a number", () -> concentrating(0.5, NAN));
        cases.put("concentrating, no density", () -> concentrating(0.5, NULL_REAL));
        compare();
    }

    private static double value(final Instrument instrument, final PricingEngine engine) {
        instrument.setPricingEngine(engine);
        return instrument.NPV();
    }

    private double doubleBarrier(final double low, final double high, final double rebate) {
        return value(new DoubleBarrierOption(DoubleBarrierType.KnockOut, low, high, rebate, payoff, exercise),
                new AnalyticDoubleBarrierEngine(process));
    }

    private double partialTime(final double barrier, final double rebate) {
        return value(new PartialTimeBarrierOption(BarrierType.DownOut, PartialBarrier.Start, barrier, rebate,
                TODAY.add(100), payoff, exercise), new AnalyticPartialTimeBarrierOptionEngine(process));
    }

    private double soft(final double low, final double high) {
        return value(new SoftBarrierOption(BarrierType.DownOut, low, high, payoff, exercise),
                new AnalyticSoftBarrierEngine(process));
    }

    private String variance(final double notional) {
        final VarianceOption.ArgumentsImpl arguments = new VarianceOption.ArgumentsImpl();
        new VarianceOption(payoff, notional, TODAY.clone(), TODAY.add(365)).setupArguments(arguments);
        arguments.validate();
        return "valid";
    }

    private double monteCarlo(final double tolerance) {
        return value(new VanillaOption(payoff, exercise), new MakeMCEuropeanEngine(process).withSteps(1)
                .withAbsoluteTolerance(tolerance).withSamples(100).withSeed(42).value());
    }

    @Test
    public void optionsAndEngines() {
        cases.put("double barrier", () -> doubleBarrier(80.0, 130.0, 0.0));
        cases.put("double barrier, no low barrier", () -> doubleBarrier(NULL_REAL, 130.0, 0.0));
        cases.put("double barrier, no high barrier", () -> doubleBarrier(80.0, NULL_REAL, 0.0));
        cases.put("double barrier, no rebate", () -> doubleBarrier(80.0, 130.0, NULL_REAL));
        cases.put("partial-time barrier", () -> partialTime(80.0, 0.0));
        cases.put("partial-time barrier, no barrier", () -> partialTime(NULL_REAL, 0.0));
        cases.put("partial-time barrier, no rebate", () -> partialTime(80.0, NULL_REAL));
        cases.put("soft barrier", () -> soft(80.0, 90.0));
        cases.put("soft barrier, no low barrier", () -> soft(NULL_REAL, 90.0));
        cases.put("soft barrier, no high barrier", () -> soft(80.0, NULL_REAL));
        cases.put("variance option", () -> variance(1.0));
        cases.put("variance option, no notional", () -> variance(NULL_REAL));
        cases.put("Monte Carlo, no tolerance", () -> monteCarlo(NULL_REAL));
        cases.put("Monte Carlo, tolerance", () -> monteCarlo(0.1));
        cases.put("Monte Carlo, tolerance is not a number", () -> monteCarlo(NAN));
        compare();
    }

    private static double extrapolation(final double order) {
        return new RichardsonExtrapolation(Math::exp, 0.1, order).valueAt(2.0);
    }

    private static double[] collocation(final double pMax, final double pMin) {
        final StochasticCollocationInvCDF f = new StochasticCollocationInvCDF(u -> u * u, 5, pMax, pMin);
        return new double[] {f.op(0.2), f.op(0.9)};
    }

    @Test
    public void mathematics() {
        cases.put("extrapolation", () -> extrapolation(1.0));
        cases.put("extrapolation, no order", () -> extrapolation(NULL_REAL));
        cases.put("extrapolation, order is not a number", () -> extrapolation(NAN));
        cases.put("collocation, no limits", () -> collocation(NULL_REAL, NULL_REAL));
        cases.put("collocation, upper limit", () -> collocation(0.99, NULL_REAL));
        cases.put("collocation, lower limit", () -> collocation(NULL_REAL, 0.02));
        cases.put("collocation, both limits", () -> collocation(0.99, 0.02));
        final DoubleUnaryOperator gradient = g -> new EndCriteria(100, 10, 1.0e-8, 1.0e-9, g).getGradientNormEpsilon();
        cases.put("end criteria, gradient", () -> gradient.applyAsDouble(1.0e-7));
        cases.put("end criteria, no gradient", () -> gradient.applyAsDouble(NULL_REAL));
        cases.put("end criteria, gradient is not a number", () -> gradient.applyAsDouble(NAN));
        compare();
    }
}
