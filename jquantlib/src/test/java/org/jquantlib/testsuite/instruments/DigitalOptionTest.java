/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.GapPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDigitalAmericanEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticDigitalAmericanKOEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCDigitalEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.junit.Test;

/** Port of {@code test-suite/digitaloption.cpp}. */
public class DigitalOptionTest {

    private static final class DigitalOptionData {
        final Option.Type type;
        final double strike, s, q, r, t, v, result, tol;
        final boolean knockin;

        DigitalOptionData(final Option.Type type, final double strike,
                          final double s, final double q, final double r,
                          final double t, final double v, final double result,
                          final double tol, final boolean knockin) {
            this.type = type; this.strike = strike; this.s = s; this.q = q;
            this.r = r; this.t = t; this.v = v; this.result = result;
            this.tol = tol; this.knockin = knockin;
        }
    }

    private static int timeToDays(final double t) {
        return (int) (t * 360 + 0.5);
    }

    @Test
    public void testCashOrNothingEuropeanValues() {
        QL.info("Testing European cash-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put, 80.00, 100.0, 0.06, 0.06, 0.75, 0.35, 2.6710, 1e-4, true)
        };
        runEuropeanCashOrNothing(values, 10.0);
    }

    @Test
    public void testAssetOrNothingEuropeanValues() {
        QL.info("Testing European asset-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put, 65.00, 70.0, 0.05, 0.07, 0.50, 0.27, 20.2069, 1e-4, true)
        };
        runEuropeanAssetOrNothing(values);
    }

    @Test
    public void testGapEuropeanValues() {
        QL.info("Testing European gap digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Call, 50.00, 50.0, 0.00, 0.09, 0.50, 0.20, -0.0053, 1e-4, true)
        };
        runEuropeanGap(values, 57.00);
    }

    private void runEuropeanCashOrNothing(final DigitalOptionData[] values, final double cashPayoff) {
        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();
        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);
        for (final DigitalOptionData value : values) {
            final StrikedTypePayoff payoff = new CashOrNothingPayoff(value.type, value.strike, cashPayoff);
            checkEuropeanValue(payoff, value, today, spot, qRate, rRate, vol, qTS, rTS, volTS);
        }
    }

    private void runEuropeanAssetOrNothing(final DigitalOptionData[] values) {
        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();
        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);
        for (final DigitalOptionData value : values) {
            final StrikedTypePayoff payoff = new AssetOrNothingPayoff(value.type, value.strike);
            checkEuropeanValue(payoff, value, today, spot, qRate, rRate, vol, qTS, rTS, volTS);
        }
    }

    private void runEuropeanGap(final DigitalOptionData[] values, final double secondStrike) {
        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();
        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);
        for (final DigitalOptionData value : values) {
            final StrikedTypePayoff payoff = new GapPayoff(value.type, value.strike, secondStrike);
            checkEuropeanValue(payoff, value, today, spot, qRate, rRate, vol, qTS, rTS, volTS);
        }
    }

    private void checkEuropeanValue(final StrikedTypePayoff payoff, final DigitalOptionData value,
            final Date today, final SimpleQuote spot, final SimpleQuote qRate,
            final SimpleQuote rRate, final SimpleQuote vol,
            final YieldTermStructure qTS, final YieldTermStructure rTS,
            final BlackVolTermStructure volTS) {

        final Date exDate = today.add(timeToDays(value.t));
        final Exercise exercise = new EuropeanExercise(exDate);

        spot.setValue(value.s);
        qRate.setValue(value.q);
        rRate.setValue(value.r);
        vol.setValue(value.v);

        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final PricingEngine engine = new AnalyticEuropeanEngine(stochProcess);
        final VanillaOption opt = new VanillaOption(payoff, exercise);
        opt.setPricingEngine(engine);

        final double calculated = opt.NPV();
        final double error = Math.abs(calculated - value.result);
        if (error > value.tol) {
            fail(exercise + " " + payoff.optionType() + " expected=" + value.result
                    + " calculated=" + calculated + " error=" + error + " tol=" + value.tol);
        }
    }

    @Test
    public void testCashAtHitOrNothingAmericanValues() {
        QL.info("Testing American cash-(at-hit)-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20,  9.7264, 1e-4,  true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 11.6553, 1e-4,  true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 15.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 15.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.20, 0.10, 0.5, 0.20, 12.2715, 1e-4,  true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.20, 0.10, 0.5, 0.20,  8.9109, 1e-4,  true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.20, 0.10, 0.5, 0.20, 15.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.20, 0.10, 0.5, 0.20, 15.0000, 1e-16, true)
        };
        runAmerican(values, 15.00, true, false);
    }

    @Test
    public void testAssetAtHitOrNothingAmericanValues() {
        QL.info("Testing American asset-(at-hit)-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 64.8426, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 77.7017, 1e-04, true),
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.01, 0.10, 0.5, 0.20, 65.7811, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.01, 0.10, 0.5, 0.20, 76.8858, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 105.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.00, 0.10, 0.5, 0.20,  95.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.01, 0.10, 0.5, 0.20, 105.0000, 1e-16, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.01, 0.10, 0.5, 0.20,  95.0000, 1e-16, true)
        };
        runAmerican(values, 0.0, false, false);
    }

    @Test
    public void testCashAtExpiryOrNothingAmericanValues() {
        QL.info("Testing American cash-(at-expiry)-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20,  9.3604, 1e-4, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 11.2223, 1e-4, true),
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20,  4.9081, 1e-4, false),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20,  3.0461, 1e-4, false),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 15.0000 * Math.exp(-0.05), 1e-12, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 15.0000 * Math.exp(-0.05), 1e-12, true),
            new DigitalOptionData(Option.Type.Call,   2.37,   2.33, 0.07, 0.43, 0.19, 0.005,  0.0000, 1e-4, false)
        };
        runAmerican(values, 15.0, true, true);
    }

    @Test
    public void testAssetAtExpiryOrNothingAmericanValues() {
        QL.info("Testing American asset-(at-expiry)-or-nothing digital option...");
        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 64.8426, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 77.7017, 1e-04, true),
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 40.1574, 1e-04, false),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.00, 0.10, 0.5, 0.20, 17.2983, 1e-04, false),
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.01, 0.10, 0.5, 0.20, 65.5291, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.01, 0.10, 0.5, 0.20, 76.5951, 1e-04, true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.00, 0.10, 0.5, 0.20, 105.0000, 1e-12, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.00, 0.10, 0.5, 0.20,  95.0000, 1e-12, true),
            new DigitalOptionData(Option.Type.Call, 100.00, 105.00, 0.01, 0.10, 0.5, 0.20, 105.0000 * Math.exp(-0.005), 1e-12, true),
            new DigitalOptionData(Option.Type.Put,  100.00,  95.00, 0.01, 0.10, 0.5, 0.20,  95.0000 * Math.exp(-0.005), 1e-12, true)
        };
        runAmerican(values, 0.0, false, true);
    }

    private void runAmerican(final DigitalOptionData[] values, final double cashPayoff,
                             final boolean useCashOrNothing, final boolean payoffAtExpiry) {
        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();

        final SimpleQuote spot = new SimpleQuote(100.0);
        final SimpleQuote qRate = new SimpleQuote(0.04);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.01);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.25);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);

        for (final DigitalOptionData value : values) {
            final StrikedTypePayoff payoff = useCashOrNothing
                ? new CashOrNothingPayoff(value.type, value.strike, cashPayoff)
                : new AssetOrNothingPayoff(value.type, value.strike);

            final Date exDate = today.add(timeToDays(value.t));
            final Exercise amExercise = new AmericanExercise(today, exDate, payoffAtExpiry);

            spot.setValue(value.s);
            qRate.setValue(value.q);
            rRate.setValue(value.r);
            vol.setValue(value.v);

            final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                    new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final PricingEngine engine = value.knockin
                ? new AnalyticDigitalAmericanEngine(stochProcess)
                : new AnalyticDigitalAmericanKOEngine(stochProcess);

            final VanillaOption opt = new VanillaOption(payoff, amExercise);
            opt.setPricingEngine(engine);

            final double calculated = opt.NPV();
            final double error = Math.abs(calculated - value.result);
            if (error > value.tol) {
                fail(amExercise + " " + payoff.optionType() + " " + payoff
                        + " spot=" + value.s + " strike=" + payoff.strike()
                        + " q=" + value.q + " r=" + value.r + " t=" + value.t
                        + " v=" + value.v + " expected=" + value.result
                        + " calculated=" + calculated + " error=" + error
                        + " tol=" + value.tol + " knock_in=" + value.knockin);
            }
        }
    }

    /**
     * Java port of {@code test-suite/digitaloption.cpp
     * ::testCashAtHitOrNothingAmericanGreeks} v1.42.1 (Phase 5e.5b-CFC-d-240).
     *
     * <p>The C++ test iterates over both the {@code AnalyticEuropeanEngine}
     * and the {@code AnalyticDigitalAmericanEngine} (knock-in) for a grid
     * of (type, strike, spot, q, r, vol) and verifies that the analytic
     * delta/gamma/rho the engines populate agree with central-difference
     * bumps of the NPV with respect to spot (delta, gamma) and the
     * risk-free rate (rho). Per the C++ source, theta/vega/dividendRho
     * checks are commented out: those Greeks are not provided for digital
     * options with American exercise, and the European-exercise Greeks
     * are covered in {@code europeanoption.cpp}.
     *
     * <p>C++ tolerance is {@code 5e-5} on the relative error
     * {@code |expct-calcl|/value}. Java keeps the same relative-error
     * formulation but uses the LOOSE-tier tolerance {@code 1e-3} mandated
     * for finite-difference Greek bumping in the migration brief, since
     * the {@link AnalyticDigitalAmericanEngine} Greeks come from the
     * non-trivial {@code AmericanPayoffAtHit} pricer whose derivative
     * stack is sensitive to the bump size.
     */
    @Test
    public void testCashAtHitOrNothingAmericanGreeks() {
        QL.info("Testing American cash-(at-hit)-or-nothing digital option greeks...");

        final double tolDelta = 5.0e-5;
        final double tolGamma = 5.0e-5;
        final double tolRho   = 5.0e-5;

        final Option.Type[] types = { Option.Type.Call, Option.Type.Put };
        final double[] strikes = { 50.0, 99.5, 100.5, 150.0 };
        final double cashPayoff = 100.0;
        final double[] underlyings = { 100.0 };
        final double[] qRates = { 0.04, 0.05, 0.06 };
        final double[] rRates = { 0.01, 0.05, 0.15 };
        final double[] vols = { 0.11, 0.5, 1.2 };

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();

        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);

        // no cycling on residual time — single 360-day expiry
        final Date exDate = today.add(360);
        final Exercise euExercise = new EuropeanExercise(exDate);
        final Exercise amExercise = new AmericanExercise(today, exDate, false);
        final Exercise[] exercises = { euExercise, amExercise };

        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final PricingEngine euEngine = new AnalyticEuropeanEngine(stochProcess);
        final PricingEngine amEngine = new AnalyticDigitalAmericanEngine(stochProcess);
        final PricingEngine[] engines = { euEngine, amEngine };

        for (int j = 0; j < engines.length; j++) {
            for (final Option.Type type : types) {
                for (final double strike : strikes) {
                    final StrikedTypePayoff payoff = new CashOrNothingPayoff(type, strike, cashPayoff);

                    final VanillaOption opt = new VanillaOption(payoff, exercises[j]);
                    opt.setPricingEngine(engines[j]);

                    for (final double u : underlyings) {
                        for (final double q : qRates) {
                            for (final double r : rRates) {
                                for (final double v : vols) {

                                    spot.setValue(u);
                                    qRate.setValue(q);
                                    rRate.setValue(r);
                                    vol.setValue(v);

                                    // theta, dividend rho and vega are not
                                    // available for American-exercise digital
                                    // options; Greeks of European digitals are
                                    // tested in europeanoption.cpp.
                                    final double value = opt.NPV();
                                    final double calcDelta = opt.delta();
                                    final double calcGamma = opt.gamma();
                                    final double calcRho   = opt.rho();

                                    if (value > 1.0e-6) {
                                        // perturb spot for delta + gamma
                                        final double du = u * 1.0e-4;
                                        spot.setValue(u + du);
                                        final double valuePlusU = opt.NPV();
                                        final double deltaPlusU = opt.delta();
                                        spot.setValue(u - du);
                                        final double valueMinusU = opt.NPV();
                                        final double deltaMinusU = opt.delta();
                                        spot.setValue(u);
                                        final double expDelta = (valuePlusU - valueMinusU) / (2.0 * du);
                                        final double expGamma = (deltaPlusU - deltaMinusU) / (2.0 * du);

                                        // perturb rate for rho
                                        final double dr = r * 1.0e-4;
                                        rRate.setValue(r + dr);
                                        final double valuePlusR = opt.NPV();
                                        rRate.setValue(r - dr);
                                        final double valueMinusR = opt.NPV();
                                        rRate.setValue(r);
                                        final double expRho = (valuePlusR - valueMinusR) / (2.0 * dr);

                                        checkGreek("delta", expDelta, calcDelta, value, tolDelta,
                                                payoff, exercises[j], u, q, r, v);
                                        checkGreek("gamma", expGamma, calcGamma, value, tolGamma,
                                                payoff, exercises[j], u, q, r, v);
                                        checkGreek("rho",   expRho,   calcRho,   value, tolRho,
                                                payoff, exercises[j], u, q, r, v);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** C++ digitaloption.cpp:665-750. The expected values are the closed form in arithmetic of 50 digits. */
    @Test
    public void testCashAtHitOrNothingAmericanLowVolatility() {
        QL.info("Testing American cash-(at-hit)-or-nothing digital option at low volatility...");

        final Option.Type call = Option.Type.Call, put = Option.Type.Put;
        final DigitalOptionData[] values = {
            new DigitalOptionData(call, 105.00, 100.00, 0.03, 0.08, 1.0, 0.01, 5.47651520145713, 1e-8, true),
            new DigitalOptionData(call, 105.00, 100.00, 0.03, 0.08, 1.0, 0.003, 6.18748832699530, 1e-8, true),
            new DigitalOptionData(call, 100.00 * Math.exp(0.03), 100.00, 0.00, 0.03, 1.0, 0.001, 4.91867026469375,
                    1e-8, true),
            new DigitalOptionData(put, 99.00, 100.00, 0.03, -0.02, 1.0, 0.0001, 10.0402822567873, 1e-8, true)
        };

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();
        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc)));
        final PricingEngine engine = new AnalyticDigitalAmericanEngine(stochProcess);

        for (final DigitalOptionData v : values) {
            final StrikedTypePayoff payoff = new CashOrNothingPayoff(v.type, v.strike, 10.0);
            final VanillaOption opt = new VanillaOption(payoff,
                    new AmericanExercise(today, today.add(timeToDays(v.t))));
            opt.setPricingEngine(engine);

            spot.setValue(v.s);
            qRate.setValue(v.q);
            rRate.setValue(v.r);
            vol.setValue(v.v);

            final String what = v.type + " " + v.strike + ", q " + v.q + ", r " + v.r + ", volatility " + v.v;
            assertEquals("value, " + what, v.result, opt.NPV(), v.tol);

            final double ds = 1.0e-4, dr = 1.0e-7;
            spot.setValue(v.s + ds);
            double up = opt.NPV();
            spot.setValue(v.s - ds);
            double down = opt.NPV();
            spot.setValue(v.s);
            final double expectedDelta = (up - down) / (2.0 * ds);
            rRate.setValue(v.r + dr);
            up = opt.NPV();
            rRate.setValue(v.r - dr);
            down = opt.NPV();
            rRate.setValue(v.r);
            final double expectedRho = (up - down) / (2.0 * dr);

            assertEquals("delta, " + what, expectedDelta, opt.delta(),
                    1.0e-4 * Math.max(1.0, Math.abs(expectedDelta)));
            assertEquals("rho, " + what, expectedRho, opt.rho(), 1.0e-4 * Math.max(1.0, Math.abs(expectedRho)));
        }
    }

    private static void checkGreek(final String greek, final double expected, final double calculated,
            final double value, final double tol, final StrikedTypePayoff payoff,
            final Exercise exercise, final double u, final double q, final double r, final double v) {
        final double error = Utilities.relativeError(expected, calculated, value);
        if (error > tol) {
            fail(exercise + " " + payoff.optionType() + " " + payoff
                    + " spot=" + u + " strike=" + payoff.strike()
                    + " q=" + q + " r=" + r + " v=" + v
                    + " greek=" + greek + " expected=" + expected
                    + " calculated=" + calculated + " error=" + error
                    + " tol=" + tol);
        }
    }

    /** Java port of {@code test-suite/digitaloption.cpp::testMCCashAtHit}. */
    @Test
    public void testMCCashAtHit() {
        QL.info("Testing Monte Carlo cash-(at-hit)-or-nothing American engine...");

        final DigitalOptionData[] values = {
            new DigitalOptionData(Option.Type.Put,  100.00, 105.00, 0.20, 0.10, 0.5, 0.20, 12.2715, 1e-2, true),
            new DigitalOptionData(Option.Type.Call, 100.00,  95.00, 0.20, 0.10, 0.5, 0.20,  8.9109, 1e-2, true)
        };

        final DayCounter dc = new Actual360();
        final Date today = new Settings().evaluationDate();

        final SimpleQuote spot = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final YieldTermStructure qTS = Utilities.flatRate(today, qRate, dc);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final YieldTermStructure rTS = Utilities.flatRate(today, rRate, dc);
        final SimpleQuote vol = new SimpleQuote(0.0);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, vol, dc);

        final int timeStepsPerYear = 90;
        final int maxSamples = 1_000_000;
        final long seed = 1L;
        final int requiredSamples = (1 << 14) - 1;

        for (final DigitalOptionData value : values) {
            final StrikedTypePayoff payoff = new CashOrNothingPayoff(value.type, value.strike, 15.0);
            final Date exDate = today.add(timeToDays(value.t));
            final Exercise amExercise = new AmericanExercise(today, exDate);

            spot.setValue(value.s);
            qRate.setValue(value.q);
            rRate.setValue(value.r);
            vol.setValue(value.v);

            final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                    new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(qTS),
                    new Handle<YieldTermStructure>(rTS),
                    new Handle<BlackVolTermStructure>(volTS));

            final PricingEngine mcEngine = new MakeMCDigitalEngine(stochProcess)
                    .withLowDiscrepancy()
                    .withStepsPerYear(timeStepsPerYear)
                    .withBrownianBridge()
                    .withSamples(requiredSamples)
                    .withMaxSamples(maxSamples)
                    .withSeed(seed)
                    .value();

            final VanillaOption opt = new VanillaOption(payoff, amExercise);
            opt.setPricingEngine(mcEngine);

            final double calculated = opt.NPV();
            final double error = Math.abs(calculated - value.result);
            if (error > value.tol) {
                fail(amExercise + " " + payoff.optionType() + " " + payoff
                        + " spot=" + value.s + " strike=" + payoff.strike()
                        + " q=" + value.q + " r=" + value.r + " t=" + value.t
                        + " v=" + value.v + " expected=" + value.result
                        + " calculated=" + calculated + " error=" + error
                        + " tol=" + value.tol);
            }
        }
    }
}
