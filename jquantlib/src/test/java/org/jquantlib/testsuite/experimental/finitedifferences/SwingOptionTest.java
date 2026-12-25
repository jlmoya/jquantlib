/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.finitedifferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.finitedifferences.FdExtOUJumpVanillaEngine;
import org.jquantlib.experimental.finitedifferences.FdSimpleExtOUJumpSwingEngine;
import org.jquantlib.experimental.finitedifferences.FdmExpExtOUInnerValueCalculator.ShapePoint;
import org.jquantlib.experimental.processes.ExtOUWithJumpsProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess.Discretization;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.VanillaForwardPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.VanillaSwingOption;
import org.jquantlib.math.Factorial;
import org.jquantlib.math.Ops;
import org.jquantlib.math.RichardsonExtrapolation;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.statistics.GeneralStatistics;
import org.jquantlib.methods.finitedifferences.meshers.ExponentialJump1dMesher;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdSimpleBSSwingEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Rule;
import org.junit.Test;

/** Port of the C++ test suite {@code swingoption.cpp}, which prices some of its options from the day it is run. */
public class SwingOptionTest {

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    @Test
    public void testExtendedOrnsteinUhlenbeckProcess() {
        QL.info("Testing extended Ornstein-Uhlenbeck process...");

        final double speed = 2.5;
        final double vol = 0.70;
        final double level = 1.43;
        final Discretization[] discretizations = { Discretization.MidPoint, Discretization.Trapezodial };
        final List<Ops.DoubleOp> functions = List.of(x -> level, x -> x + 1.0, Math::sin);

        for (int n = 0; n < functions.size(); ++n) {
            final ExtendedOrnsteinUhlenbeckProcess reference = new ExtendedOrnsteinUhlenbeckProcess(speed, vol, 0.0,
                    functions.get(n), Discretization.GaussLobatto, 1.0e-6);
            for (final Discretization discretization : discretizations) {
                final ExtendedOrnsteinUhlenbeckProcess process = new ExtendedOrnsteinUhlenbeckProcess(speed, vol, 0.0,
                        functions.get(n), discretization, 1.0e-4);
                final int nTimeSteps = 10000;
                final double dt = 10.0 / nTimeSteps;
                double t = 0.0;
                double q = 0.0;
                double p = 0.0;
                final InverseCumulativeRng<?, ?> rng = gaussian(1234L);
                for (int j = 0; j < nTimeSteps; ++j) {
                    final double dw = rng.next().value();
                    q = process.evolve(t, q, dt, dw);
                    p = reference.evolve(t, p, dt, dw);
                    assertEquals("function " + n + ", " + discretization + ", step " + j, p, q, 1.0e-6);
                    t += dt;
                }
            }
        }
    }

    @Test
    public void testFdmExponentialJump1dMesher() {
        QL.info("Testing finite difference mesher for the Kluge model...");

        final double beta = 100.0;
        final double eta = 1.0 / 0.4;
        final double jumpIntensity = 4.0;
        final ExponentialJump1dMesher mesher = new ExponentialJump1dMesher(2, beta, jumpIntensity, eta);
        final ExtOUWithJumpsProcess process = new ExtOUWithJumpsProcess(
                new ExtendedOrnsteinUhlenbeckProcess(1.0, 1.0, 1.0, x -> 1.0), 1.0, beta, jumpIntensity, eta);

        final double dt = 1.0 / (10.0 * beta);
        final int n = 1000000;
        final double[] path = new double[n];
        final InverseCumulativeRng<?, ?> rng = gaussian(123L);
        Array x = new Array(new double[] { 1.0, 1.0 });
        for (int i = 0; i < n; ++i) {
            final Array dw = new Array(new double[] { rng.next().value(), rng.next().value(), rng.next().value() });
            x = process.evolve(0.0, x, dt, dw);
            path[i] = x.get(1);
        }
        Arrays.sort(path);

        final double relTol1 = 2.0e-3;
        final double relTol2 = 2.0e-2;
        final double threshold = 0.9;
        for (double size = 1.0e-12; size < 1.0; size *= 10) {
            final double v = mesher.jumpSizeDistribution(size);
            int below = 0;
            while (below < n && path[below] < size) {
                ++below;
            }
            assertEquals("distribution at " + size, v, below / (double) n, v < threshold ? relTol2 : relTol1);
        }
    }

    @Test
    public void testExtOUJumpVanillaEngine() {
        QL.info("Testing finite difference pricer for the Kluge model...");

        final ExtOUWithJumpsProcess process = createKlugeProcess();
        final Date today = new Settings().evaluationDate().clone();
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date maturityDate = today.add(new Period(12, TimeUnit.Months));
        final double maturity = dc.yearFraction(today, maturityDate);

        final YieldTermStructure rTS = new FlatForward(today, 0.1, dc);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 30.0);
        final VanillaOption option = new VanillaOption(payoff, new EuropeanExercise(maturityDate));
        option.setPricingEngine(new FdExtOUJumpVanillaEngine(process, rTS, 25, 200, 50));

        final MultiPathGenerator<?> generator = generator(process, new TimeGrid(maturity, 100));
        final GeneralStatistics npv = new GeneralStatistics();
        for (int n = 0; n < 200000; ++n) {
            final MultiPath path = generator.next().value();
            npv.add(payoff.get(Math.exp(path.get(0).back() + path.get(1).back())) * rTS.discount(maturity));
        }

        assertEquals(npv.mean(), option.NPV(), 3.0 * npv.errorEstimate());
    }

    @Test
    public void testFdBSSwingOption() {
        QL.info("Testing Black-Scholes vanilla swing option pricing...");

        final Date settlementDate = new Settings().evaluationDate().clone();
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final double strike = 30.0;
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, strike);
        final StrikedTypePayoff forward = new VanillaForwardPayoff(Option.Type.Put, strike);
        final Date[] exerciseDates = monthlyDates(settlementDate);
        final SwingExercise swingExercise = new SwingExercise(exerciseDates);

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(30.0)),
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, 0.02, dc)),
                new Handle<YieldTermStructure>(new FlatForward(settlementDate, 0.14, dc)),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(settlementDate, new NullCalendar(), 0.4, dc)));
        final PricingEngine engine = new FdSimpleBSSwingEngine(process, 50, 200);
        final PricingEngine europeanEngine = new AnalyticEuropeanEngine(process);

        final VanillaOption bermudan = new VanillaOption(payoff, swingExercise);
        bermudan.setPricingEngine(
                new FdBlackScholesVanillaEngine(process, 50, 200, 0, FdmSchemeDesc.Douglas()));

        for (int rights = 1; rights <= exerciseDates.length; ++rights) {
            final VanillaSwingOption option = new VanillaSwingOption(forward, swingExercise, 0, rights);
            option.setPricingEngine(engine);
            checkAtMost("price and upper bound of " + rights + " rights", option.NPV(), rights * bermudan.NPV(), 0.01);
            checkAtMost("lower bound and price of " + rights + " rights",
                    lastEuropeans(rights, payoff, exerciseDates, europeanEngine), option.NPV(), 4.0e-2);
        }
    }

    @Test
    public void testExtOUJumpSwingOption() {
        QL.info("Testing simple swing option pricing for Kluge model...");

        final Date settlementDate = new Settings().evaluationDate().clone();
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final double strike = 30.0;
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, strike);
        final StrikedTypePayoff forward = new VanillaForwardPayoff(Option.Type.Put, strike);
        final Date[] exerciseDates = monthlyDates(settlementDate);
        final SwingExercise swingExercise = new SwingExercise(exerciseDates);

        final List<Double> exerciseTimes = new ArrayList<Double>();
        for (final Date date : exerciseDates) {
            exerciseTimes.add(dc.yearFraction(settlementDate, date));
        }
        final TimeGrid grid = new TimeGrid(exerciseTimes, 60);

        final ExtOUWithJumpsProcess process = createKlugeProcess();
        final YieldTermStructure rTS = new FlatForward(settlementDate, 0.1, dc);
        final PricingEngine swingEngine = new FdSimpleExtOUJumpSwingEngine(process, rTS, 25, 50, 25);
        final PricingEngine vanillaEngine = new FdExtOUJumpVanillaEngine(process, rTS, 25, 50, 25);
        final VanillaOption bermudan = new VanillaOption(payoff, swingExercise);
        bermudan.setPricingEngine(vanillaEngine);

        final MultiPathGenerator<?> generator = generator(process, grid);
        for (int rights = 1; rights <= exerciseDates.length; ++rights) {
            final VanillaSwingOption option = new VanillaSwingOption(forward, swingExercise, 0, rights);
            option.setPricingEngine(swingEngine);
            final double price = option.NPV();
            checkAtMost("price and upper bound of " + rights + " rights", price, rights * bermudan.NPV(), 2.0e-2);
            checkAtMost("lower bound and price of " + rights + " rights",
                    lastEuropeans(rights, payoff, exerciseDates, vanillaEngine), price, 2.0e-2);

            // Monte Carlo with perfect foresight is another upper bound
            final GeneralStatistics npv = new GeneralStatistics();
            for (int n = 0; n < 16000; ++n) {
                final MultiPath path = generator.next().value();
                final double[] values = new double[exerciseDates.length];
                for (int k = 0; k < values.length; ++k) {
                    final int index = grid.closestIndex(exerciseTimes.get(k));
                    values[k] = payoff.get(Math.exp(path.get(0).get(index) + path.get(1).get(index)))
                            * rTS.discount(exerciseDates[k]);
                }
                Arrays.sort(values);
                double best = 0.0;
                for (int k = 1; k <= rights; ++k) {
                    best += values[values.length - k];
                }
                npv.add(best);
            }
            checkAtMost("price and Monte Carlo bound of " + rights + " rights", price, npv.mean(),
                    2.36 * npv.errorEstimate());
        }
    }

    @Test
    public void testKlugeChFVanillaPricing() {
        QL.info("Testing Kluge PDE Vanilla Pricing in comparison to moment matching...");

        final Date settlementDate = new Date(22, Month.November, 2019);
        new Settings().setEvaluationDate(settlementDate);
        final DayCounter dc = new Actual365Fixed();
        final Date maturityDate = settlementDate.add(new Period(6, TimeUnit.Months));
        final double t = dc.yearFraction(settlementDate, maturityDate);

        final double f0 = 30.0;
        final double beta = 5.0;
        final double eta = 5.0;
        final double lambda = 4.0;
        final double alpha = 4.0;
        final double sig = 1.0;
        final ExtOUWithJumpsProcess process = new ExtOUWithJumpsProcess(
                new ExtendedOrnsteinUhlenbeckProcess(alpha, sig, 0.0, x -> 0.0), 0.0, beta, lambda, eta);

        final double strike = f0;
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike),
                new EuropeanExercise(maturityDate));
        final double ps = Math.log(f0) - sig * sig / (4 * alpha) * (1 - Math.exp(-2 * alpha * t))
                - lambda / beta * Math.log((eta - Math.exp(-beta * t)) / (eta - 1.0));
        final List<ShapePoint> shape = List.of(new ShapePoint(t, ps));

        final YieldTermStructure rTS = new FlatForward(settlementDate, 0.0, dc);
        final Ops.DoubleOp pdePrice = x -> {
            option.setPricingEngine(new FdExtOUJumpVanillaEngine(process, rTS, (int) (100 / x), (int) (200 / x),
                    (int) (100 / x), shape));
            return option.NPV();
        };
        final double expected = new RichardsonExtrapolation(pdePrice, 4.0).valueAt(2.0, 1.5);

        final double stdDev = Math.sqrt((((2 - 2 * Math.exp(-2 * beta * t)) * lambda) / (beta * eta * eta)
                + ((1 - Math.exp(-2 * alpha * t)) * sig * sig) / alpha) / 2.0);
        final double bsNPV = BlackFormula.blackFormula(Option.Type.Call, strike, f0, stdDev);

        final double g1 = ((2 - 2 * Math.exp(-3 * beta * t)) * lambda) / (beta * eta * eta * eta)
                / (stdDev * stdDev * stdDev);
        final double square = 2 * alpha * Math.exp(2 * alpha * t) * (-1 + Math.exp(2 * beta * t)) * lambda
                + beta * Math.exp(2 * beta * t) * (-1 + Math.exp(2 * alpha * t)) * eta * eta * sig * sig;
        final double g2 = 3 * (Math.exp((alpha + beta) * t) * square * square
                + 16 * alpha * alpha * beta * Math.exp((5 * alpha + 3 * beta) * t) * lambda * Math.sinh(2 * beta * t))
                / (4.0 * alpha * alpha * beta * beta * Math.exp(5 * (alpha + beta) * t) * eta * eta * eta * eta)
                / (stdDev * stdDev * stdDev * stdDev) - 3.0;
        final double d = (Math.log(f0 / strike) + 0.5 * stdDev * stdDev) / stdDev;

        // Jurczenko E., Maillet B. and Negrea B., Multi-Moment Approximate Option Pricing Models:
        // A General Comparison (Part 1), https://papers.ssrn.com/sol3/papers.cfm?abstract_id=300922
        final double density = new NormalDistribution().op(d);
        final Factorial factorial = new Factorial();
        final double q3 = 1 / factorial.get(3) * f0 * stdDev * (2 * stdDev - d) * density;
        final double q4 = 1 / factorial.get(4) * f0 * stdDev * (d * d - 3 * d * stdDev - 1) * density;
        final double q5 = 10 / factorial.get(6) * f0 * stdDev
                * (d * d * d * d - 5 * d * d * d * stdDev - 6 * d * d + 15 * d * stdDev + 3) * density;

        // Corrado C. and T. Su, (1996-b), "Skewness and Kurtosis in S&P 500 IndexReturns Implied by Option Prices",
        // Journal of Financial Research 19 (2), 175-192.
        final double ccs3 = bsNPV + g1 * q3;
        final double ccs4 = ccs3 + g2 * q4;
        // Rubinstein M., (1998), "Edgeworth Binomial Trees", Journal of Derivatives 5 (3), 20-27.
        final double cr = ccs4 + g1 * g1 * q5;

        final String[] methods = { "Second Order", "Third Order", "Fourth Order", "Rubinstein" };
        final double[] prices = { bsNPV, ccs3, ccs4, cr };
        final double[] tolerances = { 0.01, 0.0075, 0.005, 0.004 };
        for (int i = 0; i < methods.length; ++i) {
            assertEquals(methods[i], impliedVol(strike, f0, expected, t), impliedVol(strike, f0, prices[i], t),
                    tolerances[i]);
        }
    }

    private static double impliedVol(final double strike, final double forward, final double price, final double t) {
        return BlackFormula.blackFormulaImpliedStdDevLiRS(Option.Type.Call, strike, forward, price, 1.0)
                / Math.sqrt(t);
    }

    private static void checkAtMost(final String name, final double lower, final double upper,
            final double tolerance) {
        assertTrue(name + ": " + lower + " and " + upper, lower - upper <= tolerance);
    }

    /** The value of the European options on the last exercise dates. */
    private static double lastEuropeans(final int count, final StrikedTypePayoff payoff, final Date[] dates,
            final PricingEngine engine) {
        double sum = 0.0;
        for (int j = dates.length - count; j < dates.length; ++j) {
            final VanillaOption option = new VanillaOption(payoff, new EuropeanExercise(dates[j]));
            option.setPricingEngine(engine);
            sum += option.NPV();
        }
        return sum;
    }

    private static Date[] monthlyDates(final Date settlementDate) {
        final Date maturityDate = settlementDate.add(new Period(12, TimeUnit.Months));
        final Period month = new Period(1, TimeUnit.Months);
        final List<Date> dates = new ArrayList<Date>();
        dates.add(settlementDate.add(month));
        while (dates.getLast().lt(maturityDate)) {
            dates.add(dates.getLast().add(month));
        }
        return dates.toArray(new Date[0]);
    }

    private static InverseCumulativeRng<?, ?> gaussian(final long seed) {
        return new InverseCumulativeRng<>(new MersenneTwisterUniformRng(seed), new InverseCumulativeNormal());
    }

    private static MultiPathGenerator<?> generator(final StochasticProcess process, final TimeGrid grid) {
        return new MultiPathGenerator<>(process, grid,
                PseudoRandom.makeSequenceGenerator(process.factors() * (grid.size() - 1), 421), false);
    }

    private static ExtOUWithJumpsProcess createKlugeProcess() {
        return new ExtOUWithJumpsProcess(new ExtendedOrnsteinUhlenbeckProcess(1.0, 2.0, 3.0, x -> 3.0), 0.0, 5.0,
                1.0, 2.0);
    }
}
