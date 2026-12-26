/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import static org.jquantlib.math.Constants.NULL_REAL;
import static org.junit.Assert.assertEquals;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.asian.AnalyticContinuousGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.barrieroption.BinomialDoubleBarrierEngine;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.barrieroption.MCDoubleBarrierEngine;
import org.jquantlib.experimental.barrieroption.PerturbativeBarrierOptionEngine;
import org.jquantlib.experimental.barrieroption.SuoWangDoubleBarrierEngine;
import org.jquantlib.experimental.barrieroption.VannaVolgaBarrierEngine;
import org.jquantlib.experimental.barrieroption.VannaVolgaDoubleBarrierEngine;
import org.jquantlib.experimental.exoticoptions.AnalyticHolderExtensibleOptionEngine;
import org.jquantlib.experimental.exoticoptions.AnalyticSimpleChooserEngine;
import org.jquantlib.experimental.exoticoptions.AnalyticTwoAssetCorrelationEngine;
import org.jquantlib.experimental.exoticoptions.AnalyticWriterExtensibleOptionEngine;
import org.jquantlib.experimental.exoticoptions.ContinuousArithmeticAsianVecerEngine;
import org.jquantlib.experimental.exoticoptions.PartialBarrier;
import org.jquantlib.experimental.exoticoptions.PartialTimeBarrierOption;
import org.jquantlib.experimental.exoticoptions.SoftBarrierOption;
import org.jquantlib.experimental.exoticoptions.TwoAssetCorrelationOption;
import org.jquantlib.experimental.finitedifferences.FdExtOUJumpVanillaEngine;
import org.jquantlib.experimental.finitedifferences.FdKlugeExtOUSpreadEngine;
import org.jquantlib.experimental.finitedifferences.FdOrnsteinUhlenbeckVanillaEngine;
import org.jquantlib.experimental.finitedifferences.FdSimpleKlugeExtOUVPPEngine;
import org.jquantlib.experimental.finitedifferences.VanillaVPPOption;
import org.jquantlib.experimental.forward.AnalyticHestonForwardEuropeanEngine;
import org.jquantlib.experimental.fx.DeltaVolQuote;
import org.jquantlib.experimental.processes.ExtOUWithJumpsProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.experimental.processes.KlugeExtOUProcess;
import org.jquantlib.experimental.variancegamma.FFTVanillaEngine;
import org.jquantlib.experimental.variancegamma.FFTVarianceGammaEngine;
import org.jquantlib.experimental.variancegamma.VarianceGammaEngine;
import org.jquantlib.experimental.variancegamma.VarianceGammaProcess;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.CliquetOption;
import org.jquantlib.instruments.CompoundOption;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.ContinuousFixedLookbackOption;
import org.jquantlib.instruments.ContinuousFloatingLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFixedLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.HolderExtensibleOption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MargrabeOption;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.MinBasketPayoff;
import org.jquantlib.instruments.NullPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.SimpleChooserOption;
import org.jquantlib.instruments.SpreadBasketPayoff;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.TwoAssetBarrierOption;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.WriterExtensibleOption;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.GjrGarchModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.equity.PiecewiseTimeDependentHestonModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAverageStrikeAsianEngine;
import org.jquantlib.pricingengines.asian.ChoiAsianEngine;
import org.jquantlib.pricingengines.asian.ContinuousArithmeticAsianLevyEngine;
import org.jquantlib.pricingengines.asian.FdBlackScholesAsianEngine;
import org.jquantlib.pricingengines.asian.MCDiscreteArithmeticAPEngine;
import org.jquantlib.pricingengines.asian.MCDiscreteArithmeticAPHestonEngine;
import org.jquantlib.pricingengines.asian.MCDiscreteArithmeticASEngine;
import org.jquantlib.pricingengines.asian.MCDiscreteGeometricAPEngine;
import org.jquantlib.pricingengines.asian.MCDiscreteGeometricAPHestonEngine;
import org.jquantlib.pricingengines.asian.TurnbullWakemanAsianEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBarrierEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBinaryBarrierEngine;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierBinaryEngine;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierEngine;
import org.jquantlib.pricingengines.barrier.AnalyticPartialTimeBarrierOptionEngine;
import org.jquantlib.pricingengines.barrier.AnalyticSoftBarrierEngine;
import org.jquantlib.pricingengines.barrier.AnalyticTwoAssetBarrierEngine;
import org.jquantlib.pricingengines.barrier.BinomialBarrierEngine;
import org.jquantlib.pricingengines.barrier.DiscretizedBarrierOption;
import org.jquantlib.pricingengines.barrier.FdBlackScholesBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesRebateEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonDoubleBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonRebateEngine;
import org.jquantlib.pricingengines.barrier.MCBarrierEngine;
import org.jquantlib.pricingengines.basket.BjerksundStenslandSpreadEngine;
import org.jquantlib.pricingengines.basket.ChoiBasketEngine;
import org.jquantlib.pricingengines.basket.DengLiZhouBasketEngine;
import org.jquantlib.pricingengines.basket.Fd2dBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.FdndimBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.GaussianCopulaSpreadEngine;
import org.jquantlib.pricingengines.basket.KirkEngine;
import org.jquantlib.pricingengines.basket.MCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MCEuropeanBasketEngine;
import org.jquantlib.pricingengines.basket.OperatorSplittingSpreadEngine;
import org.jquantlib.pricingengines.basket.SingleFactorBsmBasketEngine;
import org.jquantlib.pricingengines.basket.StulzEngine;
import org.jquantlib.pricingengines.cliquet.AnalyticCliquetEngine;
import org.jquantlib.pricingengines.cliquet.AnalyticPerformanceEngine;
import org.jquantlib.pricingengines.cliquet.MCPerformanceEngine;
import org.jquantlib.pricingengines.exchange.AnalyticAmericanMargrabeEngine;
import org.jquantlib.pricingengines.exchange.AnalyticEuropeanMargrabeEngine;
import org.jquantlib.pricingengines.forward.ForwardPerformanceVanillaEngine;
import org.jquantlib.pricingengines.forward.ForwardVanillaEngine;
import org.jquantlib.pricingengines.forward.MCForwardEuropeanBSEngine;
import org.jquantlib.pricingengines.forward.MCForwardEuropeanHestonEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousFloatingLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousPartialFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.AnalyticContinuousPartialFloatingLookbackEngine;
import org.jquantlib.pricingengines.lookback.MCContinuousFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.MCContinuousFloatingLookbackEngine;
import org.jquantlib.pricingengines.lookback.MCContinuousPartialFixedLookbackEngine;
import org.jquantlib.pricingengines.lookback.MCContinuousPartialFloatingLookbackEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticBSMHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticBlackVasicekEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticCEVEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticCompoundOptionEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDigitalAmericanEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDigitalAmericanKOEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDividendEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticGJRGARCHEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticH1HWEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticPDFHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticPTDHestonEngine;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.pricingengines.vanilla.BatesEngine;
import org.jquantlib.pricingengines.vanilla.BinomialVanillaEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.pricingengines.vanilla.COSHestonEngine;
import org.jquantlib.pricingengines.vanilla.CashDividendEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.ExponentialFittingHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBatesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesShoutEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdCEVVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdCIRVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonHullWhiteVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdSabrVanillaEngine;
import org.jquantlib.pricingengines.vanilla.HestonExpansionEngine;
import org.jquantlib.pricingengines.vanilla.IntegralEngine;
import org.jquantlib.pricingengines.vanilla.JuQuadraticApproximationEngine;
import org.jquantlib.pricingengines.vanilla.JumpDiffusionEngine;
import org.jquantlib.pricingengines.vanilla.MCAmericanEngine;
import org.jquantlib.pricingengines.vanilla.MCDigitalEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanGjrGarchEngine;
import org.jquantlib.pricingengines.vanilla.MCEuropeanHestonEngine;
import org.jquantlib.pricingengines.vanilla.MCHestonHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.QdFpAmericanEngine;
import org.jquantlib.pricingengines.vanilla.QdPlusAmericanEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.GjrGarchProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteForwardProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.processes.HybridHestonHullWhiteProcess;
import org.jquantlib.processes.Merton76Process;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.StochasticProcessArray;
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
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Every engine that looks at the class of its payoff or of its exercise, with payoffs and exercises of other classes:
 * the words with which it refuses them, or the price if it takes them. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/wrong_payoffs_probe.cpp}.
 */
public class WrongPayoffsTest {

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date EXPIRY = TODAY.add(365);
    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/wrong_payoffs");
    private static final int NONE = McSimulation.NULL_SAMPLES;

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private final CashOrNothingPayoff cash = new CashOrNothingPayoff(Option.Type.Call, 100.0, 10.0);
    private final FloatingTypePayoff floating = new FloatingTypePayoff(Option.Type.Call);
    private final EuropeanExercise european = new EuropeanExercise(EXPIRY);
    private final Map<String, Payoff> payoffs = Map.of("plain", call, "cash", cash, "percentage",
            new PercentageStrikePayoff(Option.Type.Call, 1.1), "null", new NullPayoff(), "floating", floating,
            "asset", new AssetOrNothingPayoff(Option.Type.Call, 100.0));
    private final Map<String, Payoff> basketPayoffs = Map.of("plain", call, "null", new NullPayoff(), "min",
            new MinBasketPayoff(call), "max", new MaxBasketPayoff(call), "average", new AverageBasketPayoff(call, 2),
            "spread", new SpreadBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, 5.0)), "min of cash",
            new MinBasketPayoff(cash), "average of cash", new AverageBasketPayoff(cash, 2), "spread of cash",
            new SpreadBasketPayoff(cash));
    private final SwingExercise swing = new SwingExercise(new Date[] {TODAY.add(100), TODAY.add(200), EXPIRY});
    private final Map<String, Exercise> exercises = Map.of("European", european, "American",
            new AmericanExercise(TODAY, EXPIRY), "Bermudan",
            new BermudanExercise(new Date[] {TODAY.add(180), EXPIRY}), "swing", swing);

    private final Handle<Quote> spot = quote(100.0);
    private final Handle<Quote> half = quote(0.5);
    private final FlatForward rateCurve = new FlatForward(TODAY, 0.03, dc);
    private final Handle<YieldTermStructure> rate = new Handle<>(rateCurve);
    private final Handle<YieldTermStructure> dividend = new Handle<>(new FlatForward(TODAY, 0.01, dc));
    private final Handle<BlackVolTermStructure> vol =
            new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), 0.25, dc));
    private final GeneralizedBlackScholesProcess process = new BlackScholesMertonProcess(spot, dividend, rate, vol);
    private final HestonProcess hestonProcess =
            new HestonProcess(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5);
    private final HestonModel heston = new HestonModel(hestonProcess);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @Test
    public void optionsOnOneAsset() {
        final BatesModel bates = new BatesModel(
                new BatesProcess(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5, 0.5, -0.05, 0.1));
        final GjrGarchProcess garch =
                new GjrGarchProcess(rate, dividend, spot, 0.0001, 2e-6, 0.024, 0.93, 0.059, 0.1, 365.0);
        final HullWhite hullWhite = new HullWhite(rate, 0.1, 0.01);
        final Merton76Process merton =
                new Merton76Process(spot, dividend, rate, vol, half, quote(-0.05), quote(0.1));
        final VarianceGammaProcess gamma = new VarianceGammaProcess(spot, dividend, rate, 0.2, 0.5, -0.1);
        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(2.0, TODAY.add(100)));
        final HullWhiteProcess hullWhiteProcess = new HullWhiteProcess(rate, 0.1, 0.01);

        vanilla("AnalyticEuropeanEngine", () -> new AnalyticEuropeanEngine(process));
        vanilla("BaroneAdesiWhaley", () -> new BaroneAdesiWhaleyApproximationEngine(process));
        vanilla("BjerksundStensland", () -> new BjerksundStenslandApproximationEngine(process));
        vanilla("JuQuadratic", () -> new JuQuadraticApproximationEngine(process));
        vanilla("IntegralEngine", () -> new IntegralEngine(process));
        vanilla("AnalyticDigitalAmericanEngine", () -> new AnalyticDigitalAmericanEngine(process));
        vanilla("AnalyticDigitalAmericanKOEngine", () -> new AnalyticDigitalAmericanKOEngine(process));
        vanilla("AnalyticDividendEuropeanEngine", () -> new AnalyticDividendEuropeanEngine(process, dividends));
        vanilla("CashDividendEuropeanEngine", () -> new CashDividendEuropeanEngine(process, dividends));
        vanilla("FdBlackScholesShoutEngine", () -> new FdBlackScholesShoutEngine(process, 10, 20));
        vanilla("FdBlackScholesVanillaEngine", () -> new FdBlackScholesVanillaEngine(process, 10, 20));
        vanilla("AnalyticBSMHullWhiteEngine", () -> new AnalyticBSMHullWhiteEngine(0.3, process, hullWhite));
        vanilla("AnalyticBlackVasicekEngine",
                () -> new AnalyticBlackVasicekEngine(process, new Vasicek(0.03, 0.1, 0.03, 0.01), 0.3));
        vanilla("AnalyticCEVEngine", () -> new AnalyticCEVEngine(100.0, 2.0, 0.5, rate));
        vanilla("FdCEVVanillaEngine", () -> new FdCEVVanillaEngine(100.0, 2.0, 0.5, rate, 10, 30));
        vanilla("FdSabrVanillaEngine", () -> new FdSabrVanillaEngine(100.0, 0.2, 1.0, 0.3, -0.2, rate, 5, 20, 7));
        vanilla("AnalyticHestonEngine", () -> new AnalyticHestonEngine(heston));
        vanilla("COSHestonEngine", () -> new COSHestonEngine(heston));
        vanilla("ExponentialFittingHestonEngine", () -> new ExponentialFittingHestonEngine(heston));
        vanilla("HestonExpansionEngine",
                () -> new HestonExpansionEngine(heston, HestonExpansionEngine.Formula.LPP3));
        vanilla("AnalyticPTDHestonEngine", () -> new AnalyticPTDHestonEngine(new PiecewiseTimeDependentHestonModel(
                rate, dividend, spot, 0.04, new ConstantParameter(0.04, new PositiveConstraint()),
                new ConstantParameter(1.0, new PositiveConstraint()),
                new ConstantParameter(0.3, new PositiveConstraint()),
                new ConstantParameter(-0.5, new BoundaryConstraint(-1.0, 1.0)), new TimeGrid(1.0, 2))));
        vanilla("AnalyticHestonHullWhiteEngine", () -> new AnalyticHestonHullWhiteEngine(heston, hullWhite, 64));
        vanilla("AnalyticH1HWEngine", () -> new AnalyticH1HWEngine(heston, hullWhite, 0.2, 64));
        vanilla("AnalyticPDFHestonEngine", () -> new AnalyticPDFHestonEngine(heston));
        vanilla("BatesEngine", () -> new BatesEngine(bates, 64));
        vanilla("FdHestonVanillaEngine", () -> new FdHestonVanillaEngine(heston, 5, 20, 7));
        vanilla("FdBatesVanillaEngine", () -> new FdBatesVanillaEngine(bates, 5, 20, 7));
        vanilla("FdHestonHullWhiteVanillaEngine", () -> new FdHestonHullWhiteVanillaEngine(heston, hullWhiteProcess,
                0.2, 5, 15, 6, 5, 0, false));
        vanilla("FdCIRVanillaEngine", () -> new FdCIRVanillaEngine(
                new CoxIngersollRossProcess(0.5, 0.05, 0.03, 0.03), process, 5, 15, 7, 0, 0.2));
        vanilla("JumpDiffusionEngine", () -> new JumpDiffusionEngine(merton));
        vanilla("BinomialVanillaEngine", () -> new BinomialVanillaEngine(CoxRossRubinstein.class, process, 20));
        vanilla("AnalyticGJRGARCHEngine", () -> new AnalyticGJRGARCHEngine(new GjrGarchModel(garch)));
        vanilla("QdFpAmericanEngine", () -> new QdFpAmericanEngine(process));
        vanilla("QdPlusAmericanEngine", () -> new QdPlusAmericanEngine(process));
        vanilla("VarianceGammaEngine", () -> new VarianceGammaEngine(gamma));
        vanilla("FFTVanillaEngine", () -> new FFTVanillaEngine(process));
        vanilla("FFTVarianceGammaEngine", () -> new FFTVarianceGammaEngine(gamma));
        vanilla("FdOrnsteinUhlenbeckVanillaEngine", () -> new FdOrnsteinUhlenbeckVanillaEngine(
                new OrnsteinUhlenbeckProcess(1.0, 20.0, 100.0, 100.0), rateCurve, 10, 20));
        check.assertNoDifference();
    }

    @Test
    public void monteCarloOnOneAsset() {
        final GjrGarchProcess garch =
                new GjrGarchProcess(rate, dividend, spot, 0.0001, 2e-6, 0.024, 0.93, 0.059, 0.1, 365.0);
        final HullWhiteForwardProcess hullWhite = new HullWhiteForwardProcess(rate, 0.1, 0.01);
        hullWhite.setForwardMeasureTime(dc.yearFraction(TODAY, EXPIRY));
        final HybridHestonHullWhiteProcess hybrid = new HybridHestonHullWhiteProcess(hestonProcess, hullWhite, 0.2);
        vanilla("MCEuropeanEngine",
                () -> new MCEuropeanEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        vanilla("MCEuropeanHestonEngine",
                () -> new MCEuropeanHestonEngine(hestonProcess, 5, NONE, false, 63, NULL_REAL, NONE, 42));
        vanilla("MCEuropeanGJRGARCHEngine",
                () -> new MCEuropeanGjrGarchEngine(garch, 5, NONE, false, 63, NULL_REAL, NONE, 42));
        vanilla("MCDigitalEngine",
                () -> new MCDigitalEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        for (final boolean control : new boolean[] {false, true}) {
            vanilla(control ? "MCAmericanEngine, control variate" : "MCAmericanEngine",
                    () -> new MCAmericanEngine(process, 5, NONE, false, control, 63, NULL_REAL, NONE, 42, 2,
                            LsmBasisSystem.PolynomialType.Monomial, 63));
        }
        vanilla("MCHestonHullWhiteEngine",
                () -> new MCHestonHullWhiteEngine(hybrid, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        check.assertNoDifference();
    }

    @Test
    public void barriers() {
        final BarrierOption downOut = new BarrierOption(BarrierType.DownOut, 80.0, 0.0, call, european);
        final BarrierOption upIn = new BarrierOption(BarrierType.UpIn, 120.0, 0.0, call, european);
        option("AnalyticBarrierEngine", downOut, () -> new AnalyticBarrierEngine(process));
        option("BinomialBarrierEngine", downOut, () -> new BinomialBarrierEngine(CoxRossRubinstein.class,
                DiscretizedBarrierOption.class, process, 20));
        option("MCBarrierEngine", downOut,
                () -> new MCBarrierEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, true, 42));
        option("FdBlackScholesBarrierEngine", downOut, () -> new FdBlackScholesBarrierEngine(process, 10, 20));
        option("FdBlackScholesRebateEngine", downOut, () -> new FdBlackScholesRebateEngine(process, 10, 20));
        option("FdHestonBarrierEngine", downOut, () -> new FdHestonBarrierEngine(heston, 5, 20, 7));
        option("FdHestonRebateEngine", downOut, () -> new FdHestonRebateEngine(heston, 5, 20, 7));
        option("AnalyticBinaryBarrierEngine", upIn, () -> new AnalyticBinaryBarrierEngine(process));
        option("PerturbativeBarrierOptionEngine",
                new BarrierOption(BarrierType.UpOut, 120.0, 0.0, call, european),
                () -> new PerturbativeBarrierOptionEngine(process));
        option("AnalyticPartialTimeBarrierOptionEngine",
                new PartialTimeBarrierOption(BarrierType.DownOut, PartialBarrier.Start, 80.0, 0.0, TODAY.add(100),
                        call, european),
                () -> new AnalyticPartialTimeBarrierOptionEngine(process));
        option("AnalyticSoftBarrierEngine",
                new SoftBarrierOption(BarrierType.DownOut, 80.0, 90.0, call, european),
                () -> new AnalyticSoftBarrierEngine(process));
        option("AnalyticTwoAssetBarrierEngine", new TwoAssetBarrierOption(BarrierType.DownOut, 80.0, call, european),
                () -> new AnalyticTwoAssetBarrierEngine(process, process, half));
        final DoubleBarrierOption knockOut =
                new DoubleBarrierOption(DoubleBarrierType.KnockOut, 80.0, 130.0, 0.0, call, european);
        final DoubleBarrierOption knockInOut =
                new DoubleBarrierOption(DoubleBarrierType.KIKO, 80.0, 130.0, 0.0, call, european);
        option("AnalyticDoubleBarrierEngine", knockOut, () -> new AnalyticDoubleBarrierEngine(process));
        option("AnalyticDoubleBarrierBinaryEngine", knockOut, () -> new AnalyticDoubleBarrierBinaryEngine(process));
        option("AnalyticDoubleBarrierBinaryEngine, KIKO", knockInOut,
                () -> new AnalyticDoubleBarrierBinaryEngine(process));
        option("SuoWangDoubleBarrierEngine", knockOut, () -> new SuoWangDoubleBarrierEngine(process));
        option("BinomialDoubleBarrierEngine", knockOut,
                () -> new BinomialDoubleBarrierEngine(CoxRossRubinstein.class, process, 20));
        option("MCDoubleBarrierEngine", knockOut,
                () -> new MCDoubleBarrierEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        option("FdHestonDoubleBarrierEngine", knockOut, () -> new FdHestonDoubleBarrierEngine(heston, 5, 20, 7));
        final Handle<DeltaVolQuote> atTheMoney = new Handle<>(new DeltaVolQuote(quote(0.1),
                DeltaVolQuote.DeltaType.Spot, 1.0, DeltaVolQuote.AtmType.AtmDeltaNeutral));
        option("VannaVolgaBarrierEngine", downOut, () -> new VannaVolgaBarrierEngine(atTheMoney,
                smile(-0.25, 0.11), smile(0.25, 0.105), spot, rate, dividend));
        option("VannaVolgaDoubleBarrierEngine", knockOut, () -> new VannaVolgaDoubleBarrierEngine(atTheMoney,
                smile(-0.25, 0.11), smile(0.25, 0.105), spot, rate, dividend, AnalyticDoubleBarrierEngine::new));
        check.assertNoDifference();
    }

    @Test
    public void baskets() {
        final List<GeneralizedBlackScholesProcess> two = List.of(process, process);
        final Matrix correlation = new Matrix(new double[][] {{1.0, 0.5}, {0.5, 1.0}});
        final StochasticProcessArray processes = new StochasticProcessArray(List.of(process, process), correlation);
        basket("StulzEngine", () -> new StulzEngine(process, process, 0.5));
        basket("KirkEngine", () -> new KirkEngine(process, process, 0.5));
        basket("BjerksundStenslandSpreadEngine", () -> new BjerksundStenslandSpreadEngine(process, process, 0.5));
        basket("OperatorSplittingSpreadEngine", () -> new OperatorSplittingSpreadEngine(process, process, 0.5));
        basket("GaussianCopulaSpreadEngine", () -> new GaussianCopulaSpreadEngine(process, process, 0.5));
        basket("ChoiBasketEngine", () -> new ChoiBasketEngine(two, correlation));
        basket("DengLiZhouBasketEngine", () -> new DengLiZhouBasketEngine(two, correlation));
        basket("SingleFactorBsmBasketEngine", () -> new SingleFactorBsmBasketEngine(two));
        basket("Fd2dBlackScholesVanillaEngine",
                () -> new Fd2dBlackScholesVanillaEngine(process, process, 0.5, 12, 12, 5));
        basket("FdndimBlackScholesVanillaEngine",
                () -> new FdndimBlackScholesVanillaEngine(two, correlation, new int[] {12, 12}, 5));
        basket("MCEuropeanBasketEngine",
                () -> new MCEuropeanBasketEngine(processes, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        basket("MCAmericanBasketEngine",
                () -> new MCAmericanBasketEngine(processes, 5, NONE, false, false, 63, NULL_REAL, NONE, 42, 63));
        check.assertNoDifference();
    }

    @Test
    public void exchangeAndCliquet() {
        final MargrabeOption margrabe = new MargrabeOption(1, 1, european);
        option("AnalyticEuropeanMargrabeEngine", margrabe,
                () -> new AnalyticEuropeanMargrabeEngine(process, process, 0.5));
        option("AnalyticAmericanMargrabeEngine", margrabe,
                () -> new AnalyticAmericanMargrabeEngine(process, process, 0.5));
        final CliquetOption cliquet = new CliquetOption(new PercentageStrikePayoff(Option.Type.Call, 1.1), european,
                List.of(TODAY.add(90), TODAY.add(180)));
        option("AnalyticCliquetEngine", cliquet, () -> new AnalyticCliquetEngine(process));
        option("AnalyticPerformanceEngine", cliquet, () -> new AnalyticPerformanceEngine(process));
        option("MCPerformanceEngine", cliquet,
                () -> new MCPerformanceEngine(process, false, false, 63, NULL_REAL, NONE, 42));
        check.assertNoDifference();
    }

    @Test
    public void lookbacks() {
        final Instrument fixed = new ContinuousFixedLookbackOption(100.0, call, european);
        final Instrument partialFixed = new ContinuousPartialFixedLookbackOption(TODAY.add(100), call, european);
        final Instrument floatingStrike = new ContinuousFloatingLookbackOption(100.0, floating, european);
        final Instrument partialFloating =
                new ContinuousPartialFloatingLookbackOption(100.0, 1.0, TODAY.add(100), floating, european);
        option("AnalyticContinuousFixedLookbackEngine", fixed,
                () -> new AnalyticContinuousFixedLookbackEngine(process));
        option("AnalyticContinuousPartialFixedLookbackEngine", partialFixed,
                () -> new AnalyticContinuousPartialFixedLookbackEngine(process));
        option("AnalyticContinuousFloatingLookbackEngine", floatingStrike,
                () -> new AnalyticContinuousFloatingLookbackEngine(process));
        option("AnalyticContinuousPartialFloatingLookbackEngine", partialFloating,
                () -> new AnalyticContinuousPartialFloatingLookbackEngine(process));
        option("MCContinuousFixedLookbackEngine", fixed, () -> new MCContinuousFixedLookbackEngine(process, 5, NONE,
                false, false, 63, NULL_REAL, NONE, 42));
        option("MCContinuousPartialFixedLookbackEngine", partialFixed,
                () -> new MCContinuousPartialFixedLookbackEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE,
                        42));
        option("MCContinuousFloatingLookbackEngine", floatingStrike,
                () -> new MCContinuousFloatingLookbackEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        option("MCContinuousPartialFloatingLookbackEngine", partialFloating,
                () -> new MCContinuousPartialFloatingLookbackEngine(process, 5, NONE, false, false, 63, NULL_REAL,
                        NONE, 42));
        check.assertNoDifference();
    }

    @Test
    public void asianOptions() {
        final Instrument continuous =
                new ContinuousAveragingAsianOption(AverageType.Geometric, TODAY, call, european);
        final Instrument continuousArithmetic =
                new ContinuousAveragingAsianOption(AverageType.Arithmetic, TODAY, call, european);
        final List<Date> fixings = List.of(TODAY.add(90), TODAY.add(180), EXPIRY);
        final Instrument geometric =
                new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0, fixings, call, european);
        final Instrument arithmetic =
                new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0, fixings, call, european);
        option("AnalyticContinuousGeometricAveragePriceAsianEngine", continuous,
                () -> new AnalyticContinuousGeometricAveragePriceAsianEngine(process));
        option("AnalyticContinuousGeometricAveragePriceAsianHestonEngine", continuous,
                () -> new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(hestonProcess));
        option("ContinuousArithmeticAsianLevyEngine", continuousArithmetic,
                () -> new ContinuousArithmeticAsianLevyEngine(process, spot));
        option("ContinuousArithmeticAsianVecerEngine", continuousArithmetic,
                () -> new ContinuousArithmeticAsianVecerEngine(process, spot, TODAY, 10, 20));
        option("AnalyticDiscreteGeometricAveragePriceAsianEngine", geometric,
                () -> new AnalyticDiscreteGeometricAveragePriceAsianEngine(process));
        option("AnalyticDiscreteGeometricAverageStrikeAsianEngine", geometric,
                () -> new AnalyticDiscreteGeometricAverageStrikeAsianEngine(process));
        option("AnalyticDiscreteGeometricAveragePriceAsianHestonEngine", geometric,
                () -> new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(hestonProcess));
        option("ChoiAsianEngine", arithmetic, () -> new ChoiAsianEngine(process));
        option("TurnbullWakemanAsianEngine", arithmetic, () -> new TurnbullWakemanAsianEngine(process));
        option("FdBlackScholesAsianEngine", arithmetic, () -> new FdBlackScholesAsianEngine(process, 10, 20, 8));
        option("MCDiscreteArithmeticAPEngine", arithmetic,
                () -> new MCDiscreteArithmeticAPEngine(process, false, false, true, 63, NULL_REAL, NONE, 42));
        option("MCDiscreteArithmeticASEngine", arithmetic,
                () -> new MCDiscreteArithmeticASEngine(process, false, false, 63, NULL_REAL, NONE, 42));
        option("MCDiscreteGeometricAPEngine", geometric,
                () -> new MCDiscreteGeometricAPEngine(process, false, false, 63, NULL_REAL, NONE, 42));
        option("MCDiscreteArithmeticAPHestonEngine", arithmetic,
                () -> new MCDiscreteArithmeticAPHestonEngine(hestonProcess, false, true, 63, NULL_REAL, NONE, 42, 5,
                        NONE));
        option("MCDiscreteGeometricAPHestonEngine", geometric,
                () -> new MCDiscreteGeometricAPHestonEngine(hestonProcess, false, 63, NULL_REAL, NONE, 42, 5));
        check.assertNoDifference();
    }

    @Test
    public void forwardStart() {
        final Instrument forward = new ForwardVanillaOption(1.1, TODAY.add(100), call, european);
        option("ForwardVanillaEngine", forward, () -> new ForwardVanillaEngine(process));
        option("ForwardPerformanceVanillaEngine", forward, () -> new ForwardPerformanceVanillaEngine(process));
        option("MCForwardEuropeanBSEngine", forward,
                () -> new MCForwardEuropeanBSEngine(process, 5, NONE, false, false, 63, NULL_REAL, NONE, 42));
        for (final boolean control : new boolean[] {false, true}) {
            option(control ? "MCForwardEuropeanHestonEngine, control variate" : "MCForwardEuropeanHestonEngine",
                    forward, () -> new MCForwardEuropeanHestonEngine(hestonProcess, 5, NONE, false, 63, NULL_REAL,
                            NONE, 42, control));
        }
        option("AnalyticHestonForwardEuropeanEngine", forward,
                () -> new AnalyticHestonForwardEuropeanEngine(hestonProcess, 32));
        check.assertNoDifference();
    }

    @Test
    public void exoticOptions() {
        option("AnalyticHolderExtensibleOptionEngine",
                new HolderExtensibleOption(Option.Type.Call, 1.0, TODAY.add(500), 105.0, call, european),
                () -> new AnalyticHolderExtensibleOptionEngine(process));
        option("AnalyticWriterExtensibleOptionEngine",
                new WriterExtensibleOption(call, european, call, new EuropeanExercise(TODAY.add(500))),
                () -> new AnalyticWriterExtensibleOptionEngine(process));
        option("AnalyticSimpleChooserEngine", new SimpleChooserOption(TODAY.add(100), 100.0, european),
                () -> new AnalyticSimpleChooserEngine(process));
        option("AnalyticTwoAssetCorrelationEngine",
                new TwoAssetCorrelationOption(Option.Type.Call, 100.0, 90.0, european),
                () -> new AnalyticTwoAssetCorrelationEngine(process, process, half));
        option("AnalyticCompoundOptionEngine",
                new CompoundOption(new PlainVanillaPayoff(Option.Type.Call, 5.0), european, call,
                        new EuropeanExercise(TODAY.add(500))),
                () -> new AnalyticCompoundOptionEngine(process));
        check.assertNoDifference();
    }

    @Test
    public void powerAndGas() {
        final ExtendedOrnsteinUhlenbeckProcess logPrice =
                new ExtendedOrnsteinUhlenbeckProcess(1.0, 0.2, 3.0, t -> 3.0);
        final ExtOUWithJumpsProcess power = new ExtOUWithJumpsProcess(logPrice, 0.0, 5.0, 4.0, 5.0);
        final KlugeExtOUProcess powerAndGas = new KlugeExtOUProcess(0.3, power, logPrice);
        basket("FdKlugeExtOUSpreadEngine", () -> new FdKlugeExtOUSpreadEngine(powerAndGas, rateCurve, 3, 8, 4, 6));
        vanilla("FdExtOUJumpVanillaEngine", () -> new FdExtOUJumpVanillaEngine(power, rateCurve, 3, 10, 5));
        test("FdSimpleKlugeExtOUVPPEngine", new VanillaVPPOption(2.0, 1.0, 2.0, 2, 2, 0.5, 1.0, swing),
                () -> new FdSimpleKlugeExtOUVPPEngine(powerAndGas, rateCurve, null, null, 0.0, 2, 8, 4, 6),
                basketPayoffs);
        check.assertNoDifference();
    }

    private void vanilla(final String name, final Supplier<PricingEngine> engine) {
        option(name, new VanillaOption(call, european), engine);
    }

    private void option(final String name, final Instrument option, final Supplier<PricingEngine> engine) {
        test(name, option, engine, payoffs);
    }

    private void basket(final String name, final Supplier<PricingEngine> engine) {
        test(name, new BasketOption(new MinBasketPayoff(call), european), engine, basketPayoffs);
    }

    /** The instrument fills the arguments of the engine; then payoff and exercise are replaced. */
    private void test(final String name, final Instrument instrument, final Supplier<PricingEngine> create,
            final Map<String, Payoff> kinds) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final boolean digital = name.equals("AnalyticDigitalAmericanEngine") || name.equals("AnalyticDigitalAmericanKOEngine");
        if (digital) {
            assertEquals(18, cpp.length());
        }
        for (final String key : cpp.keySet()) {
            final String[] payoffAndExercise = key.split("/");
            final DoubleSupplier price = () -> {
                final PricingEngine engine = create.get();
                setupArguments(instrument, engine.getArguments());
                final Option.ArgumentsImpl arguments = (Option.ArgumentsImpl) engine.getArguments();
                arguments.payoff = Objects.requireNonNull(kinds.get(payoffAndExercise[0]));
                arguments.exercise = Objects.requireNonNull(exercises.get(payoffAndExercise[1]));
                engine.reset();
                engine.calculate();
                return ((Instrument.ResultsImpl) engine.getResults()).value;
            };
            final Object expected = cpp.get(key);
            if (digital && (key.equals("plain/American") || key.equals("percentage/American"))) {
                // C++ leaves K_ uninitialized for these two payoffs. Java initializes the field to zero.
                assertEquals("undefined K_ in AmericanPayoffAtHit", expected);
                assertEquals(name + ", " + key, 0.0, price.getAsDouble(), 0.0);
            } else if (expected instanceof String) {
                check.error(name + ", " + key, expected, price::getAsDouble);
            } else {
                check.value(name + ", " + key, expected, limit(name), price);
            }
        }
    }

    /** C++'s own price of the copula engine moves by 4.5e-10 when the spot changes by up to 20 units in its last place. */
    private static double limit(final String engine) {
        return engine.equals("GaussianCopulaSpreadEngine") ? 4.5e-10 : 1.0e-12;
    }

    private static void setupArguments(final Instrument instrument, final PricingEngine.Arguments arguments) {
        try {
            final Method setup =
                    Instrument.class.getDeclaredMethod("setupArguments", PricingEngine.Arguments.class);
            setup.setAccessible(true);
            setup.invoke(instrument, arguments);
        } catch (final ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static Handle<DeltaVolQuote> smile(final double delta, final double volatility) {
        return new Handle<>(new DeltaVolQuote(delta, quote(volatility), 1.0, DeltaVolQuote.DeltaType.Spot));
    }
}
