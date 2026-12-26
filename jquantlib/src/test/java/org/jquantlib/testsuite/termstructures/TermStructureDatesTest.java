/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.exoticoptions.ContinuousArithmeticAsianVecerEngine;
import org.jquantlib.experimental.exoticoptions.HimalayaOption;
import org.jquantlib.experimental.exoticoptions.PagodaOption;
import org.jquantlib.experimental.exoticoptions.PartialBarrier;
import org.jquantlib.experimental.exoticoptions.PartialTimeBarrierOption;
import org.jquantlib.experimental.inflation.InterpolatedYoYOptionletVolatilityCurve;
import org.jquantlib.experimental.models.HestonSLVFDMModel;
import org.jquantlib.experimental.models.HestonSLVMCModel;
import org.jquantlib.experimental.shortrate.GeneralizedHullWhite;
import org.jquantlib.experimental.varianceoption.VarianceOption;
import org.jquantlib.experimental.volatility.AbcdAtmVolCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceSurface;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Futures;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.pricingengines.asian.ContinuousArithmeticAsianLevyEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.processes.BlackProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.ForwardSwapQuote;
import org.jquantlib.quotes.ForwardValueQuote;
import org.jquantlib.quotes.FuturesConvAdjustmentQuote;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.InterpolatedDefaultDensityCurve;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.InterpolatedSurvivalProbabilityCurve;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolCurve;
import org.jquantlib.termstructures.volatilities.equityfx.BlackVolatilitySurfaceDelta;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.GridModelLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.PiecewiseBlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.FuturesRateHelper;
import org.jquantlib.termstructures.yieldcurves.FxSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedPiecewiseForwardSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedPiecewiseZeroSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSimpleZeroCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSpreadDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.OvernightIndexFutureRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Pair;
import org.junit.Before;
import org.junit.Test;

/**
 * Curves, volatilities, their instruments, quotes, engines and models own their dates, as in C++ where a date is a value:
 * a change of a date that one of them was given or has handed out does not change it.
 */
public class TermStructureDatesTest {

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;

    private final DateCopies copies = new DateCopies();
    private final DayCounter dc = new Actual365Fixed();
    private final Calendar target = new Target();
    private final Calendar none = new NullCalendar();
    private Handle<YieldTermStructure> curve;
    private Handle<Quote> rate;

    @Before
    public void setUp() {
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.02, dc));
        rate = quote(0.02);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Date[] nodes(final Given given) {
        return new Date[] {given.day(0), given.day(365), given.day(730)};
    }

    private static Date[] later(final Given given) {
        return new Date[] {given.day(200), given.day(365), given.day(730)};
    }

    private void check(final String what, final Function<Given, Object> make) {
        copies.check(what, make);
    }

    @Test
    public void yieldCurves() {
        final double[] zeros = {0.01, 0.02, 0.03};
        final double[] discounts = {1.0, 0.98, 0.95};
        @SuppressWarnings("unchecked")
        final Handle<Quote>[] jumps = new Handle[] {quote(0.999)};
        @SuppressWarnings("unchecked")
        final Handle<Quote>[] spreads = new Handle[] {quote(0.001), quote(0.002), quote(0.003)};
        check("discount", g -> new InterpolatedDiscountCurve<>(LogLinear.class, nodes(g), discounts, dc, none, jumps,
                new Date[] {g.day(100)}));
        check("zero", g -> new InterpolatedZeroCurve<>(Linear.class, nodes(g), zeros, dc, none, jumps,
                new Date[] {g.day(100)}));
        check("forward", g -> new InterpolatedForwardCurve<>(Linear.class, nodes(g), zeros, dc, none, jumps,
                new Date[] {g.day(100)}));
        check("simple zero", g -> new InterpolatedSimpleZeroCurve<>(Linear.class, nodes(g), zeros, dc, none, jumps,
                new Date[] {g.day(100)}));
        check("spread", g -> new InterpolatedSpreadDiscountCurve<>(LogLinear.class, curve, nodes(g), discounts,
                new LogLinear()));
        check("flat", g -> new FlatForward(g.day(0), 0.02, dc));
        check("spread on zero rates", g -> new InterpolatedPiecewiseZeroSpreadedTermStructure(curve, spreads,
                nodes(g), new Linear()));
        check("spread on forward rates", g -> new InterpolatedPiecewiseForwardSpreadedTermStructure(curve, spreads,
                nodes(g), new Linear()));
        copies.assertAllOwned();
    }

    @Test
    public void bootstrappedCurve() {
        final Date start = new Given().day(0);
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> made = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, start, new RateHelper[] {
                        new DepositRateHelper(rate, new Euribor6M(curve)), new SwapRateHelper(rate, years(2), target,
                                Frequency.Annual, FOLLOWING, dc, new Euribor6M()) },
                dc);
        final String before = datesOf(made);
        start.addAssign(1000);
        made.referenceDate().addAssign(1000);
        made.maxDate().addAssign(-1000);
        made.dates()[1].addAssign(1000);
        made.nodes().get(2).first().addAssign(1000);
        assertEquals(before, datesOf(made));
    }

    private static String datesOf(final PiecewiseYieldCurve<?, ?, ?> made) {
        return made.referenceDate() + " " + made.maxDate() + " " + List.of(made.dates()) + " "
                + made.nodes().stream().map(Pair::first).toList();
    }

    @Test
    public void defaultAndInflationCurves() {
        final double[] rates = {0.01, 0.02, 0.03};
        final List<Handle<Quote>> jumps = List.of(quote(0.999));
        check("hazard rate", g -> new InterpolatedHazardRateCurve<>(Linear.class, nodes(g), rates, dc, none, jumps,
                List.of(g.day(100)), new Linear()));
        check("density", g -> new InterpolatedDefaultDensityCurve<>(Linear.class, nodes(g), rates, dc, none, jumps,
                List.of(g.day(100)), new Linear()));
        check("survival probability", g -> new InterpolatedSurvivalProbabilityCurve<>(LogLinear.class, nodes(g),
                new double[] {1.0, 0.98, 0.95}, dc, none, jumps, List.of(g.day(100)), new LogLinear()));
        check("zero inflation", g -> new InterpolatedZeroInflationCurve<>(Linear.class, g.day(60),
                nodes(g), rates, Frequency.Monthly, dc));
        check("year-on-year inflation", g -> new InterpolatedYoYInflationCurve<>(Linear.class, g.day(60), nodes(g),
                rates, Frequency.Monthly, dc));
        check("year-on-year volatility", g -> new InterpolatedYoYOptionletVolatilityCurve<>(Linear.class, 0, target,
                FOLLOWING, dc, new Period(2, TimeUnit.Months), Frequency.Monthly, false, nodes(g), rates, -0.1, 0.5));
        copies.assertAllOwned();
        final Date jump = new Date(1, Month.March, 2016);
        final DefaultProbabilityTermStructure flat = new FlatHazardRate(new Given().day(0), quote(0.01), dc);
        flat.jumpDates().add(jump);
        assertEquals("a flat curve has no jumps", List.of(), flat.jumpDates());
    }

    @Test
    public void volatilities() {
        final Array strikes = new Array(new double[] {80.0, 100.0});
        final Matrix vols = new Matrix(2, 3).fill(0.2);
        final List<Handle<Quote>> three = List.of(quote(0.2), quote(0.21), quote(0.22));
        final List<Handle<Quote>> six = List.of(quote(0.2), quote(0.21), quote(0.22), quote(0.2), quote(0.21),
                quote(0.22));
        check("variance curve", g -> new BlackVarianceCurve(g.day(0), later(g), new double[] {0.2, 0.21, 0.22}, dc));
        check("variance surface", g -> new BlackVarianceSurface(g.day(0), later(g), strikes, vols, dc));
        check("extended variance curve", g -> new ExtendedBlackVarianceCurve(g.day(0), later(g), three, dc));
        check("extended variance surface", g -> new ExtendedBlackVarianceSurface(g.day(0), none, later(g),
                new double[] {80.0, 100.0}, six, dc));
        check("smile section", g -> new FlatSmileSection(g.day(365), 0.2, dc, g.day(0)));
        check("piecewise surface", g -> new PiecewiseBlackVarianceSurface(g.day(0), later(g),
                new SmileSection[] {smile(200), smile(365), smile(730)}, dc));
        check("delta surface", g -> new BlackVolatilitySurfaceDelta(g.day(0), later(g), new double[] {-0.25},
                new double[] {0.25}, true, new Matrix(3, 3).fill(0.1), dc, target, quote(1.1), curve, curve));
        check("local volatility on dates", g -> new FixedLocalVolSurface(g.day(0), List.of(later(g)),
                new double[] {80.0, 100.0}, vols, dc));
        check("local volatility on times", g -> new FixedLocalVolSurface(g.day(0), new double[] {0.5, 1.0, 2.0},
                new double[] {80.0, 100.0}, vols, dc));
        check("grid model", g -> new GridModelLocalVolSurface(g.day(0), List.of(later(g)),
                List.of(new double[] {80.0, 100.0}, new double[] {80.0, 100.0}, new double[] {80.0, 100.0}), dc));
        check("cap volatilities", g -> new CapFloorTermVolCurve(g.day(0), target, FOLLOWING,
                List.of(years(1), years(2), years(5)), new double[] {0.2, 0.21, 0.22}, dc));
        check("at-the-money volatilities", g -> new AbcdAtmVolCurve(0, target,
                List.of(years(1), years(2), years(5), years(7)),
                List.of(quote(0.2), quote(0.21), quote(0.2), quote(0.18))));
        check("swaption volatilities", g -> new SwaptionVolatilityMatrix(g.day(0), target, FOLLOWING,
                List.of(years(1), years(2)), List.of(years(5), years(10)), new Matrix(2, 2).fill(0.2), dc, false,
                VolatilityType.ShiftedLognormal, null));
        check("optionlets", g -> new StrippedOptionlet(0, target, FOLLOWING, new Euribor6M(curve),
                List.of(g.day(200), g.day(400)), strikesOfOptionlets(), volatilitiesOfOptionlets(), dc,
                VolatilityType.ShiftedLognormal, 0.0));
        copies.assertAllOwned();
    }

    private SmileSection smile(final int days) {
        return new FlatSmileSection(new Given().day(days), 0.2, dc, new Given().day(0));
    }

    private static List<List<Double>> strikesOfOptionlets() {
        return List.of(List.of(0.01, 0.02), List.of(0.01, 0.02));
    }

    private static List<List<Handle<? extends Quote>>> volatilitiesOfOptionlets() {
        final List<List<Handle<? extends Quote>>> v = new ArrayList<>();
        for (int i = 0; i < 2; ++i) {
            v.add(List.of(quote(0.2), quote(0.21)));
        }
        return v;
    }

    @Test
    public void helpersAndQuotes() {
        final IborIndex index = new Euribor6M(curve);
        final OvernightIndex overnight = new Estr(curve);
        check("future", g -> new FuturesRateHelper(98.0, imm(g), index));
        check("future, dates", g -> new FuturesRateHelper(98.0, imm(g), g.day(180), dc, 0.0, Futures.Type.IMM));
        check("forward rate agreement", g -> new FraRateHelper(rate, 3, index,
                Pillar.Choice.CustomDate, g.day(200), true));
        check("swap", g -> new SwapRateHelper(rate, g.day(10), g.day(740), target, Frequency.Annual, FOLLOWING, dc,
                index));
        check("overnight swap", g -> new OISRateHelper(g.day(10), g.day(740), rate, overnight));
        check("currency swap", g -> new FxSwapRateHelper(quote(0.01), quote(1.1), g.day(2), g.day(100), true, curve));
        check("overnight future",
                g -> new OvernightIndexFutureRateHelper(quote(98.0), g.day(10), g.day(100), overnight));
        check("swaption", g -> new SwaptionHelper(g.day(365), g.day(1000), quote(0.2), index, years(1), dc,
                new Actual360(), curve));
        check("forward value", g -> new ForwardValueQuote(index, g.day(20)));
        check("forward swap", g -> new ForwardSwapQuote(new EuriborSwapIsdaFixA(years(5), curve), quote(0.0),
                years(2)));
        check("convexity adjustment", g -> new FuturesConvAdjustmentQuote(index, imm(g), quote(98.0), quote(0.01),
                quote(0.03)));
        copies.assertAllOwned();
    }

    /** 16 December 2015, a day on which futures expire. */
    private static Date imm(final Given given) {
        return given.day(91);
    }

    @Test
    public void enginesModelsAndOptions() {
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final GeneralizedBlackScholesProcess process = new BlackProcess(quote(100.0), curve,
                new Handle<>(new BlackConstantVol(new Given().day(0), none, 0.2, dc)));
        final Handle<LocalVolTermStructure> localVol = new Handle<>(
                new LocalConstantVol(new Given().day(0), 0.2, dc));
        final Handle<HestonModel> heston = new Handle<>(new HestonModel(
                new HestonProcess(curve, curve, quote(100.0), 0.04, 1.0, 0.04, 0.3, -0.5)));
        check("swap engine", g -> new DiscountingSwapEngine(curve, true, g.day(10), g.day(20)));
        check("Asian options, Vecer", g -> new ContinuousArithmeticAsianVecerEngine(process, quote(100.0), g.day(-10)));
        check("Asian options, Levy", g -> new ContinuousArithmeticAsianLevyEngine(process, quote(100.0), g.day(-10)));
        check("Hull-White", g -> new GeneralizedHullWhite(curve, List.of(g.day(365), g.day(730)),
                List.of(g.day(365), g.day(730)), new double[] {0.1, 0.1}, new double[] {0.01, 0.01}));
        check("stochastic local volatility, Monte Carlo", g -> new HestonSLVMCModel(localVol, heston, null,
                g.day(365), 40, 13, 517, List.of(g.day(100)), 1.0));
        check("stochastic local volatility, finite differences", g -> new HestonSLVFDMModel(localVol,
                heston, g.day(365), null, false, List.of(g.day(100)), 1.0));
        check("Himalaya", g -> new HimalayaOption(List.of(g.day(100), g.day(200)), 100.0));
        check("pagoda", g -> new PagodaOption(List.of(g.day(100), g.day(200)), 100.0, 0.5));
        check("variance", g -> new VarianceOption(payoff, 100.0, g.day(0), g.day(365)));
        check("partial barrier", g -> new PartialTimeBarrierOption(BarrierType.DownOut, PartialBarrier.Start,
                90.0, 0.0, g.day(100), payoff, new EuropeanExercise(g.day(365))));
        copies.assertAllOwned();
    }
}
