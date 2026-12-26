/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.BiFunction;
import java.util.function.DoubleFunction;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.MakeSwaption;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

/** Port of {@code test-suite/swaption.cpp}, with the cases and tolerances of C++. */
public class SwaptionAdditionalTest {

    private static final Period ONE_YEAR = new Period(1, TimeUnit.Years);
    private static final Period[] EXERCISES = years(1, 2, 3, 5, 7, 10);
    private static final Period[] LENGTHS = years(1, 2, 3, 5, 7, 10, 15, 20);
    private static final VanillaSwap.Type[] TYPES = { VanillaSwap.Type.Receiver, VanillaSwap.Type.Payer };

    private static final Settlement.Type[] SETTLEMENT_TYPES = { Settlement.Type.Physical, Settlement.Type.Cash };
    private static final Settlement.Method[] SETTLEMENT_METHODS = {
        Settlement.Method.PhysicalOTC, Settlement.Method.ParYieldCurve
    };

    private static Period[] years(final int... n) {
        final Period[] periods = new Period[n.length];
        for (int i = 0; i < n.length; i++) {
            periods[i] = new Period(n[i], TimeUnit.Years);
        }
        return periods;
    }

    /** {@code CommonVars} of C++, today is 16 September 2015. */
    private static final class CommonVars {
        final double nominal = 1000000.0;
        final DayCounter fixedDayCount = new Thirty360(Thirty360.Convention.BondBasis);
        final int settlementDays = 2;
        final RelinkableHandle<YieldTermStructure> termStructure = new RelinkableHandle<>();
        final IborIndex index = new Euribor6M(termStructure);
        final OvernightIndex oisIndex = new Eonia(new Handle<YieldTermStructure>(
                new ZeroSpreadedTermStructure(termStructure, new Handle<Quote>(new SimpleQuote(-0.01)))));
        final Calendar calendar = index.fixingCalendar();
        final Date today;
        final Date settlement;

        CommonVars() {
            this(new Date(16, Month.September, 2015));
        }

        CommonVars(final Date evaluationDate) {
            today = calendar.adjust(evaluationDate);
            new Settings().setEvaluationDate(today);
            settlement = calendar.advance(today, settlementDays, TimeUnit.Days);
            termStructure.linkTo(new FlatForward(settlement, 0.05, new Actual365Fixed()));
        }

        Date startDate(final Date exerciseDate) {
            return calendar.advance(exerciseDate, settlementDays, TimeUnit.Days);
        }

        VanillaSwap swap(final Period length, final double strike, final Date startDate, final double spread,
                final VanillaSwap.Type type) {
            return new MakeVanillaSwap(length, index, strike)
                    .withEffectiveDate(startDate)
                    .withFixedLegTenor(ONE_YEAR)
                    .withFixedLegDayCount(fixedDayCount)
                    .withFloatingLegSpread(spread)
                    .withType(type)
                    .value();
        }

        OvernightIndexedSwap overnightSwap(final Period length, final double strike, final Date startDate,
                final VanillaSwap.Type type) {
            return new MakeOIS(length, oisIndex, strike)
                    .withEffectiveDate(startDate)
                    .withPaymentFrequency(Frequency.Annual)
                    .withFixedLegDayCount(fixedDayCount)
                    .withType(type)
                    .value();
        }

        PricingEngine engine(final double volatility, final BlackSwaptionEngine.CashAnnuityModel model) {
            return new BlackSwaptionEngine(termStructure,
                    new Handle<SwaptionVolatilityStructure>(new ConstantSwaptionVolatility(0, new NullCalendar(),
                            BusinessDayConvention.Following, new Handle<Quote>(new SimpleQuote(volatility)),
                            new Actual365Fixed())),
                    model);
        }

        Swaption swaption(final VanillaSwap swap, final Date exercise, final double volatility) {
            return swaption(swap, exercise, volatility, 0);
        }

        /** The settlement is that of {@link #SETTLEMENT_TYPES} and {@link #SETTLEMENT_METHODS}. */
        Swaption swaption(final VanillaSwap swap, final Date exercise, final double volatility, final int settled) {
            final Swaption swaption = new Swaption(swap, new EuropeanExercise(exercise), SETTLEMENT_TYPES[settled],
                    SETTLEMENT_METHODS[settled]);
            swaption.setPricingEngine(engine(volatility, BlackSwaptionEngine.CashAnnuityModel.SwapRate));
            return swaption;
        }
    }

    @Test
    public void testBlackEngineCaching() {
        final CommonVars vars = new CommonVars();
        final Date exerciseDate = vars.calendar.advance(vars.today, ONE_YEAR);
        final VanillaSwap swap =
                vars.swap(ONE_YEAR, 0.03, vars.startDate(exerciseDate), 0.0, VanillaSwap.Type.Payer);
        final Swaption swaption = vars.swaption(swap, exerciseDate, 0.12);

        assertFalse(swaption.isCalculated());
        swaption.NPV();
        assertTrue(swaption.isCalculated());
    }

    @Test
    public void testStrikeDependency() {
        final CommonVars vars = new CommonVars();
        checkDirection("strike", vars, new double[] { 0.03, 0.04, 0.05, 0.06, 0.07 }, VanillaSwap.Type.Receiver,
                (cell, strike) -> vars.swap(cell.length, strike, cell.startDate, 0.0, cell.type));
    }

    @Test
    public void testSpreadDependency() {
        final CommonVars vars = new CommonVars();
        checkDirection("spread", vars, new double[] { -0.002, -0.001, 0.0, 0.001, 0.002 }, VanillaSwap.Type.Payer,
                (cell, spread) -> vars.swap(cell.length, 0.06, cell.startDate, spread, cell.type));
    }

    private record Cell(Period length, Date startDate, VanillaSwap.Type type) { }

    /** Swaptions of the type {@code increasing} must not lose value when the input grows, the others not gain. */
    private static void checkDirection(final String what, final CommonVars vars, final double[] inputs,
            final VanillaSwap.Type increasing, final BiFunction<Cell, Double, VanillaSwap> makeSwap) {
        for (final Period exercise : EXERCISES) {
            final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
            for (final Period length : LENGTHS) {
                for (final VanillaSwap.Type type : TYPES) {
                    final Cell cell = new Cell(length, vars.startDate(exerciseDate), type);
                    final double sign = type == increasing ? 1.0 : -1.0;
                    final double[] previous = new double[2];
                    for (int i = 0; i < inputs.length; i++) {
                        final VanillaSwap swap = makeSwap.apply(cell, inputs[i]);
                        for (int settled = 0; settled < 2; settled++) {
                            final double value = vars.swaption(swap, exerciseDate, 0.20, settled).NPV();
                            if (i > 0 && sign * value < sign * previous[settled]) {
                                fail("NPV of a " + type + " swaption goes the wrong way with the " + what + ": "
                                        + exercise + " into " + length + ", " + SETTLEMENT_TYPES[settled] + ", "
                                        + previous[settled] + " at " + inputs[i - 1] + ", " + value + " at "
                                        + inputs[i]);
                            }
                            previous[settled] = value;
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testSpreadTreatment() {
        final CommonVars vars = new CommonVars();
        for (final Period exercise : EXERCISES) {
            final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
            final Date startDate = vars.startDate(exerciseDate);
            for (final Period length : LENGTHS) {
                for (final VanillaSwap.Type type : TYPES) {
                    for (final double spread : new double[] { -0.002, -0.001, 0.0, 0.001, 0.002 }) {
                        final VanillaSwap swap = vars.swap(length, 0.06, startDate, spread, type);
                        final double correction = spread * swap.floatingLegBPS() / swap.fixedLegBPS();
                        final VanillaSwap equivalentSwap =
                                vars.swap(length, 0.06 + correction, startDate, 0.0, type);
                        for (int settled = 0; settled < 2; settled++) {
                            assertEquals("wrong spread treatment: " + exercise + " into " + length + ", " + type
                                    + ", spread " + spread + ", " + SETTLEMENT_TYPES[settled],
                                    vars.swaption(equivalentSwap, exerciseDate, 0.20, settled).NPV(),
                                    vars.swaption(swap, exerciseDate, 0.20, settled).NPV(), 1.0e-6);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testCachedValue() {
        final CommonVars vars = new CommonVars(new Date(13, Month.March, 2002));
        assertEquals(new Date(15, Month.March, 2002), vars.settlement);
        final Date exerciseDate = vars.calendar.advance(vars.settlement, new Period(5, TimeUnit.Years));
        final Date startDate = vars.startDate(exerciseDate);
        final Period length = new Period(10, TimeUnit.Years);

        final Swaption swaption = vars.swaption(vars.swap(length, 0.06, startDate, 0.0, VanillaSwap.Type.Payer),
                exerciseDate, 0.20);
        final double cachedNPV =
                IborCoupon.Settings.getInstance().usingAtParCoupons() ? 0.036418158579 : 0.036421429684;
        assertEquals("cached swaption value", cachedNPV, swaption.NPV(), 1.0e-12);

        final Swaption overnight = new Swaption(vars.overnightSwap(length, 0.06, startDate, VanillaSwap.Type.Payer),
                new EuropeanExercise(exerciseDate), Settlement.Type.Physical, Settlement.Method.PhysicalOTC);
        overnight.setPricingEngine(vars.engine(0.20, BlackSwaptionEngine.CashAnnuityModel.SwapRate));
        assertEquals("cached overnight-indexed swaption value", 0.014101075767, overnight.NPV(), 1.0e-12);
    }

    @Test
    public void testVega() {
        final CommonVars vars = new CommonVars();
        final double shift = 1e-8;
        for (final Period exercise : EXERCISES) {
            final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
            for (final Period length : LENGTHS) {
                for (final double strike : new double[] { 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                    for (int h = 0; h < 2; h++) {
                        final VanillaSwap swap =
                                vars.swap(length, strike, vars.startDate(exerciseDate), 0.0, TYPES[h]);
                        for (final double vol : new double[] { 0.01, 0.20, 0.30, 0.70, 0.90 }) {
                            final Swaption swaption = vars.swaption(swap, exerciseDate, vol, h);
                            final double npv = swaption.NPV();
                            final double expected = (vars.swaption(swap, exerciseDate, vol + shift, h).NPV()
                                    - vars.swaption(swap, exerciseDate, vol - shift, h).NPV()) / (200.0 * shift);
                            // check only relevant vega
                            if (expected / npv > 1.0e-7) {
                                final double calculated = (Double) swaption.result("vega") / 100.0;
                                assertEquals("vega: " + exercise + " into " + length + ", strike " + strike
                                        + ", volatility " + vol + ", " + SETTLEMENT_TYPES[h],
                                        expected, calculated, 0.015 * expected);
                            }
                        }
                    }
                }
            }
        }
    }

    /** The ratio of the prices of cash and physically settled swaptions is the ratio of the annuities. */
    @Test
    public void testCashSettledSwaptions() {
        final CommonVars vars = new CommonVars();
        final double strike = 0.05;
        final PricingEngine swapEngine = new DiscountingSwapEngine(vars.termStructure);
        final DayCounter[] dayCounters = { vars.fixedDayCount, new Actual365Fixed() };
        final BusinessDayConvention[] conventions = {
            BusinessDayConvention.Unadjusted, BusinessDayConvention.ModifiedFollowing
        };
        for (final Period exercise : EXERCISES) {
            final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
            final Date startDate = vars.startDate(exerciseDate);
            for (final Period length : LENGTHS) {
                final BusinessDayConvention floating = vars.index.businessDayConvention();
                final Date maturity = vars.calendar.advance(startDate, length, floating);
                final Schedule floatSchedule = new Schedule(startDate, maturity, vars.index.tenor(), vars.calendar,
                        floating, floating, DateGeneration.Rule.Forward, false);
                for (final BusinessDayConvention convention : conventions) {
                    final Schedule fixedSchedule = new Schedule(startDate, maturity, new Period(Frequency.Annual),
                            vars.calendar, convention, convention, DateGeneration.Rule.Forward, true);
                    for (final DayCounter dayCounter : dayCounters) {
                        final VanillaSwap swap = new VanillaSwap(TYPES[0], vars.nominal, fixedSchedule, strike,
                                dayCounter, floatSchedule, vars.index, 0.0, vars.index.dayCounter());
                        swap.setPricingEngine(swapEngine);
                        final YieldTermStructure flat = new FlatForward(vars.settlement, swap.fairRate(), dayCounter,
                                Compounding.Compounded, Frequency.Annual);
                        final double annuity = swap.fixedLegBPS() / 0.0001;
                        double cashAnnuity = 0.0;
                        for (final CashFlow coupon : swap.fixedLeg()) {
                            cashAnnuity += coupon.amount() / strike * flat.discount(coupon.date());
                        }
                        assertEquals("ratio of cash to physical: " + exercise + " into " + length + ", " + convention
                                + ", " + dayCounter.name(), cashAnnuity / annuity,
                                vars.swaption(swap, exerciseDate, 0.20, 1).NPV()
                                        / vars.swaption(swap, exerciseDate, 0.20, 0).NPV(), 1e-10);
                    }
                }
            }
        }
    }

    @Test
    public void testImpliedVolatility() {
        final CommonVars vars = new CommonVars();
        checkImpliedVolatility(vars, (cell, strike) -> {
            final VanillaSwap swap = vars.swap(cell.length, strike, cell.startDate, 0.0, cell.type);
            return (exercise, h) -> new Swaption(swap, exercise, SETTLEMENT_TYPES[h], SETTLEMENT_METHODS[h]);
        });
    }

    @Test
    public void testImpliedVolatilityOis() {
        final CommonVars vars = new CommonVars();
        checkImpliedVolatility(vars, (cell, strike) -> {
            final OvernightIndexedSwap swap = vars.overnightSwap(cell.length, strike, cell.startDate, cell.type);
            return (exercise, h) -> new Swaption(swap, exercise, SETTLEMENT_TYPES[h], SETTLEMENT_METHODS[h]);
        });
    }

    private static void checkImpliedVolatility(final CommonVars vars,
            final BiFunction<Cell, Double, BiFunction<EuropeanExercise, Integer, Swaption>> underlying) {
        final int maxEvaluations = 100;
        final double tolerance = 1.0e-08;
        for (final Period exercise : EXERCISES) {
            final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
            for (final Period length : LENGTHS) {
                for (final double strike : new double[] { 0.02, 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                    for (final VanillaSwap.Type type : TYPES) {
                        final BiFunction<EuropeanExercise, Integer, Swaption> make =
                                underlying.apply(new Cell(length, vars.startDate(exerciseDate), type), strike);
                        for (int h = 0; h < 2; h++) {
                            for (final Swaption.PriceType priceType : new Swaption.PriceType[] {
                                    Swaption.PriceType.Spot, Swaption.PriceType.Forward }) {
                                for (final double vol : new double[] { 0.01, 0.05, 0.10, 0.20, 0.30, 0.70, 0.90 }) {
                                    final Swaption swaption = make.apply(new EuropeanExercise(exerciseDate), h);
                                    final DoubleFunction<Double> price = v -> {
                                        swaption.setPricingEngine(
                                                vars.engine(v, BlackSwaptionEngine.CashAnnuityModel.DiscountCurve));
                                        return priceType == Swaption.PriceType.Spot ? swaption.NPV()
                                                : (Double) swaption.result("forwardPrice");
                                    };
                                    final String what = "implied volatility: " + exercise + " into " + length + ", "
                                            + type + ", " + SETTLEMENT_TYPES[h] + ", strike " + strike
                                            + ", volatility " + vol + ", " + priceType;
                                    final double value = price.apply(vol);
                                    double impliedVol;
                                    try {
                                        impliedVol = swaption.impliedVolatility(value, vars.termStructure, 0.10,
                                                tolerance, maxEvaluations, 1.0e-7, 4.0,
                                                VolatilityType.ShiftedLognormal, 0.0, priceType);
                                    } catch (final LibraryException e) {
                                        // no bracket: fine when the volatility has no effect on the price
                                        assertEquals(what + ", " + e.getMessage(), value, price.apply(0.0),
                                                tolerance);
                                        continue;
                                    }
                                    if (Math.abs(impliedVol - vol) > tolerance) {
                                        // the difference might not matter
                                        assertEquals(what + ", implied " + impliedVol, value,
                                                price.apply(impliedVol), tolerance);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testSwaptionDeltaInBlackModel() {
        checkSwaptionDelta(1.0, BlackSwaptionEngine::fromVolQuote);
    }

    @Test
    public void testSwaptionDeltaInBachelierModel() {
        checkSwaptionDelta(100.0, BachelierSwaptionEngine::fromVolQuote);
    }

    /** By the mean value theorem the difference quotient lies between the deltas at both ends of the bump. */
    private static void checkSwaptionDelta(final double volatilityDivisor,
            final BiFunction<Handle<YieldTermStructure>, Handle<Quote>, PricingEngine> makeEngine) {
        final CommonVars vars = new CommonVars();
        final double bump = 1.e-4;
        final double epsilon = 1.e-10;
        final double projectionRate = 0.01;
        final RelinkableHandle<Quote> projectionQuote = new RelinkableHandle<>(new SimpleQuote(projectionRate));
        final IborIndex index = new Euribor6M(new Handle<YieldTermStructure>(
                new FlatForward(vars.today, projectionQuote, new Actual365Fixed())));
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(vars.today,
                new Handle<Quote>(new SimpleQuote(0.0085)), new Actual365Fixed()));
        final PricingEngine swapEngine = new DiscountingSwapEngine(discount);
        final Settlement.Method[] methods = {
            Settlement.Method.PhysicalOTC, Settlement.Method.CollateralizedCashPrice
        };

        for (final double vol : new double[] { 0.0, 0.10, 0.20, 0.30, 0.70, 0.90 }) {
            for (final Period exercise : EXERCISES) {
                final Date exerciseDate = vars.calendar.advance(vars.today, exercise);
                for (final Period length : LENGTHS) {
                    for (final double strike : new double[] { 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                        for (int h = 0; h < 2; h++) {
                            projectionQuote.linkTo(new SimpleQuote(projectionRate));
                            final VanillaSwap underlying = new MakeVanillaSwap(length, index, strike)
                                    .withEffectiveDate(vars.startDate(exerciseDate))
                                    .withFixedLegTenor(ONE_YEAR)
                                    .withFixedLegDayCount(vars.fixedDayCount)
                                    .withFloatingLegSpread(0.0)
                                    .withType(TYPES[h])
                                    .value();
                            underlying.setPricingEngine(swapEngine);
                            final double fairRate = underlying.fairRate();

                            final Swaption swaption = new Swaption(underlying, new EuropeanExercise(exerciseDate),
                                    SETTLEMENT_TYPES[h], methods[h]);
                            swaption.setPricingEngine(makeEngine.apply(discount,
                                    new Handle<Quote>(new SimpleQuote(vol / volatilityDivisor))));
                            final double value = swaption.NPV();
                            final double delta = (Double) swaption.result("delta") * bump;

                            projectionQuote.linkTo(new SimpleQuote(projectionRate + bump));
                            final double bumpedFairRate = underlying.fairRate();
                            final double bumpedValue = swaption.NPV();
                            final double bumpedDelta = (Double) swaption.result("delta") * bump;
                            final double approxDelta = (bumpedValue - value) / (bumpedFairRate - fairRate) * bump;

                            assertTrue("swaption delta: " + exercise + " into " + length + ", strike " + strike
                                    + ", volatility " + vol + ", " + SETTLEMENT_TYPES[h] + ", npv " + value
                                    + ", between " + delta + " and " + bumpedDelta + ", but was " + approxDelta,
                                    Math.min(delta, bumpedDelta) - epsilon < approxDelta
                                            && approxDelta < Math.max(delta, bumpedDelta) + epsilon);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testMakeSwaptionWithExerciseCalendar() {
        // Use a specific date where TARGET and US Settlement diverge.
        final Date today = new Date(9, Month.October, 2015);
        new Settings().setEvaluationDate(today);

        final Handle<YieldTermStructure> ts = new Handle<YieldTermStructure>(
                new FlatForward(today, 0.05, new Actual365Fixed()));

        final EuriborSwapIsdaFixA swapIndex = new EuriborSwapIsdaFixA(
                new Period(5, TimeUnit.Years), ts);

        final Calendar targetCalendar = swapIndex.fixingCalendar();
        final Calendar usCalendar = new UnitedStates(UnitedStates.Market.SETTLEMENT);

        // 1. Default uses swap index's fixing calendar (TARGET).
        final Swaption defaultSwaption = new MakeSwaption(
                swapIndex, new Period(1, TimeUnit.Years), 0.05).value();
        final Date defaultExercise = defaultSwaption.exercise().dates().get(0);

        final Date expected = targetCalendar.advance(
                targetCalendar.adjust(today),
                new Period(1, TimeUnit.Years),
                BusinessDayConvention.ModifiedFollowing);
        assertEquals("default exercise date mismatch", expected, defaultExercise);

        // 2. With custom US calendar, exercise date differs.
        final Swaption customSwaption = new MakeSwaption(
                swapIndex, new Period(1, TimeUnit.Years), 0.05)
                .withExerciseCalendar(usCalendar)
                .value();
        final Date customExercise = customSwaption.exercise().dates().get(0);

        final Date expectedCustom = usCalendar.advance(
                usCalendar.adjust(today),
                new Period(1, TimeUnit.Years),
                BusinessDayConvention.ModifiedFollowing);
        assertEquals("custom exercise date mismatch", expectedCustom, customExercise);
        assertNotEquals("US and TARGET should disagree on 2016-10-10",
                customExercise, defaultExercise);

        // 3. Explicit withExerciseDate takes precedence over calendar.
        final Date explicitDate = targetCalendar.advance(today,
                new Period(6, TimeUnit.Months));
        final Date fixingDate = targetCalendar.advance(today,
                new Period(1, TimeUnit.Years));
        final Swaption explicitSwaption = new MakeSwaption(
                swapIndex, fixingDate, 0.05)
                .withExerciseCalendar(usCalendar)
                .withExerciseDate(explicitDate)
                .value();
        assertEquals("explicit date should override calendar",
                explicitDate, explicitSwaption.exercise().dates().get(0));
    }

    /** Port of C++ {@code swaption.cpp::testMakeSwaptionFixingDateNominal}. */
    @Test
    public void testMakeSwaptionFixingDateNominal() {
        final Date today = new Date(9, Month.October, 2015);
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> termStructure =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.05, new Actual365Fixed()));
        final EuriborSwapIsdaFixA swapIndex =
                new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), termStructure);
        final Date fixingDate = swapIndex.fixingCalendar().advance(today, new Period(1, TimeUnit.Years));

        assertEquals(1.0, new MakeSwaption(swapIndex, fixingDate, 0.05).value().underlying().nominal(), 0.0);
        assertEquals(1234.0, new MakeSwaption(swapIndex, fixingDate, 0.05).withNominal(1234.0).value().underlying()
                .nominal(), 0.0);
    }
}
