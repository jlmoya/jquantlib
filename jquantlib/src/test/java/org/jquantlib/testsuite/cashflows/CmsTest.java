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

package org.jquantlib.testsuite.cashflows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.CappedFlooredCmsCoupon;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.cashflow.NumericHaganPricer;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.MakeCms;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarket;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarketCalibration;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarketCalibration.CalibrationType;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Port of {@code test-suite/cms.cpp}: CMS coupons and swaps with lognormal volatilities. {@link CmsNormalTest} has the
 * same cases with normal volatilities.
 */
public class CmsTest {

    public CmsTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    private static final class CommonVars {

        final RelinkableHandle<YieldTermStructure> termStructure = new RelinkableHandle<YieldTermStructure>();
        IborIndex iborIndex;
        Handle<SwaptionVolatilityStructure> atmVol;
        Handle<SwaptionVolatilityStructure> sabrVolCube1;
        Handle<SwaptionVolatilityStructure> sabrVolCube2;

        List<GFunctionFactory.YieldCurveModel> yieldCurveModels;
        List<CmsCouponPricer> numericalPricers;
        List<CmsCouponPricer> analyticPricers;

        CommonVars() {
            final Calendar calendar = new Target();

            final Date referenceDate = calendar.adjust(Date.todaysDate());
            new Settings().setEvaluationDate(referenceDate);

            // Flat 5% Actual/365F discount/forwarding curve.
            termStructure.linkTo(new FlatForward(referenceDate, 0.05, new Actual365Fixed()));

            // ATM swaption-vol matrix (mirrors C++ cms.cpp:76-96).
            final List<Period> atmOptionTenors = Arrays.asList(
                    new Period(1, TimeUnit.Months),
                    new Period(6, TimeUnit.Months),
                    new Period(1, TimeUnit.Years),
                    new Period(5, TimeUnit.Years),
                    new Period(10, TimeUnit.Years),
                    new Period(30, TimeUnit.Years));
            final List<Period> atmSwapTenors = Arrays.asList(
                    new Period(1, TimeUnit.Years),
                    new Period(5, TimeUnit.Years),
                    new Period(10, TimeUnit.Years),
                    new Period(30, TimeUnit.Years));

            final Matrix m = new Matrix(atmOptionTenors.size(), atmSwapTenors.size());
            m.set(0, 0, 0.1300); m.set(0, 1, 0.1560); m.set(0, 2, 0.1390); m.set(0, 3, 0.1220);
            m.set(1, 0, 0.1440); m.set(1, 1, 0.1580); m.set(1, 2, 0.1460); m.set(1, 3, 0.1260);
            m.set(2, 0, 0.1600); m.set(2, 1, 0.1590); m.set(2, 2, 0.1470); m.set(2, 3, 0.1290);
            m.set(3, 0, 0.1640); m.set(3, 1, 0.1470); m.set(3, 2, 0.1370); m.set(3, 3, 0.1220);
            m.set(4, 0, 0.1400); m.set(4, 1, 0.1300); m.set(4, 2, 0.1250); m.set(4, 3, 0.1100);
            m.set(5, 0, 0.1130); m.set(5, 1, 0.1090); m.set(5, 2, 0.1070); m.set(5, 3, 0.0930);

            atmVol = new Handle<SwaptionVolatilityStructure>(
                    new SwaptionVolatilityMatrix(calendar,
                            BusinessDayConvention.Following,
                            atmOptionTenors, atmSwapTenors,
                            m, new Actual365Fixed(),
                            false, /*VolatilityType.ShiftedLognormal*/
                            org.jquantlib.model.VolatilityType.ShiftedLognormal,
                            /*shifts*/ (Matrix) null));

            iborIndex = new Euribor6M(termStructure);
            buildVolCubes();

            // Five yield-curve-model slots (last one == LinearTsr; mirrors
            // C++ cms.cpp:220-224).
            yieldCurveModels = Arrays.asList(
                    GFunctionFactory.YieldCurveModel.Standard,
                    GFunctionFactory.YieldCurveModel.ExactYield,
                    GFunctionFactory.YieldCurveModel.ParallelShifts,
                    GFunctionFactory.YieldCurveModel.NonParallelShifts,
                    GFunctionFactory.YieldCurveModel.NonParallelShifts);

            final Handle<Quote> zeroMeanRev = new Handle<Quote>(new SimpleQuote(0.0));

            numericalPricers = new ArrayList<>();
            analyticPricers = new ArrayList<>();
            for (int j = 0; j < yieldCurveModels.size(); ++j) {
                if (j < yieldCurveModels.size() - 1) {
                    numericalPricers.add(new NumericHaganPricer(atmVol, yieldCurveModels.get(j), zeroMeanRev));
                } else {
                    numericalPricers.add(new LinearTsrPricer(atmVol, zeroMeanRev));
                }
                analyticPricers.add(new AnalyticHaganPricer(atmVol, yieldCurveModels.get(j), zeroMeanRev));
            }
        }

        private void buildVolCubes() {
            final List<Period> optionTenors = Arrays.asList(new Period(1, TimeUnit.Years),
                    new Period(10, TimeUnit.Years), new Period(30, TimeUnit.Years));
            final List<Period> swapTenors = Arrays.asList(new Period(2, TimeUnit.Years),
                    new Period(10, TimeUnit.Years), new Period(30, TimeUnit.Years));
            final List<Double> strikeSpreads = Arrays.asList(-0.020, -0.005, 0.000, 0.005, 0.020);
            final double[][] spreads = {
                    { 0.0599, 0.0049, 0.0000, -0.0001, 0.0127 },
                    { 0.0729, 0.0086, 0.0000, -0.0024, 0.0098 },
                    { 0.0738, 0.0102, 0.0000, -0.0039, 0.0065 },
                    { 0.0465, 0.0063, 0.0000, -0.0032, -0.0010 },
                    { 0.0558, 0.0084, 0.0000, -0.0050, -0.0057 },
                    { 0.0576, 0.0083, 0.0000, -0.0043, -0.0014 },
                    { 0.0437, 0.0059, 0.0000, -0.0030, -0.0006 },
                    { 0.0533, 0.0078, 0.0000, -0.0045, -0.0046 },
                    { 0.0545, 0.0079, 0.0000, -0.0042, -0.0020 } };
            final List<List<Handle<Quote>>> volSpreads = new ArrayList<>();
            final List<List<Handle<Quote>>> guess = new ArrayList<>();
            for (final double[] row : spreads) {
                volSpreads.add(quotes(row));
                guess.add(quotes(0.2, 0.5, 0.4, 0.0));
            }
            final SwapIndex swapIndexBase = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), termStructure);
            final SwapIndex shortSwapIndexBase = new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), termStructure);
            final boolean vegaWeightedSmileFit = false;

            sabrVolCube2 = new Handle<SwaptionVolatilityStructure>(new InterpolatedSwaptionVolatilityCube(atmVol,
                    optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                    vegaWeightedSmileFit));
            sabrVolCube2.currentLink().enableExtrapolation();

            final boolean[] isParameterFixed = { false, true, false, false };
            final boolean isAtmCalibrated = false;
            sabrVolCube1 = new Handle<SwaptionVolatilityStructure>(new SabrSwaptionVolatilityCube(atmVol,
                    optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                    vegaWeightedSmileFit, guess, isParameterFixed, isAtmCalibrated));
            sabrVolCube1.currentLink().enableExtrapolation();
        }

        private static List<Handle<Quote>> quotes(final double... values) {
            final List<Handle<Quote>> quotes = new ArrayList<>();
            for (final double value : values) {
                quotes.add(new Handle<Quote>(new SimpleQuote(value)));
            }
            return quotes;
        }
    }

    private static Matrix filled(final int rows, final int columns, final double x) {
        return new Matrix(rows, columns).fill(x);
    }

    @Test
    public void testCmsMarketCalibration() {
        final CommonVars vars = new CommonVars();
        final SabrSwaptionVolatilityCube sabrCube = (SabrSwaptionVolatilityCube) vars.sabrVolCube1.currentLink();
        final List<Period> swapLengths = Arrays.asList(new Period(1, TimeUnit.Years), new Period(5, TimeUnit.Years),
                new Period(10, TimeUnit.Years), new Period(20, TimeUnit.Years));
        final List<SwapIndex> swapIndexes =
                List.of(new EuriborSwapIsdaFixA(sabrCube.swapTenors().get(0), vars.termStructure));
        final List<List<Handle<Quote>>> bidAskSpreads = List.of(CommonVars.quotes(0.01, 0.011),
                CommonVars.quotes(0.012, 0.013), CommonVars.quotes(0.014, 0.015), CommonVars.quotes(0.016, 0.017));
        final CmsMarket cmsMarket = new CmsMarket(swapLengths, swapIndexes, vars.iborIndex, bidAskSpreads,
                List.of(vars.analyticPricers.get(0)), vars.termStructure);
        final Matrix weights = filled(4, 1, 1.0);
        final EndCriteria endCriteria = new EndCriteria(20, 10, 1e-6, 1e-6, 1e-6);
        final OptimizationMethod method = new LevenbergMarquardt(1e-8, 1e-8, 1e-8);

        assertEquals(0.5, CmsMarketCalibration.betaTransformDirect(CmsMarketCalibration.betaTransformInverse(0.5)),
                0.5e-14);
        assertEquals(0.000001, CmsMarketCalibration.betaTransformDirect(20.0), 0.0);
        assertEquals(0.000001, CmsMarketCalibration.betaTransformDirect(-20.0), 0.0);
        assertEquals(0.01,
                CmsMarketCalibration.reversionTransformDirect(CmsMarketCalibration.reversionTransformInverse(0.01)),
                1e-16);

        final Array guess = new Array(new double[] { 0.5, 0.01 });
        for (final CalibrationType calibrationType : CalibrationType.values()) {
            final CmsMarketCalibration calibration =
                    new CmsMarketCalibration(vars.sabrVolCube1, cmsMarket, weights, calibrationType);
            final Array result = calibration.compute(endCriteria, method, guess, false);
            assertEquals(2, result.size());
            assertTrue(calibrationType + ", beta " + result.get(0), result.get(0) > 0.0 && result.get(0) < 1.0);
            assertTrue(calibrationType + ", mean reversion " + result.get(1), result.get(1) >= 0.0);
            assertTrue(calibrationType + ", error " + calibration.error(), calibration.error() < 1.0);
        }

        final CmsMarketCalibration fixedCalibration =
                new CmsMarketCalibration(vars.sabrVolCube1, cmsMarket, weights, CalibrationType.OnSpread);
        final Array fixedResult = fixedCalibration.compute(endCriteria, method, guess, true);
        assertEquals(2, fixedResult.size());
        assertEquals(guess.get(1), fixedResult.get(1), 0.0);

        final Matrix matrixGuess = filled(4, 1, 0.5);
        final Matrix matrixResult = fixedCalibration.compute(endCriteria, method, matrixGuess, true, 0.01);
        assertEquals(4, matrixResult.rows());
        assertEquals(2, matrixResult.columns());
        assertEquals(0.01, matrixResult.get(0, 1), 0.0);

        final Matrix freeMatrixResult =
                fixedCalibration.compute(endCriteria, new Simplex(0.1), matrixGuess, false, 0.01);
        assertEquals(4, freeMatrixResult.rows());
        assertEquals(2, freeMatrixResult.columns());

        final Matrix parametricGuess = filled(3, 1, 0.5);
        parametricGuess.set(2, 0, 0.1);
        final Matrix parametricResult =
                fixedCalibration.computeParametric(endCriteria, method, parametricGuess, true, 0.01);
        assertEquals(3, parametricResult.rows());
        assertEquals(2, parametricResult.columns());
        assertEquals(0.01, parametricResult.get(0, 1), 0.0);

        final Matrix freeParametricResult =
                fixedCalibration.computeParametric(endCriteria, method, parametricGuess, false, 0.01);
        assertEquals(3, freeParametricResult.rows());
        assertEquals(2, freeParametricResult.columns());
        assertTrue("mean reversion " + freeParametricResult.get(0, 1), freeParametricResult.get(0, 1) >= 0.0);

        assertThrows(LibraryException.class, () -> new CmsMarketCalibration(vars.sabrVolCube1, cmsMarket,
                filled(2, 1, 1.0), CalibrationType.OnSpread));
        assertThrows(LibraryException.class, () -> new CmsMarketCalibration(vars.sabrVolCube1, cmsMarket,
                filled(1, 2, 1.0), CalibrationType.OnSpread));
        assertThrows(LibraryException.class,
                () -> fixedCalibration.compute(endCriteria, method, new Array(1).fill(0.5), false));
        assertThrows(LibraryException.class,
                () -> fixedCalibration.compute(endCriteria, method, filled(5, 1, 0.5), true, 0.01));
        assertThrows(LibraryException.class,
                () -> fixedCalibration.computeParametric(endCriteria, method, filled(2, 1, 0.5), true, 0.01));
    }

    /** No exception from a cube that nobody asked for a volatility before. */
    @Test
    public void testSabrCubeRecalibrationInitializesLazily() {
        final SabrSwaptionVolatilityCube sabrCube =
                (SabrSwaptionVolatilityCube) new CommonVars().sabrVolCube1.currentLink();
        final double[] beta = new double[sabrCube.optionTenors().size()];
        Arrays.fill(beta, 0.5);
        sabrCube.recalibration(beta, sabrCube.swapTenors().get(0));
    }

    /** The numerical and the analytic Hagan pricer agree on a coupon in 20 years when the volatility has no smile. */
    @Test
    public void testFairRate() {
        final CommonVars vars = new CommonVars();

        final SwapIndex swapIndex = new SwapIndex("EuriborSwapIsdaFixA",
                new Period(10, TimeUnit.Years),
                vars.iborIndex.fixingDays(),
                vars.iborIndex.currency(),
                vars.iborIndex.fixingCalendar(),
                new Period(1, TimeUnit.Years),
                BusinessDayConvention.Unadjusted,
                vars.iborIndex.dayCounter(),
                vars.iborIndex);

        final Date startDate = vars.termStructure.currentLink().referenceDate().add(new Period(20, TimeUnit.Years));
        final Date paymentDate = startDate.add(new Period(1, TimeUnit.Years));
        final Date endDate = paymentDate;
        final double nominal = 1.0;
        final double gearing = 1.0;
        final double spread = 0.0;

        final CappedFlooredCmsCoupon coupon = new CappedFlooredCmsCoupon(paymentDate, nominal,
                startDate, endDate,
                swapIndex.fixingDays(), swapIndex,
                gearing, spread,
                Constants.NULL_REAL, Constants.NULL_REAL,
                startDate, endDate,
                vars.iborIndex.dayCounter());

        for (int j = 0; j < vars.yieldCurveModels.size(); ++j) {
            vars.numericalPricers.get(j).setSwaptionVolatility(vars.atmVol);
            coupon.setPricer(vars.numericalPricers.get(j));
            final double rate0 = coupon.rate();

            vars.analyticPricers.get(j).setSwaptionVolatility(vars.atmVol);
            coupon.setPricer(vars.analyticPricers.get(j));
            final double rate1 = coupon.rate();

            final double difference = Math.abs(rate1 - rate0);
            final double tol = 2.0e-4;
            final boolean linearTsr = j == vars.yieldCurveModels.size() - 1;

            if (difference > tol) {
                fail("\nCoupon payment date: " + paymentDate
                        + "\nCoupon start date:   " + startDate
                        + "\nCoupon gearing:      " + gearing
                        + "\nCoupon swap index:   " + swapIndex.name()
                        + "\nCoupon spread:       " + spread
                        + "\nCoupon DayCounter:   " + vars.iborIndex.dayCounter()
                        + "\nYieldCurve Model:    " + vars.yieldCurveModels.get(j)
                        + "\nNumerical Pricer:    " + rate0
                        + (linearTsr ? " (Linear TSR Model)" : "")
                        + "\nAnalytic Pricer:     " + rate1
                        + "\ndifference:          " + difference
                        + "\ntolerance:           " + tol);
            }
        }
    }

    /** The numerical and the analytic Hagan pricer agree on CMS swaps when the volatility has no smile. */
    @Test
    public void testCmsSwap() {
        final CommonVars vars = new CommonVars();

        final SwapIndex swapIndex = new SwapIndex("EuriborSwapIsdaFixA",
                new Period(10, TimeUnit.Years),
                vars.iborIndex.fixingDays(),
                vars.iborIndex.currency(),
                vars.iborIndex.fixingCalendar(),
                new Period(1, TimeUnit.Years),
                BusinessDayConvention.Unadjusted,
                vars.iborIndex.dayCounter(),
                vars.iborIndex);

        final double spread = 0.0;
        final int[] swapLengths = { 1, 5, 6, 10 };
        final int n = swapLengths.length;
        final Swap[] cms = new Swap[n];
        for (int i = 0; i < n; ++i) {
            // no cap, floor; no gearing
            cms[i] = new MakeCms(new Period(swapLengths[i], TimeUnit.Years),
                    swapIndex,
                    vars.iborIndex, spread,
                    new Period(10, TimeUnit.Days)).value();
        }

        for (int j = 0; j < vars.yieldCurveModels.size(); ++j) {
            vars.numericalPricers.get(j).setSwaptionVolatility(vars.atmVol);
            vars.analyticPricers.get(j).setSwaptionVolatility(vars.atmVol);
            for (int sl = 0; sl < n; ++sl) {
                CashFlows.setCouponPricer(cms[sl].leg(0), vars.numericalPricers.get(j));
                final double priceNum = cms[sl].NPV();
                CashFlows.setCouponPricer(cms[sl].leg(0), vars.analyticPricers.get(j));
                final double priceAn = cms[sl].NPV();

                final double difference = Math.abs(priceNum - priceAn);
                final double tol = 2.0e-4;
                final boolean linearTsr = j == vars.yieldCurveModels.size() - 1;
                if (difference > tol) {
                    fail("\nLength in Years:  " + swapLengths[sl]
                            + "\nswap index:       " + swapIndex.name()
                            + "\nibor index:       " + vars.iborIndex.name()
                            + "\nspread:           " + spread
                            + "\nYieldCurve Model: " + vars.yieldCurveModels.get(j)
                            + "\nNumerical Pricer: " + priceNum
                            + (linearTsr ? " (Linear TSR Model)" : "")
                            + "\nAnalytic Pricer:  " + priceAn
                            + "\ndifference:       " + difference
                            + "\ntolerance:        " + tol);
                }
            }
        }
    }

    /** Put-call parity of capped and floored coupons, also with the smile of two volatility cubes. */
    @Test
    public void testParity() {
        final CommonVars vars = new CommonVars();

        final List<Handle<SwaptionVolatilityStructure>> swaptionVols =
                Arrays.asList(vars.atmVol, vars.sabrVolCube1, vars.sabrVolCube2);

        final SwapIndex swapIndex =
                new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), vars.iborIndex.termStructure());

        final Date startDate = vars.termStructure.currentLink().referenceDate().add(new Period(20, TimeUnit.Years));
        final Date paymentDate = startDate.add(new Period(1, TimeUnit.Years));
        final Date endDate = paymentDate;
        final double nominal = 1.0;
        final double infiniteCap = Constants.NULL_REAL;
        final double infiniteFloor = Constants.NULL_REAL;
        final double gearing = 1.0;
        final double spread = 0.0;
        final double discount = vars.termStructure.currentLink().discount(paymentDate);

        final CappedFlooredCmsCoupon swaplet = new CappedFlooredCmsCoupon(
                paymentDate, nominal,
                startDate, endDate,
                swapIndex.fixingDays(), swapIndex,
                gearing, spread,
                infiniteCap, infiniteFloor,
                startDate, endDate,
                vars.iborIndex.dayCounter());

        for (double strike = 0.02; strike < 0.12; strike += 0.05) {
            final CappedFlooredCmsCoupon caplet = new CappedFlooredCmsCoupon(
                    paymentDate, nominal,
                    startDate, endDate,
                    swapIndex.fixingDays(), swapIndex,
                    gearing, spread,
                    strike, infiniteFloor,
                    startDate, endDate,
                    vars.iborIndex.dayCounter());
            final CappedFlooredCmsCoupon floorlet = new CappedFlooredCmsCoupon(
                    paymentDate, nominal,
                    startDate, endDate,
                    swapIndex.fixingDays(), swapIndex,
                    gearing, spread,
                    infiniteCap, strike,
                    startDate, endDate,
                    vars.iborIndex.dayCounter());

            for (final Handle<SwaptionVolatilityStructure> swaptionVol : swaptionVols) {
                for (int j = 0; j < vars.yieldCurveModels.size(); ++j) {
                    vars.numericalPricers.get(j).setSwaptionVolatility(swaptionVol);
                    vars.analyticPricers.get(j).setSwaptionVolatility(swaptionVol);
                    final List<CmsCouponPricer> pricers = Arrays.asList(
                            vars.numericalPricers.get(j), vars.analyticPricers.get(j));
                    for (int k = 0; k < pricers.size(); ++k) {
                        swaplet.setPricer(pricers.get(k));
                        caplet.setPricer(pricers.get(k));
                        floorlet.setPricer(pricers.get(k));
                        final double swapletPrice = swaplet.price(vars.termStructure)
                                + nominal * swaplet.accrualPeriod() * strike * discount;
                        final double capletPrice = caplet.price(vars.termStructure);
                        final double floorletPrice = floorlet.price(vars.termStructure);
                        final double difference = Math.abs(capletPrice + floorletPrice - swapletPrice);
                        final boolean linearTsr = k == 0 && j == vars.yieldCurveModels.size() - 1;
                        final double tol = linearTsr ? 1.0e-7 : 2.0e-5;
                        if (difference > tol) {
                            fail("\nCoupon payment date: " + paymentDate
                                    + "\nCoupon start date:   " + startDate
                                    + "\nCoupon gearing:      " + gearing
                                    + "\nCoupon swap index:   " + swapIndex.name()
                                    + "\nCoupon spread:       " + spread
                                    + "\nstrike:              " + strike
                                    + "\nCoupon DayCounter:   " + vars.iborIndex.dayCounter()
                                    + "\nYieldCurve Model:    " + vars.yieldCurveModels.get(j)
                                    + (k == 0 ? "\nNumerical Pricer" : "\nAnalytic Pricer")
                                    + (linearTsr ? " (Linear TSR Model)" : "")
                                    + "\nSwaplet price:       " + swapletPrice
                                    + "\nCaplet price:        " + capletPrice
                                    + "\nFloorlet price:      " + floorletPrice
                                    + "\ndifference:          " + difference
                                    + "\ntolerance:           " + tol);
                        }
                    }
                }
            }
        }
    }
}
