/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.methods.finitedifferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.volatility.SviSmileSection;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.integrals.GaussHermiteIntegration;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.utilities.BSMRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.CEVRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.GBSMRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.HestonRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.LocalVolRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.SmileSectionRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.SquareRootProcessRNDCalculator;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.AtmSmileSection;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.NoExceptLocalVolSurface;
import org.jquantlib.testsuite.experimental.volatility.DumasParametricVolSurface;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

/**
 * Port of {@code test-suite/riskneutraldensitycalculator.cpp}, with the data and tolerances of C++.
 */
public class RiskNeutralDensityCalculatorTest {

    private static final DayCounter DC = new Actual365Fixed();

    private static Handle<YieldTermStructure> flat(final Date today, final double rate) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, DC));
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static BlackScholesMertonProcess flatProcess(final Date today, final double s0, final double r,
            final double q, final double v) {
        return new BlackScholesMertonProcess(quote(s0), flat(today, q), flat(today, r),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, v, DC)));
    }

    @Test
    public void testDensityAgainstOptionPrices() {
        final Date today = new Settings().evaluationDate().clone();
        final double s0 = 100.0;
        final double r = 0.075;
        final double q = 0.04;
        final double v = 0.27;
        final BlackScholesMertonProcess process = flatProcess(today, s0, r, q, v);
        final BSMRNDCalculator bsm = new BSMRNDCalculator(process);
        final double tol = 10.0 * Math.sqrt(Constants.QL_EPSILON);

        for (final double t : new double[] { 0.5, 1.0, 2.0 }) {
            final double stdDev = v * Math.sqrt(t);
            final double df = process.riskFreeRate().currentLink().discount(t);
            final double fwd = s0 * process.dividendYield().currentLink().discount(t) / df;

            for (final double strike : new double[] { 75.0, 100.0, 150.0 }) {
                final String at = " t=" + t + " K=" + strike;
                final double xs = Math.log(strike);
                assertEquals("cdf" + at,
                        new BlackCalculator(Option.Type.Put, strike, fwd, stdDev, df).strikeSensitivity() / df,
                        bsm.cdf(xs, t), tol);

                final double h = strike * Math.sqrt(Constants.QL_EPSILON);
                final double up = new BlackCalculator(Option.Type.Put, strike + h, fwd, stdDev, df).strikeSensitivity();
                final double down =
                        new BlackCalculator(Option.Type.Put, strike - h, fwd, stdDev, df).strikeSensitivity();
                assertEquals("pdf" + at, strike / df * (up - down) / (2.0 * h), bsm.pdf(xs, t), tol);
            }
        }
    }

    @Test
    public void testBSMagainstHestonRND() {
        final Date today = new Settings().evaluationDate().clone();
        final double s0 = 10.0;
        final double r = 0.155;
        final double q = 0.0721;
        final double v = 0.27;
        final double theta = v * v;

        final BSMRNDCalculator bsm = new BSMRNDCalculator(flatProcess(today, s0, r, q, v));
        final HestonRNDCalculator heston = new HestonRNDCalculator(new HestonProcess(flat(today, r), flat(today, q),
                quote(s0), v * v, 1.0, theta, 0.0001, -0.75), 1.0e-8, 10000);

        for (final double t : new double[] { 0.5, 1.0, 2.0 }) {
            for (final double strike : new double[] { 7.5, 10.0, 15.0 }) {
                final double xs = Math.log(strike);
                assertEquals("pdf t=" + t + " K=" + strike, bsm.pdf(xs, t), heston.pdf(xs, t), 1.0e-4);
                assertEquals("cdf t=" + t + " K=" + strike, bsm.cdf(xs, t), heston.cdf(xs, t), 1.0e-4);
            }
            for (final double prob : new double[] { 1.0e-6, 0.01, 0.5, 0.99, 1.0 - 1.0e-6 }) {
                assertEquals("invcdf t=" + t + " p=" + prob, bsm.invcdf(prob, t), heston.invcdf(prob, t), 1.0e-3);
            }
        }
    }

    private static List<Double> adaptiveTimeGrid(final int maxStepsPerYear, final int minStepsPerYear,
            final double decay, final double endTime) {
        final double maxDt = 1.0 / maxStepsPerYear;
        final double minDt = 1.0 / minStepsPerYear;
        final List<Double> times = new ArrayList<Double>();
        double t = 0.0;
        times.add(t);
        while (t < endTime) {
            t += maxDt * Math.exp(-decay * t) + minDt * (1.0 - Math.exp(-decay * t));
            times.add(Math.min(endTime, t));
        }
        return times;
    }

    @Test
    public void testLocalVolatilityRND() {
        final Date today = new Date(28, Month.December, 2012);
        new Settings().setEvaluationDate(today);

        final double s0 = 100.0;
        final double v = 0.25;
        final Handle<Quote> spot = quote(s0);
        final Handle<YieldTermStructure> rTS = flat(today, 0.015);
        final Handle<YieldTermStructure> qTS = flat(today, 0.025);
        final YieldTermStructure r = rTS.currentLink();
        final YieldTermStructure q = qTS.currentLink();

        final TimeGrid timeGrid = new TimeGrid(1.0, 101);
        final LocalVolRNDCalculator constVolCalc = new LocalVolRNDCalculator(spot.currentLink(), r, q,
                new LocalConstantVol(today, v, DC), timeGrid, 201, 0.1, 1.0e-6, 10000);

        final double rTol = 0.01;
        final double atol = 0.005;
        for (double t = 0.1; t < 0.99; t += 0.015) {
            final double stdDev = v * Math.sqrt(t);
            final double xm = -0.5 * stdDev * stdDev + Math.log(s0 * q.discount(t) / r.discount(t));
            final NormalDistribution gaussianPDF = new NormalDistribution(xm, stdDev);
            final CumulativeNormalDistribution gaussianCDF = new CumulativeNormalDistribution(xm, stdDev);

            for (double x = xm - 3 * stdDev; x < xm + 3 * stdDev; x += 0.05) {
                final String at = " t=" + t + " x=" + x;
                final double pdf = gaussianPDF.op(x);
                assertEquals("pdf" + at, pdf, constVolCalc.pdf(x, t), Math.min(atol, rTol * pdf));
                final double cdf = gaussianCDF.op(x);
                assertEquals("cdf" + at, cdf, constVolCalc.cdf(x, t), atol);
                assertEquals("invcdf" + at, x, constVolCalc.invcdf(cdf, t), Math.min(atol, rTol * x));
            }
        }

        final double tl = timeGrid.at(timeGrid.size() - 5);
        final double xl = constVolCalc.mesher(tl).locations()[0];
        assertTrue("inside the grid", constVolCalc.pdf(xl + 0.0001, tl) > 0.0);
        assertEquals("outside the grid", 0.0, constVolCalc.pdf(xl - 0.0001, tl), 0.0);

        final double b1 = 0.25;
        final Handle<BlackVolTermStructure> dumasVol = new Handle<BlackVolTermStructure>(
                new DumasParametricVolSurface(b1, 0.03, 0.005, -0.02, -0.005, spot, rTS, qTS));
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(spot, qTS, rTS, dumasVol);
        final TimeGrid dumasTimeGrid = new TimeGrid(adaptiveTimeGrid(400, 50, 5.0, 3.0));
        final LocalVolRNDCalculator dumasVolCalc = new LocalVolRNDCalculator(spot.currentLink(), r, q,
                new NoExceptLocalVolSurface(dumasVol, rTS, qTS, spot, b1), dumasTimeGrid, 401, 0.1, 1.0e-8, 10000);

        final Period[] maturities = { new Period(1, TimeUnit.Weeks), new Period(1, TimeUnit.Months),
                new Period(3, TimeUnit.Months), new Period(6, TimeUnit.Months), new Period(12, TimeUnit.Months),
                new Period(18, TimeUnit.Months), new Period(2, TimeUnit.Years), new Period(3, TimeUnit.Years) };
        for (final Period period : maturities) {
            final Date maturity = today.add(period);
            final double expiry = DC.yearFraction(today, maturity);
            final FdBlackScholesVanillaEngine engine = new FdBlackScholesVanillaEngine(process,
                    Math.max(51, (int) (expiry * 101)), 201, 0, FdmSchemeDesc.Douglas(), true, b1);
            final Exercise exercise = new EuropeanExercise(maturity);

            for (final double strike : new double[] { 25, 50, 95, 100, 105, 150, 200, 400 }) {
                final PlainVanillaPayoff payoff =
                        new PlainVanillaPayoff(strike > s0 ? Option.Type.Call : Option.Type.Put, strike);
                final VanillaOption option = new VanillaOption(payoff, exercise);
                option.setPricingEngine(engine);

                final double tx = Math.max(dumasTimeGrid.at(1), dumasTimeGrid.closestTime(expiry));
                final double[] x = dumasVolCalc.mesher(tx).locations();
                final double calculated = new GaussLobattoIntegral(10000, 1.0e-10).op(
                        y -> dumasVolCalc.pdf(y, expiry) * payoff.get(Math.exp(y)), x[0], x[x.length - 1])
                        * r.discount(expiry);
                assertEquals("option price T=" + period + " K=" + strike, option.NPV(), calculated, 0.5 * atol);
            }
        }
    }

    @Test
    public void testSquareRootProcessRND() {
        final double[][] params = { { 0.17, 1.0, 0.09, 0.5 }, { 1.0, 0.6, 0.1, 0.75 }, { 0.005, 0.6, 0.1, 0.05 } };
        final double tol = 1.0e-10;
        final double t = 0.75;

        for (final double[] p : params) {
            final double theta = p[2];
            final SquareRootProcessRNDCalculator rnd = new SquareRootProcessRNDCalculator(p[0], p[1], theta, p[3]);
            final double tInfty = 60.0 / p[1];

            for (double v = 1.0e-5; v < 1.0; v += (v < theta) ? 0.005 : 0.1) {
                final String at = " v0=" + p[0] + " v=" + v;
                final double cdf = rnd.cdf(v, t);
                final double expected =
                        new GaussLobattoIntegral(10000, 0.01 * tol).op(x -> rnd.pdf(x, t), 0.0, v);
                assertEquals("cdf" + at, expected, cdf, tol);
                if (expected < 1.0 - 1.0e-6 && expected > 1.0e-6) {
                    assertEquals("round trip" + at, v, rnd.invcdf(cdf, t), tol);
                }
                assertEquals("stationary pdf" + at, rnd.stationary_pdf(v), rnd.pdf(v, tInfty), tol);
                assertEquals("stationary cdf" + at, rnd.stationary_cdf(v), rnd.cdf(v, tInfty), tol);
            }

            for (double q = 1.0e-5; q < 1.0; q += 0.001) {
                assertEquals("stationary invcdf v0=" + p[0] + " q=" + q, rnd.stationary_invcdf(q),
                        rnd.invcdf(q, tInfty), tol);
            }
        }
    }

    @Test
    public void testBlackScholesWithSkew() {
        final Date today = new Date(3, Month.October, 2016);
        new Settings().setEvaluationDate(today);
        final double maturity = DC.yearFraction(today, today.add(new Period(3, TimeUnit.Months)));

        final double theta = 0.06;
        final Handle<YieldTermStructure> rTS = flat(today, 0.08);
        final Handle<YieldTermStructure> qTS = flat(today, 0.03);
        final Handle<Quote> spot = quote(100.0);
        final HestonProcess hestonProcess = new HestonProcess(rTS, qTS, spot, 0.06, 1.0, theta, 0.4, -0.75);

        final Handle<BlackVolTermStructure> hestonSurface = new Handle<BlackVolTermStructure>(
                new HestonBlackVolSurface(new HestonModel(hestonProcess),
                        AnalyticHestonEngine.ComplexLogFormula.AndersenPiterbarg,
                        AnalyticHestonEngine.Integration.discreteTrapezoid(128)));
        final LocalVolTermStructure localVol =
                new NoExceptLocalVolSurface(hestonSurface, rTS, qTS, spot, Math.sqrt(theta));

        final LocalVolRNDCalculator localVolCalc = new LocalVolRNDCalculator(spot.currentLink(), rTS.currentLink(),
                qTS.currentLink(), localVol, new TimeGrid(maturity, 51), 151, 0.25, 1.0e-6, 10000);
        final HestonRNDCalculator hestonCalc = new HestonRNDCalculator(hestonProcess);
        final GBSMRNDCalculator gbsmCalc =
                new GBSMRNDCalculator(new BlackScholesMertonProcess(spot, qTS, rTS, hestonSurface));

        for (final double strike : new double[] { 85, 75, 90, 110, 125, 150 }) {
            final double logStrike = Math.log(strike);
            final double cdf = hestonCalc.cdf(logStrike, maturity);
            assertEquals("GBSM cdf K=" + strike, cdf, gbsmCalc.cdf(strike, maturity), 1.0e-5);
            assertEquals("local vol cdf K=" + strike, cdf, localVolCalc.cdf(logStrike, maturity), 1.0e-3);

            final double pdf = hestonCalc.pdf(logStrike, maturity) / strike;
            assertEquals("GBSM pdf K=" + strike, pdf, gbsmCalc.pdf(strike, maturity), 1.0e-5);
            assertEquals("local vol pdf K=" + strike, pdf, localVolCalc.pdf(logStrike, maturity) / strike, 1.0e-4);
        }
        for (final double quantile : new double[] { 0.05, 0.25, 0.5, 0.75, 0.95 }) {
            final double expected = Math.exp(hestonCalc.invcdf(quantile, maturity));
            assertEquals("GBSM invcdf q=" + quantile, expected, gbsmCalc.invcdf(quantile, maturity), 1.0e-3);
            assertEquals("local vol invcdf q=" + quantile, expected,
                    Math.exp(localVolCalc.invcdf(quantile, maturity)), 0.2);
        }
    }

    @Test
    public void testMassAtZeroCEVProcessRND() {
        final double f0 = 100.0;
        final double t = 2.75;

        for (final double[] p : new double[][] { { 0.1, 1.6 }, { 0.01, 2.0 }, { 10.0, 0.35 }, { 50.0, 0.1 } }) {
            final CEVRNDCalculator calculator = new CEVRNDCalculator(f0, p[0], p[1]);
            final double ax = 15.0 * Math.sqrt(t) * p[0] * Math.pow(f0, p[1]);
            final double mass = new GaussLobattoIntegral(1000, 1.0e-8).op(x -> calculator.pdf(x, t),
                    Math.max(Constants.QL_EPSILON, f0 - ax), f0 + ax) + calculator.massAtZero(t);
            assertEquals("total mass alpha=" + p[0] + " beta=" + p[1], 1.0, mass, 1.0e-4);
        }
    }

    @Test
    public void testCEVCDF() {
        final double t = 0.75;
        // C++ lists beta = 0.45 too, but its loop starts at the second entry
        final CEVRNDCalculator calculator = new CEVRNDCalculator(2.1, 0.1, 1.25);
        for (double x = 1.3; x < 3.1; x += 0.1) {
            assertEquals("invcdf x=" + x, x, calculator.invcdf(calculator.cdf(x, t), t), 1.0e-6);
        }
    }

    @Test
    public void testSmileSectionRNDvsBSM() {
        final Date today = new Settings().evaluationDate().clone();
        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final double v = 0.20;
        final BlackScholesMertonProcess process = flatProcess(today, 100.0, 0.05, 0.02, v);
        final BSMRNDCalculator bsm = new BSMRNDCalculator(process);
        final double fwd = 100.0 * process.dividendYield().currentLink().discount(maturity)
                / process.riskFreeRate().currentLink().discount(maturity);
        final SmileSection smile = new FlatSmileSection(maturity, v, DC, today, fwd);
        final SmileSectionRNDCalculator rnd = new SmileSectionRNDCalculator(smile);
        final double t = smile.exerciseTime();

        for (final double offset : new double[] { -0.30, -0.15, 0.0, 0.15, 0.30 }) {
            final double x = Math.log(fwd) + offset;
            assertEquals("cdf " + offset, bsm.cdf(x, t), rnd.cdf(x, t), 1.0e-3);
            assertEquals("pdf " + offset, bsm.pdf(x, t), rnd.pdf(x, t), 1.0e-3);
        }
        for (final double prob : new double[] { 0.05, 0.25, 0.5, 0.75, 0.95 }) {
            assertEquals("invcdf " + prob, bsm.invcdf(prob, t), rnd.invcdf(prob, t), 1.0e-3);
        }
    }

    @Test
    public void testSmileSectionRNDQuantileRange() {
        final double fwd = 100.0;
        final double vol = 0.20;
        final double nStd = 1.0;
        final SmileSectionRNDCalculator rnd =
                new SmileSectionRNDCalculator(new FlatSmileSection(1.0, vol, DC, fwd), 200, nStd);
        final CumulativeNormalDistribution phi = new CumulativeNormalDistribution();

        final double logMean = Math.log(fwd) - 0.5 * vol * vol;
        for (final double sign : new double[] { -1.0, 1.0 }) {
            assertEquals("side " + sign, logMean + sign * nStd * vol, rnd.invcdf(phi.op(sign * 2.0 * nStd)), 1.0e-6);
        }
    }

    @Test
    public void testSmileSectionRNDLowVolFatWings() {
        // Wings that reach far in log-moneyness on an at-the-money volatility of 5%
        final double[] svi = { -0.7124561725, 0.2210528950, 3.2365013812, -0.0171352352, -0.0547257886 };
        final double nStd = 8.0;
        final SmileSectionRNDCalculator rnd =
                new SmileSectionRNDCalculator(new SviSmileSection(1.0, 50.0, svi), 200, nStd);
        final CumulativeNormalDistribution phi = new CumulativeNormalDistribution();

        final double tol = 1.0e-3;
        final double edge = rnd.invcdf(phi.op(-nStd));
        assertEquals("quantile", -nStd, new InverseCumulativeNormal().op(rnd.cdf(edge)), tol);
        assertEquals("beyond the range", edge, rnd.invcdf(phi.op(-nStd - 1.0)), tol);
    }

    @Test
    public void testSmileSectionRNDvsHeston() {
        final Date today = new Settings().evaluationDate().clone();
        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final Handle<YieldTermStructure> rTS = flat(today, 0.05);
        final Handle<YieldTermStructure> qTS = flat(today, 0.02);
        final HestonProcess process = new HestonProcess(rTS, qTS, quote(100.0), 0.04, 1.0, 0.04, 0.3, -0.5);
        final HestonRNDCalculator heston = new HestonRNDCalculator(process);

        final HestonBlackVolSurface surface = new HestonBlackVolSurface(new HestonModel(process));
        final double t = surface.timeFromReference(maturity);
        final double fwd = 100.0 * qTS.currentLink().discount(maturity) / rTS.currentLink().discount(maturity);
        final SmileSectionRNDCalculator rnd =
                new SmileSectionRNDCalculator(new AtmSmileSection(surface.smileSection(t), fwd));

        for (final double offset : new double[] { -0.30, -0.15, 0.0, 0.15, 0.30 }) {
            final double x = Math.log(fwd) + offset;
            assertEquals("cdf " + offset, heston.cdf(x, t), rnd.cdf(x, t), 5.0e-3);
            assertEquals("pdf " + offset, heston.pdf(x, t), rnd.pdf(x, t), 1.0e-3);
        }
    }

    @Test
    public void testSmileSectionRNDMissingAtmLevel() {
        final Date today = new Settings().evaluationDate().clone();
        final SmileSection smile =
                new FlatSmileSection(today.add(new Period(1, TimeUnit.Years)), 0.20, DC, today);
        final SmileSectionRNDCalculator rnd = new SmileSectionRNDCalculator(smile);
        final LibraryException e =
                assertThrows(LibraryException.class, () -> rnd.invcdf(0.5, smile.exerciseTime()));
        assertTrue(e.getMessage(), e.getMessage().contains("AtmSmileSection"));
    }

    private static double[] scaledSvi(final double c) {
        return new double[] { c * c * 0.1125, c * c * 0.10, 0.10, 0.525, 0.0 };
    }

    private static double oneYear() {
        final Date today = new Settings().evaluationDate().clone();
        return DC.yearFraction(today, today.add(new Period(1, TimeUnit.Years)));
    }

    @Test
    public void testSmileSectionRNDMartingale() {
        final double fwd = 50.0;
        final GaussHermiteIntegration gh = new GaussHermiteIntegration(64);
        final CumulativeNormalDistribution phi = new CumulativeNormalDistribution();

        for (final double c : new double[] { 0.7, 1.0, 1.5, 2.0, 2.5 }) {
            final SmileSectionRNDCalculator rnd =
                    new SmileSectionRNDCalculator(new SviSmileSection(oneYear(), fwd, scaledSvi(c)));
            double mean = 0.0;
            for (int i = 0; i < gh.order(); ++i) {
                final double x = gh.x(i);
                final double u = Math.min(Math.max(phi.op(Constants.M_SQRT2 * x), Constants.QL_EPSILON),
                        1.0 - Constants.QL_EPSILON);
                mean += gh.weight(i) * Math.exp(-x * x) * Math.exp(rnd.invcdf(u));
            }
            mean /= Math.sqrt(Math.PI);
            assertEquals("volatility scale " + c, 0.0, Math.abs(mean - fwd) / fwd, 5.0e-3);
        }
    }

    @Test
    public void testSmileSectionRNDLeftTailCdf() {
        final double t = oneYear();
        final double fwd = 50.0;
        final double vol = 0.20;
        final double stdDev = vol * Math.sqrt(t);
        final SmileSectionRNDCalculator flat = new SmileSectionRNDCalculator(new FlatSmileSection(t, vol, DC, fwd));
        final CumulativeNormalDistribution phi = new CumulativeNormalDistribution();

        for (final double n : new double[] { 2.0, 3.0, 4.0, 5.0, 6.0 }) {
            final double x = Math.log(fwd) - n * stdDev;
            final double expected = phi.op(-((Math.log(fwd) - x) / stdDev - 0.5 * stdDev));
            assertTrue(expected > 0.0);
            assertEquals(n + " deviations", 1.0, flat.cdf(x, t) / expected, 1.0e-4);
        }

        final SmileSection smile = new SviSmileSection(t, fwd, scaledSvi(1.0));
        final SmileSectionRNDCalculator rnd = new SmileSectionRNDCalculator(smile);
        for (final double offset : new double[] { -2.0, -3.0, -4.0, -5.0, -6.0 }) {
            final double x = Math.log(fwd) + offset;
            final double k = Math.exp(x);
            final double expected = smile.digitalOptionPrice(k, Option.Type.Put, 1.0, Math.abs(k) * 2.0e-6);
            assertTrue(expected > 0.0);
            assertEquals("offset " + offset, 1.0, rnd.cdf(x, t) / expected, 1.0e-6);
        }
    }
}
