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

package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.YoYInflationLeg;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.CPICapFloor;
import org.jquantlib.instruments.Cap;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Collar;
import org.jquantlib.instruments.ConstNotionalCrossCurrencySwap;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.DoubleStickyRatchetPayoff;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Floor;
import org.jquantlib.instruments.Forward;
import org.jquantlib.instruments.ForwardTypePayoff;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Stock;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.YearOnYearInflationSwap;
import org.jquantlib.instruments.YoYInflationCap;
import org.jquantlib.instruments.bonds.BTP;
import org.jquantlib.instruments.bonds.ConvertibleBondOption;
import org.jquantlib.instruments.bonds.ConvertibleZeroCouponBond;
import org.jquantlib.instruments.bonds.RendistatoBasket;
import org.jquantlib.instruments.bonds.SoftCallability;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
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
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * What instruments refuse and how their types print, and the year-on-year inflation swap with an engine of its own,
 * against C++. The reference comes from {@code migration-harness/cpp/probes/instruments/instrument_messages_probe.cpp}.
 */
public class InstrumentMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/instrument_messages");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final List<Double> NONE = List.of();
    private static final List<Double> ONE = List.of(0.03);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;
    private Handle<YieldTermStructure> curve;
    private IborIndex index;
    private Leg leg;
    private ZeroInflationIndex rpi;
    private YoYInflationIndex yoy;
    private Schedule annual;
    private Leg yoyLeg;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, new Actual365Fixed()));
        index = new Euribor6M(curve);
        leg = new IborLeg(schedule(new Date(20, Month.October, 2015), 6, TimeUnit.Months, new Target(),
                BusinessDayConvention.Following), index).withNotionals(100.0).Leg();
        rpi = new UKRPI();
        for (int i = 0; i < 40; ++i) {
            rpi.addFixing(new Date(1, Month.January, 2013).add(new Period(i, TimeUnit.Months)),
                    100.0 + 0.2 * i + 0.01 * i * i);
        }
        yoy = new YoYInflationIndex(rpi);
        annual = schedule(new Date(20, Month.January, 2014), 1, TimeUnit.Years, new UnitedKingdom(),
                BusinessDayConvention.Unadjusted);
        yoyLeg = new YoYInflationLeg(annual, new UnitedKingdom(), yoy, new Period(3, TimeUnit.Months),
                CPI.InterpolationType.Flat).withNotionals(1000.0).withPaymentDayCounter(new Actual365Fixed()).leg();
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistory(rpi.name());
        new Settings().setEvaluationDate(savedDate);
    }

    private static Schedule schedule(final Date start, final int n, final TimeUnit unit, final Calendar calendar,
            final BusinessDayConvention convention) {
        return new Schedule(start, new Date(start.dayOfMonth(), start.month(), 2017), new Period(n, unit), calendar,
                convention, convention, DateGeneration.Rule.Forward, false);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    @Test
    public void types() {
        final JSONObject cpp = expected("types");
        check.same("cap floor", cpp.get("cap floor").toString(), () -> printed((Object[]) CapFloor.Type.values()));
        check.same("yoy cap floor", cpp.get("yoy cap floor").toString(),
                () -> printed((Object[]) InflationCapFloor.Type.values()));
        check.same("settlement", cpp.get("settlement").toString(),
                () -> printed((Object[]) Settlement.Type.values()));
        check.same("method", cpp.get("method").toString(), () -> printed((Object[]) Settlement.Method.values()));
        check.same("forward payoff", cpp.get("forward payoff"),
                () -> new ForwardTypePayoff(Position.Long, 95.125).description());
        check.assertNoDifference();
    }

    private static String printed(final Object... types) {
        return new JSONArray(Arrays.stream(types).map(String::valueOf).toList()).toString();
    }

    @Test
    public void capFloorMessages() {
        final JSONObject cpp = expected("cap floor");
        for (final String what : cpp.keySet()) {
            check.error(what, cpp.get(what), switch (what) {
            case "cap, no rates" -> () -> new CapFloor(CapFloor.Type.Cap, leg, NONE, ONE);
            case "floor, no rates" -> () -> new CapFloor(CapFloor.Type.Floor, leg, ONE, NONE);
            case "collar, no cap rates" -> () -> new Collar(leg, NONE, ONE);
            case "collar, no floor rates" -> () -> new Collar(leg, ONE, NONE);
            case "no strikes" -> () -> new CapFloor(CapFloor.Type.Cap, leg, NONE);
            case "collar, one list" -> () -> new CapFloor(CapFloor.Type.Collar, leg, ONE);
            case "optionlet" -> () -> new Cap(leg, ONE).optionlet(4);
            case "no engine" -> () -> new Floor(leg, ONE).NPV();
            case "atm without engine" ->
                () -> new MakeCapFloor(CapFloor.Type.Cap, new Period(2, TimeUnit.Years), index).value();
            default -> {
                final CapFloor.ArgumentsImpl a = new CapFloor.ArgumentsImpl();
                a.type = CapFloor.Type.Collar;
                a.startDates = new Date[3];
                a.fixingDates = new Date[3];
                a.endDates = new Date[what.endsWith("end dates") ? 2 : 3];
                a.accrualTimes = new double[what.endsWith("accrual times") ? 2 : 3];
                a.capRates = new double[what.endsWith("cap rates") ? 1 : 3];
                a.floorRates = new double[what.endsWith("floor rates") ? 0 : 3];
                a.gearings = new double[what.endsWith("gearings") ? 2 : 3];
                a.spreads = new double[what.endsWith("spreads") ? 4 : 3];
                a.nominals = new double[what.endsWith("nominals") ? 2 : 3];
                a.forwards = new double[what.endsWith("forwards") ? 2 : 3];
                yield a::validate;
            }
            });
        }
        check.assertNoDifference();
    }

    @Test
    public void capFloorValues() {
        final JSONObject cpp = expected("cap floor values");
        final PricingEngine black = new BlackCapFloorEngine(curve, 0.2);
        final List<Double> capRates = List.of(0.021, 0.023);
        final List<Double> floorRates = List.of(0.018, 0.019);
        final List<CapFloor> instruments = List.of(new Cap(leg, capRates), new Floor(leg, floorRates),
                new Collar(leg, capRates, floorRates),
                new MakeCapFloor(CapFloor.Type.Cap, new Period(2, TimeUnit.Years), index).withPricingEngine(black)
                        .value(),
                new MakeCapFloor(CapFloor.Type.Floor, new Period(2, TimeUnit.Years), index, Constants.NULL_REAL,
                        new Period(3, TimeUnit.Months)).withPricingEngine(new BachelierCapFloorEngine(curve, 0.01))
                        .value());
        for (int k = 0; k < instruments.size(); ++k) {
            final CapFloor instrument = instruments.get(k);
            final JSONObject values = cpp.getJSONArray("instruments").getJSONObject(k);
            if (k < 4) {
                instrument.setPricingEngine(black);
            }
            final String what = "instrument " + k;
            check.same(what + " type", values.get("type"), () -> instrument.type().toString());
            check.value(what + " NPV", values.get("NPV"), instrument::NPV);
            check.values(what + " cap rates", values.get("cap rates"), () -> array(instrument.capRates()));
            check.values(what + " floor rates", values.get("floor rates"), () -> array(instrument.floorRates()));
            check.value(what + " atm rate", values.get("atm rate"), () -> instrument.atmRate(curve.currentLink()));
            if (instrument.type() == CapFloor.Type.Collar) {
                check.value(what + " optionlet", values.get("optionlet"),
                        () -> instrument.optionlet(1).capRates().get(0));
            }
        }
        final CapFloor floor = instruments.get(1);
        final double target = floor.NPV() * 1.2;
        // the solvers stop at an accuracy of 1e-10
        check.value("implied", cpp.get("implied"), 1.0e-9,
                () -> floor.impliedVolatility(target, curve, 0.2, 1.0e-10, 100, 1.0e-7, 4.0));
        check.value("implied normal", cpp.get("implied normal"), 1.0e-9,
                () -> floor.impliedVolatility(target, curve, 0.005, 1.0e-10, 100, 1.0e-7, 4.0, VolatilityType.Normal,
                        0.0));
        check.assertNoDifference();
    }

    private static double[] array(final List<Double> list) {
        return list.stream().mapToDouble(Double::doubleValue).toArray();
    }

    @Test
    public void yoyCapFloorMessages() {
        final JSONObject cpp = expected("yoy cap floor");
        for (final String what : cpp.keySet()) {
            check.error(what, cpp.get(what), switch (what) {
            case "cap, no rates" -> () -> new InflationCapFloor(InflationCapFloor.Type.Cap, yoyLeg, NONE, ONE);
            case "floor, no rates" -> () -> new InflationCapFloor(InflationCapFloor.Type.Floor, yoyLeg, ONE, NONE);
            case "no strikes" -> () -> new InflationCapFloor(InflationCapFloor.Type.Cap, yoyLeg, NONE);
            case "collar, one list" -> () -> new InflationCapFloor(InflationCapFloor.Type.Collar, yoyLeg, ONE);
            case "optionlet" -> () -> new YoYInflationCap(yoyLeg, ONE).optionlet(3);
            default -> {
                final InflationCapFloor.ArgumentsImpl a = new InflationCapFloor.ArgumentsImpl();
                a.type = InflationCapFloor.Type.Collar;
                a.startDates = new Date[3];
                a.fixingDates = new Date[3];
                a.payDates = new Date[what.endsWith("pay dates") ? 2 : 3];
                a.accrualTimes = new double[what.endsWith("accrual times") ? 2 : 3];
                a.capRates = new double[what.endsWith("cap rates") ? 1 : 3];
                a.floorRates = new double[what.endsWith("floor rates") ? 0 : 3];
                a.gearings = new double[what.endsWith("gearings") ? 2 : 3];
                a.spreads = new double[what.endsWith("spreads") ? 4 : 3];
                a.nominals = new double[what.endsWith("nominals") ? 2 : 3];
                yield a::validate;
            }
            });
        }
        check.assertNoDifference();
    }

    private static final class YoYEngine extends YearOnYearInflationSwap.Engine {
        private final double fairRate;
        private final double fairSpread;
        private final boolean bps;

        YoYEngine(final double fairRate, final double fairSpread, final boolean bps) {
            this.fairRate = fairRate;
            this.fairSpread = fairSpread;
            this.bps = bps;
        }

        YearOnYearInflationSwap.ArgumentsImpl arguments() {
            return (YearOnYearInflationSwap.ArgumentsImpl) arguments_;
        }

        @Override
        public void calculate() {
            final YearOnYearInflationSwap.ResultsImpl results = (YearOnYearInflationSwap.ResultsImpl) results_;
            results.value = 3.0;
            results.legNPV = new double[] {-10.0, 13.0};
            if (bps) {
                results.legBPS = new double[] {-2.0, 2.5};
            }
            results.startDiscounts = new double[] {1.0, 1.0};
            results.endDiscounts = new double[] {0.9, 0.9};
            results.fairRate = fairRate;
            results.fairSpread = fairSpread;
        }
    }

    private YearOnYearInflationSwap yoySwap(final YearOnYearInflationSwap.Type type) {
        return new YearOnYearInflationSwap(type, 1000.0, annual, 0.03, new Actual365Fixed(), annual, yoy,
                new Period(3, TimeUnit.Months), CPI.InterpolationType.Flat, 0.001, new Actual365Fixed(),
                new UnitedKingdom());
    }

    @Test
    public void yoySwapWithItsOwnEngine() {
        for (int k = 0; k < 4; ++k) {
            final String name = "yoy swap/" + k;
            final JSONObject cpp = expected(name);
            final YoYEngine engine = new YoYEngine(k % 2 == 0 ? 0.0123 : Constants.NULL_REAL,
                    k == 1 ? 0.0045 : Constants.NULL_REAL, k != 3);
            final YearOnYearInflationSwap swap = yoySwap(
                    k % 2 == 0 ? YearOnYearInflationSwap.Type.Payer : YearOnYearInflationSwap.Type.Receiver);
            swap.setPricingEngine(engine);
            check.value(name + " NPV", cpp.get("NPV"), swap::NPV);
            valueOrError(name + " fair rate", cpp.get("fair rate"), swap::fairRate);
            valueOrError(name + " fair spread", cpp.get("fair spread"), swap::fairSpread);
            check.value(name + " fixed leg", cpp.get("fixed leg"), swap::fixedLegNPV);
            check.value(name + " yoy leg", cpp.get("yoy leg"), swap::yoyLegNPV);
            check.date(name + " start", cpp.get("start"), swap::startDate);
            check.date(name + " maturity", cpp.get("maturity"), swap::maturityDate);

            final JSONObject seen = cpp.getJSONObject("arguments");
            final YearOnYearInflationSwap.ArgumentsImpl a = engine.arguments();
            check.same(name + " payer", seen.get("payer"), () -> a.type == YearOnYearInflationSwap.Type.Payer);
            check.value(name + " nominal", seen.get("nominal"), () -> a.nominal);
            check.values(name + " fixed coupons", seen.get("fixed coupons"), () -> array(a.fixedCoupons));
            check.values(name + " times", seen.get("yoy times"), () -> array(a.yoyAccrualTimes));
            check.values(name + " spreads", seen.get("yoy spreads"), () -> array(a.yoySpreads));
            final JSONArray coupons = seen.getJSONArray("yoy coupons");
            for (int i = 0; i < coupons.length(); ++i) {
                final double coupon = a.yoyCoupons.get(i);
                check.value(name + " coupon " + i,
                        coupons.get(i).equals("null") ? Constants.NULL_REAL : coupons.get(i), () -> coupon);
            }
            final JSONArray fixed = seen.getJSONArray("fixed dates");
            check.dates(name + " fixed resets", fixed.get(0), () -> a.fixedResetDates);
            check.dates(name + " fixed payments", fixed.get(1), () -> a.fixedPayDates);
            final JSONArray inflation = seen.getJSONArray("yoy dates");
            check.dates(name + " yoy resets", inflation.get(0), () -> a.yoyResetDates);
            check.dates(name + " yoy payments", inflation.get(1), () -> a.yoyPayDates);
            check.dates(name + " yoy fixings", inflation.get(2), () -> a.yoyFixingDates);
        }
        check.assertNoDifference();
    }

    private void valueOrError(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    @Test
    public void yoySwapArguments() {
        final JSONObject cpp = expected("yoy swap arguments");
        for (final String what : cpp.keySet()) {
            final YoYEngine engine = new YoYEngine(0.01, 0.01, true);
            final YearOnYearInflationSwap swap = yoySwap(YearOnYearInflationSwap.Type.Payer);
            swap.setPricingEngine(engine);
            swap.NPV();
            final YearOnYearInflationSwap.ArgumentsImpl a = engine.arguments();
            switch (what) {
            case "nominal" -> a.nominal = Constants.NULL_REAL;
            case "fixed reset" -> a.fixedResetDates.removeLast();
            case "fixed coupons" -> a.fixedCoupons.removeLast();
            case "yoy reset" -> a.yoyResetDates.removeLast();
            case "yoy fixing" -> a.yoyFixingDates.removeLast();
            case "yoy times" -> a.yoyAccrualTimes.removeLast();
            case "yoy spreads" -> a.yoySpreads.removeLast();
            case "yoy coupons" -> a.yoyCoupons.removeLast();
            default -> a.payer = new double[] {1.0};
            }
            check.error(what, cpp.get(what), a::validate);
        }
        check.assertNoDifference();
    }

    private static final class TestForward extends Forward {

        TestForward(final Date value, final Date maturity, final Handle<YieldTermStructure> curve) {
            super(new Actual365Fixed(), new Target(), BusinessDayConvention.Following, 2,
                    new ForwardTypePayoff(Position.Short, 95.0), value, maturity, curve);
        }

        @Override
        public double spotValue() {
            return 100.0;
        }

        @Override
        public double spotIncome(final Handle<YieldTermStructure> incomeDiscountCurve) {
            return 1.5;
        }

        @Override
        public void performCalculations() {
            underlyingSpotValue = spotValue();
            underlyingIncome = spotIncome(incomeDiscountCurve);
            super.performCalculations();
        }
    }

    @Test
    public void forwardAndStock() {
        final JSONObject cpp = expected("forward");
        final TestForward noCurve = new TestForward(TODAY.add(2), TODAY.add(200), new Handle<YieldTermStructure>());
        check.error("no curve", cpp.get("no curve"), noCurve::NPV);
        final TestForward forward = new TestForward(TODAY.add(2), TODAY.add(200), curve);
        check.value("NPV", cpp.get("NPV"), forward::NPV);
        check.value("forward value", cpp.get("forward value"), forward::forwardValue);
        check.value("implied yield", cpp.get("implied yield"), () -> forward.impliedYield(100.0,
                forward.forwardValue(), TODAY.add(2), Compounding.Simple, new Actual365Fixed()).rate());
        check.date("settlement", cpp.get("settlement"), forward::settlementDate);
        check.value("expired", cpp.get("expired"), new TestForward(TODAY.sub(20), TODAY.sub(10), curve)::NPV);
        check.error("negative strike", cpp.get("negative strike"),
                () -> new ForwardTypePayoff(Position.Long, -1.0));
        check.error("stock", cpp.get("stock"), new Stock(new Handle<Quote>())::NPV);
        check.assertNoDifference();
    }

    /** An engine that knows neither the instrument nor its results. */
    private static final class OtherArguments implements Instrument.Arguments {
        @Override
        public void validate() {
            // nothing to check
        }
    }

    private static final class OtherResults implements Instrument.Results {
        @Override
        public void reset() {
            // nothing to reset
        }
    }

    private static final class Idle<A extends Instrument.Arguments, R extends Instrument.Results>
            extends GenericEngine<A, R> {
        Idle(final A arguments, final R results) {
            super(arguments, results);
        }

        @Override
        public void calculate() {
            // no result
        }
    }

    private static final class SwapResultsEngine extends
            GenericEngine<ConstNotionalCrossCurrencySwap.ArgumentsImpl, ConstNotionalCrossCurrencySwap.ResultsImpl> {
        private final String what;

        SwapResultsEngine(final String what) {
            super(new ConstNotionalCrossCurrencySwap.ArgumentsImpl(), new ConstNotionalCrossCurrencySwap.ResultsImpl());
            this.what = what;
        }

        private double[] values(final String name) {
            return what.equals("sizes, " + name) ? new double[] {0.5} : new double[] {0.5, 0.5};
        }

        @Override
        public void calculate() {
            results_.value = 1.0;
            results_.legNPV = values("NPV");
            results_.legBPS = values("BPS");
            results_.startDiscounts = values("start");
            results_.endDiscounts = values("end");
            results_.inCcyLegNPV = values("own NPV");
            results_.inCcyLegBPS = values("own BPS");
            results_.npvDateDiscounts = values("discounts");
        }
    }

    private Leg cashFlow(final double amount) {
        final Leg result = new Leg();
        result.add(new SimpleCashFlow(amount, TODAY.add(300)));
        return result;
    }

    @Test
    public void enginesOfOtherInstruments() {
        final JSONObject cpp = expected("engines");
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final Exercise exercise = new EuropeanExercise(TODAY.add(365));
        final Calendar uk = new UnitedKingdom();
        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;
        for (final String what : cpp.keySet()) {
            final Instrument instrument = switch (what.substring(0, what.indexOf(','))) {
            case "swap" -> new Swap(cashFlow(100.0), cashFlow(90.0));
            case "currencies", "sizes" -> new ConstNotionalCrossCurrencySwap(cashFlow(100.0), new USDCurrency(),
                    cashFlow(90.0), new EURCurrency());
            case "cap" -> new Cap(leg, ONE);
            case "yoy cap" -> new YoYInflationCap(yoyLeg, ONE);
            case "cpi cap" -> new CPICapFloor(Option.Type.Call, 1000.0, TODAY, 100.0,
                    TODAY.add(new Period(3, TimeUnit.Years)), uk, unadjusted, uk, unadjusted, 0.03, rpi,
                    new Period(3, TimeUnit.Months), CPI.InterpolationType.Flat);
            case "bond" -> new ZeroCouponBond(2, new Target(), 100.0, new Date(20, Month.October, 2020));
            case "option" -> new EuropeanOption(payoff, exercise);
            case "barrier" -> new BarrierOption(BarrierType.DownIn, 80.0, 0.0, payoff, exercise);
            case "basket" -> new BasketOption(new MaxBasketPayoff(payoff), exercise);
            case "forward start" -> new ForwardVanillaOption(1.1, TODAY.add(100), payoff, exercise);
            default -> yoySwap(YearOnYearInflationSwap.Type.Payer);
            };
            instrument.setPricingEngine(switch (what) {
            case "currencies, swap arguments" -> new Idle<>(new Swap.ArgumentsImpl(), new Swap.ResultsImpl());
            case "barrier, option arguments" ->
                new Idle<>(new Option.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
            case "swap, no results" -> new Idle<>(new Swap.ArgumentsImpl(), new OtherResults());
            case "swap, results" -> new Idle<>(new Swap.ArgumentsImpl(), new Instrument.ResultsImpl());
            case "bond, no results" -> new Idle<>(new Bond.ArgumentsImpl(), new OtherResults());
            case "bond, results" -> new Idle<>(new Bond.ArgumentsImpl(), new Instrument.ResultsImpl());
            case "option, no results" -> new Idle<>(new Option.ArgumentsImpl(), new OtherResults());
            case "option, results" -> new Idle<>(new Option.ArgumentsImpl(), new Instrument.ResultsImpl());
            case "basket, results" -> new Idle<>(new BasketOption.ArgumentsImpl(), new Instrument.ResultsImpl());
            case "currencies, results" ->
                new Idle<>(new ConstNotionalCrossCurrencySwap.ArgumentsImpl(), new Swap.ResultsImpl());
            default -> what.startsWith("sizes") ? new SwapResultsEngine(what)
                    : new Idle<>(new OtherArguments(), new OtherResults());
            });
            check.error(what, cpp.get(what), instrument::NPV);
        }
        final Schedule yearly = schedule(TODAY.clone(), 1, TimeUnit.Years, new Target(), unadjusted);
        final ConvertibleBondOption option = new ConvertibleBondOption(
                new ConvertibleZeroCouponBond(exercise, 2.0, new CallabilitySchedule(), TODAY, 3, new Actual365Fixed(),
                        yearly), exercise, 2.0, new DividendSchedule(), new CallabilitySchedule(),
                new Handle<Quote>(new SimpleQuote(0.01)), new Leg(), new Actual365Fixed(), yearly, TODAY, 3, 100.0);
        option.setPricingEngine(new Idle<>(new Option.ArgumentsImpl(), new OneAssetOption.ResultsImpl()));
        check.error("option of a convertible bond", cpp.get("barrier, option arguments"), option::NPV);
        check.assertNoDifference();
    }

    @Test
    public void otherMessages() {
        final JSONObject cpp = expected("others");
        final Currency usd = new USDCurrency();
        final double[] nominals = {100.0, 100.0, 100.0, 100.0};
        final double[] ones = {1.0, 1.0, 1.0, 1.0};
        final double[] rates = {0.02, 0.02, 0.02, 0.02};
        final Schedule schedule = schedule(new Date(20, Month.October, 2015), 6, TimeUnit.Months, new Target(),
                BusinessDayConvention.Following);
        final NonstandardSwap vectors = new NonstandardSwap(VanillaSwap.Type.Payer, nominals, nominals, schedule,
                rates, new Actual365Fixed(), schedule, index, ones, rates, new Actual365Fixed());
        final Date start = new Date(1, Month.September, 2014);
        final BTP btp = new BTP(new Date(1, Month.March, 2025), 0.05, start, start);
        final List<BTP> btps = List.of(btp, btp);
        final Handle<Quote> quote = new Handle<Quote>(new SimpleQuote(101.0));
        final List<Handle<Quote>> quotes = List.of(quote, quote);
        for (final String what : cpp.keySet()) {
            check.error(what, cpp.get(what), switch (what) {
            case "payer" -> () -> new ConstNotionalCrossCurrencySwap(List.of(leg, leg), new boolean[] {true},
                    List.of(usd, usd));
            case "currencies" -> () -> new ConstNotionalCrossCurrencySwap(List.of(leg, leg),
                    new boolean[] {true, true}, List.of(usd, usd, usd));
            case "type 1" -> () -> new DoubleStickyRatchetPayoff(2.0, 0.0, 1, 1, 1, 0, 0, 0, 1, 1, 1).get(1.0);
            case "type 2" -> () -> new DoubleStickyRatchetPayoff(-1.0, 0.5, 1, 1, 1, 0, 0, 0, 1, 1, 1).get(1.0);
            case "spread" -> vectors::spread;
            case "gearing" -> vectors::gearing;
            case "basket, empty" -> () -> new RendistatoBasket(List.of(), List.of(), List.of());
            case "basket, outstandings" -> () -> new RendistatoBasket(btps, List.of(1.0), quotes);
            case "basket, quotes" -> () -> new RendistatoBasket(btps, List.of(1.0, 2.0), List.of(quote));
            case "basket, first" -> () -> new RendistatoBasket(btps, List.of(-1.0, 2.0), quotes);
            default -> () -> new RendistatoBasket(btps, List.of(1.0, -2.0), quotes);
            });
        }
        check.assertNoDifference();
    }

    /** Visits callabilities, and nothing else. */
    private static class CallabilityVisitor implements PolymorphicVisitor, Visitor<Callability> {
        private int visits;

        @Override
        @SuppressWarnings("unchecked")
        public <T> Visitor<T> visitor(final Class<? extends T> klass) {
            return klass == Callability.class ? (Visitor<T>) this : null;
        }

        @Override
        public void visit(final Callability callability) {
            ++visits;
        }
    }

    @Test
    public void visitors() {
        final JSONObject cpp = expected("visitors");
        final PolymorphicVisitor other = new PolymorphicVisitor() {
            @Override
            public <T> Visitor<T> visitor(final Class<? extends T> klass) {
                return null;
            }
        };
        final Date date = TODAY.add(100);
        final Callability.Price price = new Callability.Price(101.0, Callability.Price.Type.Clean);
        final Callability put = new Callability(price, Callability.Type.Put, date);
        final CallabilityVisitor callabilities = new CallabilityVisitor();
        check.error("payoff", cpp.get("payoff"),
                () -> new PlainVanillaPayoff(Option.Type.Call, 100.0).accept(other));
        check.error("callability", cpp.get("callability"), () -> put.accept(other));
        check.same("visits", cpp.get("visits"), () -> {
            put.accept(callabilities);
            new SoftCallability(price, date, 1.2).accept(callabilities);
            return callabilities.visits;
        });
        check.error("amount", cpp.get("amount"),
                () -> new Callability(new Callability.Price(), Callability.Type.Call, date).price().amount());
        // C++ cannot leave the price out, but it has a text for that
        check.error("price", "no price given", () -> new Callability(null, Callability.Type.Call, date).price());
        check.assertNoDifference();
    }
}
