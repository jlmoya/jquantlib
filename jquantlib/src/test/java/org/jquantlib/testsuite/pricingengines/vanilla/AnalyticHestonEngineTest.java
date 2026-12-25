/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Phase 4a.5 A.5.2 cross-validation for {@link AnalyticHestonEngine}.
 *
 * <p>Reproduces the cached value from the QuantLib v1.42.1 test suite
 * (test-suite/hestonmodel.cpp, {@code testAnalyticVsCached}, expected1
 * = 0.0404774515) exactly to within {@code 1e-6} (loose-numerical tier).
 *
 * <p>Also adds a Black-Scholes limit smoke test: when {@code sigma}
 * (vol-of-vol) is very small and {@code v0 = theta}, the Heston model
 * collapses to Black-Scholes with constant variance {@code v0}. The C++
 * test suite uses {@code testBlackCalibration} for the analytical
 * fingerprint of this limit; we keep a small-tolerance check of NPV.
 */
public class AnalyticHestonEngineTest {

    /**
     * Reproduce the C++ test-suite cached value for an OTM call with
     * settlement 2004-12-27, exercise 2005-03-28, S=1.0, K=1.05,
     * r=0.0225, q=0.02, v0=0.10, kappa=3.16, theta=0.09, sigma=0.4,
     * rho=-0.2, n=64. Expected NPV = 0.0404774515.
     */
    @Test
    public void cachedAnalyticValueOtmCall() {
        final Date settlementDate = new Date(27, Month.December, 2004);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date exerciseDate = new Date(28, Month.March, 2005);

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 1.05);
        final Exercise exercise = new EuropeanExercise(exerciseDate);

        final YieldTermStructure flatR = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.0225)), dc,
                Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure flatQ = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.02)), dc,
                Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(flatR);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(flatQ);

        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(1.0));
        final HestonProcess process = new HestonProcess(rTS, qTS, s0,
                0.10,    // v0
                3.16,    // kappa
                0.09,    // theta
                0.4,     // sigma
                -0.2);   // rho
        final HestonModel model = new HestonModel(process);

        final VanillaOption option = new VanillaOption(payoff, exercise);
        option.setPricingEngine(new AnalyticHestonEngine(model, 64));

        // expected value and tolerance from testAnalyticVsCached
        assertEquals("Heston OTM call", 0.0404774515, option.NPV(), 1.0e-8);
    }

    /**
     * Black-Scholes limit: when sigma (vol-of-vol) is tiny and v0=theta,
     * the Heston call NPV must match the Black-Scholes formula.
     */
    @Test
    public void blackScholesLimit() {
        final Date settlementDate = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(settlementDate);

        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        // 6-month European put on S=32, K=30, r=0.10, q=0.04, v0=theta=0.05, sigma=1e-4
        final Date exerciseDate = settlementDate.add(180);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 30.0);
        final Exercise exercise = new EuropeanExercise(exerciseDate);

        final YieldTermStructure flatR = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.10)), dc,
                Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure flatQ = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.04)), dc,
                Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(flatR);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(flatQ);

        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(32.0));
        final HestonProcess process = new HestonProcess(rTS, qTS, s0,
                0.05,     // v0
                5.0,      // kappa (irrelevant when v0 = theta)
                0.05,     // theta
                1.0e-4,   // sigma — vol-of-vol "off"
                0.0);     // rho   — uncorrelated
        final HestonModel model = new HestonModel(process);

        final VanillaOption option = new VanillaOption(payoff, exercise);
        option.setPricingEngine(new AnalyticHestonEngine(model, 144));

        final double t = process.time(exerciseDate);
        final double dr = flatR.discount(exerciseDate);
        final double dq = flatQ.discount(exerciseDate);
        final double fwd = 32.0 * dq / dr;
        // Black-Scholes put on forward
        final double vol = Math.sqrt(0.05);
        final double sqrtT = Math.sqrt(t);
        final double d1 = (Math.log(fwd / 30.0) + 0.5 * vol * vol * t) / (vol * sqrtT);
        final double d2 = d1 - vol * sqrtT;
        // BS put = K*exp(-r*T)*N(-d2) - S*exp(-q*T)*N(-d1)
        final CumulativeNormalDistribution N = new CumulativeNormalDistribution();
        final double cdf_neg_d1 = N.op(-d1);
        final double cdf_neg_d2 = N.op(-d2);
        final double expected = 30.0 * dr * cdf_neg_d2 - 32.0 * dq * cdf_neg_d1;

        final double calculated = option.NPV();

        assertTrue("Heston BS-limit NPV close to Black-Scholes: calc=" + calculated
                + " expected=" + expected,
                Math.abs(calculated - expected) < 2.0e-7);
    }

    /**
     * The default formula has a control variate and needs one integration, so it evaluates the integrand as often as
     * the quadrature has nodes.
     */
    @Test
    public void evaluationCountEqualsOrder() {
        final Date settlementDate = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(settlementDate);
        final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
        final Date exerciseDate = settlementDate.add(365);

        final YieldTermStructure flatR = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.05)), dc,
                Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure flatQ = new FlatForward(settlementDate,
                new Handle<Quote>(new SimpleQuote(0.0)), dc,
                Compounding.Continuous, Frequency.Annual);
        final HestonProcess process = new HestonProcess(
                new Handle<YieldTermStructure>(flatR),
                new Handle<YieldTermStructure>(flatQ),
                new Handle<Quote>(new SimpleQuote(100.0)),
                0.04, 1.0, 0.04, 0.3, -0.5);
        final HestonModel model = new HestonModel(process);

        final AnalyticHestonEngine engine = new AnalyticHestonEngine(model, 128);
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Call, 100.0),
                new EuropeanExercise(exerciseDate));
        option.setPricingEngine(engine);
        option.NPV();
        assertEquals(128, engine.numberOfEvaluations());
    }
}
