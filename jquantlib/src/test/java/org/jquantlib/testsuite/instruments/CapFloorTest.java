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

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/**
 * Port of QuantLib's test-suite/capfloor.cpp.
 */
public class CapFloorTest {

    private static final int[] LENGTHS = { 1, 2, 3, 5, 7, 10, 15, 20 };
    private static final double[] VOLS = { 0.01, 0.05, 0.10, 0.15, 0.20 };

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    // CommonVars of the C++ test
    private final double nominal = 100.0;
    private final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
    private final Frequency frequency = Frequency.Semiannual;
    private final RelinkableHandle<YieldTermStructure> termStructure = new RelinkableHandle<YieldTermStructure>();
    private final IborIndex index = new Euribor6M(termStructure);
    private final Calendar calendar = index.fixingCalendar();
    private Date settlement;

    public CapFloorTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Before
    public void setUp() {
        settlement = calendar.advance(new Settings().evaluationDate().clone(), 2, TimeUnit.Days);
        termStructure.linkTo(Utilities.flatRate(settlement, 0.05, new ActualActual(ActualActual.Convention.ISDA)));
    }

    @After
    public void tearDown() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    private Schedule makeSchedule(final Date startDate, final int length) {
        final Date endDate = calendar.advance(startDate, new Period(length, TimeUnit.Years), convention);
        return new Schedule(startDate, endDate, new Period(frequency), calendar, convention, convention,
                DateGeneration.Rule.Forward, false);
    }

    private Leg makeLeg(final Date startDate, final int length) {
        return new IborLeg(makeSchedule(startDate, length), index).withNotionals(nominal)
                .withPaymentDayCounter(index.dayCounter()).withPaymentAdjustment(convention).withFixingDays(2).Leg();
    }

    private VanillaSwap makeSwap(final Schedule schedule, final double fixedRate) {
        final VanillaSwap swap = new VanillaSwap(VanillaSwap.Type.Payer, nominal, schedule, fixedRate,
                index.dayCounter(), schedule, index, 0.0, index.dayCounter());
        swap.setPricingEngine(new DiscountingSwapEngine(termStructure));
        return swap;
    }

    private PricingEngine makeEngine(final double volatility) {
        return new BlackCapFloorEngine(termStructure, volatility);
    }

    private PricingEngine makeBachelierEngine(final double volatility) {
        return new BachelierCapFloorEngine(termStructure, volatility);
    }

    private CapFloor makeCapFloor(final CapFloor.Type type, final Leg leg, final double strike,
            final double volatility) {
        final CapFloor result = new CapFloor(type, leg, List.of(strike));
        result.setPricingEngine(makeEngine(volatility));
        return result;
    }

    @Test
    public void testVega() {
        QL.info("Testing cap/floor vega...");

        final Date startDate = termStructure.currentLink().referenceDate();
        final double shift = 1e-8;
        final double tolerance = 0.005;
        int compared = 0;

        for (final int length : new int[] { 1, 2, 3, 4, 5, 6, 7, 10, 15, 20, 30 }) {
            for (final double vol : VOLS) {
                for (final double strike : new double[] { 0.01, 0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08, 0.09 }) {
                    for (final CapFloor.Type type : new CapFloor.Type[] { CapFloor.Type.Cap, CapFloor.Type.Floor }) {
                        final Leg leg = makeLeg(startDate, length);
                        final double value2 = makeCapFloor(type, leg, strike, vol + shift).NPV();
                        final double value1 = makeCapFloor(type, leg, strike, vol - shift).NPV();
                        final double numericalVega = (value2 - value1) / (2 * shift);
                        if (numericalVega > 1.0e-4) {
                            final PricingEngine engine = makeEngine(vol);
                            final CapFloor capFloor = new CapFloor(type, leg, List.of(strike));
                            capFloor.setPricingEngine(engine);
                            capFloor.NPV();
                            final double vega =
                                    (Double) ((Instrument.ResultsImpl) engine.getResults()).result("vega");
                            assertEquals("vega, " + length + "Y " + type + " at " + strike + ", volatility " + vol,
                                    numericalVega, vega, tolerance * numericalVega);
                            ++compared;
                        }
                    }
                }
            }
        }
        assertTrue("only " + compared + " vegas compared", compared > 600);
    }

    @Test
    public void testStrikeDependency() {
        QL.info("Testing cap/floor dependency on strike...");

        final Date startDate = termStructure.currentLink().referenceDate();
        for (final int length : LENGTHS) {
            for (final double vol : VOLS) {
                double lastCap = Double.POSITIVE_INFINITY;
                double lastFloor = Double.NEGATIVE_INFINITY;
                for (final double strike : new double[] { 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                    final Leg leg = makeLeg(startDate, length);
                    final double cap = makeCapFloor(CapFloor.Type.Cap, leg, strike, vol).NPV();
                    final double floor = makeCapFloor(CapFloor.Type.Floor, leg, strike, vol).NPV();
                    final String what = length + "Y at " + strike + ", volatility " + vol;
                    assertFalse("NPV is increasing with the strike in a cap: " + what, lastCap < cap);
                    assertFalse("NPV is decreasing with the strike in a floor: " + what, lastFloor > floor);
                    lastCap = cap;
                    lastFloor = floor;
                }
            }
        }
    }

    @Test
    public void testConsistency() {
        QL.info("Testing consistency between cap, floor and collar...");

        final Date startDate = termStructure.currentLink().referenceDate();
        final double[] rates = { 0.03, 0.04, 0.05, 0.06, 0.07 };
        for (final int length : LENGTHS) {
            for (final double capRate : rates) {
                for (final double floorRate : rates) {
                    for (final double vol : VOLS) {
                        final Leg leg = makeLeg(startDate, length);
                        final CapFloor cap = makeCapFloor(CapFloor.Type.Cap, leg, capRate, vol);
                        final CapFloor floor = makeCapFloor(CapFloor.Type.Floor, leg, floorRate, vol);
                        final CapFloor collar =
                                new CapFloor(CapFloor.Type.Collar, leg, List.of(capRate), List.of(floorRate));
                        collar.setPricingEngine(makeEngine(vol));

                        final String what =
                                length + "Y, cap " + capRate + ", floor " + floorRate + ", volatility " + vol;
                        assertEquals("collar, " + what, cap.NPV() - floor.NPV(), collar.NPV(), 1e-10);

                        // C++ gets here only after a failure of the check above
                        for (final CapFloor whole : new CapFloor[] { cap, floor, collar }) {
                            double sum = 0.0;
                            for (int m = 0; m < length * 2; m++) {
                                final CapFloor optionlet = whole.optionlet(m);
                                optionlet.setPricingEngine(makeEngine(vol));
                                sum += optionlet.NPV();
                            }
                            assertTight("sum of the optionlets of the " + whole.type() + ", " + what, whole.NPV(),
                                    sum, 1e-10);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testParity() {
        QL.info("Testing cap/floor parity...");

        final Date startDate = termStructure.currentLink().referenceDate();
        for (final int length : LENGTHS) {
            for (final double strike : new double[] { 0., 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                for (final double vol : VOLS) {
                    final Leg leg = makeLeg(startDate, length);
                    final double cap = makeCapFloor(CapFloor.Type.Cap, leg, strike, vol).NPV();
                    final double floor = makeCapFloor(CapFloor.Type.Floor, leg, strike, vol).NPV();
                    assertEquals("put/call parity, " + length + "Y at " + strike + ", volatility " + vol,
                            makeSwap(makeSchedule(startDate, length), strike).NPV(), cap - floor, 1.0e-10);
                }
            }
        }
    }

    @Test
    public void testATMRate() {
        QL.info("Testing cap/floor ATM rate...");

        final Date startDate = termStructure.currentLink().referenceDate();
        for (final int length : LENGTHS) {
            final Leg leg = makeLeg(startDate, length);
            final Schedule schedule = makeSchedule(startDate, length);
            for (final double strike : new double[] { 0., 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                for (final double vol : VOLS) {
                    final YieldTermStructure curve = termStructure.currentLink();
                    final double cap = makeCapFloor(CapFloor.Type.Cap, leg, strike, vol).atmRate(curve);
                    final double floor = makeCapFloor(CapFloor.Type.Floor, leg, strike, vol).atmRate(curve);
                    assertEquals("ATM rate of the floor, " + length + "Y", cap, floor, 1.0e-10);
                    assertEquals("swap at the ATM rate, " + length + "Y", 0.0, makeSwap(schedule, floor).NPV(),
                            1.0e-10);
                }
            }
        }
    }

    @Test
    public void testImpliedVolatility() {
        QL.info("Testing implied term volatility for cap and floor...");

        final int maxEvaluations = 100;
        final double tolerance = 1.0e-8;
        int solved = 0;

        for (final int length : new int[] { 1, 5, 10 }) {
            final Leg leg = makeLeg(settlement, length);
            for (final CapFloor.Type type : new CapFloor.Type[] { CapFloor.Type.Cap, CapFloor.Type.Floor }) {
                for (final double strike : new double[] { 0.02, 0.03, 0.04 }) {
                    final CapFloor capfloor = makeCapFloor(type, leg, strike, 0.0);
                    for (final double r : new double[] { 0.02, 0.03, 0.04, 0.05, 0.06, 0.07 }) {
                        for (final double v : new double[] { 0.01, 0.05, 0.10, 0.20, 0.30, 0.70, 0.90 }) {
                            termStructure.linkTo(Utilities.flatRate(settlement, r, new Actual360()));
                            capfloor.setPricingEngine(makeEngine(v));

                            final String what =
                                    length + "Y " + type + " at " + strike + ", rate " + r + ", volatility " + v;
                            final double value = capfloor.NPV();
                            final double implVol;
                            try {
                                implVol = capfloor.impliedVolatility(value, termStructure, 0.10, tolerance,
                                        maxEvaluations, 10.0e-7, 4.0, VolatilityType.ShiftedLognormal, 0.0);
                            } catch (final RuntimeException e) {
                                // no bracket: fine if the volatility does not matter
                                capfloor.setPricingEngine(makeEngine(0.0));
                                assertEquals("implied vol failure, " + what + ": " + e.getMessage(), value,
                                        capfloor.NPV(), tolerance);
                                continue;
                            }
                            ++solved;
                            if (Math.abs(implVol - v) > tolerance) {
                                // the difference might not matter
                                capfloor.setPricingEngine(makeEngine(implVol));
                                assertEquals("implied vol " + implVol + ", " + what, value, capfloor.NPV(),
                                        tolerance);
                            }
                        }
                    }
                }
            }
        }
        assertTrue("only " + solved + " volatilities found", solved > 600);
    }

    /** The cap and the floor of the tests with stored values. */
    private CapFloor[] cachedCapFloor() {
        new Settings().setEvaluationDate(new Date(14, Month.March, 2002));
        termStructure.linkTo(Utilities.flatRate(new Date(18, Month.March, 2002), 0.05, new Actual360()));
        final Leg leg = makeLeg(termStructure.currentLink().referenceDate(), 20);
        return new CapFloor[] { makeCapFloor(CapFloor.Type.Cap, leg, 0.07, 0.20),
                makeCapFloor(CapFloor.Type.Floor, leg, 0.03, 0.20) };
    }

    @Test
    public void testCachedValue() {
        QL.info("Testing Black cap/floor price against cached values...");

        CapFloor[] options = cachedCapFloor();
        assertEquals("cap, par coupons", 6.87570026732, options[0].NPV(), 1.0e-11);
        assertEquals("floor, par coupons", 2.65812927959, options[1].NPV(), 1.0e-11);

        IborCoupon.Settings.getInstance().createIndexedCoupons();
        options = cachedCapFloor();
        assertEquals("cap, indexed coupons", 6.87630307745, options[0].NPV(), 1.0e-11);
        assertEquals("floor, indexed coupons", 2.65796764715, options[1].NPV(), 1.0e-11);
    }

    @Test
    public void testCachedValueFromOptionLets() {
        QL.info("Testing Black cap/floor price as a sum of optionlets prices against cached values...");

        final double[][] cached = { { 6.87570026732, 2.65812927959 }, { 6.87630307745, 2.65796764715 } };
        for (int coupons = 0; coupons < cached.length; ++coupons) {
            if (coupons == 1) {
                IborCoupon.Settings.getInstance().createIndexedCoupons();
            }
            final CapFloor[] options = cachedCapFloor();
            for (int i = 0; i < options.length; ++i) {
                final double[] prices = (double[]) options[i].result("optionletsPrice");
                assertEquals("number of optionlets", 40, prices.length);
                double sum = 0.0;
                for (final double price : prices) {
                    sum += price;
                }
                assertEquals("sum of the optionlets, " + options[i].type(), cached[coupons][i], sum, 1.0e-11);
            }
        }
    }

    @Test
    public void testOptionLetsDelta() {
        QL.info("Testing Black caplet/floorlet delta coefficients against finite difference values...");
        checkOptionletsDelta(makeEngine(0.20));
    }

    @Test
    public void testBachelierOptionLetsDelta() {
        QL.info("Testing Bachelier caplet/floorlet delta coefficients against finite difference values...");
        checkOptionletsDelta(makeBachelierEngine(0.01));
    }

    private void checkOptionletsDelta(final PricingEngine engine) {
        new Settings().setEvaluationDate(new Date(14, Month.March, 2002));
        final YieldTermStructure baseCurve =
                Utilities.flatRate(new Date(18, Month.March, 2002), 0.05, new Actual360());
        final double eps = 1.0e-6;
        final SimpleQuote spread = new SimpleQuote(0.0);
        termStructure.linkTo(new ZeroSpreadedTermStructure(new Handle<YieldTermStructure>(baseCurve),
                new Handle<Quote>(spread), Compounding.Continuous, Frequency.NoFrequency));
        final Leg leg = makeLeg(termStructure.currentLink().referenceDate(), 20);

        for (final CapFloor.Type type : new CapFloor.Type[] { CapFloor.Type.Cap, CapFloor.Type.Floor }) {
            final CapFloor option = new CapFloor(type, leg, List.of(0.05));
            option.setPricingEngine(engine);
            spread.setValue(0.0);
            final double[] analytic = ((double[]) option.result("optionletsDelta")).clone();

            // prices undiscounted, so that only the forward rate moves
            final double[][] prices = new double[2][];
            final double[][] forwards = new double[2][];
            for (int k = 0; k < 2; ++k) {
                spread.setValue(k == 0 ? eps : -eps);
                prices[k] = ((double[]) option.result("optionletsPrice")).clone();
                forwards[k] = ((double[]) option.result("optionletsAtmForward")).clone();
                final double[] discounts = (double[]) option.result("optionletsDiscountFactor");
                for (int n = 0; n < prices[k].length; ++n) {
                    prices[k][n] /= discounts[n];
                }
            }
            assertEquals("number of optionlets", 40, analytic.length);
            for (int n = 0; n < analytic.length; ++n) {
                final FloatingRateCoupon c = (FloatingRateCoupon) option.floatingLeg().get(n);
                final double accrualFactor = c.nominal() * c.accrualPeriod() * c.gearing();
                // C++ takes zero for the first caplet, which is worth nothing at the money
                final double numerical = n == 0 && type == CapFloor.Type.Cap ? 0.0
                        : (prices[0][n] - prices[1][n]) / (forwards[0][n] - forwards[1][n]) / accrualFactor;
                assertEquals("delta of optionlet " + n + ", " + type, numerical, analytic[n], 1.0e-6);
            }
        }
    }

    @Test
    public void testInspectors() {
        final Leg leg = makeLeg(settlement, 2);
        final List<Double> strikes = new ArrayList<Double>(List.of(0.04, 0.05));
        final CapFloor cap = new CapFloor(CapFloor.Type.Cap, leg, strikes);
        assertEquals("the caller's strikes", 2, strikes.size());
        assertEquals(List.of(0.04, 0.05, 0.05, 0.05), cap.capRates());
        assertEquals(leg.get(3), cap.lastFloatingRateCoupon());
        assertEquals(List.of(0.05), cap.optionlet(1).capRates());
        assertThrows(LibraryException.class, () -> cap.optionlet(4));

        // expired when the last payment has occurred on the evaluation date, whatever curve there is
        final Date lastPayment = leg.get(3).date();
        new Settings().setEvaluationDate(lastPayment.sub(1));
        assertFalse(cap.isExpired());
        final CapFloor withCurve = new CapFloor(CapFloor.Type.Cap, leg, new ArrayList<Double>(List.of(0.04)),
                new Handle<YieldTermStructure>(Utilities.flatRate(lastPayment, 0.05, new Actual360())), null);
        assertFalse(withCurve.isExpired());
        new Settings().setEvaluationDate(lastPayment);
        assertTrue(cap.isExpired());
    }
}
