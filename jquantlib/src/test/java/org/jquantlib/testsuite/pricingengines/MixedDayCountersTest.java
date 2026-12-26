/*
 Copyright (C) 2026 Jose Moya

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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.EquityCashFlow;
import org.jquantlib.cashflow.EquityQuantoCashFlowPricer;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Business252;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.*;
import org.jquantlib.experimental.exoticoptions.*;
import org.jquantlib.experimental.variancegamma.FFTVanillaEngine;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.instruments.*;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMultiStrikeMesher;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.*;
import org.jquantlib.pricingengines.barrier.*;
import org.jquantlib.pricingengines.basket.*;
import org.jquantlib.pricingengines.cliquet.*;
import org.jquantlib.pricingengines.exchange.*;
import org.jquantlib.pricingengines.forward.*;
import org.jquantlib.pricingengines.lookback.*;
import org.jquantlib.pricingengines.quanto.QuantoVanillaEngine;
import org.jquantlib.pricingengines.vanilla.*;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Every engine that prices with a Black-Scholes process, on the market of the C++ probe
 * {@code pricingengines/v143_mixed_daycounters}: rates, dividend yields and volatilities are not flat and have
 * different day counters. C++ asks each curve by date; an engine that measures the time once and uses it for all
 * curves gives another price. The same options are priced where the rates or the volatilities end before the expiry;
 * there C++ refuses nearly everywhere, and an engine that extrapolates on its own gives a price. With a smile an
 * engine that takes the volatility at another strike gives another price; the narrow smile ends before the strikes.
 */
public class MixedDayCountersTest {

    private static final double TIGHT = 1.0e-12;

    /**
     * Gamma and theta of the finite-difference engines are differences of almost equal values divided by a small number.
     * In C++ they move by up to 2.2e-11 when the inputs of this market change in their last bits.
     */
    private static final double FD_DIFFERENCE = 1.0e-10;

    private static final Date TODAY = new Date(17, Month.May, 2023);

    private final ReferenceReader reference = ReferenceReader.load("pricingengines/v143_mixed_daycounters");
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final List<String> failures = new ArrayList<>();
    private final Set<String> priced = new TreeSet<>();

    /** Prefix of the cases of the current market. */
    private String market = "";

    private Handle<YieldTermStructure> r;
    private Handle<YieldTermStructure> q2;
    private Handle<BlackVolTermStructure> vol2;
    private GeneralizedBlackScholesProcess p1;
    private GeneralizedBlackScholesProcess p2;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    /** The options expire in 10 months; the short curves end after 8. */
    private void setMarket(final String name) {
        market = name;
        final Date[] rateDates = name.equals("short_rates/") ? new Date[] { TODAY, in(2), in(5), in(8) }
                : new Date[] { TODAY, in(6), in(12), in(36) };
        final Date[] volDates = name.equals("short_vols/") ? new Date[] { in(2), in(5), in(8) }
                : new Date[] { in(3), in(9), in(24) };
        r = zero(rateDates, new Actual360(), 0.02, 0.035, 0.045, 0.04);
        final Handle<YieldTermStructure> q1 = zero(rateDates, new Actual365Fixed(), 0.01, 0.015, 0.025, 0.03);
        q2 = zero(rateDates, new Thirty360(Thirty360.Convention.European), 0.03, 0.02, 0.015, 0.01);
        final double c = name.equals("tiny_vols/") ? 1.0e-6 : name.equals("zero_vols/") ? 0.0 : 1.0;
        final Handle<BlackVolTermStructure> vol1 = vol(volDates, new Business252(new Target()),
                0.22 * c, 0.27 * c, 0.30 * c);
        vol2 = vol(volDates, new Actual360(), 0.30 * c, 0.28 * c, 0.33 * c);
        p1 = new GeneralizedBlackScholesProcess(quote(100.0), q1, r, vol1);
        p2 = new GeneralizedBlackScholesProcess(quote(95.0), q2, r, vol2);
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Date in(final int months) {
        return TODAY.add(new Period(months, TimeUnit.Months));
    }

    private static Handle<Quote> quote(final double x) {
        return new Handle<Quote>(new SimpleQuote(x));
    }

    private static Handle<YieldTermStructure> zero(final Date[] dates, final DayCounter dc, final double... rates) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, dc));
    }

    private Handle<BlackVolTermStructure> vol(final Date[] dates, final DayCounter dc, final double... vols) {
        if (!market.endsWith("smile/")) {
            return new Handle<BlackVolTermStructure>(new BlackVarianceCurve(TODAY, dates, vols, dc));
        }
        final boolean narrow = market.startsWith("narrow");
        final double[] strikes = narrow ? new double[] { 99.0, 100.0, 101.0 }
                : new double[] { 0.5, 40.0, 80.0, 100.0, 120.0, 250.0, 2000.0 };
        final double[] factors = narrow ? new double[] { 1.01, 1.0, 0.99 }
                : new double[] { 2.0, 1.5, 1.15, 1.0, 0.92, 1.1, 1.3 };
        final Matrix surface = new Matrix(strikes.length, dates.length);
        for (int i = 0; i < strikes.length; i++) {
            for (int j = 0; j < dates.length; j++) {
                surface.set(i, j, factors[i] * vols[j]);
            }
        }
        return new Handle<BlackVolTermStructure>(
                new BlackVarianceSurface(TODAY, dates, new Array(strikes), surface, dc));
    }

    /** Compares the price and the greeks that C++ gives; a refusal must be a refusal here too. */
    private void price(final String id, final Instrument instrument, final Supplier<PricingEngine> engine) {
        final Map<String, DoubleSupplier> values = new TreeMap<>();
        values.put("npv", instrument::NPV);
        if (instrument instanceof OneAssetOption) {
            final OneAssetOption option = (OneAssetOption) instrument;
            values.put("delta", option::delta);
            values.put("gamma", option::gamma);
            values.put("theta", option::theta);
            values.put("vega", option::vega);
            values.put("rho", option::rho);
            values.put("dividendRho", option::dividendRho);
        }
        compare(id, () -> instrument.setPricingEngine(engine.get()), values);
    }

    private void value(final String id, final DoubleSupplier value) {
        compare(id, () -> { }, Map.of("npv", value));
    }

    private void compare(final String id, final Runnable prepare, final Map<String, DoubleSupplier> values) {
        final String name = market + id;
        assertTrue(name + " twice", priced.add(name));
        final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
        final double npv;
        try {
            prepare.run();
            npv = values.get("npv").getAsDouble();
        } catch (final RuntimeException e) {
            // C++ gives NaN, which means "no value" in an Instrument of this port
            final boolean notANumber = expected.isNull("npv") && "NPV not provided".equals(e.getMessage());
            if (!expected.has("refused") && !notANumber) {
                failures.add(name + ": " + e);
            }
            return;
        }
        if (expected.has("refused")) {
            failures.add(name + ": C++ refuses (" + expected.getString("refused") + "), here " + npv);
            return;
        }
        for (final Map.Entry<String, DoubleSupplier> v : values.entrySet()) {
            if (expected.has(v.getKey())) {
                // null where C++ gives NaN or an infinity
                final double e = expected.isNull(v.getKey()) ? Double.NaN : expected.getDouble(v.getKey());
                final boolean isDifference = v.getKey().equals("gamma") || v.getKey().equals("theta");
                final double tolerance = id.startsWith("fd_") && isDifference ? FD_DIFFERENCE : TIGHT;
                try {
                    final double c = v.getValue().getAsDouble();
                    final double difference = Math.abs(c - e);
                    if (Double.isNaN(e) ? Double.isFinite(c)
                            : !(difference <= Math.max(1.0e-14, tolerance * Math.abs(e)))) {
                        failures.add(String.format("%s %s: expected %.17g but was %.17g, relative %.1e", name,
                                v.getKey(), e, c, difference / Math.abs(e)));
                    }
                } catch (final RuntimeException x) {
                    failures.add(name + " " + v.getKey() + ": " + x);
                }
            }
        }
    }

    private static final FdmSchemeDesc DOUGLAS = FdmSchemeDesc.Douglas();

    @Test
    public void testEngines() {
        for (final String name : List.of("", "smile/", "narrow_smile/", "short_rates/", "short_vols/", "tiny_vols/",
                "zero_vols/")) {
            setMarket(name);
            priceAll();
        }
        assertEquals("all cases of the probe", new TreeSet<>(reference.caseNames()), priced);
        assertEquals(String.join("\n", failures), 0, failures.size());
    }

    private void priceAll() {
        final Date maturity = in(10);
        final Date reset = in(4);
        final double rho = 0.4;
        final Handle<Quote> rhoQuote = quote(rho);
        final EuropeanExercise eu = new EuropeanExercise(maturity);
        final EuropeanExercise eu2 = new EuropeanExercise(in(14));
        final EuropeanExercise atReset = new EuropeanExercise(reset);
        final Exercise am = new AmericanExercise(TODAY, maturity);
        final Exercise amAtExpiry = new AmericanExercise(TODAY, maturity, true);
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 105.0);
        final PlainVanillaPayoff put = new PlainVanillaPayoff(Option.Type.Put, 98.0);
        final CashOrNothingPayoff cash = new CashOrNothingPayoff(Option.Type.Call, 115.0, 10.0);
        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(1.5, in(2)));
        dividends.add(new FixedDividend(2.0, in(7)));

        // vanilla
        for (final PlainVanillaPayoff payoff : new PlainVanillaPayoff[] { call, put }) {
            final String s = payoff == call ? "_call" : "_put";
            price("european" + s, new VanillaOption(payoff, eu), () -> new AnalyticEuropeanEngine(p1));
            price("dividend_european" + s, new VanillaOption(payoff, eu),
                    () -> new AnalyticDividendEuropeanEngine(p1, dividends));
            price("cash_dividend_european" + s, new VanillaOption(payoff, eu),
                    () -> new CashDividendEuropeanEngine(p1, dividends));
            price("integral" + s, new VanillaOption(payoff, eu), () -> new IntegralEngine(p1));
            price("binomial" + s, new VanillaOption(payoff, am),
                    () -> new BinomialVanillaEngine<CoxRossRubinstein>(CoxRossRubinstein.class, p1, 101));
            price("fd_european" + s, new VanillaOption(payoff, eu),
                    () -> new FdBlackScholesVanillaEngine(p1, 50, 100, 0, DOUGLAS));
            price("fd_dividend" + s, new VanillaOption(payoff, am),
                    () -> new FdBlackScholesVanillaEngine(p1, dividends, 50, 100, 0, DOUGLAS));
            price("fd_american" + s, new VanillaOption(payoff, am),
                    () -> new FdBlackScholesVanillaEngine(p1, 50, 100, 0, DOUGLAS));
            price("fd_shout" + s, new VanillaOption(payoff, am),
                    () -> new FdBlackScholesShoutEngine(p1, 50, 100, 0, DOUGLAS));
            price("barone_adesi_whaley" + s, new VanillaOption(payoff, am),
                    () -> new BaroneAdesiWhaleyApproximationEngine(p1));
            price("bjerksund_stensland" + s, new VanillaOption(payoff, am),
                    () -> new BjerksundStenslandApproximationEngine(p1));
            price("ju_quadratic" + s, new VanillaOption(payoff, am), () -> new JuQuadraticApproximationEngine(p1));
            price("qd_plus" + s, new VanillaOption(payoff, am), () -> new QdPlusAmericanEngine(p1));
            price("qd_fp" + s, new VanillaOption(payoff, am), () -> new QdFpAmericanEngine(p1));
            price("fft" + s, new VanillaOption(payoff, eu), () -> new FFTVanillaEngine(p1));
        }
        price("digital_american_at_hit", new VanillaOption(cash, am), () -> new AnalyticDigitalAmericanEngine(p1));
        price("digital_american_at_expiry", new VanillaOption(cash, amAtExpiry),
                () -> new AnalyticDigitalAmericanEngine(p1));
        price("digital_american_ko", new VanillaOption(cash, amAtExpiry),
                () -> new AnalyticDigitalAmericanKOEngine(p1));

        // barrier
        for (final BarrierType t : new BarrierType[] { BarrierType.DownIn, BarrierType.UpIn, BarrierType.DownOut,
            BarrierType.UpOut }) {
            final boolean down = t == BarrierType.DownIn || t == BarrierType.DownOut;
            final double b = down ? 80.0 : 125.0;
            final String n = (down ? "down_" : "up_") + (t == BarrierType.DownIn || t == BarrierType.UpIn ? "in" : "out");
            price("barrier_" + n + "_call", new BarrierOption(t, b, 3.0, call, eu),
                    () -> new AnalyticBarrierEngine(p1));
            price("barrier_" + n + "_put", new BarrierOption(t, b, 3.0, put, eu),
                    () -> new AnalyticBarrierEngine(p1));
            price("fd_barrier_" + n, new BarrierOption(t, b, 3.0, put, eu),
                    () -> new FdBlackScholesBarrierEngine(p1, 50, 100, 0, DOUGLAS));
            price("binomial_barrier_" + n, new BarrierOption(t, b, 3.0, put, eu),
                    () -> new BinomialBarrierEngine(CoxRossRubinstein.class, DiscretizedBarrierOption.class, p1, 100));
            price("binary_barrier_" + n, new BarrierOption(t, b, 0.0, cash, amAtExpiry),
                    () -> new AnalyticBinaryBarrierEngine(p1));
        }
        price("fd_rebate", new BarrierOption(BarrierType.DownOut, 80.0, 3.0, put, eu),
                () -> new FdBlackScholesRebateEngine(p1, 50, 100, 0, DOUGLAS, false, -Constants.NULL_REAL));
        price("soft_barrier_out", new SoftBarrierOption(BarrierType.DownOut, 75.0, 85.0, call, eu),
                () -> new AnalyticSoftBarrierEngine(p1));
        price("soft_barrier_in", new SoftBarrierOption(BarrierType.DownIn, 75.0, 85.0, call, eu),
                () -> new AnalyticSoftBarrierEngine(p1));
        price("partial_time_barrier_start", partial(PartialBarrier.Start, reset, call, eu),
                () -> new AnalyticPartialTimeBarrierOptionEngine(p1));
        price("partial_time_barrier_end_b1", partial(PartialBarrier.EndB1, reset, call, eu),
                () -> new AnalyticPartialTimeBarrierOptionEngine(p1));
        price("partial_time_barrier_end_b2", partial(PartialBarrier.EndB2, reset, call, eu),
                () -> new AnalyticPartialTimeBarrierOptionEngine(p1));
        price("two_asset_barrier", new TwoAssetBarrierOption(BarrierType.DownOut, 80.0, call, eu),
                () -> new AnalyticTwoAssetBarrierEngine(p1, p2, rhoQuote));
        final CashOrNothingPayoff touch = new CashOrNothingPayoff(Option.Type.Call, 0.0, 10.0);
        price("double_barrier", new DoubleBarrierOption(DoubleBarrierType.KnockOut, 75.0, 140.0, 0.0, call, eu),
                () -> new AnalyticDoubleBarrierEngine(p1));
        price("suo_wang_double_barrier",
                new DoubleBarrierOption(DoubleBarrierType.KnockOut, 75.0, 140.0, 0.0, call, eu),
                () -> new SuoWangDoubleBarrierEngine(p1));
        price("binomial_double_barrier",
                new DoubleBarrierOption(DoubleBarrierType.KnockOut, 75.0, 140.0, 0.0, call, eu),
                () -> new BinomialDoubleBarrierEngine(CoxRossRubinstein.class, p1, 100));
        price("double_barrier_binary_out",
                new DoubleBarrierOption(DoubleBarrierType.KnockOut, 75.0, 140.0, 0.0, touch, eu),
                () -> new AnalyticDoubleBarrierBinaryEngine(p1));
        price("double_barrier_binary_kiko",
                new DoubleBarrierOption(DoubleBarrierType.KIKO, 75.0, 140.0, 0.0, touch, am),
                () -> new AnalyticDoubleBarrierBinaryEngine(p1));
        price("perturbative_barrier", new BarrierOption(BarrierType.UpOut, 125.0, 0.0, put, eu),
                () -> new PerturbativeBarrierOptionEngine(p1, 1, false));

        // asian
        final List<Date> fixings = new ArrayList<>();
        for (int i = 1; i <= 10; ++i) {
            fixings.add(in(i));
        }
        price("continuous_geometric_asian", new ContinuousAveragingAsianOption(AverageType.Geometric, call, eu),
                () -> new AnalyticContinuousGeometricAveragePriceAsianEngine(p1));
        price("discrete_geometric_asian", discrete(AverageType.Geometric, fixings, call, eu),
                () -> new AnalyticDiscreteGeometricAveragePriceAsianEngine(p1));
        price("discrete_geometric_strike_asian", discrete(AverageType.Geometric, fixings, call, eu),
                () -> new AnalyticDiscreteGeometricAverageStrikeAsianEngine(p1));
        price("choi_asian", discrete(AverageType.Arithmetic, List.of(in(3), in(6), in(10)), call, eu),
                () -> new ChoiAsianEngine(p1));
        price("turnbull_wakeman_asian", discrete(AverageType.Arithmetic, fixings, call, eu),
                () -> new TurnbullWakemanAsianEngine(p1));
        price("fd_asian", discrete(AverageType.Arithmetic, fixings, call, eu),
                () -> new FdBlackScholesAsianEngine(p1, 40, 50, 20));
        final Handle<Quote> average = quote(101.0);
        price("levy_asian", new ContinuousAveragingAsianOption(AverageType.Arithmetic, TODAY.sub(30), call, eu),
                () -> new ContinuousArithmeticAsianLevyEngine(p1, average));
        price("vecer_asian", new ContinuousAveragingAsianOption(AverageType.Arithmetic, call, eu),
                () -> new ContinuousArithmeticAsianVecerEngine(p1, average, TODAY, 50, 50, -1.0, 1.0));

        // cliquet, forward, quanto
        final PercentageStrikePayoff percent = new PercentageStrikePayoff(Option.Type.Call, 1.02);
        final List<Date> resets = List.of(in(3), in(6));
        price("cliquet", new CliquetOption(percent, eu, resets), () -> new AnalyticCliquetEngine(p1));
        price("performance", new CliquetOption(percent, eu, resets), () -> new AnalyticPerformanceEngine(p1));
        price("forward", new ForwardVanillaOption(1.05, reset, call, eu), () -> new ForwardVanillaEngine(p1));
        price("forward_performance", new ForwardVanillaOption(1.05, reset, call, eu),
                () -> new ForwardPerformanceVanillaEngine(p1));
        price("quanto", new QuantoVanillaOption(call, eu), () -> new QuantoVanillaEngine(p1, q2, vol2, rhoQuote));

        // exotic
        price("margrabe_european", new MargrabeOption(1, 1, eu),
                () -> new AnalyticEuropeanMargrabeEngine(p1, p2, rho));
        price("margrabe_american", new MargrabeOption(1, 1, am),
                () -> new AnalyticAmericanMargrabeEngine(p1, p2, rho));
        price("simple_chooser", new SimpleChooserOption(reset, 102.0, eu), () -> new AnalyticSimpleChooserEngine(p1));
        price("complex_chooser", new ComplexChooserOption(reset, 105.0, 98.0, eu, eu2),
                () -> new AnalyticComplexChooserEngine(p1));
        price("compound", new CompoundOption(new PlainVanillaPayoff(Option.Type.Call, 5.0), atReset, call, eu),
                () -> new AnalyticCompoundOptionEngine(p1));
        price("holder_extensible",
                new HolderExtensibleOption(Option.Type.Call, 1.0, maturity, 105.0, call, atReset),
                () -> new AnalyticHolderExtensibleOptionEngine(p1));
        price("writer_extensible",
                new WriterExtensibleOption(new PlainVanillaPayoff(Option.Type.Call, 98.0), atReset, call, eu),
                () -> new AnalyticWriterExtensibleOptionEngine(p1));
        price("two_asset_correlation", new TwoAssetCorrelationOption(Option.Type.Call, 100.0, 96.0, eu),
                () -> new AnalyticTwoAssetCorrelationEngine(p1, p2, rhoQuote));

        // lookback
        final FloatingTypePayoff floating = new FloatingTypePayoff(Option.Type.Call);
        price("fixed_lookback", new ContinuousFixedLookbackOption(104.0, call, eu),
                () -> new AnalyticContinuousFixedLookbackEngine(p1));
        price("floating_lookback", new ContinuousFloatingLookbackOption(96.0, floating, eu),
                () -> new AnalyticContinuousFloatingLookbackEngine(p1));
        price("partial_fixed_lookback", new ContinuousPartialFixedLookbackOption(reset, call, eu),
                () -> new AnalyticContinuousPartialFixedLookbackEngine(p1));
        price("partial_floating_lookback",
                new ContinuousPartialFloatingLookbackOption(96.0, 1.1, reset, floating, eu),
                () -> new AnalyticContinuousPartialFloatingLookbackEngine(p1));

        // basket
        final BasketPayoff spread = new SpreadBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, 4.0));
        final List<GeneralizedBlackScholesProcess> both = List.of(p1, p2);
        final Matrix correlation = new Matrix(new double[][] { { 1.0, rho }, { rho, 1.0 } });
        price("kirk", new BasketOption(spread, eu), () -> new KirkEngine(p1, p2, rho));
        price("bjerksund_stensland_spread", new BasketOption(spread, eu),
                () -> new BjerksundStenslandSpreadEngine(p1, p2, rho));
        price("operator_splitting_first", new BasketOption(spread, eu),
                () -> new OperatorSplittingSpreadEngine(p1, p2, rho, OperatorSplittingSpreadEngine.Order.First));
        price("operator_splitting_second", new BasketOption(spread, eu),
                () -> new OperatorSplittingSpreadEngine(p1, p2, rho, OperatorSplittingSpreadEngine.Order.Second));
        price("pearson", new BasketOption(spread, eu), () -> new PearsonSpreadEngine(p1, p2, rho));
        price("stulz_min", new BasketOption(new MinBasketPayoff(put), eu), () -> new StulzEngine(p1, p2, rho));
        price("fd_2d", new BasketOption(new MinBasketPayoff(put), am),
                () -> new Fd2dBlackScholesVanillaEngine(p1, p2, rho, 30, 30, 20));
        final BasketPayoff mean = new AverageBasketPayoff(call, new double[] { 0.6, 0.4 });
        price("single_factor_basket", new BasketOption(mean, eu), () -> new SingleFactorBsmBasketEngine(both));
        price("choi_basket", new BasketOption(mean, eu), () -> new ChoiBasketEngine(both, correlation, 10.0));
        price("choi_zero_weight", new BasketOption(new AverageBasketPayoff(call, new double[] { 1.0, 0.0 }), eu),
                () -> new ChoiBasketEngine(both, correlation, 10.0));
        price("deng_li_zhou_basket",
                new BasketOption(new AverageBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, 4.0),
                        new double[] { 1.0, -1.0 }), eu),
                () -> new DengLiZhouBasketEngine(both, correlation));

        final CoxIngersollRossProcess cir = new CoxIngersollRossProcess(1.2188, 0.02438, 0.0183, 0.0183);
        final FdmQuantoHelper quanto = new FdmQuantoHelper(r.currentLink(), q2.currentLink(), vol2.currentLink(), 0.3,
                95.0);
        price("fd_cir", new VanillaOption(call, eu),
                () -> new FdCIRVanillaEngine(cir, p1, 20, 40, 20, 0, 0.00789, FdmSchemeDesc.ModifiedHundsdorfer()));
        price("fd_cev", new VanillaOption(call, eu),
                () -> new FdCEVVanillaEngine(100.0, 0.3, 0.9, r, 20, 60, 0, 1.0, 1.0e-4));
        price("fd_sabr", new VanillaOption(call, eu),
                () -> new FdSabrVanillaEngine(100.0, 0.3, 0.9, 0.4, -0.3, r, 20, 60, 20));
        price("fd_quanto", new VanillaOption(call, eu),
                () -> new FdBlackScholesVanillaEngine(p1, quanto, 50, 100, 0, DOUGLAS));
        if (!market.endsWith("smile/")) {
            price("fd_local_vol", new VanillaOption(call, eu),
                    () -> new FdBlackScholesVanillaEngine(p1, 50, 100, 0, DOUGLAS, true, 0.25));
        }
        value("multi_strike_mesher", () -> new FdmBlackScholesMultiStrikeMesher(21, p1, p1.time(maturity),
                new double[] { 90.0, 110.0 }).location(0));

        final EquityIndex index = new EquityIndex("eq", new Target(), new Europe.EURCurrency(), r,
                p1.dividendYield(), quote(100.0));
        for (final boolean growthOnly : new boolean[] { true, false }) {
            value(growthOnly ? "equity_quanto_growth" : "equity_quanto_total", () -> {
                final EquityCashFlow c = new EquityCashFlow(1000.0, index, in(2), in(9), maturity, growthOnly);
                c.setPricer(new EquityQuantoCashFlowPricer(q2, p1.blackVolatility(), vol2, quote(0.4)));
                return c.amount();
            });
        }

        // variance swap
        final double[] calls = new double[9];
        final double[] puts = new double[9];
        for (int i = 0; i < 9; ++i) {
            calls[i] = 100.0 + 5.0 * i;
            puts[i] = 100.0 - 5.0 * i;
        }
        price("variance_swap", new VarianceSwap(Position.Long, 0.04, 50000.0, TODAY, maturity),
                () -> new ReplicatingVarianceSwapEngine(p1, 5.0, calls, puts));
    }

    private static PartialTimeBarrierOption partial(final PartialBarrier range, final Date cover,
            final StrikedTypePayoff payoff, final Exercise exercise) {
        return new PartialTimeBarrierOption(BarrierType.DownOut, range, 85.0, 0.0, cover, payoff, exercise);
    }

    private static DiscreteAveragingAsianOption discrete(final AverageType type, final List<Date> fixings,
            final StrikedTypePayoff payoff, final Exercise exercise) {
        return new DiscreteAveragingAsianOption(type, type == AverageType.Geometric ? 1.0 : 0.0, 0, fixings, payoff,
                exercise);
    }
}
