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
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.exoticoptions.AnalyticComplexChooserEngine;
import org.jquantlib.experimental.exoticoptions.AnalyticSimpleChooserEngine;
import org.jquantlib.experimental.futures.DiscountingPerpetualFuturesEngine;
import org.jquantlib.experimental.futures.DiscountingPerpetualFuturesEngine.InterpolationType;
import org.jquantlib.experimental.futures.PerpetualFutures;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.Cap;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.ComplexChooserOption;
import org.jquantlib.instruments.ConstNotionalCrossCurrencySwap;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeCms;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.MinBasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.SimpleChooserOption;
import org.jquantlib.instruments.SpreadBasketPayoff;
import org.jquantlib.instruments.SuperSharePayoff;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.pricingengines.AmericanPayoffAtHit;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.BachelierCalculator;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.BlackScholesCalculator;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBarrierEngine;
import org.jquantlib.pricingengines.barrier.BinomialBarrierEngine;
import org.jquantlib.pricingengines.barrier.DiscretizedBarrierOption;
import org.jquantlib.pricingengines.barrier.MakeMCBarrierEngine;
import org.jquantlib.pricingengines.basket.FdndimBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.MakeMCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MakeMCEuropeanBasketEngine;
import org.jquantlib.pricingengines.basket.StulzEngine;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.pricingengines.capfloor.AnalyticCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.TreeCapFloorEngine;
import org.jquantlib.pricingengines.cliquet.MakeMCPerformanceEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanBSEngine;
import org.jquantlib.pricingengines.forward.MakeMCForwardEuropeanHestonEngine;
import org.jquantlib.pricingengines.forward.ReplicatingVarianceSwapEngine;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.BinomialVanillaEngine;
import org.jquantlib.pricingengines.vanilla.IntegralEngine;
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
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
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
        cases.put("bachelier/less than the exercise value",
                () -> BlackFormula.bachelierBlackFormulaImpliedVol(Option.Type.Put, 0.05, 0.03, 2.0, 0.014, 0.8));
        cases.put("implied/price", () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, -0.0125));
        cases.put("implied/discount first",
                () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, -0.01, -1.0));
        cases.put("implied/negative guess",
                () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, 0.012, 1.0, 0.0, -0.1));
        cases.put("implied/guess is not a number",
                () -> BlackFormula.blackFormulaImpliedStdDev(c, 0.04, 0.05, 0.012, 1.0, 0.0, Double.NaN));
        final Option.Type put = Option.Type.Put;
        final double itm = BlackFormula.blackFormula(put, 0.04, 0.05, 0.25, 0.9, 0.01);
        cases.put("implied/type, displaced",
                () -> BlackFormula.blackFormulaImpliedStdDev(put, 0.04, 0.05, itm, 0.9, 0.01));
        cases.put("implied/type, guess",
                () -> BlackFormula.blackFormulaImpliedStdDev(put, 0.04, 0.05, itm, 0.9, 0.01, 0.1));
        cases.put("implied/type, accuracy",
                () -> BlackFormula.blackFormulaImpliedStdDev(put, 0.04, 0.05, itm, 0.9, 0.01, 0.1, 1.0e-3));
        cases.put("implied/type, iterations",
                () -> BlackFormula.blackFormulaImpliedStdDev(put, 0.04, 0.05, itm, 0.9, 0.01, 0.1, 1.0e-3, 2));
        cases.put("implied/type, no guess", () -> BlackFormula.blackFormulaImpliedStdDev(put, 0.04, 0.05, itm, 0.9,
                0.01, Constants.NULL_REAL, 1.0e-3));
        cases.put("approximation/price",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximation(c, 0.04, 0.05, -0.5));
        cases.put("chambers/atm price",
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(c, 0.04, 0.05, 0.012, -0.5, 1.0, 0.0));
        cases.put("rs/price",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(c, 0.04, 0.05, -0.5, 1.0, 0.0));
        cases.put("rs/strike",
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(c, -0.04, 0.05, 0.5, 1.0, 0.01));
        cases.put("lirs/price", () -> BlackFormula.blackFormulaImpliedStdDevLiRS(c, 0.04, 0.05, -0.5, 1.0, 0.0,
                Constants.NULL_REAL, 1.0, 1.0e-6, 100));
        cases.put("lirs/guess is not a number",
                () -> BlackFormula.blackFormulaImpliedStdDevLiRS(c, 0.04, 0.05, 0.012, 1.0, 0.0, Double.NaN));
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
        cases.put("black calculator/forward", () -> new BlackCalculator(c, 100.0, -5.5, 0.2, 0.9).value());
        cases.put("black calculator/stdDev", () -> new BlackCalculator(c, 100.0, 100.0, -0.25, 0.9).value());
        cases.put("black calculator/discount", () -> new BlackCalculator(c, 100.0, 100.0, 0.2, 0.0).value());
        final BlackCalculator calculator = new BlackCalculator(c, 100.0, 100.0, 0.2, 0.9);
        cases.put("black calculator/delta", () -> calculator.delta(-1.5));
        cases.put("black calculator/gamma", () -> calculator.gamma(0.0));
        cases.put("black calculator/vega", () -> calculator.vega(-1.5));
        cases.put("black calculator/rho", () -> calculator.rho(-1.5));
        cases.put("black calculator/theta", () -> calculator.theta(-1.0, 1.0));
        cases.put("american payoff/variance", () -> new AmericanPayoffAtHit(100.0, 0.9, 0.95, -0.1,
                new CashOrNothingPayoff(c, 110.0, 1.0)).value());
        cases.put("black scholes calculator/spot",
                () -> new BlackScholesCalculator(c, 100.0, -5.5, 0.9, 0.2, 0.95).value());
        cases.put("black scholes calculator/no spot",
                () -> new BlackScholesCalculator(c, 100.0, 0.0, 0.9, 0.2, 0.95).value());
        cases.put("black scholes calculator/growth",
                () -> new BlackScholesCalculator(new PlainVanillaPayoff(c, 100.0), 100.0, 0.0, 0.2, 0.95).value());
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

    private double asian(final AverageType type, final double accumulator) {
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(type, accumulator, 1,
                List.of(TODAY.add(100), TODAY.add(200)), payoff, exercise);
        option.setPricingEngine(new AnalyticDiscreteGeometricAveragePriceAsianEngine(process));
        return option.NPV();
    }

    private static double value(final Instrument instrument, final PricingEngine engine) {
        instrument.setPricingEngine(engine);
        return instrument.NPV();
    }

    @Test
    public void arguments() {
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("asian/running sum", () -> asian(AverageType.Arithmetic, -2.5));
        cases.put("asian/running product", () -> asian(AverageType.Geometric, 0.0));
        cases.put("asian/no running product", () -> asian(AverageType.Geometric, Constants.NULL_REAL));
        cases.put("option/no payoff",
                () -> value(new EuropeanOption(null, exercise), new AnalyticEuropeanEngine(process)));
        cases.put("chooser/no date", () -> value(new SimpleChooserOption(new Date(), 100.0, exercise),
                new AnalyticSimpleChooserEngine(process)));
        cases.put("complex chooser/no date",
                () -> value(new ComplexChooserOption(new Date(), 100.0, 90.0, exercise, exercise),
                        new AnalyticComplexChooserEngine(process)));
        cases.put("basket/spread of three",
                () -> new SpreadBasketPayoff(payoff).get(new double[] {110.0, 110.0, 110.0}));
        cases.put("basket/more assets than weights",
                () -> new AverageBasketPayoff(payoff, new double[] {0.5, 0.5}).get(new double[] {90.0, 130.0, 500.0}));
        compare(cases);
    }

    private double chooser(final DayCounter ofDividend, final DayCounter ofVolatility) {
        return value(new SimpleChooserOption(TODAY.add(100), 100.0, exercise), new AnalyticSimpleChooserEngine(
                new BlackScholesMertonProcess(spot, new Handle<>(new FlatForward(TODAY, 0.01, ofDividend)), rate,
                        new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), 0.2, ofVolatility)))));
    }

    @Test
    public void dayCountersOfChoosers() {
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("chooser/day counter of the dividend", () -> chooser(new Actual360(), dc));
        cases.put("chooser/day counter of the volatility", () -> chooser(dc, new Actual360()));
        compare(cases);
    }

    private static double perpetual(final PerpetualFutures.PayoffType type, final Handle<YieldTermStructure> domestic,
            final Handle<YieldTermStructure> foreign, final Handle<Quote> asset, final double fundingRate,
            final InterpolationType interpolation) {
        return value(new PerpetualFutures(type), new DiscountingPerpetualFuturesEngine(domestic, foreign, asset,
                new double[] {0.0, 1.0}, new double[] {0.001, fundingRate}, new double[] {0.0, 0.0}, interpolation,
                1.0));
    }

    private double nodes(final int times, final int rates, final int differences) {
        new DiscountingPerpetualFuturesEngine(rate, dividend, spot, new double[times], new double[rates],
                new double[differences]);
        return 0.0;
    }

    @Test
    public void perpetualFutures() {
        final PerpetualFutures.PayoffType linear = PerpetualFutures.PayoffType.Linear;
        final InterpolationType flat = InterpolationType.PiecewiseConstant;
        final Handle<YieldTermStructure> noCurve = new Handle<>();
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("perpetual/quanto",
                () -> perpetual(PerpetualFutures.PayoffType.Quanto, rate, dividend, spot, 0.001, flat));
        cases.put("perpetual/no domestic curve", () -> perpetual(linear, noCurve, dividend, spot, 0.001, flat));
        cases.put("perpetual/no foreign curve", () -> perpetual(linear, rate, noCurve, spot, 0.001, flat));
        cases.put("perpetual/no asset", () -> perpetual(linear, rate, dividend, new Handle<>(), 0.001, flat));
        cases.put("perpetual/negative funding rate", () -> perpetual(linear, rate, dividend, spot, -0.001, flat));
        cases.put("perpetual/no interpolation", () -> perpetual(linear, rate, dividend, spot, 0.001, null));
        final PerpetualFutures.ArgumentsImpl arguments = new PerpetualFutures.ArgumentsImpl();
        cases.put("perpetual/no payoff type", () -> {
            arguments.validate();
            return 0.0;
        });
        cases.put("perpetual/no funding type", () -> {
            arguments.payoffType = linear;
            arguments.validate();
            return 0.0;
        });
        cases.put("perpetual/no times", () -> nodes(0, 1, 1));
        cases.put("perpetual/no rates", () -> nodes(1, 0, 1));
        cases.put("perpetual/no differences", () -> nodes(1, 1, 0));
        cases.put("perpetual/more rates", () -> nodes(1, 2, 1));
        cases.put("perpetual/more differences", () -> nodes(1, 1, 2));
        compare(cases);
    }

    @Test
    public void capsOnModels() {
        final IborIndex index = new Euribor6M(rate);
        index.addFixing(new Date(12, 3, 2015), 0.05, true);
        index.addFixing(new Date(14, 9, 2015), 0.04, true);
        final Leg leg = new IborLeg(new Schedule(List.of(new Date(16, 3, 2015), TODAY, new Date(16, 3, 2016),
                new Date(16, 9, 2016))), index).withNotionals(1000.0)
                        .withPaymentAdjustment(BusinessDayConvention.Unadjusted).Leg();
        final Settings settings = new Settings();
        final boolean referenceDate = settings.includeReferenceDateEvents();
        final Boolean todaysFlows = settings.includeTodaysCashFlows();
        try {
            final PricingEngine analytic = new AnalyticCapFloorEngine(new HullWhite(rate));
            for (int k = 0; k < 6; ++k) {
                settings.setIncludeReferenceDateEvents(k % 2 == 1);
                settings.setIncludeTodaysCashFlows(k < 2 ? null : Boolean.valueOf(k < 4));
                final String name = "cap/payment today " + k;
                check.value(name, REFERENCE.getCase(name).expectedRaw(),
                        () -> value(new Cap(leg, List.of(0.02)), analytic));
            }
        } finally {
            settings.setIncludeReferenceDateEvents(referenceDate);
            settings.setIncludeTodaysCashFlows(todaysFlows);
        }
        final Vasicek vasicek = new Vasicek(0.03, 0.1, 0.05, 0.01, 0.0);
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("cap/analytic without curve",
                () -> value(new Cap(leg, List.of(0.02)), new AnalyticCapFloorEngine(vasicek)));
        cases.put("cap/tree without curve",
                () -> value(new Cap(leg, List.of(0.02)), new TreeCapFloorEngine(vasicek, 10)));
        cases.put("cap/analytic with curve",
                () -> value(new Cap(leg, List.of(0.02)), new AnalyticCapFloorEngine(vasicek, rate)));
        cases.put("cap/no volatility",
                () -> value(new Cap(leg, List.of(0.02)), new BlackCapFloorEngine(rate, Double.NaN)));
        cases.put("cap/no normal volatility",
                () -> value(new Cap(leg, List.of(0.02)), new BachelierCapFloorEngine(rate, Double.NaN)));
        cases.put("swaption/jamshidian without curve", () -> value(new Swaption(
                new MakeVanillaSwap(new Period(5, TimeUnit.Years), index, 0.03).withEffectiveDate(TODAY.add(367))
                        .value(), new EuropeanExercise(TODAY.add(365))), new JamshidianSwaptionEngine(vasicek)));
        compare(cases);
        IndexManager.getInstance().clearHistory(index.name());
    }

    private double twoCurrencies(final Handle<YieldTermStructure> eur, final Handle<Quote> fx, final Date settlement,
            final Date npv, final Date fxSettlement, final Currency second) {
        final Leg first = new Leg();
        first.add(new SimpleCashFlow(100.0, TODAY.add(300)));
        final Leg other = new Leg();
        other.add(new SimpleCashFlow(90.0, TODAY.add(300)));
        final ConstNotionalCrossCurrencySwap swap =
                new ConstNotionalCrossCurrencySwap(first, new USDCurrency(), other, second);
        swap.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(new USDCurrency(), rate,
                new EURCurrency(), eur, fx, false, settlement, npv, fxSettlement));
        return swap.NPV();
    }

    @Test
    public void swapsInTwoCurrencies() {
        final Date open = new Date();
        final Currency eur = new EURCurrency();
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("currencies/value", () -> twoCurrencies(dividend, spot, open, open, TODAY.add(5), eur));
        cases.put("currencies/no curve", () -> twoCurrencies(new Handle<>(), spot, open, open, open, eur));
        cases.put("currencies/no quote", () -> twoCurrencies(dividend, new Handle<>(), open, open, open, eur));
        cases.put("currencies/reference dates", () -> twoCurrencies(
                new Handle<>(new FlatForward(TODAY.add(1), 0.01, dc)), spot, open, open, open, eur));
        cases.put("currencies/settlement", () -> twoCurrencies(dividend, spot, TODAY.sub(1), open, open, eur));
        cases.put("currencies/npv date", () -> twoCurrencies(dividend, spot, open, TODAY.sub(2), open, eur));
        cases.put("currencies/fx settlement", () -> twoCurrencies(dividend, spot, open, open, TODAY.sub(3), eur));
        cases.put("currencies/other currency",
                () -> twoCurrencies(dividend, spot, open, open, open, new GBPCurrency()));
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

    @Test
    public void treesWithoutProbabilities() {
        final GeneralizedBlackScholesProcess still = new BlackScholesMertonProcess(spot, dividend, rate,
                new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), 0.001, dc)));
        compare(Map.of(
                "tree/vanilla", () -> european(
                        new BinomialVanillaEngine<>(CoxRossRubinstein.class, still, 5)),
                "tree/barrier", () -> value(
                        new BarrierOption(BarrierType.DownOut, 80.0, 0.0, payoff, exercise),
                        new BinomialBarrierEngine<>(CoxRossRubinstein.class, DiscretizedBarrierOption.class, still,
                                5))));
    }

    private double american(final PricingEngine engine) {
        return value(new VanillaOption(payoff, new AmericanExercise(TODAY, TODAY.add(365))), engine);
    }

    private double barrier(final double level, final double rebate) {
        return value(new BarrierOption(BarrierType.DownOut, level, rebate, payoff, exercise),
                new AnalyticBarrierEngine(process));
    }

    private double variance(final double strike, final double notional, final Date start) {
        return value(new VarianceSwap(Position.Long, strike, notional, start, TODAY.add(365)),
                new ReplicatingVarianceSwapEngine(process, 5.0, new double[] {100.0, 105.0},
                        new double[] {95.0, 100.0}));
    }

    @Test
    public void valuesThatAreNotGiven() {
        final double none = Constants.NULL_REAL;
        final Date later = TODAY.add(365);
        final PricingEngine stulz = new StulzEngine(process, process, 0.5);
        final FixedRateBond bond = new FixedRateBond(2, 100.0, new Schedule(TODAY.clone(), later,
                new Period(6, TimeUnit.Months), new NullCalendar(), BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false), new double[] {0.04}, dc);
        final YieldTermStructure curve = rate.currentLink();
        final Map<String, DoubleSupplier> cases = new LinkedHashMap<>();
        cases.put("not given/exercise, analytic", () -> american(new AnalyticEuropeanEngine(process)));
        cases.put("not given/exercise, integral", () -> american(new IntegralEngine(process)));
        cases.put("not given/exercise, stulz", () -> value(
                new BasketOption(new MinBasketPayoff(payoff), new AmericanExercise(TODAY, later)), stulz));
        cases.put("not given/basket, stulz",
                () -> value(new BasketOption(new SpreadBasketPayoff(payoff), exercise), stulz));
        cases.put("not given/barrier", () -> barrier(none, 0.0));
        cases.put("not given/rebate", () -> barrier(80.0, none));
        cases.put("not given/variance strike", () -> variance(none, 100.0, TODAY));
        cases.put("not given/variance strike zero", () -> variance(0.0, 100.0, TODAY));
        cases.put("not given/variance notional", () -> variance(0.04, none, TODAY));
        cases.put("not given/variance notional zero", () -> variance(0.04, 0.0, TODAY));
        cases.put("not given/variance start", () -> variance(0.04, 100.0, new Date()));
        cases.put("not given/heston strike", () -> value(
                new EuropeanOption(new PlainVanillaPayoff(Option.Type.Call, -1.0), exercise),
                new MakeMCEuropeanHestonEngine(new HestonProcess(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5))
                        .withSteps(2).withSamples(3).value()));
        cases.put("not given/bond price", () -> BondFunctions.dirtyPrice(bond, curve, later.add(1)));
        cases.put("not given/bond bps", () -> BondFunctions.bps(bond, curve, later.add(1)));
        cases.put("not given/bond amount", () -> new Bond.Price().amount());
        cases.put("not given/bond amount null", () -> new Bond.Price(none, Bond.Price.Type.Clean).amount());
        cases.put("not given/cms spread", () -> new MakeCms(new Period(2, TimeUnit.Years),
                new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), rate, rate), none).value().leg(0).size());
        compare(cases);
    }
}
