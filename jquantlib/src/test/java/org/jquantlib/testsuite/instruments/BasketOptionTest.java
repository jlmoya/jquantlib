/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.instruments.Option.Type.Call;
import static org.jquantlib.instruments.Option.Type.Put;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.volatility.SviSmileSection;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.BasketPayoff;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.MinBasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.SpreadBasketPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.annotation.Spread;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.SobolBrownianBridgeRsg;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.statistics.IncrementalStatistics;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.basket.BjerksundStenslandSpreadEngine;
import org.jquantlib.pricingengines.basket.ChoiBasketEngine;
import org.jquantlib.pricingengines.basket.DengLiZhouBasketEngine;
import org.jquantlib.pricingengines.basket.Fd2dBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.FdndimBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.GaussianCopulaSpreadEngine;
import org.jquantlib.pricingengines.basket.KirkEngine;
import org.jquantlib.pricingengines.basket.MCEuropeanBasketEngine;
import org.jquantlib.pricingengines.basket.MCEuropeanBasketEngineLowDiscrepancy;
import org.jquantlib.pricingengines.basket.MakeMCAmericanBasketEngine;
import org.jquantlib.pricingengines.basket.MakeMCEuropeanBasketEngine;
import org.jquantlib.pricingengines.basket.OperatorSplittingSpreadEngine;
import org.jquantlib.pricingengines.basket.OperatorSplittingSpreadEngine.Order;
import org.jquantlib.pricingengines.basket.PearsonSpreadEngine;
import org.jquantlib.pricingengines.basket.SingleFactorBsmBasketEngine;
import org.jquantlib.pricingengines.basket.SingleFactorBsmBasketEngine.SumExponentialsRootSolver;
import org.jquantlib.pricingengines.basket.SingleFactorBsmBasketEngine.SumExponentialsRootSolver.Strategy;
import org.jquantlib.pricingengines.basket.SpreadBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.StulzEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.processes.BlackProcess;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.BlackScholesProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.PiecewiseBlackVarianceSurface;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

/**
 * Port of the C++ test-suite/basketoption.cpp.
 */
public class BasketOptionTest {

    private static final DayCounter ACT_360 = new Actual360();
    private static final DayCounter ACT_365 = new Actual365Fixed();
    private static final double EPSILON = Constants.QL_EPSILON;

    private enum Basket { Min, Max, Spread }

    private record TwoAssets(Basket basket, Option.Type type, double strike, double s1, double s2, double q1,
            double q2, double r, double t, double v1, double v2, double rho, double result, double tol) { }

    private record ThreeAssets(Basket basket, Option.Type type, double strike, double s1, double s2, double s3,
            double r, double t, double v1, double v2, double v3, double rho, double euroValue, double amValue) { }

    private record OneAsset(Option.Type type, double strike, double s, double q, double r, double t, double v,
            double result, double tol) { }

    public BasketOptionTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testEuroTwoValues() {
        final TwoAssets[] values = {
            // data from http://www.maths.ox.ac.uk/~firth/computing/excel.shtml
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.90, 10.898,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.70, 8.483,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.50, 6.844,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 5.531,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.10, 4.413,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.50, 0.70, 0.00, 4.981,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.50, 0.30, 0.00, 4.159,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.50, 0.10, 0.00, 2.597,
                    1.0e-3),
            new TwoAssets(Basket.Min, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.50, 0.10, 0.50, 4.030,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.90, 17.565,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.70, 19.980,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.50, 21.619,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 22.932,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.10, 24.049,
                    1.1e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 80.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 16.508,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 80.0, 80.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 8.049,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 80.0, 120.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 30.141,
                    1.0e-3),
            new TwoAssets(Basket.Max, Call, 100.0, 120.0, 120.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 42.889,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.90, 11.369,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.70, 12.856,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.50, 13.890,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 14.741,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.10, 15.485,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 0.50, 0.30, 0.30, 0.10, 11.893,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 0.25, 0.30, 0.30, 0.10, 8.881,
                    1.0e-3),
            new TwoAssets(Basket.Min, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 2.00, 0.30, 0.30, 0.10, 19.268,
                    1.0e-3),
            new TwoAssets(Basket.Max, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.90, 7.339,
                    1.0e-3),
            new TwoAssets(Basket.Max, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.70, 5.853,
                    1.0e-3),
            new TwoAssets(Basket.Max, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.50, 4.818,
                    1.0e-3),
            new TwoAssets(Basket.Max, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.30, 3.967,
                    1.1e-3),
            new TwoAssets(Basket.Max, Put, 100.0, 100.0, 100.0, 0.00, 0.00, 0.05, 1.00, 0.30, 0.30, 0.10, 3.223,
                    1.0e-3),
            // data from "Option pricing formulas" VB code + spreadsheet
            new TwoAssets(Basket.Min, Call, 98.0, 100.0, 105.0, 0.00, 0.00, 0.05, 0.50, 0.11, 0.16, 0.63, 4.8177,
                    1.0e-4),
            new TwoAssets(Basket.Max, Call, 98.0, 100.0, 105.0, 0.00, 0.00, 0.05, 0.50, 0.11, 0.16, 0.63, 11.6323,
                    1.0e-4),
            new TwoAssets(Basket.Min, Put, 98.0, 100.0, 105.0, 0.00, 0.00, 0.05, 0.50, 0.11, 0.16, 0.63, 2.0376,
                    1.0e-4),
            new TwoAssets(Basket.Max, Put, 98.0, 100.0, 105.0, 0.00, 0.00, 0.05, 0.50, 0.11, 0.16, 0.63, 0.5731,
                    1.0e-4),
            new TwoAssets(Basket.Min, Call, 98.0, 100.0, 105.0, 0.06, 0.09, 0.05, 0.50, 0.11, 0.16, 0.63, 2.9340,
                    1.0e-4),
            new TwoAssets(Basket.Min, Put, 98.0, 100.0, 105.0, 0.06, 0.09, 0.05, 0.50, 0.11, 0.16, 0.63, 3.5224,
                    1.0e-4),
            // data from "Option pricing formulas", E.G. Haug, McGraw-Hill 1998 pag 58
            new TwoAssets(Basket.Max, Call, 98.0, 100.0, 105.0, 0.06, 0.09, 0.05, 0.50, 0.11, 0.16, 0.63, 8.0701,
                    1.0e-4),
            new TwoAssets(Basket.Max, Put, 98.0, 100.0, 105.0, 0.06, 0.09, 0.05, 0.50, 0.11, 0.16, 0.63, 1.2181,
                    1.0e-4),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.20, -0.5, 4.7530,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.20, 0.0, 3.7970,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.20, 0.5, 2.5537,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.25, 0.20, -0.5, 5.4275,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.25, 0.20, 0.0, 4.3712,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.25, 0.20, 0.5, 3.0086,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.25, -0.5, 5.4061,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.25, 0.0, 4.3451,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.1, 0.20, 0.25, 0.5, 2.9723,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.20, -0.5,10.7517,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.20, 0.0, 8.7020,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.20, 0.5, 6.0257,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.25, 0.20, -0.5,12.1941,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.25, 0.20, 0.0, 9.9340,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.25, 0.20, 0.5, 7.0067,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.25, -0.5,12.1483,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.25, 0.0, 9.8780,
                    1.0e-3),
            new TwoAssets(Basket.Spread, Call, 3.0, 122.0, 120.0, 0.0, 0.0, 0.10, 0.5, 0.20, 0.25, 0.5, 6.9284,
                    1.0e-3)
        };
        final Date today = new Settings().evaluationDate().clone();
        for (final TwoAssets v : values) {
            final Handle<YieldTermStructure> rTS = curve(today, v.r(), ACT_360);
            final Handle<BlackVolTermStructure> vol1 = vol(today, v.v1(), ACT_360);
            final Handle<BlackVolTermStructure> vol2 = vol(today, v.v2(), ACT_360);
            final GeneralizedBlackScholesProcess p1;
            final GeneralizedBlackScholesProcess p2;
            final PricingEngine analyticEngine;
            if (v.basket() == Basket.Spread) {
                p1 = new BlackProcess(quote(v.s1()), rTS, vol1);
                p2 = new BlackProcess(quote(v.s2()), rTS, vol2);
                analyticEngine = new KirkEngine(p1, p2, v.rho());
            } else {
                p1 = new BlackScholesMertonProcess(quote(v.s1()), curve(today, v.q1(), ACT_360), rTS, vol1);
                p2 = new BlackScholesMertonProcess(quote(v.s2()), curve(today, v.q2(), ACT_360), rTS, vol2);
                analyticEngine = new StulzEngine(p1, p2, v.rho());
            }
            final PricingEngine mcEngine = new MakeMCEuropeanBasketEngine(
                    array(constantCorrelation(2, v.rho()), p1, p2))
                            .withStepsPerYear(1).withSamples(10000).withSeed(42).value();
            final PricingEngine fdEngine = new Fd2dBlackScholesVanillaEngine(p1, p2, v.rho(), 50, 50, 15);

            final BasketOption option = new BasketOption(payoff(v.basket(), v.type(), v.strike()),
                    new EuropeanExercise(today.add(timeToDays(v.t()))));
            assertEquals("analytic value of " + v, v.result(), npv(option, analyticEngine), v.tol());
            assertEquals("FD value of " + v, v.result(), npv(option, fdEngine), 0.01 * v.result());
            assertEquals("MC value of " + v, v.result(), npv(option, mcEngine), 0.01 * v.s1());
        }
    }

    @Test
    public void testBarraquandThreeValues() {
        final ThreeAssets[] values = {
            // time in months is with 30 days to the month..
            // Table 2
            // not using 4 month case to speed up test
            // Table 3
            new ThreeAssets(Basket.Max, Put, 35.0, 40.0, 40.0, 40.0, 0.05, 1.00, 0.20, 0.30, 0.50, 0.0, 0.00, 0.00),
            new ThreeAssets(Basket.Max, Put, 40.0, 40.0, 40.0, 40.0, 0.05, 1.00, 0.20, 0.30, 0.50, 0.0, 0.13, 0.23),
            new ThreeAssets(Basket.Max, Put, 45.0, 40.0, 40.0, 40.0, 0.05, 1.00, 0.20, 0.30, 0.50, 0.0, 2.26, 5.00),
            new ThreeAssets(Basket.Max, Put, 40.0, 40.0, 40.0, 40.0, 0.05, 4.00, 0.20, 0.30, 0.50, 0.0, 0.25, 0.44),
            new ThreeAssets(Basket.Max, Put, 45.0, 40.0, 40.0, 40.0, 0.05, 4.00, 0.20, 0.30, 0.50, 0.0, 1.55, 5.00),
            new ThreeAssets(Basket.Max, Put, 45.0, 40.0, 40.0, 40.0, 0.05, 7.00, 0.20, 0.30, 0.50, 0.0, 1.41, 5.00),
            new ThreeAssets(Basket.Max, Put, 40.0, 40.0, 40.0, 40.0, 0.05, 7.00, 0.20, 0.30, 0.50, 0.5, 0.91, 1.19)
        };
        final Date today = new Settings().evaluationDate().clone();
        for (final ThreeAssets v : values) {
            final StochasticProcessArray process =
                    array(constantCorrelation(3, v.rho()), threeProcesses(today, v, 0.0));
            final Date exDate = today.add((int) v.t() * 30);

            final BasketOption european = new BasketOption(payoff(v.basket(), v.type(), v.strike()),
                    new EuropeanExercise(exDate));
            final PricingEngine quasiEngine = new MCEuropeanBasketEngineLowDiscrepancy(process,
                    McSimulation.NULL_SAMPLES, 1, false, false, 8091, McSimulation.NULL_TOLERANCE,
                    McSimulation.NULL_SAMPLES, 42);
            assertEquals("European value of " + v, v.euroValue(), npv(european, quasiEngine), 0.01 * v.s1());

            final BasketOption american = new BasketOption(payoff(v.basket(), v.type(), v.strike()),
                    new AmericanExercise(today, exDate));
            final PricingEngine lsmEngine = longstaffSchwartz(process, 500, 1000, 1);
            assertEquals("American value of " + v, v.amValue(), npv(american, lsmEngine), 0.01 * v.s1());
        }
    }

    @Test
    public void testTavellaValues() {
        final ThreeAssets v = new ThreeAssets(Basket.Max, Call, 100, 100, 100, 100, 0.05, 3.00, 0.20, 0.20, 0.20,
                0.0, -999, 18.082);
        final Date today = new Settings().evaluationDate().clone();
        final Matrix correlation = new Matrix(new double[][] {
            { 1.0, -0.25, 0.25 },
            { -0.25, 1.0, 0.3 },
            { 0.25, 0.3, 1.0 } });
        final StochasticProcessArray process = array(correlation, threeProcesses(today, v, 0.1));
        final BasketOption option = new BasketOption(payoff(v.basket(), v.type(), v.strike()),
                new AmericanExercise(today, today.add(timeToDays(v.t()))));
        assertEquals(v.amValue(), npv(option, longstaffSchwartz(process, 20, 10000, 0)), 0.01 * v.s1());
    }

    @Test
    public void testOneDAmericanValues() {
        // Each slice of basketoption.cpp:760-843 reprices with one engine as the quotes change.
        checkOneAsset(52, 10000,
            // type, strike,   spot,    q,    r,    t,  vol,   value, tol
            new OneAsset(Put, 100.00, 80.00, 0.0, 0.06, 0.5, 0.4, 21.6059, 1e-2),
            new OneAsset(Put, 100.00, 85.00, 0.0, 0.06, 0.5, 0.4, 18.0374, 1e-2),
            new OneAsset(Put, 100.00, 90.00, 0.0, 0.06, 0.5, 0.4, 14.9187, 1e-2),
            new OneAsset(Put, 100.00, 95.00, 0.0, 0.06, 0.5, 0.4, 12.2314, 1e-2),
            new OneAsset(Put, 100.00, 100.00, 0.0, 0.06, 0.5, 0.4, 9.9458, 1e-2));
        checkOneAsset(52, 10000,
            new OneAsset(Put, 100.00, 105.00, 0.0, 0.06, 0.5, 0.4, 8.0281, 1e-2),
            new OneAsset(Put, 100.00, 110.00, 0.0, 0.06, 0.5, 0.4, 6.4352, 1e-2),
            new OneAsset(Put, 100.00, 115.00, 0.0, 0.06, 0.5, 0.4, 5.1265, 1e-2),
            new OneAsset(Put, 100.00, 120.00, 0.0, 0.06, 0.5, 0.4, 4.0611, 1e-2),
            // Longstaff Schwartz 1D example
            // use constant and three Laguerre polynomials
            // 100,000 paths and 50 timesteps per year
            new OneAsset(Put, 40.00, 36.00, 0.0, 0.06, 1.0, 0.2, 4.478, 1e-2),
            new OneAsset(Put, 40.00, 36.00, 0.0, 0.06, 2.0, 0.2, 4.840, 1e-2));
        checkOneAsset(52, 10000,
            new OneAsset(Put, 40.00, 36.00, 0.0, 0.06, 1.0, 0.4, 7.101, 1e-2),
            new OneAsset(Put, 40.00, 36.00, 0.0, 0.06, 2.0, 0.4, 8.508, 1e-2),
            new OneAsset(Put, 40.00, 38.00, 0.0, 0.06, 1.0, 0.2, 3.250, 1e-2),
            new OneAsset(Put, 40.00, 38.00, 0.0, 0.06, 2.0, 0.2, 3.745, 1e-2),
            new OneAsset(Put, 40.00, 38.00, 0.0, 0.06, 1.0, 0.4, 6.148, 1e-2),
            new OneAsset(Put, 40.00, 38.00, 0.0, 0.06, 2.0, 0.4, 7.670, 1e-2));
        checkOneAsset(52, 10000,
            new OneAsset(Put, 40.00, 40.00, 0.0, 0.06, 1.0, 0.2, 2.314, 1e-2),
            new OneAsset(Put, 40.00, 40.00, 0.0, 0.06, 2.0, 0.2, 2.885, 1e-2),
            new OneAsset(Put, 40.00, 40.00, 0.0, 0.06, 1.0, 0.4, 5.312, 1e-2),
            new OneAsset(Put, 40.00, 40.00, 0.0, 0.06, 2.0, 0.4, 6.920, 1e-2),
            new OneAsset(Put, 40.00, 42.00, 0.0, 0.06, 1.0, 0.2, 1.617, 1e-2),
            new OneAsset(Put, 40.00, 42.00, 0.0, 0.06, 2.0, 0.2, 2.212, 1e-2));
        checkOneAsset(52, 10000,
            new OneAsset(Put, 40.00, 42.00, 0.0, 0.06, 1.0, 0.4, 4.582, 1e-2),
            new OneAsset(Put, 40.00, 42.00, 0.0, 0.06, 2.0, 0.4, 6.248, 1e-2),
            new OneAsset(Put, 40.00, 44.00, 0.0, 0.06, 1.0, 0.2, 1.110, 1e-2),
            new OneAsset(Put, 40.00, 44.00, 0.0, 0.06, 2.0, 0.2, 1.690, 1e-2),
            new OneAsset(Put, 40.00, 44.00, 0.0, 0.06, 1.0, 0.4, 3.948, 1e-2),
            new OneAsset(Put, 40.00, 44.00, 0.0, 0.06, 2.0, 0.4, 5.647, 1e-2));
    }

    @Test
    public void testOddSamples() {
        checkOneAsset(53, 10001, new OneAsset(Put, 100.00, 80.00, 0.0, 0.06, 0.5, 0.4, 21.6059, 1e-2));
    }

    private static void checkOneAsset(final int timeSteps, final int samples, final OneAsset... values) {
        final Date today = new Settings().evaluationDate().clone();
        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote dividend = new SimpleQuote(0.0);
        final SimpleQuote rate = new SimpleQuote(0.05);
        final SimpleQuote volatility = new SimpleQuote(0.0);
        final StochasticProcessArray process = array(new Matrix(1, 1).fill(1.0),
                new BlackScholesMertonProcess(new Handle<>(spot),
                        new Handle<>(Utilities.flatRate(today, dividend, ACT_360)),
                        new Handle<>(Utilities.flatRate(today, rate, ACT_360)),
                        new Handle<>(Utilities.flatVol(today, volatility, ACT_360))));
        final PricingEngine engine = longstaffSchwartz(process, timeSteps, samples, 0);
        for (final OneAsset v : values) {
            spot.setValue(v.s());
            volatility.setValue(v.v());
            rate.setValue(v.r());
            dividend.setValue(v.q());
            final BasketOption option = new BasketOption(payoff(Basket.Max, v.type(), v.strike()),
                    new AmericanExercise(today, today.add(timeToDays(v.t()))));
            final double calculated = npv(option, engine);
            assertTrue(v + ", calculated " + calculated,
                    Utilities.relativeError(calculated, v.result(), v.s()) <= v.tol());
        }
    }

    @Test
    public void testLocalVolatilitySpreadOption() {
        final Date today = setToday(21, Month.September, 2017);
        final Date maturity = today.add(new Period(3, TimeUnit.Months));
        final Handle<YieldTermStructure> riskFreeRate = curve(today, 0.07, ACT_360);
        final Handle<YieldTermStructure> dividendYield = curve(today, 0.03, ACT_360);
        final Handle<Quote> s1 = quote(100);
        final Handle<Quote> s2 = quote(110);

        final HestonModel hm1 = new HestonModel(
                new HestonProcess(riskFreeRate, dividendYield, s1, 0.09, 1.0, 0.06, 0.6, -0.75));
        final HestonModel hm2 = new HestonModel(
                new HestonProcess(riskFreeRate, dividendYield, s2, 0.1, 2.0, 0.07, 0.8, 0.85));
        final GeneralizedBlackScholesProcess bs1 = new GeneralizedBlackScholesProcess(s1, dividendYield, riskFreeRate,
                new Handle<BlackVolTermStructure>(new HestonBlackVolSurface(hm1)));
        final GeneralizedBlackScholesProcess bs2 = new GeneralizedBlackScholesProcess(s2, dividendYield, riskFreeRate,
                new Handle<BlackVolTermStructure>(new HestonBlackVolSurface(hm2)));

        final BasketOption option =
                new BasketOption(payoff(Basket.Spread, Call, 110.0 - 100.0), new EuropeanExercise(maturity));
        assertEquals(2.561, npv(option, new Fd2dBlackScholesVanillaEngine(bs1, bs2, -0.6, 11, 11, 6, 0,
                FdmSchemeDesc.Hundsdorfer(), true, 0.25)), 0.01);
    }

    @Test
    public void test2DPDEGreeks() {
        final Date today = new Settings().evaluationDate().clone();
        final SimpleQuote spot1 = new SimpleQuote(100);
        final SimpleQuote spot2 = new SimpleQuote(100);
        final Handle<YieldTermStructure> rTS = curve(today, 0.013, ACT_365);
        final Handle<BlackVolTermStructure> vTS = vol(today, 0.2, ACT_365);
        final BlackProcess p1 = new BlackProcess(new Handle<Quote>(spot1), rTS, vTS);
        final BlackProcess p2 = new BlackProcess(new Handle<Quote>(spot2), rTS, vTS);

        final BasketOption option =
                new BasketOption(payoff(Basket.Spread, Call, 0.0), new EuropeanExercise(today.add(1095)));
        option.setPricingEngine(new Fd2dBlackScholesVanillaEngine(p1, p2, 0.5));
        final double calculatedDelta = option.delta();
        final double calculatedGamma = option.gamma();

        option.setPricingEngine(new KirkEngine(p1, p2, 0.5));
        final double eps = 1.0;
        final double npv = option.NPV();
        spot1.setValue(100 + eps);
        spot2.setValue(100 + eps);
        final double npvUp = option.NPV();
        spot1.setValue(100 - eps);
        spot2.setValue(100 - eps);
        final double npvDown = option.NPV();

        assertEquals("delta", (npvUp - npvDown) / (2 * eps), calculatedDelta, 0.0005);
        assertEquals("gamma", (npvUp + npvDown - 2 * npv) / (eps * eps), calculatedGamma, 0.0005);
    }

    @Test
    public void testBjerksundStenslandSpreadEngine() {
        final Date today = setToday(1, Month.March, 2024);
        final Date maturity = today.add(new Period(12, TimeUnit.Months));
        final Handle<YieldTermStructure> r = curve(today, 0.05, ACT_365);
        final PricingEngine engine = new BjerksundStenslandSpreadEngine(
                new BlackProcess(quote(100), r, vol(today, 0.25, ACT_365)),
                new BlackProcess(quote(110), r, vol(today, 0.35, ACT_365)), 0.75);

        final double callNPV =
                npv(new BasketOption(payoff(Basket.Spread, Call, 5), new EuropeanExercise(maturity)), engine);
        final double putNPV =
                npv(new BasketOption(payoff(Basket.Spread, Put, 5), new EuropeanExercise(maturity)), engine);
        assertEquals("put", 17.850835947276213, putNPV, 100 * EPSILON);
        assertEquals("call-put parity", 100 - 110 - 5, (callNPV - putNPV) / r.currentLink().discount(maturity),
                100 * EPSILON);
    }

    @Test
    public void testOperatorSplittingSpreadEngine() {
        final Date today = setToday(1, Month.March, 2025);
        final Date maturity = DayCounter.yearFractionToDate(ACT_365, today, 1.0);
        final Handle<YieldTermStructure> r = curve(today, 0.05, ACT_365);
        final double df = r.currentLink().discount(maturity);
        final double f1 = 110 * curve(today, 0.03, ACT_365).currentLink().discount(maturity) / df;
        final double f2 = 90 * curve(today, 0.02, ACT_365).currentLink().discount(maturity) / df;
        final BlackProcess p1 = new BlackProcess(quote(f1), r, vol(today, 0.3, ACT_365));
        final BlackProcess p2 = new BlackProcess(quote(f2), r, vol(today, 0.2, ACT_365));
        final BasketOption option =
                new BasketOption(payoff(Basket.Spread, Call, 20.0), new EuropeanExercise(maturity));

        // rho, first order, second order
        final double[][] testData = {
            { -0.9, 18.9323, 18.9361 },
            { -0.7, 18.0092, 18.012 },
            { -0.5, 17.0325, 17.0344 },
            { -0.4, 16.5211, 16.5227 },
            { -0.3, 15.9925, 15.9937 },
            { -0.2, 15.4449, 15.4458 },
            { -0.1, 14.8762, 14.8768 },
            { 0.0, 14.284, 14.2843 },
            { 0.1, 13.6651, 13.6654 },
            { 0.2, 13.016, 13.0161 },
            { 0.3, 12.3319, 12.3319 },
            { 0.4, 11.6067, 11.6067 },
            { 0.5, 10.8323, 10.8323 },
            { 0.7, 9.0863, 9.0862 },
            { 0.9, 6.9148, 6.9134 } };
        for (final double[] row : testData) {
            assertEquals("first order, rho " + row[0], row[1],
                    npv(option, new OperatorSplittingSpreadEngine(p1, p2, row[0], Order.First)), 0.0001);
            assertEquals("second order, rho " + row[0], row[2],
                    npv(option, new OperatorSplittingSpreadEngine(p1, p2, row[0], Order.Second)), 0.0005);
        }
    }

    @Test
    public void testStrangSplittingSpreadEngineVsMathematica() {
        final Date today = setToday(27, Month.May, 2024);
        final Handle<YieldTermStructure> rTS = curve(today, 0.05, ACT_365);
        final Handle<BlackVolTermStructure> volTS2 = vol(today, 0.2, ACT_365);

        // T, K, vol1, rho, Kirk, first order, second order
        final double[][] testCases = {
            { 5.0, 20, 0.1, 0.6, 15.39520956886349, 15.39641179190707, 15.41992212706643 },
            { 10.0, 20, 0.1, 0.6, 22.91537136258191, 22.89480115264337, 22.95919510928365 },
            { 20.0, 20, 0.1, 0.6, 33.69859018569740, 33.59697949481467, 33.73582501903848 },
            { 1.0, 20, 0.3, 0.6, 10.9751711157804, 10.97662152028116, 10.97661321814579 },
            { 2.0, 20, 0.3, 0.6, 15.68896063758723, 15.69277461480688, 15.69275497617036 },
            { 3.0, 20, 0.3, 0.6, 19.33110275816226, 19.33760645637910, 19.33758123861756 },
            { 4.0, 20, 0.3, 0.6, 22.40185479100672, 22.41113452093983, 22.41111679131122 },
            { 5.0, 20, 0.3, 0.6, 25.09737848235137, 25.10937922536118, 25.10938819057636 },
            { 1.0, 10, 0.3, 0.6, 16.10447007803242, 16.10494344785443, 16.10494658134660 },
            { 1.0, 40, 0.3, 0.6, 4.657519189575983, 4.657079657030094, 4.656973008981588 },
            { 1.0, 60, 0.3, 0.6, 1.837359067901817, 1.831230481909945, 1.831241843743509 },
            { 1.0, 20, 0.5, 0.6, 18.79838447214884, 18.79674735337080, 18.79654551825391 },
            { 1.0, 20, 0.3, -0.9, 20.17112122874686, 20.14780367419582, 20.15151348149147 },
            { 1.0, 20, 0.3, 0.0, 15.38036208157481, 15.37697052349819, 15.37728179978961 },
            { 2.0, 20, 0.3, -0.5, 25.80847626931109, 25.77323435009942, 25.77810550213640 }
        };
        for (final double[] c : testCases) {
            final Date maturity = DayCounter.yearFractionToDate(ACT_365, today, c[0]);
            final double dr = rTS.currentLink().discount(maturity);
            final BlackProcess p1 = new BlackProcess(quote(110.0 / dr), rTS, vol(today, c[2], ACT_365));
            final BlackProcess p2 = new BlackProcess(quote(90.0 / dr), rTS, volTS2);
            final BasketOption option =
                    new BasketOption(payoff(Basket.Spread, Call, c[1]), new EuropeanExercise(maturity));
            final String what = " of " + Arrays.toString(c);
            assertEquals("Kirk" + what, c[4], npv(option, new KirkEngine(p1, p2, c[3])), 100 * EPSILON * c[4]);
            assertEquals("first order" + what, c[5],
                    npv(option, new OperatorSplittingSpreadEngine(p1, p2, c[3], Order.First)), 100 * EPSILON * c[5]);
            assertEquals("second order" + what, c[6],
                    npv(option, new OperatorSplittingSpreadEngine(p1, p2, c[3], Order.Second)), 100 * EPSILON * c[6]);
        }
    }

    @Test
    public void testPDEvsApproximations() {
        final Date today = setToday(5, Month.February, 2024);
        final Date maturity = today.add(new Period(6, TimeUnit.Months));
        final SimpleQuote s2 = new SimpleQuote(100);
        final SimpleQuote r = new SimpleQuote(0.05);
        final Handle<YieldTermStructure> rTS =
                new Handle<YieldTermStructure>(Utilities.flatRate(today, r, ACT_365));
        final BlackProcess p1 = new BlackProcess(quote(100), rTS, vol(today, 0.25, ACT_365));
        final BlackProcess p2 = new BlackProcess(new Handle<Quote>(s2), rTS, vol(today, 0.4, ACT_365));

        final double[] tolerances = { 0.03, 0.02, 0.02, 0.02, 0.02, 0.02 };
        final IncrementalStatistics[] stats = new IncrementalStatistics[tolerances.length];
        for (int i = 0; i < stats.length; i++) {
            stats[i] = new IncrementalStatistics();
        }
        for (final Option.Type type : new Option.Type[] { Call, Put }) {
            final BasketOption option =
                    new BasketOption(payoff(Basket.Spread, type, 5), new EuropeanExercise(maturity));
            for (final double rho : new double[] { -0.75, 0.0, 0.9 }) {
                final PricingEngine[] engines = {
                    new KirkEngine(p1, p2, rho),
                    new BjerksundStenslandSpreadEngine(p1, p2, rho),
                    new OperatorSplittingSpreadEngine(p1, p2, rho, Order.First),
                    new OperatorSplittingSpreadEngine(p1, p2, rho, Order.Second),
                    new PearsonSpreadEngine(p1, p2, rho),
                    new GaussianCopulaSpreadEngine(p1, p2, rho) };
                final PricingEngine fdEngine = new Fd2dBlackScholesVanillaEngine(p1, p2, rho, 50, 50, 15);
                for (final double rate : new double[] { 0.0, 0.05, 0.2 }) {
                    r.setValue(rate);
                    for (final double spot : new double[] { 75, 90, 100, 105, 175 }) {
                        s2.setValue(spot);
                        final double fdNPV = npv(option, fdEngine);
                        for (int i = 0; i < engines.length; i++) {
                            stats[i].add(npv(option, engines[i]) - fdNPV);
                        }
                    }
                }
            }
        }
        for (int i = 0; i < stats.length; i++) {
            assertEquals("spread of the differences of engine " + i, 0.0, stats[i].standardDeviation(),
                    tolerances[i]);
        }
    }

    @Test
    public void testNdimPDEvs2dimPDE() {
        final Date today = setToday(25, Month.February, 2024);
        final Date maturity = today.add(new Period(6, TimeUnit.Months));
        final Handle<YieldTermStructure> rTS = curve(today, 0.1, ACT_365);
        final GeneralizedBlackScholesProcess p1 = new BlackProcess(quote(110), rTS, vol(today, 0.5, ACT_365));
        final GeneralizedBlackScholesProcess p2 = new GeneralizedBlackScholesProcess(quote(100),
                curve(today, 0.075, ACT_365), rTS, vol(today, 0.3, ACT_365));
        final double rho = 0.75;
        final PricingEngine twoDimEngine = new Fd2dBlackScholesVanillaEngine(p1, p2, rho, 25, 25, 100);
        final PricingEngine nDimEngine = new FdndimBlackScholesVanillaEngine(List.of(p1, p2),
                constantCorrelation(2, rho), new int[] { 25, 25 }, 100);

        for (final Exercise exercise : new Exercise[] {
            new EuropeanExercise(maturity), new AmericanExercise(today, maturity) }) {
            for (final Option.Type type : new Option.Type[] { Call, Put }) {
                final BasketOption spread = new BasketOption(payoff(Basket.Spread, type, 5), exercise);
                assertEquals("spread " + type, npv(spread, twoDimEngine), npv(spread, nDimEngine), 0.2);
                final BasketOption average = new BasketOption(
                        new AverageBasketPayoff(new PlainVanillaPayoff(type, 200), new double[] { 1.5, 0.5 }),
                        exercise);
                assertEquals("average " + type, npv(average, twoDimEngine), npv(average, nDimEngine), 0.2);
            }
        }
    }

    @Test
    public void testNdimPDEinDifferentDims() {
        final Date today = setToday(25, Month.February, 2024);
        final Date maturity = today.add(new Period(6, TimeUnit.Months));
        final double[] underlyings = { 100, 50, 75, 120 };
        final double[] volatilities = { 0.3, 0.2, 0.6, 0.4 };
        final Handle<YieldTermStructure> rTS = curve(today, 0.05, ACT_365);

        double strike = 5.0;
        final List<GeneralizedBlackScholesProcess> processes = new ArrayList<>();
        for (int d = 1; d <= 4; d++) {
            processes.add(new BlackScholesProcess(quote(underlyings[d - 1]), rTS,
                    vol(today, volatilities[d - 1], ACT_365)));
            strike += underlyings[d - 1];
            final Matrix rho = new Matrix(d, d);
            for (int i = 0; i < d; i++) {
                for (int j = 0; j < d; j++) {
                    rho.set(i, j, Math.exp(-0.5 * Math.abs(i - j)));
                }
            }
            final double[] weights = new double[d];
            Arrays.fill(weights, 1.0);
            final BasketOption option = new BasketOption(
                    new AverageBasketPayoff(new PlainVanillaPayoff(Call, strike), weights),
                    new EuropeanExercise(maturity));
            final double expected = npv(option, d > 1 ? new ChoiBasketEngine(processes, rho, 15)
                    : new SingleFactorBsmBasketEngine(processes));
            final double calculated = npv(option, new FdndimBlackScholesVanillaEngine(processes, rho, 30, 7));
            assertEquals("dimension " + d, expected, calculated, 0.05);
        }
    }

    @Test
    public void testDengLiZhouVsPDE() {
        final Date today = setToday(25, Month.March, 2024);
        final Date maturity = today.add(new Period(6, TimeUnit.Months));
        final List<GeneralizedBlackScholesProcess> processes = processes(today, 0.05,
                new double[] { 50, 11, 55, 200 }, new double[] { 0.075, 0.05, 0.08, 0.04 },
                new double[] { 0.2, 0.6, 0.4, 0.3 });
        final Matrix rho = new Matrix(4, 4);
        for (int i = 0; i < 4; i++) {
            for (int j = i; j < 4; j++) {
                final double value = Math.exp(-0.5 * Math.abs(i - j) - (i != j ? 0.02 * (i + j) : 0.0));
                rho.set(i, j, value);
                rho.set(j, i, value);
            }
        }
        final BasketOption option = new BasketOption(
                new AverageBasketPayoff(new PlainVanillaPayoff(Put, 5.0), new double[] { -1.0, -5.0, -2.0, 1.0 }),
                new EuropeanExercise(maturity));
        final double calculated = npv(option, new DengLiZhouBasketEngine(processes, rho));
        assertEquals(npv(option, new FdndimBlackScholesVanillaEngine(processes, rho, 20, 10)), calculated, 0.05);
    }

    @Test
    public void testDengLiZhouWithNegativeStrike() {
        final Date today = setToday(27, Month.May, 2024);
        final Date maturity = today.add(new Period(6, TimeUnit.Months));
        final List<GeneralizedBlackScholesProcess> processes = processes(today, 0.03,
                new double[] { 220, 105, 45, 1e-12 }, new double[] { 0.04, 0.075, 0.05, 0.1 },
                new double[] { 0.4, 0.25, 0.3, 0.25 });
        final Matrix rho = new Matrix(new double[][] {
            { 1.0, 0.8, -0.2, 0.0 },
            { 0.8, 1.0, 0.3, 0.3 },
            { -0.2, 0.3, 1.0, 0.0 },
            { 0.0, 0.3, 0.0, 1.0 } });
        final BasketOption option = new BasketOption(
                new AverageBasketPayoff(new PlainVanillaPayoff(Call, -2.0), new double[] { 0.5, -2.0, 2.0, -0.75 }),
                new EuropeanExercise(maturity));
        assertEquals(3.34412, npv(option, new DengLiZhouBasketEngine(processes, rho)), 1e-5);
    }

    @Test
    public void testRootOfSumExponentials() {
        assertThrows(LibraryException.class, () -> new SumExponentialsRootSolver(new double[] { 2.0, 3.0, 4.0 },
                new double[] { 0.2, 0.4, -0.1 }, 0.0).getRoot());
        assertThrows(LibraryException.class, () -> new SumExponentialsRootSolver(new double[] { 2.0, -3.0, 4.0 },
                new double[] { 0.2, -0.4, -0.1 }, 0.0).getRoot());

        final ReferenceReader draws = ReferenceReader.load("instruments/basket_solver_samples");
        final MersenneTwisterUniformRng mt = new MersenneTwisterUniformRng(42L);
        // v1.44.1 basketoption.cpp:1808-1815 shares a single generator across the strategies.
        for (final Strategy strategy : List.of(Strategy.Brent, Strategy.Newton, Strategy.Ridder, Strategy.Halley)) {
            final int samples = 10000;
            final double tol = 1e8 * EPSILON;
            final double acc = 1e-4 * tol;
            int calls = 0;
            final IncrementalStatistics stats = new IncrementalStatistics();
            for (int i = 0; i < samples; i++) {
                final long draw = mt.nextInt32();
                if (i == 0) {
                    assertEquals(strategy.name(), (long) draws.getCase(strategy.name()).expectedDouble(), draw);
                }
                final int n = (int) (draw % 10) + 1;
                final double[] a = new double[n];
                final double[] sig = new double[n];
                final double offset = mt.next().value() < 0.3 ? -1.0 : 0.0;
                for (int j = 0; j < n; j++) {
                    a[j] = mt.next().value() + offset;
                    sig[j] = Math.copySign(1.0, a[j]) * mt.next().value();
                }
                final double kMin = new SumExponentialsRootSolver(a, sig, 0.0).op(-10.0);
                final double kMax = new SumExponentialsRootSolver(a, sig, 0.0).op(10.0);
                final double k = (kMax - kMin) * mt.next().value() + kMin;

                final double xValue = new SumExponentialsRootSolver(a, sig, k)
                        .getRoot(acc, Strategy.Brent);
                final SumExponentialsRootSolver solver = new SumExponentialsRootSolver(a, sig, k);
                stats.add(xValue - solver.getRoot(tol, strategy));
                calls += solver.getFCtr() + solver.getDerivativeCtr() + solver.getSecondDerivativeCtr();
            }
            assertTrue(strategy + " needs " + calls + " function calls", calls <= 15 * samples);
            assertEquals("spread of the roots of " + strategy, 0.0, stats.standardDeviation(), 10 * tol);
        }
    }

    @Test
    public void testSingleFactorBsmBasketEngine() {
        record TestCase(double[] underlyings, double[] volatilities, double[] q, double r, double[] weights,
                Option.Type type) { }
        final TestCase[] testCases = {
            new TestCase(new double[] { 200, 50, -125 }, new double[] { 0.4, 0.3, -0.5 },
                    new double[] { 0.03, 0.075, 0.04 }, 0.05, new double[] { 0.5, 0.25, 1.0 }, Call),
            new TestCase(new double[] { 200, 50, -125 }, new double[] { 0.4, 0.3, -0.5 },
                    new double[] { 0.03, 0.075, 0.04 }, 0.05, new double[] { 0.5, 0.25, 1.0 }, Put),
            new TestCase(new double[] { 100, 50 }, new double[] { 0.4, -0.3 }, new double[] { 0.03, 0.075 }, 0.025,
                    new double[] { 1.0, -2.0 }, Put),
            new TestCase(new double[] { 100, 50 }, new double[] { 0.4, -0.3 }, new double[] { 0.03, 0.075 }, 0.025,
                    new double[] { 1.0, -2.0 }, Call),
            new TestCase(new double[] { 100 }, new double[] { 0.4 }, new double[] { 0.03 }, 0.045,
                    new double[] { 1.0 }, Call),
            new TestCase(new double[] { 100, 50, 100, 150 }, new double[] { 0.4, 0.0, 0.2, 0.1 },
                    new double[] { 0.03, 0.05, 0.02, 0 }, 0.045, new double[] { 1.0, 2.0, 1.0, 1.0 }, Call),
            new TestCase(new double[] { 100, 50 }, new double[] { 0.0, 0.0 }, new double[] { 0.03, 0.05 }, 0.055,
                    new double[] { 1.0, 1.95 }, Call) };

        final Date today = setToday(3, Month.July, 2024);
        final Date maturity = today.add(new Period(18, TimeUnit.Months));
        final double sqrtDeltaT = Math.sqrt(ACT_365.yearFraction(today, maturity));
        for (int k = 0; k < testCases.length; k++) {
            final TestCase t = testCases[k];
            final List<GeneralizedBlackScholesProcess> processes =
                    processes(today, t.r(), t.underlyings(), t.q(), t.volatilities());
            double strike = 0.0;
            for (int i = 0; i < t.weights().length; i++) {
                strike += t.weights()[i] * t.underlyings()[i];
            }
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(t.type(), strike);
            final BasketOption option = new BasketOption(new AverageBasketPayoff(payoff, t.weights()),
                    new EuropeanExercise(maturity));
            final double calculated = npv(option, new SingleFactorBsmBasketEngine(processes));

            final double df = processes.get(0).riskFreeRate().currentLink().discount(maturity);
            final double[] f = new double[processes.size()];
            for (int i = 0; i < f.length; i++) {
                final GeneralizedBlackScholesProcess p = processes.get(i);
                f[i] = t.weights()[i] * t.underlyings()[i] * p.dividendYield().currentLink().discount(maturity) / df
                        * Math.exp(-0.5 * p.blackVolatility().currentLink().blackVariance(maturity, 0));
            }
            final SobolRsg rsg = new SobolRsg(1);
            final InverseCumulativeNormal invCumNormal = new InverseCumulativeNormal();
            final IncrementalStatistics stats = new IncrementalStatistics();
            for (int i = 0; i < 10000; i++) {
                final double z = sqrtDeltaT * invCumNormal.op(rsg.nextSequence().value()[0]);
                double s = 0.0;
                for (int j = 0; j < f.length; j++) {
                    s += f[j] * Math.exp(t.volatilities()[j] * z);
                }
                stats.add(df * payoff.get(s));
            }
            assertEquals("case " + k, stats.mean(), calculated, Math.max(1e-10, 0.1 * stats.errorEstimate()));
        }
    }

    @Test
    public void testGoldenChoiBasketEngineExample() {
        final Date today = setToday(26, Month.September, 2024);
        final Date maturity = today.add(new Period(18, TimeUnit.Months));
        final Handle<YieldTermStructure> rTS = curve(today, 0.05, ACT_365);
        final SimpleQuote[] spots =
                { new SimpleQuote(100), new SimpleQuote(50), new SimpleQuote(75), new SimpleQuote(25) };
        final double[] q = { 0.075, 0.035, 0.08, 0.02 };
        final double[] vols = { 0.45, 0.4, 0.35, 0.2 };
        final List<GeneralizedBlackScholesProcess> processes = new ArrayList<>();
        for (int i = 0; i < spots.length; i++) {
            processes.add(new GeneralizedBlackScholesProcess(new Handle<Quote>(spots[i]), curve(today, q[i], ACT_365),
                    rTS, vol(today, vols[i], ACT_365)));
        }
        final Matrix rho = new Matrix(new double[][] {
            { 1.0, 0.2, 0.3, 0.0 },
            { 0.2, 1.0, -0.3, 0.1 },
            { 0.3, -0.3, 1.0, 0.7 },
            { 0.0, 0.1, 0.7, 1.0 } });
        final ChoiBasketEngine engine = new ChoiBasketEngine(processes, rho, 7.0, 10000, true, true);

        final double[] expected = { 15.92008513388834, 22.36122704630282 };
        final Option.Type[] types = { Put, Call };
        for (int i = 0; i < expected.length; i++) {
            final BasketOption option = new BasketOption(
                    new AverageBasketPayoff(new PlainVanillaPayoff(types[i], 20), new double[] { 1, -2, -1, 4 }),
                    new EuropeanExercise(maturity));
            assertEquals(types[i] + " value", expected[i], npv(option, engine), 1e-5);

            for (int k = 0; k < spots.length; k++) {
                final double baseSpot = spots[k].value();
                spots[k].setValue(baseSpot * 1.001);
                final double up = option.NPV();
                spots[k].setValue(baseSpot * 0.999);
                final double down = option.NPV();
                spots[k].setValue(baseSpot);
                option.NPV();

                final double expectedDelta = (up - down) / (0.002 * baseSpot)
                        / processes.get(k).dividendYield().currentLink().discount(maturity)
                        * rTS.currentLink().discount(maturity);
                assertEquals(types[i] + " forward delta " + k, expectedDelta,
                        (Double) engine.getResults().additionalResults().get("forwardDelta " + k), 5e-5);
            }
        }
    }

    @Test
    public void testSpreadAndBasketBenchmarks() {
        interface EngineFactory {
            PricingEngine create(List<GeneralizedBlackScholesProcess> p, Matrix rho);
        }
        record EngineCase(String name, double expectedRmse, EngineFactory factory) { }
        final EngineCase[] engines = {
            new EngineCase("Choi", 0.000182177, (p, rho) -> new ChoiBasketEngine(p, rho, 20, 2 << 12, false, false)),
            new EngineCase("Choi Control Variate", 0.000228738,
                    (p, rho) -> new ChoiBasketEngine(p, rho, 20, 2 << 12, true, true)),
            new EngineCase("Deng-Li-Zhou", 0.0629703, DengLiZhouBasketEngine::new),
            new EngineCase("Pearson", 0.0005, (p, rho) -> new PearsonSpreadEngine(p.get(0), p.get(1), rho.get(0, 1))),
            new EngineCase("Kirk", 0.030673, (p, rho) -> new KirkEngine(p.get(0), p.get(1), rho.get(0, 1))),
            new EngineCase("Quasi-Monte-Carlo", 0.28862,
                    (p, rho) -> new SobolBrownianBridgeBasketEngine(array(rho, p.toArray(new StochasticProcess1D[0])))),
            new EngineCase("Bjerksund-Stensland", 0.0222423,
                    (p, rho) -> new BjerksundStenslandSpreadEngine(p.get(0), p.get(1), rho.get(0, 1))),
            new EngineCase("Operator Splitting first order", 0.00406318,
                    (p, rho) -> new OperatorSplittingSpreadEngine(p.get(0), p.get(1), rho.get(0, 1), Order.First)),
            new EngineCase("Operator Splitting second order", 0.000317259,
                    (p, rho) -> new OperatorSplittingSpreadEngine(p.get(0), p.get(1), rho.get(0, 1), Order.Second)) };

        final Date today = setToday(26, Month.September, 2024);
        for (final EngineCase engine : engines) {
            double sumOfSquares = 0.0;
            int count = 0;
            for (final Benchmark b : buildBenchmarks()) {
                final int n = b.underlyings().length;
                final List<GeneralizedBlackScholesProcess> processes =
                        processes(today, b.r(), b.underlyings(), b.q(), b.volatilities());
                int i = 0;
                for (final double[][] correlation : b.rhos()) {
                    final Matrix rho = correlation.length == n
                            ? new Matrix(correlation) : constantCorrelation(n, correlation[0][0]);
                    for (final double t : b.maturities()) {
                        final PricingEngine pricingEngine = engine.factory().create(processes, rho);
                        final boolean isSpreadEngine = pricingEngine instanceof SpreadBlackScholesVanillaEngine;
                        if (isSpreadEngine && !Arrays.equals(b.weights(), new double[] { 1, -1 })) {
                            continue;
                        }
                        if (pricingEngine instanceof DengLiZhouBasketEngine && !hasBothSigns(b.weights())) {
                            continue;
                        }
                        final Exercise exercise =
                                new EuropeanExercise(DayCounter.yearFractionToDate(ACT_365, today, t));
                        for (final double strike : b.strikes()) {
                            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(b.type(), strike);
                            final BasketOption option = new BasketOption(isSpreadEngine
                                    ? new SpreadBasketPayoff(payoff)
                                    : new AverageBasketPayoff(payoff, b.weights()), exercise);
                            final double diff = b.referenceNPVs()[i++] - npv(option, pricingEngine);
                            sumOfSquares += diff * diff;
                            count++;
                        }
                    }
                }
            }
            final double rmse = Math.sqrt(sumOfSquares / count);
            assertTrue(engine.name() + ": rmse " + rmse + ", expected " + engine.expectedRmse(),
                    rmse / engine.expectedRmse() <= 5);
        }
    }

    /** The C++ test runs the Monte Carlo engine on a Sobol sequence that is ordered by a Brownian bridge. */
    private static class SobolBrownianBridgeBasketEngine extends MCEuropeanBasketEngine {

        SobolBrownianBridgeBasketEngine(final StochasticProcessArray processes) {
            super(processes, 1, McSimulation.NULL_SAMPLES, false, false, 4096 - 1, McSimulation.NULL_TOLERANCE,
                    McSimulation.NULL_SAMPLES, 12345);
        }

        @Override
        protected MonteCarloModel.PathGeneratorAdapter<MultiPath> pathGenerator() {
            final TimeGrid grid = timeGrid();
            final SobolBrownianBridgeRsg rsg = new SobolBrownianBridgeRsg(processes_.size() * (grid.size() - 1), 1,
                    SobolBrownianGenerator.Ordering.Diagonal, seed_, SobolRsg.DirectionIntegers.JoeKuoD7);
            return new MonteCarloModel.MultiPathGeneratorAdapterImpl(
                    new MultiPathGenerator<>(processes_, grid, rsg, brownianBridge_));
        }
    }

    @Test
    public void testFdmAmericanBasketOptions() {
        final Date today = setToday(28, Month.October, 2024);
        final Date maturity = today.add(new Period(9, TimeUnit.Months));
        final List<GeneralizedBlackScholesProcess> processes = processes(today, 0.1, new double[] { 100, 25, 90 },
                new double[] { 0.02, 0.035, 0.08 }, new double[] { 0.4, 0.5, 0.25 });
        final Matrix rho = new Matrix(new double[][] {
            { 1.0, 0.2, 0.6 },
            { 0.2, 1.0, -0.3 },
            { 0.6, -0.3, 1.0 } });
        final BasketOption option = new BasketOption(
                new AverageBasketPayoff(new PlainVanillaPayoff(Put, -30), new double[] { 1, -2, -1 }),
                new AmericanExercise(today, maturity));
        assertEquals(15.1858, npv(option, new FdndimBlackScholesVanillaEngine(processes, rho,
                new int[] { 20, 20, 20 }, 15)), 0.01);
    }

    @Test
    public void testAccurateAmericanBasketOptions() {
        final Date today = setToday(28, Month.October, 2024);
        final Date maturity = today.add(new Period(18, TimeUnit.Months));
        final YieldTermStructure dividendCurve = new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { today, today.add(new Period(1, TimeUnit.Months)),
                        today.add(new Period(2, TimeUnit.Years)) },
                new double[] { 0.05, 0.075, 0.02 }, ACT_365);
        final YieldTermStructure riskFreeCurve = new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { today, today.add(new Period(3, TimeUnit.Months)),
                        today.add(new Period(2, TimeUnit.Years)) },
                new double[] { 0.15, 0.1, 0.2 }, ACT_365);
        final GeneralizedBlackScholesProcess p = new GeneralizedBlackScholesProcess(quote(100),
                new Handle<YieldTermStructure>(dividendCurve), new Handle<YieldTermStructure>(riskFreeCurve),
                vol(today, 0.25, ACT_365));
        final Exercise exercise = new AmericanExercise(today, maturity);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Put, 120);

        final VanillaOption vanillaOption = new VanillaOption(payoff, exercise);
        vanillaOption.setPricingEngine(new FdBlackScholesVanillaEngine(p, 200, 800, 0, FdmSchemeDesc.Douglas()));
        final BasketOption basketOption =
                new BasketOption(new AverageBasketPayoff(payoff, new double[] { 1.0 }), exercise);
        assertEquals(vanillaOption.NPV(), npv(basketOption, new FdndimBlackScholesVanillaEngine(List.of(p),
                new Matrix(new double[][] { { 1 } }), 200, 800)), 0.02);
    }

    @Test
    public void testNoDivByZeroOperatorSplitting() {
        final Date today = setToday(5, Month.December, 2024);
        final Date maturity = today.add(new Period(18, TimeUnit.Months));
        final Handle<YieldTermStructure> zeroFlat = curve(today, 0.0, ACT_365);
        final BasketOption option =
                new BasketOption(payoff(Basket.Spread, Put, 50), new EuropeanExercise(maturity));
        final double eps = 1e-5;
        final double[] npvs = new double[3];
        for (int i = 0; i < 3; i++) {
            final double v = 0.25 + (i - 1) * eps;
            npvs[i] = npv(option, new OperatorSplittingSpreadEngine(
                    new GeneralizedBlackScholesProcess(quote(160), zeroFlat, zeroFlat, vol(today, 0.25 * 3, ACT_365)),
                    new GeneralizedBlackScholesProcess(quote(100), zeroFlat, zeroFlat,
                            vol(today, v * 150.0 / 100.0, ACT_365)),
                    1 / 3.0, Order.Second));
        }
        assertEquals(0.5 * (npvs[2] + npvs[0]), npvs[1], 5e-8);
    }

    @Test
    public void testPearsonSpreadEngine() {
        final Date today = setToday(1, Month.March, 2025);
        final Date maturity = today.add(new Period(12, TimeUnit.Months));
        final Handle<YieldTermStructure> r = curve(today, 0.05, ACT_365);
        final BlackProcess p1 = new BlackProcess(quote(100), r, vol(today, 0.25, ACT_365));
        final BlackProcess p2 = new BlackProcess(quote(110), r, vol(today, 0.35, ACT_365));
        final PricingEngine engine = new PearsonSpreadEngine(p1, p2, 0.75);
        final Exercise exercise = new EuropeanExercise(maturity);

        final double callNPV = npv(new BasketOption(payoff(Basket.Spread, Call, 5), exercise), engine);
        final double putNPV = npv(new BasketOption(payoff(Basket.Spread, Put, 5), exercise), engine);
        assertEquals("call-put parity", 100 - 110 - 5, (callNPV - putNPV) / r.currentLink().discount(maturity), 1e-10);

        final BasketOption exchangeOption = new BasketOption(payoff(Basket.Spread, Call, 0.0), exercise);
        assertEquals("exchange option", npv(exchangeOption, new BjerksundStenslandSpreadEngine(p1, p2, 0.75)),
                npv(exchangeOption, engine), 1e-6);
    }

    @Test
    public void testGaussianCopulaSpreadEngineFlatVol() {
        final Date today = setToday(1, Month.March, 2025);
        final Date maturity = today.add(new Period(12, TimeUnit.Months));
        final Handle<YieldTermStructure> r = curve(today, 0.05, ACT_365);
        final BlackProcess p1 = new BlackProcess(quote(100), r, vol(today, 0.20, ACT_365));
        final BlackProcess p2 = new BlackProcess(quote(96), r, vol(today, 0.25, ACT_365));
        final PricingEngine engine = new GaussianCopulaSpreadEngine(p1, p2, 0.5);
        final Exercise exercise = new EuropeanExercise(maturity);

        final double callNPV = npv(new BasketOption(payoff(Basket.Spread, Call, 3), exercise), engine);
        final double putNPV = npv(new BasketOption(payoff(Basket.Spread, Put, 3), exercise), engine);
        assertEquals("call-put parity", 100 - 96 - 3, (callNPV - putNPV) / r.currentLink().discount(maturity),
                1e-3 * 100);

        final BasketOption exchangeOption = new BasketOption(payoff(Basket.Spread, Call, 0.0), exercise);
        assertEquals("exchange option", npv(exchangeOption, new BjerksundStenslandSpreadEngine(p1, p2, 0.5)),
                npv(exchangeOption, engine), 1e-3 * 100);
    }

    @Test
    public void testGaussianCopulaSpreadEngineSVI() {
        final Date today = setToday(1, Month.March, 2025);
        final Date maturity = today.add(new Period(12, TimeUnit.Months));
        final Handle<YieldTermStructure> rTS = curve(today, 0.05, ACT_365);
        final double df = rTS.currentLink().discount(maturity);
        final double[] spots = { 100, 96 };
        final double[][] sviParams = { { 0.04, 0.10, 0.30, -0.40, 0.0 }, { 0.02, 0.08, 0.25, -0.30, 0.0 } };
        final BlackProcess[] p = new BlackProcess[2];
        for (int i = 0; i < 2; i++) {
            final SviSmileSection smile =
                    new SviSmileSection(ACT_365.yearFraction(today, maturity), spots[i] / df, sviParams[i]);
            p[i] = new BlackProcess(quote(spots[i]), rTS, new Handle<BlackVolTermStructure>(
                    new PiecewiseBlackVarianceSurface(today, maturity, smile, ACT_365)));
        }
        final PricingEngine copulaEngine = new GaussianCopulaSpreadEngine(p[0], p[1], 0.5);
        final PricingEngine pdeEngine = new Fd2dBlackScholesVanillaEngine(p[0], p[1], 0.5, 100, 100, 50, 0,
                FdmSchemeDesc.Hundsdorfer(), true, -Constants.NULL_REAL);
        for (final double strike : new double[] { -2.0, 0.0, 4.0, 8.0 }) {
            final BasketOption option =
                    new BasketOption(payoff(Basket.Spread, Call, strike), new EuropeanExercise(maturity));
            assertEquals("strike " + strike, npv(option, pdeEngine), npv(option, copulaEngine), 5e-3 * spots[0] / df);
        }
    }

    @Test
    public void testGaussianCopulaSpreadEngineParityAcrossVols() {
        final Date today = setToday(1, Month.March, 2025);
        final Date maturity = today.add(new Period(12, TimeUnit.Months));
        final double t = ACT_365.yearFraction(today, maturity);
        final Handle<YieldTermStructure> rTS = curve(today, 0.0, ACT_365);
        final double strike = 20.0;
        final double[] f = { 50.0, 30.0 };

        for (final double c : new double[] { 0.7, 1.0, 1.5, 2.0 }) {
            final double[][] svi = { { c * c * 0.1125, c * c * 0.10, 0.10, 0.525, 0.0 },
                    { c * c * 0.08, c * c * 0.10, 0.10, 0.18, 0.0 } };
            final BlackProcess[] p = new BlackProcess[2];
            for (int i = 0; i < 2; i++) {
                p[i] = new BlackProcess(quote(f[i]), rTS, new Handle<BlackVolTermStructure>(
                        new PiecewiseBlackVarianceSurface(today, maturity, new SviSmileSection(t, f[i], svi[i]),
                                ACT_365)));
            }
            final PricingEngine engine = new GaussianCopulaSpreadEngine(p[0], p[1], 0.5);
            final BasketOption call =
                    new BasketOption(payoff(Basket.Spread, Call, strike), new EuropeanExercise(maturity));
            final BasketOption put =
                    new BasketOption(payoff(Basket.Spread, Put, strike), new EuropeanExercise(maturity));
            final double forward = (npv(call, engine) - npv(put, engine)) / rTS.currentLink().discount(maturity);
            assertEquals("volatility scale " + c, f[0] - f[1] - strike, forward, 1e-4 * f[0]);
        }
    }

    @Test
    public void testBasketPayoffs() {
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Call, 100.0);

        final MinBasketPayoff min = new MinBasketPayoff(call);
        assertEquals(90.0, min.accumulate(new double[] { 90.0, 100.0, 110.0 }), 1e-15);
        assertEquals(0.0, min.get(new double[] { 90.0, 100.0, 110.0 }), 1e-15);
        assertEquals(10.0, min.get(new double[] { 110.0, 120.0, 130.0 }), 1e-15);

        final MaxBasketPayoff max = new MaxBasketPayoff(call);
        assertEquals(110.0, max.accumulate(new double[] { 90.0, 100.0, 110.0 }), 1e-15);
        assertEquals(10.0, max.get(new double[] { 90.0, 100.0, 110.0 }), 1e-15);

        final AverageBasketPayoff average = new AverageBasketPayoff(call, 3);
        assertEquals(100.0, average.accumulate(new double[] { 90.0, 100.0, 110.0 }), 1e-12);
        assertEquals(0.0, average.get(new double[] { 90.0, 100.0, 110.0 }), 1e-12);
        assertEquals(10.0, average.get(new double[] { 110.0, 110.0, 110.0 }), 1e-12);

        final SpreadBasketPayoff spread = new SpreadBasketPayoff(call);
        assertEquals(10.0, spread.accumulate(new double[] { 110.0, 100.0 }), 1e-15);
        assertEquals(10.0, spread.get(new double[] { 210.0, 100.0 }), 1e-15);
    }

    private static Date setToday(final int day, final Month month, final int year) {
        new Settings().setEvaluationDate(new Date(day, month, year));
        return new Date(day, month, year);
    }

    private static int timeToDays(final double t) {
        return (int) (t * 360 + 0.5);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> curve(final Date today, final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, dc));
    }

    private static Handle<BlackVolTermStructure> vol(final Date today, final double vol, final DayCounter dc) {
        return new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc));
    }

    private static BasketPayoff payoff(final Basket basket, final Option.Type type, final double strike) {
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, strike);
        return switch (basket) {
            case Min -> new MinBasketPayoff(payoff);
            case Max -> new MaxBasketPayoff(payoff);
            case Spread -> new SpreadBasketPayoff(payoff);
        };
    }

    private static double npv(final BasketOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        return option.NPV();
    }

    private static PricingEngine longstaffSchwartz(final StochasticProcessArray process, final int timeSteps,
            final int samples, final long seed) {
        return new MakeMCAmericanBasketEngine(process).withSteps(timeSteps).withAntitheticVariate()
                .withSamples(samples).withCalibrationSamples(samples / 4).withSeed(seed).value();
    }

    private static List<GeneralizedBlackScholesProcess> processes(final Date today, final double r,
            final double[] spots, final double[] q, final double[] vols) {
        final Handle<YieldTermStructure> rTS = curve(today, r, ACT_365);
        final List<GeneralizedBlackScholesProcess> processes = new ArrayList<>();
        for (int i = 0; i < spots.length; i++) {
            processes.add(new BlackScholesMertonProcess(quote(spots[i]), curve(today, q[i], ACT_365), rTS,
                    vol(today, vols[i], ACT_365)));
        }
        return processes;
    }

    private static StochasticProcess1D[] threeProcesses(final Date today, final ThreeAssets v, final double q) {
        final double[] spots = { v.s1(), v.s2(), v.s3() };
        final double[] vols = { v.v1(), v.v2(), v.v3() };
        final Handle<YieldTermStructure> rTS = curve(today, v.r(), ACT_360);
        final StochasticProcess1D[] processes = new StochasticProcess1D[3];
        for (int i = 0; i < 3; i++) {
            processes[i] = new BlackScholesMertonProcess(quote(spots[i]), curve(today, q, ACT_360), rTS,
                    vol(today, vols[i], ACT_360));
        }
        return processes;
    }

    private static StochasticProcessArray array(final Matrix correlation, final StochasticProcess1D... processes) {
        return new StochasticProcessArray(List.of(processes), correlation);
    }

    private static Matrix constantCorrelation(final int n, final double rho) {
        final Matrix correlation = new Matrix(n, n).fill(rho);
        for (int i = 0; i < n; i++) {
            correlation.set(i, i, 1.0);
        }
        return correlation;
    }

    private static boolean hasBothSigns(final double[] weights) {
        boolean positive = false;
        boolean negative = false;
        for (final double w : weights) {
            positive |= w > 0.0;
            negative |= w < 0.0;
        }
        return positive && negative;
    }

    private record Benchmark(double[] underlyings, double[] volatilities, double[] q, double r, double[][][] rhos,
            double[] weights, double[] maturities, double[] strikes, Option.Type type, double[] referenceNPVs) { }

    private static double[][] singleRho(final double rho) {
        return new double[][] { { rho } };
    }

    private static double[] filled(final int n, final double value) {
        final double[] a = new double[n];
        Arrays.fill(a, value);
        return a;
    }

    private static Benchmark[] buildBenchmarks() {
        return new Benchmark[] {
            // Dempster & Hong [2002], Hurd & Zhou [2010] — Put
            new Benchmark(
                new double[] {100.0, 96.0}, new double[] {0.2, 0.1},
                new double[] {0.05, 0.05}, 0.1,
                new double[][][] { singleRho(0.5) },
                new double[] {1.0, -1.0}, new double[] {1.0},
                new double[] {0.4, 0.8, 1.2, 1.6, 2.0, 2.4, 2.8, 3.2, 3.6, 4.0},
                Option.Type.Put,
                new double[] {4.86947800209290982, 5.03394599708595702, 5.20170697959426764,
                              5.37275466121791023, 5.54708103391874285, 5.72467640414054557,
                              5.90552942907314105, 6.08962715491644957, 6.27695505699956779,
                              6.46749708160964865}),
            // Dempster & Hong [2002], Hurd & Zhou [2010] — Call
            new Benchmark(
                new double[] {100.0, 96.0}, new double[] {0.2, 0.1},
                new double[] {0.05, 0.05}, 0.1,
                new double[][][] { singleRho(0.5) },
                new double[] {1.0, -1.0}, new double[] {1.0},
                new double[] {0.4, 0.8, 1.2, 1.6, 2.0, 2.4, 2.8, 3.2, 3.6, 4.0},
                Option.Type.Call,
                new double[] {8.312460732881519, 8.114993760660171, 7.920819775954081,
                              7.729932490363331, 7.542323895849758, 7.35798429885716,
                              7.176902356575362, 6.999065115204262, 6.824458050072985,
                              6.653065107468672}),
            // Choi [2018]
            new Benchmark(
                new double[] {200, 100}, new double[] {0.15, 0.3},
                new double[] {0.0, 0.0}, 0.0,
                new double[][][] {
                    singleRho(-0.9), singleRho(-0.7), singleRho(-0.5), singleRho(-0.3),
                    singleRho(-0.1), singleRho(0.1), singleRho(0.3), singleRho(0.5),
                    singleRho(0.7), singleRho(0.9)
                },
                new double[] {1.0, -1.0}, new double[] {1.0}, new double[] {100},
                Option.Type.Call,
                new double[] {23.1398673777858619, 21.9077989170003313, 20.5982705317786383,
                              19.1954201364940467, 17.6770248596142956, 16.0102190445729207,
                              14.1425869461427691, 11.9804918293938165, 9.32094392217566181,
                              5.47927202785675949}),
            // Chi-Fai Lo [2016] — single rho, many maturities/strikes
            new Benchmark(
                new double[] {110, 90}, new double[] {0.3, 0.2},
                new double[] {0.0, 0.0}, 0.05,
                new double[][][] { singleRho(0.6) },
                new double[] {1.0, -1.0}, new double[] {1, 2, 3, 4, 5},
                new double[] {10, 20, 60},
                Option.Type.Call,
                new double[] {16.1049476565509657, 10.9766115516406035, 1.83123363415313212,
                              20.2228932552954817, 15.6927477228442918, 5.41564349607575757,
                              23.4547216033491992, 19.3375645886881351, 8.93714184429789604,
                              26.1938805393685357, 22.4110876517984252, 12.2205433053952373,
                              28.6052191202546133, 25.1093443516670014, 15.2670988551783733}),
            // Chi-Fai Lo [2016] — many rhos, single maturity
            new Benchmark(
                new double[] {110, 90}, new double[] {0.3, 0.2},
                new double[] {0.03, 0.02}, 0.05,
                new double[][][] {
                    singleRho(0.9), singleRho(0.7), singleRho(0.5), singleRho(0.3),
                    singleRho(0.1), singleRho(-0.1), singleRho(-0.3), singleRho(-0.5),
                    singleRho(-0.7), singleRho(-0.9)
                },
                new double[] {1.0, -1.0}, new double[] {1}, new double[] {20},
                Option.Type.Put,
                new double[] {7.40655995328727013, 9.57965665828979596, 11.3257533225283407,
                              12.8253504634935833, 14.1588257209597579, 15.3703653131104065,
                              16.4873731315140475, 17.5282444792535337, 18.5060419239761167,
                              19.4304406116564437}),
            // Krekel et al [2004], Caldana et al. [2016] — 4-asset basket, many strikes
            new Benchmark(
                new double[] {100, 100, 100, 100}, new double[] {0.4, 0.4, 0.4, 0.4},
                new double[] {0, 0, 0, 0}, 0.0,
                new double[][][] { singleRho(0.5) },
                new double[] {0.25, 0.25, 0.25, 0.25}, new double[] {5},
                new double[] {50, 60, 70, 80, 90, 100, 110, 120, 130, 140, 150},
                Option.Type.Call,
                new double[] {54.3101760503818554, 47.4811264983728805, 41.5225192321721579,
                              36.3517843455707421, 31.8768031971830865, 28.0073695445039341,
                              24.6605295130931736, 21.7625788671709337, 19.2493294434234272,
                              17.0655419939919533, 15.1640102889333352}),
            // Krekel et al [2004] — 4-asset basket, many rhos
            new Benchmark(
                new double[] {100, 100, 100, 100}, new double[] {0.4, 0.4, 0.4, 0.4},
                new double[] {0, 0, 0, 0}, 0.0,
                new double[][][] {
                    singleRho(-0.1), singleRho(0.1), singleRho(0.3),
                    singleRho(0.5), singleRho(0.8), singleRho(0.95)
                },
                new double[] {0.25, 0.25, 0.25, 0.25}, new double[] {5},
                new double[] {100},
                Option.Type.Call,
                new double[] {17.756916333753729, 21.6920964834602223, 25.029299237118412,
                              28.0073695445038631, 32.0412264523680363, 33.9186874338078042}),
            // Krekel et al [2004] — 4-asset basket, low-vol assets + one high-vol
            new Benchmark(
                new double[] {100, 100, 100, 100}, new double[] {0.05, 0.05, 0.05, 1.0},
                new double[] {0, 0, 0, 0}, 0.0,
                new double[][][] { singleRho(0.5) },
                new double[] {0.25, 0.25, 0.25, 0.25}, new double[] {5},
                new double[] {100},
                Option.Type.Call,
                new double[] {19.4590949762084549}),
            new Benchmark(
                new double[] {100, 100, 100, 100}, new double[] {0.4, 0.4, 0.4, 1.0},
                new double[] {0, 0, 0, 0}, 0.0,
                new double[][][] { singleRho(0.5) },
                new double[] {0.25, 0.25, 0.25, 0.25}, new double[] {5},
                new double[] {100},
                Option.Type.Call,
                new double[] {36.048540687480191}),
            new Benchmark(
                new double[] {100, 100, 100, 100}, new double[] {0.8, 0.8, 0.8, 1.0},
                new double[] {0, 0, 0, 0}, 0.0,
                new double[][][] { singleRho(0.5) },
                new double[] {0.25, 0.25, 0.25, 0.25}, new double[] {5},
                new double[] {100},
                Option.Type.Put,
                new double[] {56.7772198387342684}),
            // Milevsky & Posner [1998], Zhou & Wang [2008] — 7-asset, full nxn corr
            new Benchmark(
                new double[] {100, 100, 100, 100, 100, 100, 100},
                new double[] {0.1155, 0.2068, 0.1453, 0.1799, 0.1559, 0.1462, 0.1568},
                new double[] {0.0169, 0.0239, 0.0136, 0.0192, 0.0081, 0.0362, 0.0166},
                0.063,
                new double[][][] {
                    new double[][] {
                        {1.00, 0.35, 0.10, 0.27, 0.04, 0.17, 0.71},
                        {0.35, 1.00, 0.39, 0.27, 0.50,-0.08, 0.15},
                        {0.10, 0.39, 1.00, 0.53, 0.70,-0.23, 0.09},
                        {0.27, 0.27, 0.53, 1.00, 0.46,-0.22, 0.32},
                        {0.04, 0.50, 0.70, 0.46, 1.00,-0.29, 0.13},
                        {0.17,-0.08,-0.23,-0.22,-0.29, 1.00,-0.03},
                        {0.71, 0.15, 0.09, 0.32, 0.13,-0.03, 1.00}
                    }
                },
                new double[] {0.10, 0.15, 0.15, 0.05, 0.20, 0.10, 0.25},
                new double[] {0.5, 1, 2, 3}, new double[] {80, 100, 120},
                Option.Type.Call,
                new double[] {21.6065524428379092, 3.88986167789384707, 0.0238386363683683114,
                              23.1411626921050093, 6.2216810431377656, 0.353558402011174056,
                              26.0424328294544232, 10.2156011934593263, 2.05700439027528237,
                              28.6992602369071967, 13.7425580125613358, 4.45783894060629216}),
            // Deng, Li and Zhou [2008] — 3-asset spread basket (vol=0.3)
            new Benchmark(
                new double[] {150, 60, 50}, new double[] {0.3, 0.3, 0.3},
                new double[] {0, 0, 0}, 0.05,
                new double[][][] {
                    new double[][] {
                        {1.0, 0.2, 0.8},
                        {0.2, 1.0, 0.4},
                        {0.8, 0.4, 1.0}
                    }
                },
                new double[] {1, -1, -1}, new double[] {0.25},
                new double[] {30, 35, 40, 45, 50},
                Option.Type.Call,
                new double[] {13.5670355467464869, 10.3469714924350296, 7.65022045034505815,
                              5.48080150445291903, 3.80525160380840344}),
            // Deng, Li and Zhou [2008] — 3-asset spread basket (vol=0.6)
            new Benchmark(
                new double[] {150, 60, 50}, new double[] {0.6, 0.6, 0.6},
                new double[] {0, 0, 0}, 0.05,
                new double[][][] {
                    new double[][] {
                        {1.0, 0.2, 0.8},
                        {0.2, 1.0, 0.4},
                        {0.8, 0.4, 1.0}
                    }
                },
                new double[] {1, -1, -1}, new double[] {0.25},
                new double[] {30, 35, 40, 45, 50},
                Option.Type.Call,
                new double[] {20.187167856927644, 17.4567855185085179, 15.0073026904179034,
                              12.8307539528848373, 10.9140154840369128}),
            // 11-asset spread basket
            new Benchmark(
                filled(11, 10.0), filled(11, 0.3), filled(11, 0.0), 0.05,
                new double[][][] { singleRho(0.4) },
                new double[] {11,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1},
                new double[] {0.25}, new double[] {0, 5, 10, 15, 20},
                Option.Type.Call,
                new double[] {11.5795246248372834, 8.11486124233140238, 5.36890684802773066,
                              3.35146299782513601, 1.97711593318812251}),
            // new
            new Benchmark(
                new double[] {80, 120, 100, 100}, new double[] {0.3, 0.4, 0.2, 0.35},
                new double[] {0.01, 0.03, 0.07, 0.04}, 0.03,
                new double[][][] {
                    new double[][] {
                        {1.0, 0.5, 0.35, 0.35},
                        {0.5, 1.0, 0.5,  0.6},
                        {0.35, 0.5, 1.0,-0.1},
                        {0.35, 0.6,-0.1, 1.0}
                    }
                },
                new double[] {2, 1, -1, -1.5}, new double[] {1.5},
                new double[] {-10, -5, 5, 10, 15, 20, 25, 30, 35, 40, 45},
                Option.Type.Put,
                new double[] {8.261706095014931, 9.48942603546257, 12.36147376566713,
                              14.01364513745725, 15.81293112893055, 17.75999586876829,
                              19.85432452565376, 22.09433488973327, 24.47750315548787,
                              27.00049629189819, 29.65930486322155})
        };
    }
}
