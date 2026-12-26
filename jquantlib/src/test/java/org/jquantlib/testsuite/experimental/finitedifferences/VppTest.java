/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.finitedifferences;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.finitedifferences.DynProgVPPIntrinsicValueEngine;
import org.jquantlib.experimental.finitedifferences.FdKlugeExtOUSpreadEngine;
import org.jquantlib.experimental.finitedifferences.FdSimpleExtOUStorageEngine;
import org.jquantlib.experimental.finitedifferences.FdSimpleKlugeExtOUVPPEngine;
import org.jquantlib.experimental.finitedifferences.FdmExpExtOUInnerValueCalculator.ShapePoint;
import org.jquantlib.experimental.finitedifferences.FdmExtOUJumpOp;
import org.jquantlib.experimental.finitedifferences.FdmKlugeExtOUOp;
import org.jquantlib.experimental.finitedifferences.FdmVPPStepCondition;
import org.jquantlib.experimental.finitedifferences.FdmVPPStepConditionFactory;
import org.jquantlib.experimental.finitedifferences.VanillaVPPOption;
import org.jquantlib.experimental.processes.ExtOUWithJumpsProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.experimental.processes.GemanRoncoroniProcess;
import org.jquantlib.experimental.processes.KlugeExtOUProcess;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.BasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.VanillaStorageOption;
import org.jquantlib.math.Constants;
import org.jquantlib.math.GeneralLinearLeastSquares;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.SparseMatrix;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.statistics.GeneralStatistics;
import org.jquantlib.methods.finitedifferences.meshers.ExponentialJump1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.FdmSimpleProcess1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmInnerValueCalculator;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.junit.Before;
import org.junit.Test;

/** Port of the C++ test suite {@code vpp.cpp}. */
public class VppTest {

    // a "real" gas and power forward curve, see e.g. http://www.kyos.com/?content=64
    private static final double[] FUEL_PRICES = {
            20.74, 21.65, 20.78, 21.58, 21.43, 20.82, 22.02, 21.52, 21.02, 21.46, 21.75, 20.69, 22.16, 20.38,
            20.82, 20.68, 20.57, 21.92, 22.04, 20.45, 20.75, 21.92, 20.53, 20.67, 20.88, 21.02, 20.82, 21.67,
            21.82, 22.12, 20.45, 20.74, 22.39, 20.95, 21.71, 20.70, 20.94, 21.59, 22.33, 21.13, 21.50, 21.42,
            20.56, 21.23, 21.37, 21.90, 20.62, 21.17, 21.86, 22.04, 22.05, 21.00, 20.70, 21.12, 21.26, 22.40,
            21.31, 22.24, 21.96, 21.02, 21.71, 20.48, 21.36, 21.75, 21.90, 20.44, 21.26, 22.29, 20.34, 21.79,
            21.66, 21.50, 20.76, 20.27, 20.84, 20.24, 21.97, 20.52, 20.98, 21.40, 20.39, 20.71, 20.78, 20.30,
            21.56, 21.72, 20.27, 21.57, 21.82, 20.57, 21.33, 20.51, 22.32, 21.99, 20.57, 22.11, 21.56, 22.24,
            20.62, 21.70, 21.11, 21.19, 21.79, 20.46, 22.21, 20.82, 20.52, 22.29, 20.71, 21.45, 22.40, 20.63,
            20.95, 21.97, 22.20, 20.67, 21.01, 22.25, 20.76, 21.33, 20.49, 20.33, 21.94, 20.64, 20.99, 21.09,
            20.97, 22.17, 20.72, 22.06, 20.86, 21.40, 21.75, 20.78, 21.79, 20.47, 21.19, 21.60, 20.75, 21.36,
            21.61, 20.37, 21.67, 20.28, 22.33, 21.37, 21.33, 20.87, 21.25, 22.01, 22.08, 20.81, 20.70, 21.84,
            21.82, 21.68, 21.24, 22.36, 20.83, 20.64, 21.03, 20.57, 22.34, 20.96, 21.54, 21.26, 21.43, 22.39
    };
    private static final double[] POWER_PRICES = {
            40.40, 36.71, 31.87, 25.81, 31.61, 35.00, 46.22, 60.68, 42.45, 38.01, 33.84, 29.79, 31.84, 38.53,
            49.23, 59.92, 43.85, 37.47, 34.89, 29.99, 30.85, 29.19, 29.25, 38.67, 36.90, 25.93, 22.12, 20.19,
            17.19, 19.29, 13.51, 18.14, 33.76, 30.48, 25.63, 18.01, 23.86, 32.41, 48.56, 64.69, 38.42, 39.31,
            32.73, 29.97, 31.41, 35.02, 46.85, 58.12, 39.14, 35.42, 32.61, 28.76, 29.41, 35.83, 46.73, 61.41,
            61.01, 59.43, 60.43, 66.29, 62.79, 62.66, 57.66, 51.63, 62.18, 60.53, 61.94, 64.86, 59.57, 58.15,
            53.74, 48.36, 45.64, 51.21, 51.54, 50.79, 54.50, 49.92, 41.58, 39.81, 28.86, 37.42, 39.78, 42.36,
            45.67, 36.84, 33.91, 28.75, 62.97, 63.84, 62.91, 68.77, 64.33, 61.95, 59.12, 54.89, 63.62, 60.90,
            66.57, 69.51, 64.71, 59.89, 57.28, 57.10, 65.09, 63.82, 67.52, 70.51, 65.59, 59.36, 58.22, 54.64,
            52.17, 53.02, 57.12, 53.50, 53.16, 49.21, 52.21, 40.96, 49.01, 47.94, 49.89, 53.83, 52.96, 50.33,
            51.72, 46.99, 39.06, 47.99, 47.91, 52.35, 48.51, 47.39, 50.45, 43.66, 25.62, 35.76, 42.76, 46.51,
            45.62, 46.79, 48.76, 41.00, 52.65, 55.57, 57.67, 56.79, 55.15, 54.74, 50.31, 47.49, 53.72, 55.62,
            55.89, 58.11, 54.46, 52.92, 49.61, 44.68, 51.59, 57.44, 56.50, 55.12, 57.22, 54.61, 49.92, 45.20
    };

    private final Date today = new Date(18, Month.December, 2011);
    private final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
    }

    /**
     * Example induced by H. Geman, A. Roncoroni, "Understanding the Fine Structure of Electricity Prices",
     * http://papers.ssrn.com/sol3/papers.cfm?abstract_id=638322. C++ verified the results against the authors' code.
     */
    @Test
    public void testGemanRoncoroniProcess() {
        QL.info("Testing Geman-Roncoroni process...");

        final YieldTermStructure rTS = new FlatForward(today, 0.03, dc);
        final StochasticProcess1D grProcess = new GemanRoncoroniProcess(3.3, 3.1, 0.05, -0.09, 0.07, -0.40, -0.40, 1.6,
                1.0, 0.5, 10.0, -7.0, -0.3, 35.0, 9.0, 0.10, 1.9);
        final StochasticProcess1D eouProcess = new ExtendedOrnsteinUhlenbeckProcess(5.0, Math.sqrt(1.4), 1.1,
                t -> 1.0 + 0.08 * t, ExtendedOrnsteinUhlenbeckProcess.Discretization.Trapezodial, 1.0e-4);
        final Matrix correlation = new Matrix(2, 2);
        correlation.fill(1.0);
        correlation.set(0, 1, 0.25);
        correlation.set(1, 0, 0.25);
        final StochasticProcess processes = new StochasticProcessArray(List.of(grProcess, eouProcess), correlation);

        final int stepsPerYear = 250;
        final int steps = 10 * stepsPerYear;
        final TimeGrid grid = new TimeGrid(10.0, steps);
        final MultiPathGenerator<?> generator = generator(processes, grid, 421);

        final GeneralStatistics npv = new GeneralStatistics();
        final GeneralStatistics onTime = new GeneralStatistics();
        final double heatRate = 8.0;
        final int trails = 250;
        for (int n = 0; n < trails; ++n) {
            double plantValue = 0.0;
            final MultiPath path = generator.next().value();
            for (int i = 1; i <= steps; ++i) {
                final double sparkSpread = Math.exp(path.get(0).get(i)) - heatRate * Math.exp(path.get(1).get(i));
                plantValue += Math.max(0.0, sparkSpread) * rTS.discount((double) i / stepsPerYear);
                onTime.add(sparkSpread > 0.0 ? 1.0 : 0.0);
            }
            npv.add(plantValue);
        }

        assertEquals("price", 12500.0, npv.mean(), 3.0 * npv.errorEstimate());
        final double p = onTime.mean();
        assertEquals("time on", 0.43, p, 3.0 * Math.sqrt(p * (1.0 - p)) / trails);
    }

    @Test
    public void testSimpleExtOUStorageEngine() {
        QL.info("Testing simple-storage option based on ext. OU model...");

        final Date maturityDate = today.add(new Period(12, TimeUnit.Months));
        final List<Date> exerciseDates = new ArrayList<Date>();
        exerciseDates.add(today.add(1));
        while (exerciseDates.getLast().lt(maturityDate)) {
            exerciseDates.add(exerciseDates.getLast().add(1));
        }
        final ExtendedOrnsteinUhlenbeckProcess process =
                new ExtendedOrnsteinUhlenbeckProcess(1.0, 0.5, 3.0, t -> 3.0);
        final VanillaStorageOption option = new VanillaStorageOption(
                new BermudanExercise(exerciseDates.toArray(new Date[0])), 50.0, 0.0, 1.0);
        option.setPricingEngine(
                new FdSimpleExtOUStorageEngine(process, new FlatForward(today, 0.1, dc), 1, 25));

        assertEquals(69.5755, option.NPV(), 5.0e-2);
    }

    @Test
    public void testKlugeExtOUSpreadOption() {
        QL.info("Testing simple Kluge ext-Ornstein-Uhlenbeck spread option...");

        final Date maturityDate = today.add(new Period(1, TimeUnit.Years));
        final double maturity = dc.yearFraction(today, maturityDate);

        final ExtOUWithJumpsProcess klugeProcess = new ExtOUWithJumpsProcess(
                new ExtendedOrnsteinUhlenbeckProcess(1.0, 2.0, 3.0, x -> 3.0), 0.0, 5.0, 1.0, 2.0);
        final ExtendedOrnsteinUhlenbeckProcess extOUProcess = new ExtendedOrnsteinUhlenbeckProcess(1.0,
                Math.sqrt(1.4), 3.0, x -> 3.0, ExtendedOrnsteinUhlenbeckProcess.Discretization.Trapezodial, 1.0e-4);
        final KlugeExtOUProcess process = new KlugeExtOUProcess(0.5, klugeProcess, extOUProcess);

        final double heatRate = 2.0;
        final BasketPayoff payoff = new AverageBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, 0.0),
                new double[] { 1.0, -heatRate });
        final BasketOption option = new BasketOption(payoff, new EuropeanExercise(maturityDate));
        option.setPricingEngine(
                new FdKlugeExtOUSpreadEngine(process, new FlatForward(today, 0.0, dc), 5, 200, 50, 20));

        final MultiPathGenerator<?> generator = generator(process, new TimeGrid(maturity, 50), 1234);
        final GeneralStatistics npv = new GeneralStatistics();
        for (int i = 0; i < 20000; ++i) {
            final MultiPath path = generator.next().value();
            npv.add(payoff.get(new double[] { Math.exp(path.get(0).back() + path.get(1).back()),
                    Math.exp(path.get(2).back()) }));
        }

        assertEquals(npv.mean(), option.NPV(), 3.0 * npv.errorEstimate());
    }

    /**
     * C++ calculated the expected values with mixed integer programming, see
     * http://spanderen.de/2011/06/23/vpp-pricing-ii-mixed-integer-linear-programming/.
     */
    @Test
    public void testVPPIntrinsicValue() {
        QL.info("Testing VPP step condition...");

        final double[] efficiencies = { 0.35, 0.4, 0.45, 0.5, 0.55, 0.6, 0.9 };
        final double[] expected = { 0.0, 2056.04, 11145.577778, 26452.04, 44512.461818, 62000.626667,
                137591.911111 };

        for (int i = 0; i < efficiencies.length; ++i) {
            final VanillaVPPOption option = new VanillaVPPOption(1.0 / efficiencies[i], 8.0, 40.0, 2, 2, 20.0, 100.0,
                    new SwingExercise(today, today.add(6), 3600));
            option.setPricingEngine(new DynProgVPPIntrinsicValueEngine(FUEL_PRICES, POWER_PRICES, 3.0,
                    new FlatForward(today, 0.0, dc)));
            assertEquals("efficiency " + efficiencies[i], expected[i], option.NPV(), 1.0e-4);
        }
    }

    @Test
    public void testVPPPricing() {
        QL.info("Testing VPP pricing using perfect foresight or FDM...");

        final double heatRate = 2.5;
        final double pMin = 8.0;
        final double pMax = 40.0;
        final int tMinUp = 6;
        final int tMinDown = 2;
        final double startUpFuel = 20.0;
        final double startUpFixCost = 100.0;
        final double fuelCostAddon = 3.0;
        final SwingExercise exercise = new SwingExercise(today, today.add(6), 3600);
        final int nExercises = exercise.dates().size();
        final VppOption option =
                new VppOption(heatRate, pMin, pMax, tMinUp, tMinDown, startUpFuel, startUpFixCost, exercise);

        final KlugeExtOUProcess process = createKlugeExtOUProcess();
        final ExtOUWithJumpsProcess lnPowerProcess = process.getKlugeProcess();
        final ExtendedOrnsteinUhlenbeckProcess ouProcess = lnPowerProcess.getExtendedOrnsteinUhlenbeckProcess();
        final ExtendedOrnsteinUhlenbeckProcess lnGasProcess = process.getExtOUProcess();
        final double beta = lnPowerProcess.beta();
        final double eta = lnPowerProcess.eta();
        final double lambda = lnPowerProcess.jumpIntensity();
        final double alpha = ouProcess.speed();
        final double volatilityX = ouProcess.volatility();
        final double kappa = lnGasProcess.speed();
        final double volatilityU = lnGasProcess.volatility();
        final YieldTermStructure rTS = new FlatForward(today, 0.0, dc);

        final List<ShapePoint> fuelShape = new ArrayList<ShapePoint>();
        final List<ShapePoint> powerShape = new ArrayList<ShapePoint>();
        for (int i = 0; i < POWER_PRICES.length; ++i) {
            final double t = (i + 1) / (365 * 24.0);
            fuelShape.add(new ShapePoint(t, Math.log(FUEL_PRICES[i])
                    - volatilityU * volatilityU / (4 * kappa) * (1 - Math.exp(-2 * kappa * t))));
            powerShape.add(new ShapePoint(t, Math.log(POWER_PRICES[i])
                    - volatilityX * volatilityX / (4 * alpha) * (1 - Math.exp(-2 * alpha * t))
                    - lambda / beta * Math.log((eta - Math.exp(-beta * t)) / (eta - 1.0))));
        }

        option.setPricingEngine(new DynProgVPPIntrinsicValueEngine(FUEL_PRICES, POWER_PRICES, fuelCostAddon, rTS));
        assertEquals("intrinsic value", 2056.04, option.NPV(), 0.1);

        option.setPricingEngine(new FdSimpleKlugeExtOUVPPEngine(process, rTS,
                new FdSimpleKlugeExtOUVPPEngine.Shape(fuelShape), new FdSimpleKlugeExtOUVPPEngine.Shape(powerShape),
                fuelCostAddon, 1, 25, 11, 10));
        final double fdmPrice = option.NPV();
        assertEquals("finite differences", 5217.68, fdmPrice, 0.1);

        // Monte Carlo with perfect foresight
        final FdmVPPStepConditionFactory stepConditionFactory = new FdmVPPStepConditionFactory(option.arguments());
        final FdmMesher stateMesher = new FdmMesherComposite(stepConditionFactory.stateMesher());
        final int nStates = stateMesher.layout().dim()[0];
        final FdmVPPStepCondition.Mesher vppMesh = new FdmVPPStepCondition.Mesher(0, stateMesher);
        final TimeGrid grid = new TimeGrid(dc.yearFraction(today, exercise.lastDate().add(1)), nExercises);
        final MultiPathGenerator<?> generator = generator(process, grid, 1234);

        final GeneralStatistics npv = new GeneralStatistics();
        final int nTrails = 2500;
        for (int i = 0; i < nTrails; ++i) {
            final PathPrices path = new PathPrices(generator.next().value(), heatRate, fuelShape, powerShape);
            final FdmVPPStepCondition stepCondition =
                    stepConditionFactory.build(vppMesh, fuelCostAddon, path.fuel(), path.sparkSpread());
            final Array state = new Array(nStates);
            for (int j = nExercises; j > 0; --j) {
                stepCondition.applyTo(state, grid.at(j));
                state.mulAssign(rTS.discount(grid.at(j)) / rTS.discount(grid.at(j - 1)));
            }
            npv.add(state.get(nStates - 1));
        }
        assertEquals("perfect foresight", 5250.0, npv.mean(), 3.0 * npv.errorEstimate());
        npv.reset();

        // Longstaff-Schwartz; not strictly correct, but it saves some coding
        final int nCalibrationTrails = 1000;
        final List<FdmVPPStepCondition> stepConditions = new ArrayList<FdmVPPStepCondition>();
        final List<FdmInnerValueCalculator> sparkSpreads = new ArrayList<FdmInnerValueCalculator>();
        for (int i = 0; i < nCalibrationTrails; ++i) {
            final PathPrices path = new PathPrices(generator.next().value(), heatRate, fuelShape, powerShape);
            sparkSpreads.add(path.sparkSpread());
            stepConditions.add(
                    stepConditionFactory.build(vppMesh, fuelCostAddon, path.fuel(), path.sparkSpread()));
        }

        final Array[] prices = new Array[nCalibrationTrails];
        for (int j = 0; j < nCalibrationTrails; ++j) {
            prices[j] = new Array(nStates);
        }
        final Array[][] coefficients = new Array[nStates][nExercises];
        final List<Ops.ObjectToDouble<Array>> v =
                LsmBasisSystem.multiPathBasisSystem(1, 5, LsmBasisSystem.PolynomialType.Monomial);

        for (int i = nExercises; i > 0; --i) {
            final double t = grid.at(i);
            final Array[] x = new Array[nCalibrationTrails];
            for (int j = 0; j < nCalibrationTrails; ++j) {
                x[j] = new Array(new double[] { sparkSpreads.get(j).innerValue(null, t) });
            }
            for (int k = 0; k < nStates; ++k) {
                final double[] y = new double[nCalibrationTrails];
                for (int j = 0; j < nCalibrationTrails; ++j) {
                    y[j] = prices[j].get(k);
                }
                coefficients[k][i - 1] = new GeneralLinearLeastSquares(x, y, v).coefficients();
                for (int j = 0; j < nCalibrationTrails; ++j) {
                    prices[j].set(k, continuation(coefficients[k][i - 1], v, x[j]));
                }
            }
            for (int j = 0; j < nCalibrationTrails; ++j) {
                stepConditions.get(j).applyTo(prices[j], grid.at(i));
            }
        }

        double sum = 0.0;
        for (int i = 0; i < nTrails; ++i) {
            final PathPrices path = new PathPrices(
                    (i % 2 != 0 ? generator.antithetic() : generator.next()).value(), heatRate, fuelShape, powerShape);
            double[] state = new double[nStates];
            final double[] cont = new double[nStates];

            for (int j = nExercises; j > 0; --j) {
                final double t = grid.at(j);
                final double fuelPrice = path.fuel().innerValue(null, t);
                final double sparkSpread = path.sparkSpread().innerValue(null, t);
                final double startUpCost = startUpFixCost + (fuelPrice + fuelCostAddon) * startUpFuel;

                final Array x = new Array(new double[] { sparkSpread });
                for (int k = 0; k < nStates; ++k) {
                    cont[k] = continuation(coefficients[k][j - 1], v, x);
                }

                // roll back the continuation states and the path states
                for (int l = 0; l < 2 * tMinUp; ++l) {
                    final double flow = (l < tMinUp ? pMin : pMax) * (sparkSpread - heatRate * fuelCostAddon);
                    state[l] += flow;
                    cont[l] += flow;
                }

                // dynamic programming using the continuation values
                final double[] next = new double[nStates];
                for (int l = 0; l < tMinUp - 1; ++l) {
                    next[l] = cont[l + 1] > cont[tMinUp + l + 1] ? state[l + 1] : state[tMinUp + l + 1];
                    next[tMinUp + l] = next[l];
                }
                if (cont[2 * tMinUp] >= Math.max(cont[tMinUp - 1], cont[2 * tMinUp - 1])) {
                    next[tMinUp - 1] = state[2 * tMinUp];
                } else if (cont[tMinUp - 1] >= cont[2 * tMinUp - 1]) {
                    next[tMinUp - 1] = state[tMinUp - 1];
                } else {
                    next[tMinUp - 1] = state[2 * tMinUp - 1];
                }
                next[2 * tMinUp - 1] = next[tMinUp - 1];
                for (int l = 0; l < tMinDown - 1; ++l) {
                    next[2 * tMinUp + l] = state[2 * tMinUp + l + 1];
                }
                final int last = nStates - 1;
                if (cont[last] >= Math.max(cont[0], cont[tMinUp]) - startUpCost) {
                    next[last] = state[last];
                } else if (cont[0] > cont[tMinUp]) {
                    next[last] = state[0] - startUpCost;
                } else {
                    next[last] = state[tMinUp] - startUpCost;
                }
                state = next;
            }
            sum += 0.5 * state[nStates - 1];
            if (i % 2 != 0) {
                npv.add(sum);
                sum = 0.0;
            }
        }
        assertEquals("least squares Monte Carlo", fdmPrice, npv.mean(), 3.0 * npv.errorEstimate());
    }

    @Test
    public void testKlugeExtOUMatrixDecomposition() {
        QL.info("Testing KlugeExtOU matrix decomposition...");

        final KlugeExtOUProcess process = createKlugeExtOUProcess();
        final ExtOUWithJumpsProcess klugeProcess = process.getKlugeProcess();
        final double maturity = 1.0;
        final FdmMesher mesher = new FdmMesherComposite(
                new FdmSimpleProcess1dMesher(50, klugeProcess.getExtendedOrnsteinUhlenbeckProcess(), maturity),
                new ExponentialJump1dMesher(20, klugeProcess.beta(), klugeProcess.jumpIntensity(),
                        klugeProcess.eta()),
                new FdmSimpleProcess1dMesher(20, process.getExtOUProcess(), maturity));
        final FdmKlugeExtOUOp op = new FdmKlugeExtOUOp(mesher, process, new FlatForward(today, 0.0, dc),
                new FdmBoundaryConditionSet(), 16);
        op.setTime(0.1, 0.2);

        final Array x = new Array(mesher.layout().size());
        final InverseCumulativeRng<MersenneTwisterUniformRng, InverseCumulativeNormal> rng =
                new InverseCumulativeRng<>(new MersenneTwisterUniformRng(12345L), new InverseCumulativeNormal());
        for (int i = 0; i < x.size(); ++i) {
            x.set(i, rng.next().value());
        }

        // sparse matrices: a dense one would take 3.2 GB
        final List<SparseMatrix> decomposition = op.toSparseMatrixDecomp();
        checkSame("apply", op.apply(x), op.toSparseMatrix().mul(x));
        checkSame("mixed", op.applyMixed(x), decomposition.getLast().mul(x));
        for (int i = 0; i < 3; ++i) {
            checkSame("direction " + i, op.applyDirection(i, x), decomposition.get(i).mul(x));
        }
    }

    /** Not a C++ case: the parts of the operator add up to the whole. */
    @Test
    public void testFdmExtOUJumpOpParts() {
        final int xGrid = 9;
        final int yGrid = 7;

        final double speed = 1.0;
        final double vol = 0.4;
        final double x0 = 3.0;
        final ExtendedOrnsteinUhlenbeckProcess ouProcess =
                new ExtendedOrnsteinUhlenbeckProcess(speed, vol, x0,
                        new Ops.DoubleOp() {
                            @Override public double op(final double t) { return x0; }
                        });

        final double beta = 5.0;
        final double jumpIntensity = 1.0;
        final double eta = 1.0 / 0.4;
        final ExtOUWithJumpsProcess process =
                new ExtOUWithJumpsProcess(ouProcess, 0.0, beta, jumpIntensity, eta);

        final Fdm1dMesher xMesher = new Uniform1dMesher(0.5, 5.5, xGrid);
        final Fdm1dMesher yMesher =
                new ExponentialJump1dMesher(yGrid, beta, jumpIntensity, eta);
        final FdmMesher mesher = new FdmMesherComposite(xMesher, yMesher);

        final Date refDate = new Date(18, Month.December, 2011);
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final YieldTermStructure rTS = new FlatForward(refDate, 0.1, dc);

        final FdmExtOUJumpOp op = new FdmExtOUJumpOp(
                mesher, process, rTS, new FdmBoundaryConditionSet(), 16);
        op.setTime(0.1, 0.2);

        final int n = mesher.layout().size();
        assertEquals(xGrid * yGrid, n);
        final Array r = new Array(n);
        for (int i = 0; i < n; ++i) {
            r.set(i, Math.sin(0.5 * i) + 1.7);
        }

        final Array full = op.apply(r);
        final Array d0   = op.applyDirection(0, r);
        final Array d1   = op.applyDirection(1, r);
        final Array mix  = op.applyMixed(r);

        assertEquals(n, full.size());
        assertNotNull(d0);
        assertNotNull(d1);
        assertNotNull(mix);

        final double tol = 1.0e-12;
        for (int i = 0; i < n; ++i) {
            final double expected = d0.get(i) + d1.get(i) + mix.get(i);
            assertTight("mismatch at i=" + i,
                    expected, full.get(i), tol);
        }

        final Array splitOther = op.solveSplitting(2, r, 0.1);
        for (int i = 0; i < n; ++i) {
            assertEquals(r.get(i), splitOther.get(i), 0.0);
        }

        final Array pre = op.preconditioner(r, 0.01);
        assertEquals(n, pre.size());

        assertTrue("size() should be 2", op.size() == 2);
    }

    private static void checkSame(final String name, final Array expected, final Array calculated) {
        final double tolerance = 1.0e-9;
        for (int i = 0; i < expected.size(); ++i) {
            assertEquals(name + " at " + i, expected.get(i), calculated.get(i),
                    tolerance * Math.max(1.0, Math.abs(expected.get(i))));
        }
    }

    private static double continuation(final Array coefficients, final List<Ops.ObjectToDouble<Array>> v,
            final Array x) {
        double value = 0.0;
        for (int l = 0; l < v.size(); ++l) {
            value += coefficients.get(l) * v.get(l).op(x);
        }
        return value;
    }

    private static MultiPathGenerator<?> generator(final StochasticProcess process, final TimeGrid grid,
            final long seed) {
        return new MultiPathGenerator<>(process, grid,
                PseudoRandom.makeSequenceGenerator(process.factors() * (grid.size() - 1), seed), false);
    }

    private static KlugeExtOUProcess createKlugeExtOUProcess() {
        final ExtendedOrnsteinUhlenbeckProcess ouProcess =
                new ExtendedOrnsteinUhlenbeckProcess(7.0, 1.4, 0.0, x -> 0.0);
        final ExtOUWithJumpsProcess lnPowerProcess =
                new ExtOUWithJumpsProcess(ouProcess, 0.0, 200.0, 4.0, 1.0 / 0.2);
        final ExtendedOrnsteinUhlenbeckProcess lnGasProcess =
                new ExtendedOrnsteinUhlenbeckProcess(4.45, Math.sqrt(1.3), 0.0, x -> 0.0);
        return new KlugeExtOUProcess(0.7, lnPowerProcess, lnGasProcess);
    }

    /** Lets the test see the arguments that the option gives to its engine. */
    private static final class VppOption extends VanillaVPPOption {
        private VppOption(final double heatRate, final double pMin, final double pMax, final int tMinUp,
                final int tMinDown, final double startUpFuel, final double startUpFixCost,
                final SwingExercise exercise) {
            super(heatRate, pMin, pMax, tMinUp, tMinDown, startUpFuel, startUpFixCost, exercise);
        }

        private VanillaVPPOption.ArgumentsImpl arguments() {
            final VanillaVPPOption.ArgumentsImpl arguments = new VanillaVPPOption.ArgumentsImpl();
            setupArguments(arguments);
            return arguments;
        }
    }

    /** The prices along one path. The path is copied, because the generator uses it again for the next one. */
    private static final class PathPrices {
        private final double[][] logPrices;
        private final double heatRate;
        private final List<ShapePoint> fuelShape;
        private final List<ShapePoint> powerShape;

        private PathPrices(final MultiPath path, final double heatRate, final List<ShapePoint> fuelShape,
                final List<ShapePoint> powerShape) {
            this.logPrices = new double[path.assetNumber()][path.pathSize()];
            for (int i = 0; i < logPrices.length; ++i) {
                for (int j = 0; j < logPrices[i].length; ++j) {
                    logPrices[i][j] = path.get(i).get(j);
                }
            }
            this.heatRate = heatRate;
            this.fuelShape = fuelShape;
            this.powerShape = powerShape;
        }

        private double fuelPrice(final double t) {
            return Math.exp(logPrices[2][index(t)] + shape(fuelShape, t));
        }

        private FdmInnerValueCalculator fuel() {
            return calculator(this::fuelPrice);
        }

        private FdmInnerValueCalculator sparkSpread() {
            return calculator(t -> Math.exp(shape(powerShape, t) + logPrices[0][index(t)] + logPrices[1][index(t)])
                    - heatRate * fuelPrice(t));
        }

        private static int index(final double t) {
            return (int) (t * 365 * 24);
        }

        /** The value of the first point that is not before the time. */
        private static double shape(final List<ShapePoint> shape, final double t) {
            final double start = t - Math.sqrt(Constants.QL_EPSILON);
            for (final ShapePoint point : shape) {
                if (point.time >= start) {
                    return point.value;
                }
            }
            throw new IllegalArgumentException("invalid time");
        }

        private static FdmInnerValueCalculator calculator(final Ops.DoubleOp price) {
            return new FdmInnerValueCalculator() {
                @Override
                public double innerValue(final FdmLinearOpIterator iter, final double t) {
                    return price.op(t);
                }

                @Override
                public double avgInnerValue(final FdmLinearOpIterator iter, final double t) {
                    return price.op(t);
                }
            };
        }
    }
}
