/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.methods.finitedifferences;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonLocalVolatilityVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonVarianceMesher;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.methods.finitedifferences.solvers.FdmHestonSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/**
 * Port of {@code test-suite/fdheston.cpp}, with the grids and tolerances of C++.
 */
public class FdHestonTest {

    private static final class ParableLocalVolatility extends LocalVolTermStructure {
        private final double s0;
        private final double alpha;

        ParableLocalVolatility(final Date referenceDate, final double s0, final double alpha, final DayCounter dc) {
            super(referenceDate, new NullCalendar(), BusinessDayConvention.Following, dc);
            this.s0 = s0;
            this.alpha = alpha;
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        public double minStrike() {
            return 0.0;
        }

        @Override
        public double maxStrike() {
            return Double.MAX_VALUE;
        }

        @Override
        protected double localVolImpl(final double t, final double s) {
            return alpha * ((s0 - s) * (s0 - s) + 25.0);
        }
    }

    private record BarrierCase(BarrierType barrierType, double barrier, double rebate, Option.Type type, double strike,
            double s, double q, double r, double t, double v) {
    }

    /** E.G. Haug, "Option pricing formulas", McGraw-Hill 1998, page 72. */
    private static final BarrierCase[] BARRIERS = {
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.00, 0.08, 1.00, 0.30),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.00, 0.08, 0.25, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.00, 0.08, 0.25, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.00, 0.08, 0.40, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.15),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.00, 0.08, 0.40, 0.35),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.15),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.00, 0.00, 1.00, 0.20),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.00, 0.08, 1.00, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Call, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.25),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.00, 0.04, 1.00, 0.15),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 95.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownOut, 100.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpOut, 105.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 95.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.DownIn, 100.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 1.00, 0.15),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 90.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 100.0, 100.0, 0.04, 0.08, 0.50, 0.30),
            new BarrierCase(BarrierType.UpIn, 105.0, 3.0, Option.Type.Put, 110.0, 100.0, 0.04, 0.08, 0.50, 0.30)
    };

    @Test
    public void testFdmHestonVarianceMesher() {
        final Date today = new Date(22, Month.February, 2018);
        final DayCounter dc = new Actual365Fixed();
        new Settings().setEvaluationDate(today);

        final Handle<Quote> rateQ     = new Handle<Quote>(new SimpleQuote(0.02));
        final Handle<Quote> dividendQ = new Handle<Quote>(new SimpleQuote(0.02));
        final YieldTermStructure r = new FlatForward(today, rateQ, dc,
                Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure q = new FlatForward(today, dividendQ, dc,
                Compounding.Continuous, Frequency.Annual);

        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final HestonProcess process = new HestonProcess(
                new Handle<YieldTermStructure>(r),
                new Handle<YieldTermStructure>(q),
                spot,
                0.09,   // v0
                1.0,    // kappa
                0.09,   // theta
                0.2,    // sigma
                -0.5);  // rho

        final FdmHestonVarianceMesher mesher = new FdmHestonVarianceMesher(
                5, process, 1.0);

        // Reference values from test-suite/fdheston.cpp lines 121-123
        final double[] expected = {
                0.0,
                6.652314e-02,
                9.000000e-02,
                1.095781e-01,
                2.563610e-01
        };

        // C++ tol = 1e-6 absolute
        final double tol = 1e-6;

        for (int i = 0; i < expected.length; ++i) {
            final double got = mesher.locations()[i];
            final double diff = Math.abs(expected[i] - got);
            if (diff > tol) {
                fail("FdmHestonVarianceMesher location[" + i + "] mismatch:"
                        + "\n  expected:   " + expected[i]
                        + "\n  calculated: " + got
                        + "\n  diff:       " + diff
                        + "\n  tol:        " + tol);
            }
        }

        final FdmHestonLocalVolatilityVarianceMesher constSlvMesher = new FdmHestonLocalVolatilityVarianceMesher(
                5, process, new LocalConstantVol(today, 2.5, dc), 1.0);
        assertTight("constant local volatility", 2.5 * mesher.volaEstimate(), constSlvMesher.volaEstimate(), tol);

        final LocalVolTermStructure leverageFct = new ParableLocalVolatility(today, 100.0, 0.01, dc);
        final FdmHestonLocalVolatilityVarianceMesher slvMesher =
                new FdmHestonLocalVolatilityVarianceMesher(5, process, leverageFct, 0.5, 1, 0.01);
        final double initialVolEstimate = new FdmHestonVarianceMesher(5, process, 0.5, 1, 0.01).volaEstimate();
        // the average over the distribution of the spot, integrated with Mathematica
        final double leverageAvg = 0.455881 / (1 - 0.02);
        assertEquals("parable local volatility",
                0.5 * (leverageAvg + leverageFct.localVol(0.0, 100.0)) * initialVolEstimate, slvMesher.volaEstimate(),
                0.001);
    }

    /** Heston with next to no volatility of the variance against the closed formula of Black and Scholes. */
    @Test
    public void testFdmHestonBarrierVsBlackScholes() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date today = new Date(28, Month.March, 2004);
        final DayCounter dc = new Actual365Fixed();

        final SimpleQuote spotQ  = new SimpleQuote(0.0);
        final SimpleQuote qQ     = new SimpleQuote(0.0);
        final SimpleQuote rQ     = new SimpleQuote(0.0);
        final SimpleQuote volQ   = new SimpleQuote(0.0);
        final Handle<Quote> spotH = new Handle<Quote>(spotQ);

        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(rQ),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(qQ),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<BlackVolTermStructure> volTS = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(today, new NullCalendar(), new Handle<Quote>(volQ), dc));

        final BlackScholesMertonProcess bsProcess =
                new BlackScholesMertonProcess(spotH, qTS, rTS, volTS);
        final AnalyticBarrierEngine analyticEngine =
                new AnalyticBarrierEngine(bsProcess);

        final double tol = 0.0025;
        for (final BarrierCase c : BARRIERS) {
            final Exercise exercise = new EuropeanExercise(today.add((int) Math.round(c.t * 365)));
            spotQ.setValue(c.s);
            qQ.setValue(c.q);
            rQ.setValue(c.r);
            volQ.setValue(c.v);

            final BarrierOption barrierOption = new BarrierOption(c.barrierType, c.barrier, c.rebate,
                    new PlainVanillaPayoff(c.type, c.strike), exercise);
            final double v0 = c.v * c.v;
            barrierOption.setPricingEngine(new FdHestonBarrierEngine(
                    new HestonModel(new HestonProcess(rTS, qTS, spotH, v0, 1.0, v0, 0.005, 0.0)), 200, 101, 3, 0,
                    FdmSchemeDesc.Hundsdorfer()));
            final double calculated = barrierOption.NPV();

            barrierOption.setPricingEngine(analyticEngine);
            assertEquals(c.toString(), barrierOption.NPV(), calculated, tol * barrierOption.NPV());
        }
    }

    /**
     * {@code testFdmHestonBarrier} — Up-and-Out call on Heston model
     * vs C++ test-suite/fdheston.cpp lines 346-396.
     */
    @Test
    public void testFdmHestonBarrier() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date exerciseDate = new Date(28, Month.March, 2005);

        final DayCounter dc = new Actual365Fixed();
        final YieldTermStructure rTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.05)),
                dc, Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure qTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.0)),
                dc, Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(rTSObj);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(qTSObj);
        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));

        final HestonProcess hestonProcess = new HestonProcess(
                rTS, qTS, s0,
                0.04, 2.5, 0.04, 0.66, -0.8);
        final HestonModel hestonModel = new HestonModel(hestonProcess);

        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final BarrierOption barrierOption = new BarrierOption(
                BarrierType.UpOut, 135.0, 0.0, payoff, exercise);

        // C++ defaults: tGrid=50, xGrid=400, vGrid=100, dampingSteps=0.
        barrierOption.setPricingEngine(new FdHestonBarrierEngine(
                hestonModel, 50, 400, 100, 0,
                FdmSchemeDesc.Hundsdorfer()));

        final double tol = 0.01;
        final double npvExpected   =  9.1530;
        final double deltaExpected =  0.5218;
        final double gammaExpected = -0.0354;

        final double npv = barrierOption.NPV();
        if (Math.abs(npv - npvExpected) > tol) {
            fail("UpOut Heston NPV mismatch: expected=" + npvExpected
                    + " calculated=" + npv + " tol=" + tol);
        }
        final double delta = barrierOption.delta();
        if (Math.abs(delta - deltaExpected) > tol) {
            fail("UpOut Heston delta mismatch: expected=" + deltaExpected
                    + " calculated=" + delta + " tol=" + tol);
        }
        final double gamma = barrierOption.gamma();
        if (Math.abs(gamma - gammaExpected) > tol) {
            fail("UpOut Heston gamma mismatch: expected=" + gammaExpected
                    + " calculated=" + gamma + " tol=" + tol);
        }
    }

    /**
     * {@code testFdmHestonAmerican} — American Put on Heston model.
     * Mirrors C++ test-suite/fdheston.cpp lines 398-447 verbatim.
     * <p>
     * Uses {@code rho=-0.8} which is now allowed via the
     * {@code BoundaryConstraint(-1,1)} on rho (Phase 2o A.1 align).
     * The American exercise step condition is wired through the existing
     * {@link org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite#vanillaComposite
     * vanillaComposite} factory in {@link FdHestonVanillaEngine#getSolverDesc}.
     */
    @Test
    public void testFdmHestonAmerican() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date exerciseDate = new Date(28, Month.March, 2005);

        final DayCounter dc = new Actual365Fixed();
        final YieldTermStructure rTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.05)),
                dc, Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure qTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.0)),
                dc, Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(rTSObj);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(qTSObj);
        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));

        final HestonProcess hestonProcess = new HestonProcess(
                rTS, qTS, s0,
                0.04,    // v0
                2.5,     // kappa
                0.04,    // theta
                0.66,    // sigma
                -0.8);   // rho — allowed via BoundaryConstraint(-1,1)
        final HestonModel hestonModel = new HestonModel(hestonProcess);

        // C++ AmericanExercise(exerciseDate) defaults earliestDate to today;
        // Java requires both. Use eval date as earliestDate.
        final Exercise exercise = new AmericanExercise(
                new Date(28, Month.March, 2004), exerciseDate);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        final VanillaOption option = new VanillaOption(payoff, exercise);

        // C++ defaults: tGrid=200, xGrid=100, vGrid=50, dampingSteps=0,
        // scheme=Hundsdorfer.
        option.setPricingEngine(new FdHestonVanillaEngine(
                hestonModel, 200, 100, 50, 0,
                FdmSchemeDesc.Hundsdorfer()));

        final double tol = 0.01;
        final double npvExpected   =  5.66032;
        final double deltaExpected = -0.30065;
        final double gammaExpected =  0.02202;

        final double npv = option.NPV();
        if (Math.abs(npv - npvExpected) > tol) {
            fail("American Heston NPV mismatch: expected=" + npvExpected
                    + " calculated=" + npv + " tol=" + tol);
        }
        final double delta = option.delta();
        if (Math.abs(delta - deltaExpected) > tol) {
            fail("American Heston delta mismatch: expected=" + deltaExpected
                    + " calculated=" + delta + " tol=" + tol);
        }
        final double gamma = option.gamma();
        if (Math.abs(gamma - gammaExpected) > tol) {
            fail("American Heston gamma mismatch: expected=" + gammaExpected
                    + " calculated=" + gamma + " tol=" + tol);
        }
    }

    /**
     * {@code testFdmHestonIkonenToivanen} — Ikonen-Toivanen American-Put
     * regression suite. Mirrors C++ test-suite/fdheston.cpp lines 449-494.
     * <p>
     * Reference values from Ikonen &amp; Toivanen, "Efficient numerical
     * methods for pricing American options under stochastic volatility"
     * (reportB12-05).
     */
    @Test
    public void testFdmHestonIkonenToivanen() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date exerciseDate = new Date(26, Month.June, 2004);

        final DayCounter dc = new Actual360();
        final YieldTermStructure rTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.10)),
                dc, Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure qTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.0)),
                dc, Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(rTSObj);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(qTSObj);

        final Exercise exercise = new AmericanExercise(
                new Date(28, Month.March, 2004), exerciseDate);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 10.0);
        final VanillaOption option = new VanillaOption(payoff, exercise);

        final double[] strikes  = {8.0, 9.0, 10.0, 11.0, 12.0};
        final double[] expected = {2.00000, 1.10763, 0.520038, 0.213681, 0.082046};
        final double tol = 0.001;

        for (int i = 0; i < strikes.length; ++i) {
            final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(strikes[i]));
            final HestonProcess hestonProcess = new HestonProcess(
                    rTS, qTS, s0,
                    0.0625, 5.0, 0.16, 0.9, 0.1);
            final HestonModel hestonModel = new HestonModel(hestonProcess);

            // C++ uses (100t, 400x) and default vGrid=50.
            option.setPricingEngine(new FdHestonVanillaEngine(
                    hestonModel, 100, 400, 50, 0,
                    FdmSchemeDesc.Hundsdorfer()));

            final double calculated = option.NPV();
            if (Math.abs(calculated - expected[i]) > tol) {
                fail("Ikonen-Toivanen NPV mismatch for strike=" + strikes[i]
                        + ": expected=" + expected[i]
                        + " calculated=" + calculated
                        + " tol=" + tol);
            }
        }
    }

    /** {@link FdHestonVanillaEngine} with next to no volatility of the variance, two schemes. */
    @Test
    public void testFdmHestonBlackScholes() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date exerciseDate = new Date(26, Month.June, 2004);

        final DayCounter dc = new Actual360();
        final YieldTermStructure rTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.10)),
                dc, Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure qTSObj = new FlatForward(
                new Date(28, Month.March, 2004),
                new Handle<Quote>(new SimpleQuote(0.0)),
                dc, Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(rTSObj);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(qTSObj);
        final Handle<BlackVolTermStructure> volTS =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(
                        rTSObj.referenceDate(), new NullCalendar(), 0.25, dc));

        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 10.0);
        final VanillaOption option = new VanillaOption(payoff, exercise);

        final double[] strikes = {8.0, 9.0, 10.0, 11.0, 12.0};
        final double tol = 0.0001;

        for (final double strike : strikes) {
            final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(strike));
            final GeneralizedBlackScholesProcess bsProcess =
                    new GeneralizedBlackScholesProcess(s0, qTS, rTS, volTS);
            option.setPricingEngine(new AnalyticEuropeanEngine(bsProcess));
            final double expected = option.NPV();

            final HestonModel hestonModel =
                    new HestonModel(new HestonProcess(rTS, qTS, s0, 0.0625, 1, 0.0625, 0.0001, 0.0));

            option.setPricingEngine(
                    new FdHestonVanillaEngine(hestonModel, 100, 400, 3, 0, FdmSchemeDesc.Hundsdorfer()));
            assertEquals("Hundsdorfer, spot " + strike, expected, option.NPV(), tol);

            option.setPricingEngine(
                    new FdHestonVanillaEngine(hestonModel, 4000, 400, 3, 0, FdmSchemeDesc.ExplicitEuler()));
            assertEquals("explicit Euler, spot " + strike, expected, option.NPV(), tol);
        }
    }

    /**
     * {@code testFdmHestonEuropeanWithDividends} — American Put with one
     * discrete dividend on Heston model. Mirrors C++
     * test-suite/fdheston.cpp lines 561-617 (note: despite the test name,
     * C++ uses AmericanExercise — this is a copy-paste artifact in C++).
     */
    @Test
    public void testFdmHestonEuropeanWithDividends() {
        new Settings().setEvaluationDate(new Date(28, Month.March, 2004));
        final Date today = new Date(28, Month.March, 2004);
        final Date exerciseDate = new Date(28, Month.March, 2005);
        final DayCounter dc = new Actual365Fixed();

        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.05)),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.0)),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));

        final HestonProcess hestonProcess = new HestonProcess(
                rTS, qTS, s0, 0.04, 2.5, 0.04, 0.66, -0.8);
        final HestonModel hestonModel = new HestonModel(hestonProcess);

        // C++ uses AmericanExercise despite the test name "European".
        final Exercise exercise = new AmericanExercise(today, exerciseDate);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);

        // Single 5.0 dividend on 2004-09-28
        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(5.0, new Date(28, Month.September, 2004)));

        final VanillaOption option = new VanillaOption(payoff, exercise);

        // C++ defaults: tGrid=50, xGrid=100, vGrid=50, dampingSteps=0
        option.setPricingEngine(new FdHestonVanillaEngine(
                hestonModel, dividends, 50, 100, 50, 0,
                FdmSchemeDesc.Hundsdorfer(), null, 1.0));

        final double tol = 0.01;
        final double npvExpected   =  7.38216;
        final double deltaExpected = -0.397902;
        final double gammaExpected =  0.027747;
        final double gammaTol = 0.001;

        final double npv = option.NPV();
        if (Math.abs(npv - npvExpected) > tol) {
            fail("Heston-with-dividends NPV mismatch: expected=" + npvExpected
                    + " calculated=" + npv + " tol=" + tol);
        }
        final double delta = option.delta();
        if (Math.abs(delta - deltaExpected) > tol) {
            fail("Heston-with-dividends delta mismatch: expected=" + deltaExpected
                    + " calculated=" + delta + " tol=" + tol);
        }
        final double gamma = option.gamma();
        if (Math.abs(gamma - gammaExpected) > gammaTol) {
            fail("Heston-with-dividends gamma mismatch: expected=" + gammaExpected
                    + " calculated=" + gamma + " tol=" + gammaTol);
        }
    }

    /**
     * {@code testFdmHestonConvergence} — convergence of {@link FdHestonVanillaEngine}
     * against the {@link AnalyticHestonEngine} reference across 4 parameter sets
     * × 6 ADI schemes (Hundsdorfer, ModifiedCraigSneyd, ModifiedHundsdorfer,
     * CraigSneyd, TR-BDF2, Crank-Nicolson). Mirrors C++
     * test-suite/fdheston.cpp lines 614-690 (based on K.J. in 't Hout &amp;
     * S. Foulon, "ADI finite difference schemes for option pricing in the
     * Heston model with correlation"). Reference NPV computed analytically
     * per case, then asserted within the C++ tolerance: rel-diff &gt; 0.02
     * AND abs-diff &gt; 0.002 fails.
     */
    @Test
    public void testFdmHestonConvergence() {
        // [kappa, theta, sigma, rho, r, q, T, K]
        final double[][] values = {
                { 1.5,    0.04,   0.3,    -0.9,    0.025, 0.0,    1.0,  100 },
                { 3.0,    0.12,   0.04,    0.6,    0.01,  0.04,   1.0,  100 },
                { 0.6067, 0.0707, 0.2928, -0.7571, 0.03,  0.0,    3.0,  100 },
                { 2.5,    0.06,   0.5,    -0.1,    0.0507,0.0469, 0.25, 100 }
        };

        final FdmSchemeDesc[] schemes = {
                FdmSchemeDesc.Hundsdorfer(),
                FdmSchemeDesc.ModifiedCraigSneyd(),
                FdmSchemeDesc.ModifiedHundsdorfer(),
                FdmSchemeDesc.CraigSneyd(),
                FdmSchemeDesc.TrBDF2(),
                FdmSchemeDesc.CrankNicolson()
        };

        final int tn = 60;
        final double v0 = 0.04;

        final Date todaysDate = new Date(28, Month.March, 2004);
        new Settings().setEvaluationDate(todaysDate);

        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(75.0));
        final DayCounter dc = new Actual365Fixed();

        for (final FdmSchemeDesc scheme : schemes) {
            for (final double[] v : values) {
                final double kappa = v[0];
                final double theta = v[1];
                final double sigma = v[2];
                final double rho   = v[3];
                final double r     = v[4];
                final double q     = v[5];
                final double T     = v[6];
                final double K     = v[7];

                final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                        new FlatForward(todaysDate, new Handle<Quote>(new SimpleQuote(r)),
                                dc, Compounding.Continuous, Frequency.Annual));
                final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                        new FlatForward(todaysDate, new Handle<Quote>(new SimpleQuote(q)),
                                dc, Compounding.Continuous, Frequency.Annual));

                final HestonProcess hestonProcess = new HestonProcess(
                        rTS, qTS, s0, v0, kappa, theta, sigma, rho);
                final HestonModel hestonModel = new HestonModel(hestonProcess);

                final int days = (int) (T * 365);
                final Date exerciseDate = todaysDate.add(days);
                final Exercise exercise = new EuropeanExercise(exerciseDate);
                final StrikedTypePayoff payoff =
                        new PlainVanillaPayoff(Option.Type.Call, K);

                final VanillaOption option = new VanillaOption(payoff, exercise);

                option.setPricingEngine(new FdHestonVanillaEngine(
                        hestonModel, tn, 101, 51, 0, scheme));
                final double calculated = option.NPV();

                option.setPricingEngine(
                        new AnalyticHestonEngine(hestonModel, 144));
                final double expected = option.NPV();

                final double absDiff = Math.abs(expected - calculated);
                final double relDiff = absDiff / expected;
                if (relDiff > 0.02 && absDiff > 0.002) {
                    fail("Failed to reproduce expected npv:"
                            + "\n    scheme=" + scheme.type
                            + " kappa=" + kappa + " theta=" + theta
                            + " sigma=" + sigma + " rho=" + rho
                            + " r=" + r + " q=" + q + " T=" + T
                            + "\n    calculated: " + calculated
                            + "\n    expected:   " + expected
                            + "\n    absDiff:    " + absDiff
                            + "\n    relDiff:    " + relDiff);
                }
            }
        }
    }

    /** Gamma of a put in the last two and a half hours; the curves are relinked under one engine. */
    @Test
    public void testFdmHestonIntradayPricing() {
        final Option.Type type = Option.Type.Put;
        final double underlying    = 36.0;
        final double strike        = underlying;
        final double dividendYield = 0.00;
        final double riskFreeRate  = 0.06;
        final double v0    = 0.2;
        final double kappa = 1.0;
        final double theta = v0;
        final double sigma = 0.0065;
        final double rho   = -0.75;
        final DayCounter dayCounter = new Actual365Fixed();

        // C++: Date(17, May, 2014, 17, 30, 0)
        final Date maturity = new Date(17, Month.May, 2014, 17, 30, 0);

        final Exercise europeanExercise = new EuropeanExercise(maturity);
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, strike);
        final VanillaOption option = new VanillaOption(payoff, europeanExercise);

        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(underlying));
        final org.jquantlib.quotes.RelinkableHandle<YieldTermStructure> flatTermStructure =
                new org.jquantlib.quotes.RelinkableHandle<YieldTermStructure>();
        final org.jquantlib.quotes.RelinkableHandle<YieldTermStructure> flatDividendTS =
                new org.jquantlib.quotes.RelinkableHandle<YieldTermStructure>();
        final HestonProcess process = new HestonProcess(
                flatTermStructure, flatDividendTS, s0,
                v0, kappa, theta, sigma, rho);
        final HestonModel model = new HestonModel(process);
        option.setPricingEngine(new FdHestonVanillaEngine(model, 20, 100, 26, 0, FdmSchemeDesc.Hundsdorfer()));

        final double[] gammaExpected = {
                1.46757, 1.54696, 1.6408, 1.75409, 1.89464,
                2.07548, 2.32046, 2.67944, 3.28164, 4.64096
        };

        final double tol = 1e-4;

        final StringBuilder errs = new StringBuilder();
        for (int i = 0; i < 10; ++i) {
            // C++: Date(17, May, 2014, 15, i*15, 0). C++ Boost posix_time
            // allows minutes >= 60 (it rolls over); JQuantLib's intraday
            // ctor validates [0,59], so normalise here.
            final int totalMin = 15 * 60 + i * 15;
            final int hh = totalMin / 60;
            final int mm = totalMin % 60;
            final Date now = new Date(17, Month.May, 2014, hh, mm, 0);
            new Settings().setEvaluationDate(now);

            flatTermStructure.linkTo(new FlatForward(now, riskFreeRate, dayCounter));
            flatDividendTS.linkTo(new FlatForward(now, dividendYield, dayCounter));

            final double gammaCalculated = option.gamma();
            final double diff = Math.abs(gammaCalculated - gammaExpected[i]);
            if (diff > tol) {
                errs.append("\n  i=").append(i)
                    .append("  now=").append(hh).append(":").append(mm)
                    .append("  expected=").append(gammaExpected[i])
                    .append("  calculated=").append(gammaCalculated)
                    .append("  diff=").append(diff);
            }
        }
        if (errs.length() > 0) {
            fail("unable to reproduce intraday gamma values" + errs);
        }
    }

    /** The method of lines and Crank-Nicolson against Hundsdorfer: an American put and a barrier option. */
    @Test
    public void testMethodOfLinesAndCN() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(21, Month.February, 2018);
        new Settings().setEvaluationDate(today);

        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.0)),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.0)),
                        dc, Compounding.Continuous, Frequency.Annual));

        final double v0    = 0.09;
        final double kappa = 1.0;
        final double theta = v0;
        final double sigma = 0.4;
        final double rho   = -0.75;

        // C++: today + Period(3, Months) ~= 90 days.
        final Date maturity = today.add(new org.jquantlib.time.Period(
                3, org.jquantlib.time.TimeUnit.Months));

        final HestonProcess process = new HestonProcess(
                rTS, qTS, spot, v0, kappa, theta, sigma, rho);
        final HestonModel model = new HestonModel(process);

        final int xGrid = 21;
        final int vGrid = 7;

        final FdHestonVanillaEngine fdmDefault = new FdHestonVanillaEngine(
                model, 10, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer());
        final FdHestonVanillaEngine fdmMol = new FdHestonVanillaEngine(
                model, 10, xGrid, vGrid, 0, FdmSchemeDesc.MethodOfLines());

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(
                Option.Type.Put, spot.currentLink().value());
        final VanillaOption option = new VanillaOption(payoff,
                new AmericanExercise(today, maturity));

        option.setPricingEngine(fdmMol);
        final double calculatedMoL = option.NPV();

        option.setPricingEngine(fdmDefault);
        final double expected = option.NPV();

        final double tol = 0.005;
        final double diffMoL = Math.abs(expected - calculatedMoL);
        if (diffMoL > tol) {
            fail("Failed to reproduce European option values with MoL"
                    + "\n    calculated: " + calculatedMoL
                    + "\n    expected:   " + expected
                    + "\n    difference: " + diffMoL
                    + "\n    tolerance:  " + tol);
        }

        final FdHestonVanillaEngine fdmCN = new FdHestonVanillaEngine(
                model, 10, xGrid, vGrid, 0, FdmSchemeDesc.CrankNicolson());
        option.setPricingEngine(fdmCN);

        final double calculatedCN = option.NPV();
        final double diffCN = Math.abs(expected - calculatedCN);
        if (diffCN > tol) {
            fail("Failed to reproduce European option values with Crank-Nicolson"
                    + "\n    calculated: " + calculatedCN
                    + "\n    expected:   " + expected
                    + "\n    difference: " + diffCN
                    + "\n    tolerance:  " + tol);
        }

        final BarrierOption barrierOption = new BarrierOption(BarrierType.DownOut, 85.0, 10.0, payoff,
                new EuropeanExercise(maturity));
        barrierOption.setPricingEngine(new FdHestonBarrierEngine(model, 100, 31, 11, 0, FdmSchemeDesc.Hundsdorfer()));
        final double expectedBarrier = barrierOption.NPV();

        barrierOption.setPricingEngine(
                new FdHestonBarrierEngine(model, 100, 31, 11, 0, FdmSchemeDesc.MethodOfLines()));
        assertEquals("barrier option with the method of lines", expectedBarrier, barrierOption.NPV(), 0.01);

        barrierOption.setPricingEngine(
                new FdHestonBarrierEngine(model, 100, 31, 11, 0, FdmSchemeDesc.CrankNicolson()));
        assertEquals("barrier option with Crank-Nicolson", expectedBarrier, barrierOption.NPV(), 0.01);
    }

    /**
     * {@code testSpuriousOscillations} — verifies which ADI schemes produce
     * spurious oscillations on a low-vol Heston PDE for an ATM European
     * call. Mirrors C++ test-suite/fdheston.cpp lines 870-944.
     * <p>
     * Expected oscillation behaviour by scheme (from C++ source):
     * <ul>
     *   <li>oscillates: Craig-Sneyd, Hundsdorfer, Mod. Hundsdorfer, Douglas, Crank-Nicolson</li>
     *   <li>smooth:      Implicit Euler, TR-BDF2</li>
     * </ul>
     * Detection: max gamma-difference in [99..101] step-0.1 above 0.01 ⇒ oscillating.
     * <p>
     * <strong>Phase 4n.5d — body-filled (active):</strong>
     * {@link FdmHestonSolver#gammaAt(double, double)} now uses the analytic
     * monotonic-cubic spline second derivative via
     * {@link org.jquantlib.methods.finitedifferences.solvers.Fdm2DimSolver#derivativeXX}
     * — the C++ formula
     * {@code (derivativeXX(log s, v) - derivativeX(log s, v))/s²} —
     * mirroring {@code FdmHestonSolver::gammaAt} verbatim.
     */
    @Test
    public void testSpuriousOscillations() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(7, Month.June, 2018);
        new Settings().setEvaluationDate(today);

        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.1)),
                        dc, Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.0)),
                        dc, Compounding.Continuous, Frequency.Annual));

        final double v0    = 0.005;
        final double kappa = 1.0;
        final double theta = 0.005;
        final double sigma = 0.4;
        final double rho   = -0.75;

        final Date maturity = today.add(new org.jquantlib.time.Period(
                1, org.jquantlib.time.TimeUnit.Years));

        final HestonProcess process = new HestonProcess(
                rTS, qTS, spot, v0, kappa, theta, sigma, rho);
        final HestonModel model = new HestonModel(process);

        final FdHestonVanillaEngine hestonEngine = new FdHestonVanillaEngine(
                model, 6, 200, 13, 0, FdmSchemeDesc.TrBDF2());

        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Call, spot.currentLink().value()),
                new EuropeanExercise(maturity));

        // Java-port setup: trigger setupArguments by computing NPV once
        // (Instrument.performCalculations() calls setupArguments).
        // After this, hestonEngine.getArguments() is populated and
        // getSolverDesc() can build a valid FdmSolverDesc.
        option.setPricingEngine(hestonEngine);
        option.NPV();

        final FdmSolverDesc solverDesc = hestonEngine.getSolverDesc(1.0);

        // (FdmSchemeDesc, name, expectedSpurious)
        final Object[][] descs = {
                {FdmSchemeDesc.CraigSneyd(),          "Craig-Sneyd",       Boolean.TRUE},
                {FdmSchemeDesc.Hundsdorfer(),         "Hundsdorfer",       Boolean.TRUE},
                {FdmSchemeDesc.ModifiedHundsdorfer(), "Mod. Hundsdorfer",  Boolean.TRUE},
                {FdmSchemeDesc.Douglas(),             "Douglas",           Boolean.TRUE},
                {FdmSchemeDesc.CrankNicolson(),       "Crank-Nicolson",    Boolean.TRUE},
                {FdmSchemeDesc.ImplicitEuler(),       "Implicit",          Boolean.FALSE},
                {FdmSchemeDesc.TrBDF2(),              "TR-BDF2",           Boolean.FALSE}
        };

        for (final Object[] row : descs) {
            final FdmSchemeDesc desc = (FdmSchemeDesc) row[0];
            final String name        = (String) row[1];
            final boolean spurious   = (Boolean) row[2];

            final FdmHestonSolver solver = new FdmHestonSolver(
                    process, solverDesc, desc);

            final java.util.List<Double> gammas = new java.util.ArrayList<Double>();
            for (double x = 99.0; x < 101.001; x += 0.1) {
                gammas.add(solver.gammaAt(x, v0));
            }

            double maximum = -Double.MAX_VALUE;
            for (int i = 1; i < gammas.size(); ++i) {
                final double diff = Math.abs(gammas.get(i) - gammas.get(i - 1));
                if (diff > maximum) {
                    maximum = diff;
                }
            }

            final double tol = 0.01;
            final boolean hasSpuriousOscillations = maximum > tol;

            if (hasSpuriousOscillations != spurious) {
                fail("unable to reproduce spurious oscillation behaviour"
                        + "\n   scheme name          : " + name
                        + "\n   oscillations observed: " + hasSpuriousOscillations
                        + "\n   oscillations expected: " + spurious
                        + "\n   maximum gamma diff   : " + maximum);
            }
        }
    }

    /**
     * {@code testAmericanCallPutParity} — Battauz/De Donno/Sbuelz American
     * put-call symmetry under Heston. Mirrors C++
     * test-suite/fdheston.cpp lines 946-1052.
     * <p>
     * Uses {@code rho=-0.75} and {@code rho=-0.9} which require the
     * {@code BoundaryConstraint(-1,1)} on rho.
     */
    @Test
    public void testAmericanCallPutParity() {
        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(15, Month.April, 2022);
        new Settings().setEvaluationDate(today);

        // OptionSpec: spot, strike, maturityDays, r, q, v0, kappa, theta, sig, rho
        final double[][] testCases = {
                {100.0, 90.0, 365, 0.02, 0.15, 0.25, 1.0, 0.09, 0.5, -0.75},
                {100.0, 90.0, 365, 0.05, 0.20, 0.5,  1.0, 0.05, 0.75, -0.9}
        };

        final int xGrid = 200, vGrid = 25;
        final int timeStepsPerYear = 50;

        for (final double[] s : testCases) {
            final double spot = s[0], strike = s[1];
            final int maturityDays = (int) s[2];
            final double r = s[3], q = s[4], v0 = s[5];
            final double kappa = s[6], theta = s[7], sig = s[8], rho = s[9];

            final Date maturityDate = today.add(maturityDays);
            final double maturityTime = dc.yearFraction(today, maturityDate);
            final int tGrid = (int) (maturityTime * timeStepsPerYear);

            final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(
                    new FlatForward(today, new Handle<Quote>(new SimpleQuote(r)),
                            dc, Compounding.Continuous, Frequency.Annual));
            final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(
                    new FlatForward(today, new Handle<Quote>(new SimpleQuote(q)),
                            dc, Compounding.Continuous, Frequency.Annual));
            final Handle<Quote> spotH = new Handle<Quote>(new SimpleQuote(spot));

            final Exercise exercise = new AmericanExercise(today, maturityDate);

            // Call leg
            final HestonProcess callProcess = new HestonProcess(
                    rTS, qTS, spotH, v0, kappa, theta, sig, rho);
            final HestonModel callModel = new HestonModel(callProcess);
            final VanillaOption callOption = new VanillaOption(
                    new PlainVanillaPayoff(Option.Type.Call, strike), exercise);
            callOption.setPricingEngine(new FdHestonVanillaEngine(
                    callModel, tGrid, xGrid, vGrid, 0,
                    FdmSchemeDesc.Hundsdorfer()));
            final double callNpv = callOption.NPV();

            // Put leg with parity-mapped Heston parameters
            final double newSpot   = strike;
            final double newStrike = spot;
            final double newR      = q;
            final double newQ      = r;
            final double newKappa  = kappa - sig * rho;
            final double newTheta  = (kappa * theta) / newKappa;
            final double newRho    = -rho;

            final Handle<YieldTermStructure> rTS2 = new Handle<YieldTermStructure>(
                    new FlatForward(today, new Handle<Quote>(new SimpleQuote(newR)),
                            dc, Compounding.Continuous, Frequency.Annual));
            final Handle<YieldTermStructure> qTS2 = new Handle<YieldTermStructure>(
                    new FlatForward(today, new Handle<Quote>(new SimpleQuote(newQ)),
                            dc, Compounding.Continuous, Frequency.Annual));
            final Handle<Quote> spot2 = new Handle<Quote>(new SimpleQuote(newSpot));

            final HestonProcess putProcess = new HestonProcess(
                    rTS2, qTS2, spot2, v0, newKappa, newTheta, sig, newRho);
            final HestonModel putModel = new HestonModel(putProcess);
            final VanillaOption putOption = new VanillaOption(
                    new PlainVanillaPayoff(Option.Type.Put, newStrike), exercise);
            putOption.setPricingEngine(new FdHestonVanillaEngine(
                    putModel, tGrid, xGrid, vGrid, 0,
                    FdmSchemeDesc.Hundsdorfer()));
            final double putNpv = putOption.NPV();

            final double diff = Math.abs(putNpv - callNpv);
            final double tol = 0.025;
            if (diff > tol) {
                fail("American call/put parity failed: callNpv=" + callNpv
                        + " putNpv=" + putNpv + " diff=" + diff + " tol=" + tol);
            }
        }
    }
}
