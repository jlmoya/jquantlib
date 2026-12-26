/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.equity;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.models.HestonSLVFDMModel;
import org.jquantlib.experimental.models.HestonSLVFokkerPlanckFdmParams;
import org.jquantlib.experimental.models.HestonSLVMCModel;
import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.functions.Log;
import org.jquantlib.math.integrals.DiscreteSimpsonIntegral;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.interpolations.NaturalCubicInterpolation;
import org.jquantlib.math.interpolations.factories.BicubicSpline;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.SobolBrownianBridgeRsg;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.statistics.GeneralStatistics;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher.CPointSpec;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Predefined1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmBlackScholesFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmHestonFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpComposite;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.operators.FdmLocalVolFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp.TransformationType;
import org.jquantlib.methods.finitedifferences.schemes.DouglasScheme;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.schemes.HundsdorferScheme;
import org.jquantlib.methods.finitedifferences.schemes.ModifiedCraigSneydScheme;
import org.jquantlib.methods.finitedifferences.utilities.FdmHestonGreensFct;
import org.jquantlib.methods.finitedifferences.utilities.FdmMesherIntegral;
import org.jquantlib.methods.finitedifferences.utilities.LocalVolRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.SquareRootProcessRNDCalculator;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGeneratorFactory;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierBinaryEngine;
import org.jquantlib.pricingengines.barrier.FdHestonDoubleBarrierEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticPDFHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanHestonEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.NoExceptLocalVolSurface;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/hestonslvmodel.cpp}. The cases {@code testFDMCalibration},
 * {@code testBarrierPricingMixedModels}, {@code testForwardSkewSLV} and
 * {@code testBarrierPricingMixedModelsMonteCarloVsFdmPricing} are commented out in C++ and have no port.
 */
public class HestonSLVModelTest {

    private static final double QL_EPSILON = Constants.QL_EPSILON;

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private static Date setEvaluationDate(final Date date) {
        new Settings().setEvaluationDate(date);
        return date;
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> flatRate(final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(rate, dc));
    }

    private static Handle<YieldTermStructure> flatRate(final Date today, final double rate, final DayCounter dc) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, dc));
    }

    private static Handle<BlackVolTermStructure> flatVol(final double vol, final DayCounter dc) {
        return new Handle<BlackVolTermStructure>(Utilities.flatVol(vol, dc));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static double npv(final VanillaOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        return option.NPV();
    }

    private static NaturalCubicInterpolation naturalCubicSpline(final Array x, final Array y) {
        final NaturalCubicInterpolation spline = new NaturalCubicInterpolation(x, y);
        spline.update();
        return spline;
    }

    private static double fokkerPlanckPrice1D(final FdmMesher mesher, final FdmLinearOpComposite op,
            final StrikedTypePayoff payoff, final double x0, final double maturity, final int tGrid) {
        final Array x = mesher.locations(0);
        final Array p = new Array(x.size()).fill(0.0);

        assertTrue("insufficient mesher", x.size() > 3 && x.get(1) <= x0 && x.get(x.size() - 2) >= x0);

        int upperIdx = 0;
        while (x.get(upperIdx) <= x0) {
            ++upperIdx;
        }
        final int lowerIdx = upperIdx - 1;

        if (Closeness.isCloseEnough(x.get(upperIdx), x0)) {
            p.set(upperIdx, 2.0 / (x.get(upperIdx + 1) - x.get(upperIdx - 1)));
        } else if (Closeness.isCloseEnough(x.get(lowerIdx), x0)) {
            p.set(lowerIdx, 2.0 / (x.get(lowerIdx + 1) - x.get(lowerIdx - 1)));
        } else {
            final double dx = x.get(upperIdx) - x.get(lowerIdx);
            final double lowerP = (x.get(upperIdx) - x0) / dx;
            final double upperP = (x0 - x.get(lowerIdx)) / dx;

            final double lowerDx = (x.get(lowerIdx + 1) - x.get(lowerIdx - 1)) / 2.0;
            final double upperDx = (x.get(upperIdx + 1) - x.get(upperIdx - 1)) / 2.0;

            p.set(lowerIdx, lowerP / lowerDx);
            p.set(upperIdx, upperP / upperDx);
        }

        final DouglasScheme evolver = new DouglasScheme(FdmSchemeDesc.Douglas().theta, op);
        final double dt = maturity / tGrid;
        evolver.setStep(dt);
        for (double t = dt; t <= maturity + 20 * QL_EPSILON; t += dt) {
            evolver.step(p, t);
        }

        final Array payoffTimesDensity = new Array(x.size());
        for (int i = 0; i < x.size(); ++i) {
            payoffTimesDensity.set(i, payoff.get(Math.exp(x.get(i))) * p.get(i));
        }

        final NaturalCubicInterpolation f = naturalCubicSpline(x, payoffTimesDensity);
        return new GaussLobattoIntegral(1000, 1e-6).op(v -> f.op(v, true), x.first(), x.last());
    }

    private static double stationaryLogProbabilityFct(final double kappa, final double theta, final double sigma,
            final double z) {
        final double alpha = 2 * kappa * theta / (sigma * sigma);
        final double beta = alpha / theta;
        return Math.pow(beta, alpha) * Math.exp(z * alpha)
                * Math.exp(-beta * Math.exp(z) - new GammaFunction().logValue(alpha));
    }

    private static FdmMesher createStationaryDistributionMesher(final double kappa, final double theta,
            final double sigma, final int vGrid) {
        final double qMin = 0.01;
        final double qMax = 0.99;
        final double dq = (qMax - qMin) / (vGrid - 1);

        final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(theta, kappa, theta, sigma);
        final double[] v = new double[vGrid];
        for (int i = 0; i < vGrid; ++i) {
            v[i] = rnd.stationary_invcdf(qMin + i * dq);
        }
        return new FdmMesherComposite(new Predefined1dMesher(v));
    }

    private static FdmMesherIntegral simpsonIntegral(final FdmMesherComposite mesher) {
        return new FdmMesherIntegral(mesher, (x, f) -> new DiscreteSimpsonIntegral().op(x, f));
    }

    private static double fokkerPlanckPrice2D(final Array p, final FdmMesherComposite mesher) {
        return simpsonIntegral(mesher).integrate(p);
    }

    private static double hestonPxBoundary(final double maturity, final double eps, final HestonModel model) {
        final AnalyticPDFHestonEngine pdfEngine = new AnalyticPDFHestonEngine(model);
        final double sInit = model.process().s0().currentLink().value();
        return new Brent().solve((Ops.DoubleOp) x -> pdfEngine.cdf(x, maturity) - eps, sInit * 1e-3, sInit,
                sInit * 0.001, 1000 * sInit);
    }

    private record FokkerPlanckFwdTestCase(double s0, double r, double q, double v0, double kappa, double theta,
            double rho, double sigma, int xGrid, int vGrid, int tGridPerYear, double avgEps, double eps,
            TransformationType trafoType, FdmHestonGreensFct.Algorithm greensAlgorithm) {
    }

    private static void hestonFokkerPlanckFwdEquationTest(final FokkerPlanckFwdTestCase testCase) {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(28, Month.December, 2014));

        final Period[] maturities = { months(1), months(3), months(6), months(9), years(1), years(2), years(3) };

        final Date maturityDate = todaysDate.add(maturities[maturities.length - 1]);
        final double maturity = dc.yearFraction(todaysDate, maturityDate);

        final double s0 = testCase.s0;
        final double x0 = Math.log(s0);

        final double kappa = testCase.kappa;
        final double theta = testCase.theta;
        final double sigma = testCase.sigma;
        final double v0 = testCase.v0;
        final double alpha = 1.0 - 2 * kappa * theta / (sigma * sigma);

        final Handle<YieldTermStructure> rTS = flatRate(testCase.r, dc);
        final Handle<YieldTermStructure> qTS = flatRate(testCase.q, dc);

        final HestonProcess process = new HestonProcess(rTS, qTS, quote(s0), v0, kappa, theta, sigma, testCase.rho);
        final HestonModel model = new HestonModel(process);
        final PricingEngine engine = new AnalyticHestonEngine(model);

        final int xGrid = testCase.xGrid;
        final int vGrid = testCase.vGrid;
        final int tGridPerYear = testCase.tGridPerYear;

        final TransformationType transformationType = testCase.trafoType;
        final double lowerBound;
        final double upperBound;
        final List<CPointSpec> cPoints = new ArrayList<>();

        final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(v0, kappa, theta, sigma);
        switch (transformationType) {
        case Log:
            upperBound = Math.log(rnd.stationary_invcdf(0.9995));
            lowerBound = Math.log(0.00001);
            cPoints.add(new CPointSpec(lowerBound, 1.0, false));
            cPoints.add(new CPointSpec(Math.log(v0), 10.0, true));
            cPoints.add(new CPointSpec(upperBound, 100, false));
            break;
        case Plain:
            upperBound = rnd.stationary_invcdf(0.9995);
            lowerBound = rnd.stationary_invcdf(1e-5);
            cPoints.add(new CPointSpec(lowerBound, 0.0001, false));
            cPoints.add(new CPointSpec(v0, 0.1, true));
            break;
        case Power:
            upperBound = rnd.stationary_invcdf(0.9995);
            lowerBound = 0.000075;
            cPoints.add(new CPointSpec(lowerBound, 0.005, false));
            cPoints.add(new CPointSpec(v0, 1.0, true));
            break;
        default:
            throw new AssertionError("unknown transformation type");
        }

        final Fdm1dMesher varianceMesher = new Concentrating1dMesher(lowerBound, upperBound, vGrid, cPoints, 1e-12);

        final double sEps = 1e-4;
        final double sLowerBound = Math.log(hestonPxBoundary(maturity, sEps, model));
        final double sUpperBound = Math.log(hestonPxBoundary(maturity, 1 - sEps, model));
        final Fdm1dMesher spotMesher = new Concentrating1dMesher(sLowerBound, sUpperBound, xGrid, x0, 0.1, true);

        final FdmMesherComposite mesher = new FdmMesherComposite(spotMesher, varianceMesher);

        final FdmLinearOpComposite hestonFwdOp = new FdmHestonFwdOp(mesher, process, transformationType);
        final ModifiedCraigSneydScheme evolver = new ModifiedCraigSneydScheme(
                FdmSchemeDesc.ModifiedCraigSneyd().theta, FdmSchemeDesc.ModifiedCraigSneyd().mu, hestonFwdOp);

        // step one days using non-correlated process
        final double eT = 1.0 / 365;
        final Array p = new FdmHestonGreensFct(mesher, process, transformationType).get(eT, testCase.greensAlgorithm);

        final double[] strikes = { 50, 80, 90, 100, 110, 120, 150, 200 };

        double t = eT;
        for (final Period period : maturities) {
            // calculate step size
            final Date nextMaturityDate = todaysDate.add(period);
            final double nextMaturityTime = dc.yearFraction(todaysDate, nextMaturityDate);

            final double dt = (nextMaturityTime - t) / tGridPerYear;
            evolver.setStep(dt);
            for (int i = 0; i < tGridPerYear; ++i, t += dt) {
                evolver.step(p, t + dt);
            }

            double avg = 0;
            for (final double strike : strikes) {
                final StrikedTypePayoff payoff = new PlainVanillaPayoff(
                        (strike > s0) ? Option.Type.Call : Option.Type.Put, strike);

                final Array pd = new Array(p.size());
                for (final FdmLinearOpIterator iter : mesher.layout()) {
                    final int idx = iter.index();
                    double value = payoff.get(Math.exp(mesher.location(iter, 0))) * p.get(idx);
                    if (transformationType == TransformationType.Power) {
                        value *= Math.pow(mesher.location(iter, 1), -alpha);
                    }
                    pd.set(idx, value);
                }

                final double calculated = fokkerPlanckPrice2D(pd, mesher)
                        * rTS.currentLink().discount(nextMaturityDate);
                final double expected = npv(new VanillaOption(payoff, new EuropeanExercise(nextMaturityDate)), engine);
                final double absDiff = Math.abs(expected - calculated);
                final double relDiff = absDiff / Math.max(QL_EPSILON, expected);
                final double diff = Math.min(absDiff, relDiff);
                avg += diff;

                assertTrue(testCase + ", strike " + strike + ", " + period + ": expected " + expected + ", calculated "
                        + calculated, diff <= testCase.eps);
            }
            avg /= strikes.length;
            assertTrue(testCase + ", " + period + ": average difference " + avg, avg <= testCase.avgEps);
        }
    }

    private static Matrix createLocalVolMatrixFromProcess(final BlackScholesMertonProcess lvProcess,
            final double[] strikes, final Date[] dates) {
        final LocalVolTermStructure localVol = lvProcess.localVolatility().currentLink();
        final Matrix surface = new Matrix(strikes.length, dates.length);
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < dates.length; ++j) {
                double vol;
                try {
                    vol = localVol.localVol(dates[j], strikes[i], true);
                } catch (final LibraryException e) {
                    vol = 0.2;
                }
                surface.set(i, j, vol);
            }
        }
        return surface;
    }

    private record SmoothImpliedVol(double[] strikes, Date[] dates, BlackVarianceSurface surface) {
    }

    private static SmoothImpliedVol createSmoothImpliedVol(final DayCounter dc) {
        final Date todaysDate = new Settings().evaluationDate().clone();

        final int[] times = { 13, 41, 75, 165, 256, 345, 524, 703 };
        final Date[] dates = new Date[times.length];
        for (int i = 0; i < times.length; ++i) {
            dates[i] = todaysDate.add(times[i]);
        }

        final double[] surfaceStrikes = { 2.222222222, 11.11111111, 44.44444444, 75.55555556, 80, 84.44444444,
                88.88888889, 93.33333333, 97.77777778, 100, 102.2222222, 106.6666667, 111.1111111, 115.5555556, 120,
                124.4444444, 166.6666667, 222.2222222, 444.4444444, 666.6666667 };

        final double[] v = {
                1.015873, 1.015873, 0.915873, 0.89729, 0.796493, 0.730914, 0.631335, 0.568895,
                0.851309, 0.821309, 0.781309, 0.641309, 0.635593, 0.583653, 0.508045, 0.463182,
                0.686034, 0.630534, 0.590534, 0.500534, 0.448706, 0.416661, 0.375470, 0.353442,
                0.526034, 0.482263, 0.447713, 0.387703, 0.355064, 0.337438, 0.316966, 0.306859,
                0.497587, 0.464373, 0.430764, 0.374052, 0.344336, 0.328607, 0.310619, 0.301865,
                0.479511, 0.446815, 0.414194, 0.361010, 0.334204, 0.320301, 0.304664, 0.297180,
                0.461866, 0.429645, 0.398092, 0.348638, 0.324680, 0.312512, 0.299082, 0.292785,
                0.444801, 0.413014, 0.382634, 0.337026, 0.315788, 0.305239, 0.293855, 0.288660,
                0.428604, 0.397219, 0.368109, 0.326282, 0.307555, 0.298483, 0.288972, 0.284791,
                0.420971, 0.389782, 0.361317, 0.321274, 0.303697, 0.295302, 0.286655, 0.282948,
                0.413749, 0.382754, 0.354917, 0.316532, 0.300016, 0.292251, 0.284420, 0.281164,
                0.400889, 0.370272, 0.343525, 0.307904, 0.293204, 0.286549, 0.280189, 0.277767,
                0.390685, 0.360399, 0.334344, 0.300507, 0.287149, 0.281380, 0.276271, 0.274588,
                0.383477, 0.353434, 0.327580, 0.294408, 0.281867, 0.276746, 0.272655, 0.271617,
                0.379106, 0.349214, 0.323160, 0.289618, 0.277362, 0.272641, 0.269332, 0.268846,
                0.377073, 0.347258, 0.320776, 0.286077, 0.273617, 0.269057, 0.266293, 0.266265,
                0.399925, 0.369232, 0.338895, 0.289042, 0.265509, 0.255589, 0.249308, 0.249665,
                0.423432, 0.406891, 0.373720, 0.314667, 0.281009, 0.263281, 0.246451, 0.242166,
                0.453704, 0.453704, 0.453704, 0.381255, 0.334578, 0.305527, 0.268909, 0.251367,
                0.517748, 0.517748, 0.517748, 0.416577, 0.364770, 0.331595, 0.287423, 0.264285 };

        final Matrix blackVolMatrix = new Matrix(surfaceStrikes.length, dates.length);
        for (int i = 0; i < surfaceStrikes.length; ++i) {
            for (int j = 0; j < dates.length; ++j) {
                blackVolMatrix.set(i, j, v[i * dates.length + j]);
            }
        }

        final BlackVarianceSurface volTS = new BlackVarianceSurface(todaysDate, dates, new Array(surfaceStrikes),
                blackVolMatrix, dc, BlackVarianceSurface.Extrapolation.ConstantExtrapolation,
                BlackVarianceSurface.Extrapolation.ConstantExtrapolation);
        volTS.setInterpolation(new BicubicSpline());
        return new SmoothImpliedVol(surfaceStrikes, dates, volTS);
    }

    private static LocalVolTermStructure getFixedLocalVolFromHeston(final HestonModel hestonModel,
            final TimeGrid timeGrid) {
        final Handle<BlackVolTermStructure> trueImpliedVolSurf = new Handle<BlackVolTermStructure>(
                new HestonBlackVolSurface(hestonModel, AnalyticHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        AnalyticHestonEngine.Integration.gaussLaguerre(32)));

        final HestonProcess hestonProcess = hestonModel.process();
        final YieldTermStructure rTS = hestonProcess.riskFreeRate().currentLink();

        final LocalVolTermStructure localVol = new NoExceptLocalVolSurface(trueImpliedVolSurf,
                hestonProcess.riskFreeRate(), hestonProcess.dividendYield(), hestonProcess.s0(),
                Math.sqrt(hestonProcess.theta()));

        final LocalVolRNDCalculator localVolRND = new LocalVolRNDCalculator(hestonProcess.s0().currentLink(), rTS,
                hestonProcess.dividendYield().currentLink(), localVol, timeGrid, 101, 0.1, 1e-6, 10000);

        final List<double[]> strikes = new ArrayList<>();
        for (int i = 1; i < timeGrid.size(); ++i) {
            strikes.add(Arrays.stream(localVolRND.mesher(timeGrid.at(i)).locations()).map(Math::exp).toArray());
        }

        final int nStrikes = strikes.get(0).length;
        final Matrix localVolMatrix = new Matrix(nStrikes, timeGrid.size() - 1);
        final double[] expiries = new double[timeGrid.size() - 1];
        for (int i = 1; i < timeGrid.size(); ++i) {
            expiries[i - 1] = timeGrid.at(i);
            for (int j = 0; j < nStrikes; ++j) {
                localVolMatrix.set(j, i - 1, localVol.localVol(timeGrid.at(i), strikes.get(i - 1)[j], true));
            }
        }

        return new FixedLocalVolSurface(rTS.referenceDate(), expiries, strikes, localVolMatrix, rTS.dayCounter(),
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation);
    }

    // ---- test cases -------------------------------------------------------------------------------------------------

    @Test
    public void testBlackScholesFokkerPlanckFwdEquation() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(28, Month.December, 2012));

        final Date maturityDate = todaysDate.add(years(2));
        final double maturity = dc.yearFraction(todaysDate, maturityDate);

        final double s0 = 100;
        final double x0 = Math.log(s0);

        final int xGrid = 2 * 100 + 1;
        final int tGrid = 400;

        final Handle<YieldTermStructure> qTS = flatRate(0.01, dc);
        final Handle<YieldTermStructure> rTS = flatRate(0.035, dc);

        final GeneralizedBlackScholesProcess process = new GeneralizedBlackScholesProcess(quote(s0), qTS, rTS,
                flatVol(0.35, dc));
        final PricingEngine engine = new AnalyticEuropeanEngine(process);

        final FdmMesher uniformMesher = new FdmMesherComposite(
                new FdmBlackScholesMesher(xGrid, process, maturity, s0));
        final FdmLinearOpComposite uniformBSFwdOp = new FdmBlackScholesFwdOp(uniformMesher, process, s0, false);

        final FdmMesher concentratedMesher = new FdmMesherComposite(new FdmBlackScholesMesher(xGrid, process, maturity,
                s0, Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, s0, 0.1, null));
        final FdmLinearOpComposite concentratedBSFwdOp = new FdmBlackScholesFwdOp(concentratedMesher, process, s0,
                false);

        final FdmMesher shiftedMesher = new FdmMesherComposite(new FdmBlackScholesMesher(xGrid, process, maturity, s0,
                Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, s0 * 1.1, 0.2, null));
        final FdmLinearOpComposite shiftedBSFwdOp = new FdmBlackScholesFwdOp(shiftedMesher, process, s0, false);

        final double tol = 0.02;
        for (final double strike : new double[] { 50, 80, 100, 130, 150 }) {
            final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, strike);
            final double expected = npv(new VanillaOption(payoff, new EuropeanExercise(maturityDate)), engine)
                    / rTS.currentLink().discount(maturityDate);

            assertEquals("uniform mesher, strike " + strike, expected,
                    fokkerPlanckPrice1D(uniformMesher, uniformBSFwdOp, payoff, x0, maturity, tGrid), tol);
            assertEquals("concentrated mesher, strike " + strike, expected,
                    fokkerPlanckPrice1D(concentratedMesher, concentratedBSFwdOp, payoff, x0, maturity, tGrid), tol);
            assertEquals("shifted mesher, strike " + strike, expected,
                    fokkerPlanckPrice1D(shiftedMesher, shiftedBSFwdOp, payoff, x0, maturity, tGrid), tol);
        }
    }

    @Test
    public void testSquareRootZeroFlowBC() {
        final double kappa = 1.0;
        final double theta = 0.4;
        final double sigma = 0.8;
        final double v_0 = 0.1;
        final double t = 1.0;

        final double vmin = 0.0005;
        final double h = 0.0001;

        final double[][] expected = {
                { 0.000548, -0.000245, -0.005657, -0.001167, -0.000024 },
                { -0.000595, -0.000701, -0.003296, -0.000883, -0.000691 },
                { -0.001277, -0.001320, -0.003128, -0.001399, -0.001318 },
                { -0.001979, -0.002002, -0.003425, -0.002047, -0.002001 },
                { -0.002715, -0.002730, -0.003920, -0.002760, -0.002730 } };

        for (int i = 0; i < 5; ++i) {
            final double v0 = vmin + i * 0.001;
            final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(v_0, kappa, theta, sigma);

            final double pm2 = rnd.pdf(v0 - 2 * h, t);
            final double pm1 = rnd.pdf(v0 - h, t);
            final double p0 = rnd.pdf(v0, t);
            final double p1 = rnd.pdf(v0 + h, t);
            final double p2 = rnd.pdf(v0 + 2 * h, t);

            // test derivatives
            final double diffusion = sigma * sigma * v0;
            final double drift = (kappa * (v0 - theta) + sigma * sigma / 2) * p0;
            final double flowSym2Order = diffusion / (4 * h) * (p1 - pm1) + drift;
            final double flowSym4Order = diffusion / (24 * h) * (-p2 + 8 * p1 - 8 * pm1 + pm2) + drift;
            final double fwd1Order = diffusion / (2 * h) * (p1 - p0) + drift;
            final double fwd2Order = diffusion / (4 * h) * (4 * p1 - 3 * p0 - p2) + drift;
            final double fwd3Order = diffusion / (12 * h) * (-p2 + 6 * p1 - 3 * p0 - 2 * pm1) + drift;

            assertArrayEquals("v=" + v0, expected[i],
                    new double[] { flowSym2Order, flowSym4Order, fwd1Order, fwd2Order, fwd3Order }, 0.000002);
        }
    }

    /** Zero-flow boundary condition for the transformed Fokker-Planck forward equation. */
    @Test
    public void testTransformedZeroFlowBC() {
        final double kappa = 1.0;
        final double theta = 0.4;
        final double sigma = 2.0;
        final int vGrid = 100;

        final Array v = createStationaryDistributionMesher(kappa, theta, sigma, vGrid).locations(0);
        final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(theta, kappa, theta, sigma);
        final double alpha = 1.0 - 2 * kappa * theta / (sigma * sigma);
        final double[] q = new double[vGrid];
        for (int i = 0; i < vGrid; ++i) {
            q[i] = Math.pow(v.get(i), alpha) * rnd.stationary_pdf(v.get(i));
        }

        for (int i = 0; i < vGrid / 2; ++i) {
            final double hm = v.get(i + 1) - v.get(i);
            final double hp = v.get(i + 2) - v.get(i + 1);

            final double eta = 1.0 / (hm * (hm + hp) * hp);
            final double a = -eta * ((hm + hp) * (hm + hp) - hm * hm);
            final double b = eta * (hm + hp) * (hm + hp);
            final double c = -eta * hm * hm;

            final double df = a * q[i] + b * q[i + 1] + c * q[i + 2];
            final double flow = 0.5 * sigma * sigma * v.get(i) * df + kappa * v.get(i) * q[i];
            assertEquals("v=" + v.get(i), 0.0, flow, 1e-6);
        }
    }

    /**
     * Documentation for this test case:
     * http://www.spanderen.de/2013/05/04/fokker-planck-equation-feller-constraint-and-boundary-conditions/
     */
    @Test
    public void testSquareRootEvolveWithStationaryDensity() {
        final double kappa = 2.5;
        final double theta = 0.2;
        final int vGrid = 100;
        final double eps = 1e-2;

        for (double sigma = 0.2; sigma < 2.01; sigma += 0.1) {
            final double alpha = (1.0 - 2 * kappa * theta / (sigma * sigma));

            final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(theta, kappa, theta, sigma);
            final double vMin = rnd.stationary_invcdf(eps);
            final double vMax = rnd.stationary_invcdf(1 - eps);

            final FdmMesher mesher = new FdmMesherComposite(new Uniform1dMesher(vMin, vMax, vGrid));
            final Array v = mesher.locations(0);
            final TransformationType transform = (sigma < 0.75) ? TransformationType.Plain : TransformationType.Power;
            final boolean power = transform == TransformationType.Power;

            final double[] vq = new double[vGrid];
            final Array p = new Array(vGrid);
            for (int i = 0; i < vGrid; ++i) {
                vq[i] = Math.pow(v.get(i), alpha);
                p.set(i, rnd.stationary_pdf(v.get(i)) * (power ? vq[i] : 1.0));
            }

            final FdmSquareRootFwdOp op = new FdmSquareRootFwdOp(mesher, kappa, theta, sigma, 0, transform);

            final int n = 100;
            final double dt = 0.01;
            final DouglasScheme evolver = new DouglasScheme(0.5, op);
            evolver.setStep(dt);
            for (int i = 1; i <= n; ++i) {
                evolver.step(p, i * dt);
            }

            // interpolate v^alpha * p
            final Array q = new Array(vGrid);
            for (int i = 0; i < vGrid; ++i) {
                q.set(i, power ? p.get(i) : vq[i] * p.get(i));
            }
            final NaturalCubicInterpolation spline = naturalCubicSpline(v, q);
            final double calculated = new GaussLobattoIntegral(1000000, 1e-6)
                    .op(x -> spline.op(x, true) * Math.pow(x, -alpha), v.first(), v.last());

            assertEquals("sigma " + sigma, 1 - 2 * eps, calculated, 0.005);
        }
    }

    @Test
    public void testSquareRootLogEvolveWithStationaryDensity() {
        final double kappa = 2.5;
        final double theta = 0.2;
        final int vGrid = 1000;
        final double eps = 1e-2;

        for (double sigma = 0.2; sigma < 2.01; sigma += 0.1) {
            // should not go to very large negative values, distributions flattens with sigma
            // causing numerical instabilities log/exp evaluations
            final double lowerLimit = 0.001;

            final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(theta, kappa, theta, sigma);

            final double vMin = Math.max(lowerLimit, rnd.stationary_invcdf(eps));
            final double lowEps = Math.max(eps, rnd.stationary_cdf(lowerLimit));

            final double expected = 1 - eps - lowEps;
            final double vMax = rnd.stationary_invcdf(1 - eps);

            final FdmMesherComposite mesher = new FdmMesherComposite(
                    new Uniform1dMesher(Math.log(vMin), Math.log(vMax), vGrid));
            final Array v = mesher.locations(0);

            final Array p = new Array(vGrid);
            for (int i = 0; i < v.size(); ++i) {
                p.set(i, stationaryLogProbabilityFct(kappa, theta, sigma, v.get(i)));
            }

            final FdmSquareRootFwdOp op = new FdmSquareRootFwdOp(mesher, kappa, theta, sigma, 0,
                    TransformationType.Log);

            final int n = 100;
            final double dt = 0.01;
            final DouglasScheme evolver = new DouglasScheme(0.5, op);
            evolver.setStep(dt);
            for (int i = 1; i <= n; ++i) {
                evolver.step(p, i * dt);
            }

            assertEquals("sigma " + sigma, expected, simpsonIntegral(mesher).integrate(p), 0.005);
        }
    }

    /** Fokker-Planck forward equation for the square root process with Dirac start. */
    @Test
    public void testSquareRootFokkerPlanckFwdEquation() {
        final double kappa = 1.2;
        final double theta = 0.4;
        final double sigma = 0.7;
        final double v0 = theta;

        final double maturity = 1.0;

        final int xGrid = 1001;
        final int tGrid = 500;

        final double vol = sigma * Math.sqrt(theta / (2 * kappa));
        final double upperBound = theta + 6 * vol;
        final double lowerBound = Math.max(0.0002, theta - 6 * vol);

        final FdmMesher mesher = new FdmMesherComposite(new Uniform1dMesher(lowerBound, upperBound, xGrid));
        final Array x = mesher.locations(0);

        final FdmSquareRootFwdOp op = new FdmSquareRootFwdOp(mesher, kappa, theta, sigma, 0);

        final double dt = maturity / tGrid;
        final int n = 5;

        final Array p = new Array(xGrid);
        final SquareRootProcessRNDCalculator rndCalculator = new SquareRootProcessRNDCalculator(v0, kappa, theta,
                sigma);
        for (int i = 0; i < p.size(); ++i) {
            p.set(i, rndCalculator.pdf(x.get(i), n * dt));
        }

        final DouglasScheme evolver = new DouglasScheme(0.5, op);
        evolver.setStep(dt);
        for (double t = (n + 1) * dt; t <= maturity + 20 * QL_EPSILON; t += dt) {
            evolver.step(p, t);
        }

        for (int i = 0; i < x.size(); ++i) {
            assertEquals("x=" + x.get(i), rndCalculator.pdf(x.get(i), maturity), p.get(i), 0.002);
        }
    }

    @Test
    public void testHestonFokkerPlanckFwdEquation() {
        final FokkerPlanckFwdTestCase[] testCases = {
                // Feller constraint violated, high vol-of-vol case
                // \frac{2\kappa\theta}{\sigma^2} = 2.0 * 1.0 * 0.05 / 0.2 = 0.5 < 1
                new FokkerPlanckFwdTestCase(100.0, 0.01, 0.02, 0.05, 1.0, 0.05, -0.75, Math.sqrt(0.2), 101, 401, 25,
                        0.02, 0.05, TransformationType.Power, FdmHestonGreensFct.Algorithm.Gaussian),
                new FokkerPlanckFwdTestCase(100.0, 0.01, 0.02, 0.05, 1.0, 0.05, -0.75, Math.sqrt(0.2), 201, 501, 10,
                        0.005, 0.02, TransformationType.Log, FdmHestonGreensFct.Algorithm.Gaussian),
                new FokkerPlanckFwdTestCase(100.0, 0.01, 0.02, 0.05, 1.0, 0.05, -0.75, Math.sqrt(0.2), 201, 501, 25,
                        0.01, 0.03, TransformationType.Log, FdmHestonGreensFct.Algorithm.ZeroCorrelation),
                // Feller constraint fulfilled, low vol-of-vol case
                // \frac{2\kappa\theta}{\sigma^2} = 2.0 * 1.0 * 0.05 / 0.05 = 2.0 > 1
                new FokkerPlanckFwdTestCase(100.0, 0.01, 0.02, 0.05, 1.0, 0.05, -0.75, Math.sqrt(0.05), 201, 401, 5,
                        0.01, 0.02, TransformationType.Plain, FdmHestonGreensFct.Algorithm.Gaussian) };

        for (final FokkerPlanckFwdTestCase testCase : testCases) {
            hestonFokkerPlanckFwdEquationTest(testCase);
        }
    }

    /**
     * Fokker-Planck forward equation for the Heston process Log Transformation with leverage LV limiting case.
     */
    @Test
    public void testHestonFokkerPlanckFwdEquationLogLVLeverage() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(28, Month.December, 2012));

        final Date maturityDate = todaysDate.add(years(1));
        final double maturity = dc.yearFraction(todaysDate, maturityDate);

        final double s0 = 100;
        final double x0 = Math.log(s0);

        final double kappa = 1.0;
        final double theta = 1.0;
        final double rho = -0.75;
        final double sigma = 0.02;
        final double v0 = theta;

        final DayCounter dayCounter = new Actual365Fixed();

        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flatRate(todaysDate, 0.0, dayCounter);
        final Handle<YieldTermStructure> qTS = flatRate(todaysDate, 0.0, dayCounter);

        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma, rho);

        final int xGrid = 201;
        final int vGrid = 401;
        final int tGrid = 25;

        final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(v0, kappa, theta, sigma);
        final double upperBound = rnd.stationary_invcdf(0.99);
        final double lowerBound = rnd.stationary_invcdf(0.01);

        final double beta = 10.0;
        final List<CPointSpec> critPoints = Arrays.asList(new CPointSpec(lowerBound, beta, true),
                new CPointSpec(v0, beta / 100, true), new CPointSpec(upperBound, beta, true));
        final Fdm1dMesher varianceMesher = new Concentrating1dMesher(lowerBound, upperBound, vGrid, critPoints);
        final Fdm1dMesher equityMesher = new Concentrating1dMesher(Math.log(2.0), Math.log(600.0), xGrid, x0 + 0.005,
                0.1, true);
        final FdmMesherComposite mesher = new FdmMesherComposite(equityMesher, varianceMesher);

        final SmoothImpliedVol smoothSurface = createSmoothImpliedVol(dayCounter);
        final BlackScholesMertonProcess lvProcess = new BlackScholesMertonProcess(spot, qTS, rTS,
                new Handle<BlackVolTermStructure>(smoothSurface.surface));

        // step two days using non-correlated process
        final double eT = 2.0 / 365;

        final Array p = new Array(mesher.layout().size());
        final double vol0 = lvProcess.blackVolatility().currentLink().blackVol(0.0, s0, true);
        final double bsV0 = vol0 * vol0;

        for (final FdmLinearOpIterator iter : mesher.layout()) {
            final double x = mesher.location(iter, 0);
            final double v = mesher.location(iter, 1);
            // the extreme tail probabilities of the non central
            // chi square distribution lead to numerical exceptions
            // on some platforms
            final double pV = (Math.abs(v - v0) < 5 * sigma * Math.sqrt(v0 * eT)) ? rnd.pdf(v, eT) : 0.0;
            final double pX = 1.0 / Math.sqrt(2 * Math.PI * bsV0 * eT)
                    * Math.exp(-0.5 * (x - x0) * (x - x0) / (bsV0 * eT));
            p.set(iter.index(), pV * pX);
        }
        final double dt = (maturity - eT) / tGrid;

        final double[] denseStrikes = { 2.222222222, 11.11111111, 20, 25, 30, 35, 40, 44.44444444, 50, 55, 60, 65, 70,
                75.55555556, 80, 84.44444444, 88.88888889, 93.33333333, 97.77777778, 100, 102.2222222, 106.6666667,
                111.1111111, 115.5555556, 120, 124.4444444, 166.6666667, 222.2222222, 444.4444444, 666.6666667 };

        final FixedLocalVolSurface leverage = new FixedLocalVolSurface(todaysDate, Arrays.asList(smoothSurface.dates),
                denseStrikes, createLocalVolMatrixFromProcess(lvProcess, denseStrikes, smoothSurface.dates), dc,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation);

        final FdmLinearOpComposite hestonFwdOp = new FdmHestonFwdOp(mesher, hestonProcess, TransformationType.Plain,
                leverage);
        final HundsdorferScheme evolver = new HundsdorferScheme(FdmSchemeDesc.Hundsdorfer().theta,
                FdmSchemeDesc.Hundsdorfer().mu, hestonFwdOp);

        double t = dt;
        evolver.setStep(dt);
        for (int i = 0; i < tGrid; ++i, t += dt) {
            evolver.step(p, t);
        }

        final Exercise exercise = new EuropeanExercise(maturityDate);
        final PricingEngine fdmEngine = new FdBlackScholesVanillaEngine(lvProcess, 50, 201, 0, FdmSchemeDesc.Douglas(),
                true, 0.2);

        for (int strike = 5; strike < 200; strike += 10) {
            final StrikedTypePayoff payoff = new CashOrNothingPayoff(Option.Type.Put, strike, 1.0);

            final Array pd = new Array(p.size());
            for (final FdmLinearOpIterator iter : mesher.layout()) {
                pd.set(iter.index(), payoff.get(Math.exp(mesher.location(iter, 0))) * p.get(iter.index()));
            }

            final double calculated = fokkerPlanckPrice2D(pd, mesher) * rTS.currentLink().discount(maturityDate);
            final double expected = npv(new VanillaOption(payoff, exercise), fdmEngine);
            assertEquals("strike " + strike, expected, calculated, 0.015);
        }
    }

    @Test
    public void testBlackScholesFokkerPlanckFwdEquationLocalVol() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.July, 2014));

        final double s0 = 100;
        final double x0 = Math.log(s0);

        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(todaysDate, 0.035, dayCounter);
        final Handle<YieldTermStructure> qTS = flatRate(todaysDate, 0.01, dayCounter);

        final SmoothImpliedVol smoothImpliedVol = createSmoothImpliedVol(dayCounter);
        final double[] strikes = smoothImpliedVol.strikes;
        final Date[] dates = smoothImpliedVol.dates;
        final Handle<BlackVolTermStructure> vTS = new Handle<BlackVolTermStructure>(smoothImpliedVol.surface);

        final int xGrid = 101;
        final int tGrid = 51;

        final Handle<Quote> spot = quote(s0);
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(spot, qTS, rTS, vTS);
        final LocalVolTermStructure localVol = new NoExceptLocalVolSurface(vTS, rTS, qTS, spot, 0.2);
        final PricingEngine engine = new AnalyticEuropeanEngine(process);

        final double tol = 0.05;
        for (int i = 1; i < dates.length; i += 2) {
            for (int j = 3; j < strikes.length - 3; j += 2) {
                final Date maturityDate = dates[i];
                final double maturity = dc.yearFraction(todaysDate, maturityDate);
                final double discount = rTS.currentLink().discount(maturityDate);

                final FdmMesher uniformMesher = new FdmMesherComposite(
                        new FdmBlackScholesMesher(xGrid, process, maturity, s0));
                final FdmMesher concentratedMesher = new FdmMesherComposite(new FdmBlackScholesMesher(xGrid, process,
                        maturity, s0, Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, s0, 0.1, null));
                final FdmMesher shiftedMesher = new FdmMesherComposite(new FdmBlackScholesMesher(xGrid, process,
                        maturity, s0, Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, s0 * 1.1, 0.2, null));

                final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, strikes[j]);
                final double expected = npv(new VanillaOption(payoff, new EuropeanExercise(maturityDate)), engine);

                for (final FdmMesher mesher : new FdmMesher[] { uniformMesher, concentratedMesher, shiftedMesher }) {
                    final FdmLinearOpComposite op = new FdmLocalVolFwdOp(mesher, spot.currentLink(), rTS.currentLink(),
                            qTS.currentLink(), localVol);
                    final String name = mesher == uniformMesher ? "uniform"
                            : mesher == concentratedMesher ? "concentrated" : "shifted";
                    assertEquals(name + " mesher, strike " + strikes[j] + ", " + maturityDate, expected,
                            fokkerPlanckPrice1D(mesher, op, payoff, x0, maturity, tGrid) * discount, tol);
                }
            }
        }
    }

    @Test
    public void testLocalVolsvSLVPropDensity() {
        final Date todaysDate = setEvaluationDate(new Date(5, Month.October, 2015));
        final Date finalDate = todaysDate.add(years(1));

        final Handle<Quote> spot = quote(100);
        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> rTS = flatRate(todaysDate, 0.01, dayCounter);
        final Handle<YieldTermStructure> qTS = flatRate(todaysDate, 0.02, dayCounter);
        final Handle<BlackVolTermStructure> vTS = new Handle<BlackVolTermStructure>(
                createSmoothImpliedVol(dayCounter).surface);

        // Heston parameter from implied calibration
        final double kappa = 2.0;
        final double theta = 0.074;
        final double rho = -0.51;
        final double sigma = 0.8;
        final double v0 = 0.1974;

        final Handle<HestonModel> hestonModel = new Handle<HestonModel>(
                new HestonModel(new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma, rho)));

        final NoExceptLocalVolSurface localVol = new NoExceptLocalVolSurface(vTS, rTS, qTS, spot, 0.3);
        localVol.enableExtrapolation();

        final int vGrid = 151;
        final int xGrid = 51;
        final HestonSLVFokkerPlanckFdmParams fdmParams = new HestonSLVFokkerPlanckFdmParams(xGrid, vGrid, 500, 50,
                100.0, 5, 2, 0.1, 1e-4, 10000, 1e-5, 1e-5, 0.0000025, 1.0, 0.1, 0.9, 1e-5,
                HestonSLVFokkerPlanckFdmParams.GreensFctAlgorithm.ZeroCorrelation, TransformationType.Log,
                FdmSchemeDesc.ModifiedCraigSneyd());

        final HestonSLVFDMModel slvModel = new HestonSLVFDMModel(new Handle<LocalVolTermStructure>(localVol),
                hestonModel, finalDate, fdmParams, true);
        final List<HestonSLVFDMModel.LogEntry> logEntries = slvModel.logEntries();
        assertFalse("no log entries", logEntries.isEmpty());

        final SquareRootProcessRNDCalculator squareRootRndCalculator = new SquareRootProcessRNDCalculator(v0, kappa,
                theta, sigma);

        for (final HestonSLVFDMModel.LogEntry logEntry : logEntries) {
            final double t = logEntry.t;
            if (t > 0.2) {
                final Array x = new Array(logEntry.mesher.getFdm1dMeshers().get(0).locations());
                final double[] z = logEntry.mesher.getFdm1dMeshers().get(1).locations();

                for (int i = 0; i < z.length; ++i) {
                    final Array slice = new Array(xGrid);
                    for (int k = 0; k < xGrid; ++k) {
                        slice.set(k, logEntry.prob.get(i * xGrid + k));
                    }
                    final double v = Math.exp(z[i]);
                    final double expected = squareRootRndCalculator.pdf(v, t);
                    final double calculated = new DiscreteSimpsonIntegral().op(x, slice) / v;

                    assertTrue("v=" + v + ", t=" + t + ": expected " + expected + ", calculated " + calculated,
                            Math.abs(expected - calculated) <= 0.01
                                    || Math.abs((expected - calculated) / expected) <= 0.04);
                }
            }
        }
    }

    @Test
    public void testBarrierPricingViaHestonLocalVol() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.November, 2015));

        final double s0 = 100;
        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flatRate(0.1, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.025, dc);

        final HestonModel hestonModel = new HestonModel(
                new HestonProcess(rTS, qTS, spot, 0.19, 2.0, 0.09, 0.8, -0.75));
        final HestonBlackVolSurface surf = new HestonBlackVolSurface(hestonModel);

        final double[] strikeValues = { 50, 75, 100, 125, 150, 200, 400 };
        final Period[] maturities = { months(1), months(2), months(3), months(4), months(5), months(6), months(9),
                years(1), months(18), years(2), years(3), years(5) };

        final PricingEngine hestonEngine = new AnalyticHestonEngine(hestonModel, 164);

        for (final double strike : strikeValues) {
            for (final Period maturity : maturities) {
                final Date exerciseDate = todaysDate.add(maturity);
                final double t = dc.yearFraction(todaysDate, exerciseDate);
                final double impliedVol = surf.blackVol(t, strike, true);

                final GeneralizedBlackScholesProcess bsProcess = new GeneralizedBlackScholesProcess(spot, qTS, rTS,
                        flatVol(impliedVol, dc));
                final VanillaOption option = new VanillaOption(
                        new PlainVanillaPayoff(s0 < strike ? Option.Type.Call : Option.Type.Put, strike),
                        new EuropeanExercise(exerciseDate));

                final double analyticNPV = npv(option, new AnalyticEuropeanEngine(bsProcess));
                final double tol = 1e-3;
                assertEquals("Heston, strike " + strike + ", " + maturity, analyticNPV, npv(option, hestonEngine), tol);
                assertEquals("local volatility, strike " + strike + ", " + maturity, analyticNPV,
                        npv(option, new FdBlackScholesVanillaEngine(bsProcess, 201, 801, 0, FdmSchemeDesc.Douglas(),
                                true, -Constants.NULL_REAL)),
                        tol);
            }
        }
    }

    @Test
    public void testMonteCarloVsFdmPricing() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.December, 2015));
        final Exercise exercise = new EuropeanExercise(todaysDate.add(years(1)));

        final double s0 = 100;
        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flatRate(0.05, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.02, dc);

        final double kappa = 2.0;
        final double theta = 0.18;
        final double rho = -0.75;
        final double sigma = 0.8;
        final double v0 = 0.19;

        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma, rho);
        final LocalVolTermStructure leverageFct = new LocalConstantVol(todaysDate, 0.25, dc);

        final PricingEngine mcEngine = new MakeMCEuropeanHestonEngine(
                new HestonStochasticLocalVolProcess(hestonProcess, leverageFct))
                .withStepsPerYear(100)
                .withAntitheticVariate()
                .withSamples(10000)
                .withSeed(1234)
                .value();

        final PricingEngine fdEngine = new FdHestonVanillaEngine(new HestonModel(hestonProcess), 51, 401, 101, 0,
                FdmSchemeDesc.ModifiedCraigSneyd(), leverageFct, 1.0);

        final HestonProcess mixingProcess = new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma * 10, rho,
                HestonProcess.Discretization.QuadraticExponentialMartingale);
        final PricingEngine fdEngineWithMixingFactor = new FdHestonVanillaEngine(new HestonModel(mixingProcess), 51,
                401, 101, 0, FdmSchemeDesc.ModifiedCraigSneyd(), leverageFct, 0.1);

        for (final double strike : new double[] { s0, 1.1 * s0 }) {
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike), exercise);

            final double priceFDM = npv(option, fdEngine);
            final double priceFDMWithMix = npv(option, fdEngineWithMixingFactor);
            final double priceMC = npv(option, mcEngine);
            final double priceError = option.errorEstimate();

            assertTrue("Monte Carlo error " + priceError, priceError <= 0.1);
            assertEquals("Monte Carlo, strike " + strike, priceFDM, priceMC, 2.3 * priceError);
            assertEquals("mixing factor, strike " + strike, priceFDM, priceFDMWithMix, 0.0);
        }
    }

    @Test
    public void testMonteCarloCalibration() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.January, 2016));
        final Date maturityDate = todaysDate.add(years(1));

        final double s0 = 100;
        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flatRate(0.05, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.02, dc);

        final Handle<LocalVolTermStructure> localVol = new Handle<LocalVolTermStructure>(
                new LocalConstantVol(todaysDate, 0.3, dc));

        // parameter of the "calibrated" Heston model
        final HestonModel hestonModel = new HestonModel(
                new HestonProcess(rTS, qTS, spot, 0.09, 1.0, 0.06, 0.4, -0.75));

        final int xGrid = 400;
        final int nSim = 40000;
        final LocalVolTermStructure leverageFct = new HestonSLVMCModel(localVol, new Handle<HestonModel>(hestonModel),
                new SobolBrownianGeneratorFactory(SobolBrownianGenerator.Ordering.Diagonal, 1234,
                        SobolRsg.DirectionIntegers.JoeKuoD7),
                maturityDate, 91, xGrid, nSim, new ArrayList<>(), 1.0).leverageFunction();

        final PricingEngine bsEngine = new AnalyticEuropeanEngine(
                new GeneralizedBlackScholesProcess(spot, qTS, rTS, flatVol(0.3, dc)));

        final double[] strikes = { 50, 80, 100, 120, 150, 200 };
        final Date[] maturities = { todaysDate.add(months(3)), todaysDate.add(months(6)),
                todaysDate.add(months(12)) };

        double qualityFactor = 0.0;
        double maxQualityFactor = 0.0;
        int nValues = 0;

        for (final Date maturity : maturities) {
            final double maturityTime = dc.yearFraction(todaysDate, maturity);
            final PricingEngine fdEngine = new FdHestonVanillaEngine(hestonModel,
                    Math.max(26, (int) (maturityTime * 51)), 201, 51, 0, FdmSchemeDesc.ModifiedCraigSneyd(),
                    leverageFct, 1.0);
            final Exercise exercise = new EuropeanExercise(maturity);

            for (final double strike : strikes) {
                final VanillaOption option = new VanillaOption(
                        new PlainVanillaPayoff(strike < s0 ? Option.Type.Put : Option.Type.Call, strike), exercise);

                final double bsNPV = npv(option, bsEngine);
                final double bsVega = option.vega();
                if (bsNPV > 0.02) {
                    final double diff = Math.abs(npv(option, fdEngine) - bsNPV) / bsVega * 1e4;
                    qualityFactor += diff;
                    maxQualityFactor = Math.max(maxQualityFactor, diff);
                    ++nValues;
                }
            }
        }

        assertEquals("average calibration quality in bp", 0.0, qualityFactor / nValues, 7.5);
        assertEquals("maximum calibration error in bp", 0.0, maxQualityFactor, 15.0);
    }

    /**
     * Double no touch pricing with SLV and mixing.
     *
     * <p>A more detailed description of this test case can found on
     * https://hpcquantlib.wordpress.com/2016/01/10/monte-carlo-calibration-of-the-heston-stochastic-local-volatiltiy-model/
     *
     * <p>The comparison of Black-Scholes and SLV prices is derived from figure 8.8 in Iain J. Clark's book, Foreign
     * Exchange Option Pricing: A Practitioner's Guide.
     */
    @Test
    public void testMoustacheGraph() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.January, 2016));
        final Date maturityDate = todaysDate.add(years(1));

        final double s0 = 100;
        final Handle<Quote> spot = quote(s0);

        // parameter of the "calibrated" Heston model
        final double kappa = 1.0;
        final double theta = 0.06;
        final double rho = -0.8;
        final double sigma = 0.8;
        final double v0 = 0.09;

        final Handle<YieldTermStructure> rTS = flatRate(0.02, dc);
        final Handle<YieldTermStructure> qTS = flatRate(0.01, dc);

        final HestonModel hestonModel = new HestonModel(
                new HestonProcess(rTS, qTS, spot, v0, kappa, theta, sigma, rho));

        final Exercise europeanExercise = new EuropeanExercise(maturityDate);
        final VanillaOption vanillaOption = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, s0),
                europeanExercise);
        final double hestonNPV = npv(vanillaOption, new AnalyticHestonEngine(hestonModel));
        final double implVol = vanillaOption.impliedVolatility(hestonNPV,
                new GeneralizedBlackScholesProcess(spot, qTS, rTS, flatVol(Math.sqrt(theta), dc)));

        final PricingEngine analyticEngine = new AnalyticDoubleBarrierBinaryEngine(
                new GeneralizedBlackScholesProcess(spot, qTS, rTS, flatVol(implVol, dc)));

        final List<Double> expiries = new ArrayList<>();
        final Period timeStepPeriod = new Period(1, TimeUnit.Weeks);
        for (Date expiry = todaysDate.add(timeStepPeriod); expiry.le(maturityDate); expiry = expiry
                .add(timeStepPeriod)) {
            expiries.add(dc.yearFraction(todaysDate, expiry));
        }

        // first build the true local vol surface from another Heston model
        final Handle<LocalVolTermStructure> localVol = new Handle<LocalVolTermStructure>(
                getFixedLocalVolFromHeston(hestonModel, new TimeGrid(expiries)));

        final int xGrid = 100;
        final int nSim = 20000;
        final double eta = 0.90;

        final HestonModel modHestonModel = new HestonModel(
                new HestonProcess(rTS, qTS, spot, v0, kappa, theta, eta * sigma, rho));

        final LocalVolTermStructure leverageFct = new HestonSLVMCModel(localVol,
                new Handle<HestonModel>(modHestonModel),
                new SobolBrownianGeneratorFactory(SobolBrownianGenerator.Ordering.Diagonal, 1234,
                        SobolRsg.DirectionIntegers.JoeKuoD7),
                maturityDate, 182, xGrid, nSim, new ArrayList<>(), 1.0).leverageFunction();

        final PricingEngine fdEngine = new FdHestonDoubleBarrierEngine(modHestonModel, 51, 101, 31, 0,
                FdmSchemeDesc.Hundsdorfer(), leverageFct, 1.0);

        final double[] expected = { 0.0334, 0.1141, 0.1319, 0.0957, 0.0464, 0.0058, -0.0192, -0.0293, -0.0297, -0.0251,
                -0.0192, -0.0134, -0.0084, -0.0045, -0.0015, 0.0005, 0.0017, 0.0020 };

        for (int i = 0; i < 18; ++i) {
            final double dist = 10.0 + 5.0 * i;
            final double barrierLo = Math.max(s0 - dist, 1e-2);
            final double barrierHi = s0 + dist;
            final DoubleBarrierOption doubleBarrier = new DoubleBarrierOption(DoubleBarrierType.KnockOut, barrierLo,
                    barrierHi, 0.0, new CashOrNothingPayoff(Option.Type.Call, 0.0, 1.0), europeanExercise);

            doubleBarrier.setPricingEngine(analyticEngine);
            final double bsNPV = doubleBarrier.NPV();
            doubleBarrier.setPricingEngine(fdEngine);
            final double slvNPV = doubleBarrier.NPV();

            assertEquals("barriers " + barrierLo + ", " + barrierHi, expected[i], slvNPV - bsNPV, 1e-2);
        }
    }

    @Test
    public void testDiffusionAndDriftSlvProcess() {
        final Date todaysDate = setEvaluationDate(new Date(6, Month.June, 2020));
        final DayCounter dc = new Actual365Fixed();
        final Date maturityDate = todaysDate.add(months(6));
        final double maturity = dc.yearFraction(todaysDate, maturityDate);

        final double s0 = 100;
        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flatRate(todaysDate, -0.005, dc);
        final Handle<YieldTermStructure> qTS = flatRate(todaysDate, 0.04, dc);

        final LocalVolTermStructure localVol = getFixedLocalVolFromHeston(
                new HestonModel(new HestonProcess(rTS, qTS, spot, 0.1, 1.0, 0.13, 0.8, 0.4)),
                new TimeGrid(maturity, 20));

        final double v0 = 1.0;
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, v0, 2.5, 1.0, 2.4, -0.75);
        final HestonStochasticLocalVolProcess slvProcess = new HestonStochasticLocalVolProcess(hestonProcess,
                localVol);

        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, s0),
                new EuropeanExercise(maturityDate));
        final double expected = npv(option, new FdHestonVanillaEngine(new HestonModel(hestonProcess), 26, 201, 101, 0,
                FdmSchemeDesc.ModifiedCraigSneyd(), localVol, 1.0));

        final int nSims = 16733;
        final int nTimeSteps = 40;
        final double df = rTS.currentLink().discount(maturity);

        final SobolBrownianBridgeRsg rsg = new SobolBrownianBridgeRsg(2, nTimeSteps,
                SobolBrownianGenerator.Ordering.Diagonal, 12345, SobolRsg.DirectionIntegers.JoeKuoD7);

        final Array xt = new Array(2);
        final Array dw = new Array(2);
        final GeneralStatistics stats = new GeneralStatistics();

        final double dt = maturity / nTimeSteps;
        final double sqrtDt = Math.sqrt(dt);

        for (int i = 0; i < nSims; ++i) {
            double t = 0.0;
            Array x = new Array(new double[] { s0, v0 });

            final double[] n = rsg.nextSequence().value();
            for (int j = 0; j < nTimeSteps; ++j, t += dt) {
                dw.set(0, n[j]);
                dw.set(1, n[j + nTimeSteps]);

                // full truncation scheme
                xt.set(0, x.get(0));
                xt.set(1, (x.get(1) > 0) ? x.get(1) : 0.0);

                x = slvProcess.apply(x,
                        slvProcess.diffusion(t, xt).mul(sqrtDt).mul(dw).add(slvProcess.drift(t, xt).mul(dt)));
            }
            stats.add(df * option.payoff().get(x.get(0)));
        }

        assertEquals(expected, stats.mean(), 2.35 * stats.errorEstimate());
    }

    // ---- a leverage function of one gives the Heston model; these cases have no C++ counterpart ---------------------

    /** With a leverage of one the SLV process makes the steps of the quadratic exponential Heston scheme. */
    @Test
    public void unitLeverageGivesTheHestonMonteCarloPrice() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.December, 2015));

        final HestonProcess hestonProcess = new HestonProcess(flatRate(0.05, dc), flatRate(0.02, dc), quote(100.0),
                0.19, 2.0, 0.18, 0.8, -0.75, HestonProcess.Discretization.QuadraticExponential);
        final HestonStochasticLocalVolProcess slvProcess = new HestonStochasticLocalVolProcess(hestonProcess,
                new LocalConstantVol(todaysDate, 1.0, dc));

        for (final double strike : new double[] { 90.0, 100.0, 110.0 }) {
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike),
                    new EuropeanExercise(todaysDate.add(years(1))));
            final double heston = npv(option, new MakeMCEuropeanHestonEngine(hestonProcess).withStepsPerYear(50)
                    .withSamples(2000).withSeed(1234).value());
            final double slv = npv(option, new MakeMCEuropeanHestonEngine(slvProcess).withStepsPerYear(50)
                    .withSamples(2000).withSeed(1234).value());
            assertTrue("strike " + strike + ": " + heston + ", " + slv, Tolerance.tight(slv, heston));
        }
    }

    @Test
    public void unitLeverageGivesTheHestonFiniteDifferencePrice() {
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date todaysDate = setEvaluationDate(new Date(5, Month.December, 2015));

        final HestonModel hestonModel = new HestonModel(new HestonProcess(flatRate(0.05, dc), flatRate(0.02, dc),
                quote(100.0), 0.19, 2.0, 0.18, 0.8, -0.75));
        final PricingEngine heston = new FdHestonVanillaEngine(hestonModel, 30, 100, 50, 0,
                FdmSchemeDesc.Hundsdorfer());
        final PricingEngine slv = new FdHestonVanillaEngine(hestonModel, 30, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(),
                new LocalConstantVol(todaysDate, 1.0, dc), 1.0);

        for (final double strike : new double[] { 90.0, 100.0, 110.0 }) {
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, strike),
                    new EuropeanExercise(todaysDate.add(years(1))));
            option.setPricingEngine(heston);
            final double[] expected = { option.NPV(), option.delta(), option.gamma(), option.theta() };
            option.setPricingEngine(slv);
            final double[] calculated = { option.NPV(), option.delta(), option.gamma(), option.theta() };
            for (int i = 0; i < expected.length; ++i) {
                assertTight("result " + i + ", strike " + strike, expected[i], calculated[i], 1e-10 * Math.abs(expected[i]));
            }
        }
    }
}
