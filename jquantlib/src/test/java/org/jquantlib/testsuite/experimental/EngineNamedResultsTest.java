/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.asian.AnalyticContinuousGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.barrieroption.SuoWangDoubleBarrierEngine;
import org.jquantlib.experimental.barrieroption.VannaVolgaBarrierEngine;
import org.jquantlib.experimental.barrieroption.VannaVolgaDoubleBarrierEngine;
import org.jquantlib.experimental.forward.AnalyticHestonForwardEuropeanEngine;
import org.jquantlib.experimental.fx.DeltaVolQuote;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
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
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/** What the experimental option engines give besides the price, and whether they follow their quotes, as C++. */
public class EngineNamedResultsTest {

    /*
     * Second differences of prices with shifts of 1e-4 are in the prices of the vanna-volga method: C++ itself moves by
     * 1.3e-9 (relative) when the spot is the next number of the machine (the cases "spot" and "next spot").
     */
    private static final double DIFFERENCES = 1e-8;
    private static final Set<String> WITH_DIFFERENCES = Set.of("value", "BarrierInPrice", "BarrierOutPrice");

    private final ReferenceReader reference = ReferenceReader.load("experimental/engine_named_results");
    private final ReferenceCheck check = new ReferenceCheck();

    private final SimpleQuote spot = new SimpleQuote(100.0);

    private Date today;
    private Exercise oneYear;

    @Before
    public void setUp() {
        today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        oneYear = new EuropeanExercise(today.add(365));
    }

    @Test
    public void vannaVolgaBarrierEngineGivesTheResultsOfCpp() {
        final BarrierType[] types = {BarrierType.DownIn, BarrierType.UpIn, BarrierType.DownOut, BarrierType.UpOut};
        for (final String name : casesOf("vanna volga")) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final Fx fx = new Fx();
            final BarrierOption option = new BarrierOption(types[inputs.getInt("type")], inputs.getDouble("barrier"), 0.0,
                    new PlainVanillaPayoff(inputs.getBoolean("call") ? Option.Type.Call : Option.Type.Put, 1.32),
                    oneYear);
            option.setPricingEngine(new VannaVolgaBarrierEngine(fx.atmVol, fx.putVol, fx.callVol,
                    new Handle<Quote>(fx.spot), fx.domestic, fx.foreign, inputs.getBoolean("adapted"), 0.045));
            checkSteps(name, fx, option);
        }
        check.assertNoDifference();
    }

    @Test
    public void vannaVolgaDoubleBarrierEngineGivesTheResultsOfCpp() {
        for (final String name : casesOf("double vanna volga")) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final Fx fx = new Fx();
            final DoubleBarrierOption option = new DoubleBarrierOption(doubleBarrier(inputs), inputs.getDouble("low"),
                    1.5, 0.0, new PlainVanillaPayoff(Option.Type.Call, 1.32), oneYear);
            final VannaVolgaDoubleBarrierEngine.DoubleBarrierEngineFactory factory = inputs.getBoolean("suo wang")
                    ? SuoWangDoubleBarrierEngine::new : AnalyticDoubleBarrierEngine::new;
            option.setPricingEngine(new VannaVolgaDoubleBarrierEngine(fx.atmVol, fx.putVol, fx.callVol,
                    new Handle<Quote>(fx.spot), fx.domestic, fx.foreign, inputs.getBoolean("adapted"), 0.045, factory));
            checkSteps(name, fx, option);
        }
        check.assertNoDifference();
    }

    @Test
    public void suoWangEngineGivesTheResultsOfCpp() {
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)), flat(0.02), flat(0.05), new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(today, new NullCalendar(), 0.2, new Actual365Fixed())));
        for (final String name : casesOf("Suo Wang")) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final DoubleBarrierOption option = new DoubleBarrierOption(doubleBarrier(inputs), 75.0, 140.0, 3.0,
                    new PlainVanillaPayoff(side(inputs), 102.0), oneYear);
            option.setPricingEngine(new SuoWangDoubleBarrierEngine(process));
            checkNamed(name, (JSONObject) reference.getCase(name).expectedRaw(), option, false);
        }
        check.assertNoDifference();
    }

    @Test
    public void forwardHestonEngineGivesTheResultsOfCpp() {
        for (final String name : casesOf("forward Heston")) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final ForwardVanillaOption option = new ForwardVanillaOption(1.05, today.add(inputs.getInt("reset")),
                    new PlainVanillaPayoff(side(inputs), 0.0), oneYear);
            option.setPricingEngine(new AnalyticHestonForwardEuropeanEngine(heston()));
            checkSpot(name, option);
        }
        check.assertNoDifference();
    }

    @Test
    public void averagePriceHestonEnginesGiveTheResultsOfCpp() {
        for (final String name : casesOf("continuous average")) {
            final ContinuousAveragingAsianOption option = new ContinuousAveragingAsianOption(AverageType.Geometric,
                    new PlainVanillaPayoff(side(reference.getCase(name).inputs()), 95.0), oneYear);
            option.setPricingEngine(new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(heston()));
            checkSpot(name, option);
        }
        final List<Date> fixings = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            fixings.add(today.add(60 * i));
        }
        for (final String name : casesOf("discrete average")) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final int past = inputs.getInt("past");
            final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Geometric,
                    past == 0 ? 1.0 : 98.0 * 103.0, past, fixings, new PlainVanillaPayoff(side(inputs), 95.0), oneYear);
            option.setPricingEngine(new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(heston()));
            checkSpot(name, option);
        }
        check.assertNoDifference();
    }

    private void checkSteps(final String name, final Fx fx, final Instrument option) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final boolean differences = !name.contains("touched");
        checkNamed(name + ", first", cpp.getJSONObject("first"), option, differences);
        fx.call25.setValue(0.095);
        checkNamed(name + ", call volatility", cpp.getJSONObject("call volatility"), option, differences);
        fx.spot.setValue(1.31);
        checkNamed(name + ", spot", cpp.getJSONObject("spot"), option, differences);
    }

    private void checkSpot(final String name, final Instrument option) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        checkNamed(name + ", first", cpp.getJSONObject("first"), option, false);
        spot.setValue(104.0);
        checkNamed(name + ", spot", cpp.getJSONObject("spot"), option, false);
        spot.setValue(100.0);
    }

    private void checkNamed(final String name, final JSONObject cpp, final Instrument option,
            final boolean differences) {
        final double value = option.NPV();
        final Map<String, Object> results = option.additionalResults();
        check.same(name + ", number of results", cpp.length() - 1, results::size);
        for (final Iterator<String> keys = cpp.keys(); keys.hasNext();) {
            final String key = keys.next();
            final String what = name + ", " + key;
            final double relative = differences && WITH_DIFFERENCES.contains(key) ? DIFFERENCES : 1e-12;
            final Object result = "value".equals(key) ? Double.valueOf(value) : results.get(key);
            if (result instanceof Date date) {
                check.date(what, cpp.get(key), () -> date);
            } else if (cpp.get(key) instanceof JSONArray values) {
                check.values(what, values, relative, () -> (double[]) result);
            } else {
                check.value(what, cpp.get(key), relative, () -> ((Number) result).doubleValue());
            }
        }
    }

    private List<String> casesOf(final String engine) {
        final List<String> result = new ArrayList<>();
        for (final String name : reference.caseNames()) {
            if (name.startsWith(engine + ", ")) {
                result.add(name);
            }
        }
        return result;
    }

    private static DoubleBarrierType doubleBarrier(final JSONObject inputs) {
        return inputs.getInt("type") == 0 ? DoubleBarrierType.KnockIn : DoubleBarrierType.KnockOut;
    }

    private static Option.Type side(final JSONObject inputs) {
        return inputs.getInt("side") == 1 ? Option.Type.Call : Option.Type.Put;
    }

    private HestonProcess heston() {
        return new HestonProcess(flat(0.05), flat(0.02), new Handle<Quote>(spot), 0.09, 1.15, 0.0348, 0.39, -0.64);
    }

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<>(new FlatForward(today, rate, new Actual365Fixed()));
    }

    private final class Fx {
        private final SimpleQuote spot = new SimpleQuote(1.3);
        private final SimpleQuote call25 = new SimpleQuote(0.085);
        private final Handle<DeltaVolQuote> atmVol = new Handle<>(new DeltaVolQuote(
                new Handle<Quote>(new SimpleQuote(0.089)), DeltaVolQuote.DeltaType.Fwd, 1.0,
                DeltaVolQuote.AtmType.AtmDeltaNeutral));
        private final Handle<DeltaVolQuote> putVol = new Handle<>(new DeltaVolQuote(-0.25,
                new Handle<Quote>(new SimpleQuote(0.10)), 1.0, DeltaVolQuote.DeltaType.Fwd));
        private final Handle<DeltaVolQuote> callVol = new Handle<>(new DeltaVolQuote(0.25, new Handle<Quote>(call25), 1.0,
                DeltaVolQuote.DeltaType.Fwd));
        private final Handle<YieldTermStructure> domestic = flat(0.02);
        private final Handle<YieldTermStructure> foreign = flat(0.035);
    }
}
