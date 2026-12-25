/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.fail;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.vanilla.FdHestonHullWhiteVanillaEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Phase 2m Track B fingerprint test for {@link FdHestonHullWhiteVanillaEngine}.
 *
 * <p>Cross-validates the ATM European call NPV, delta, and gamma for a
 * Heston + Hull-White 3-factor model on a (30 x 60 x 20 x 10) grid
 * against the C++ v1.42.1 probe
 * ({@code migration-harness/cpp/probes/pricingengines/vanilla/
 *   fd_heston_hull_white_vanilla_engine_probe.cpp}).
 */
public class FdHestonHullWhiteVanillaEngineTest {

    @Test
    public void eurCall_atm_1y_corr_neg05_npvMatchesCpp() {

        final ReferenceReader reader = ReferenceReader.load(
                "pricingengines/vanilla/fd_heston_hull_white_vanilla_engine");
        final Case ref   = reader.getCase("eur_call_atm_1y_corr_neg05");
        final JSONObject in  = ref.inputs();
        final JSONObject exp = (JSONObject) ref.expectedRaw();

        // ---- Fixture (must mirror fd_heston_hull_white_vanilla_engine_probe.cpp) ----
        final Date eval = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(eval);

        final DayCounter dc = new Actual365Fixed();

        // Market
        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));
        final YieldTermStructure flatR = new FlatForward(eval,
                new Handle<Quote>(new SimpleQuote(0.05)),
                dc, Compounding.Continuous, Frequency.Annual);
        final YieldTermStructure flatQ = new FlatForward(eval,
                new Handle<Quote>(new SimpleQuote(0.02)),
                dc, Compounding.Continuous, Frequency.Annual);
        final Handle<YieldTermStructure> rTS = new Handle<YieldTermStructure>(flatR);
        final Handle<YieldTermStructure> qTS = new Handle<YieldTermStructure>(flatQ);

        // Heston: v0=0.04, kappa=1.0, theta=0.04, sigma=0.3, rho=+0.3
        // NOTE: Java HestonModel stores rho under PositiveConstraint (pre-existing bug vs C++
        // BoundaryConstraint(-1,1)), so negative rho would throw. Use rho=+0.3 to stay valid.
        // The C++ probe uses the same rho=+0.3 for exact cross-validation.
        final HestonProcess hestonProcess = new HestonProcess(
                rTS, qTS, s0,
                0.04,   // v0
                1.0,    // kappa
                0.04,   // theta
                0.3,    // sigma
                0.3);   // rho (positive; see note above)
        final HestonModel hestonModel = new HestonModel(hestonProcess);

        // Hull-White: a=0.01, sigma=0.01
        final HullWhiteProcess hwProcess = new HullWhiteProcess(rTS, 0.01, 0.01);

        // Option: European call, K=100, 1Y
        final double maturityYears = in.getDouble("maturity_years");
        final double strike        = in.getDouble("strike");
        final double corrEqIr      = in.getDouble("corr_equity_short_rate");
        final int    tGrid         = in.getInt("t_grid");
        final int    xGrid         = in.getInt("x_grid");
        final int    vGrid         = in.getInt("v_grid");
        final int    rGrid         = in.getInt("r_grid");
        final int    dampingSteps  = in.getInt("damping_steps");

        final int maturityDays = (int) (maturityYears * 365 + 0.5);
        final Date exerciseDate = eval.add(maturityDays);
        final Exercise exercise = new EuropeanExercise(exerciseDate);
        final Payoff payoff     = new PlainVanillaPayoff(Option.Type.Call, strike);
        final VanillaOption option = new VanillaOption(payoff, exercise);

        option.setPricingEngine(new FdHestonHullWhiteVanillaEngine(
                hestonModel, hestonProcess, hwProcess, corrEqIr,
                tGrid, xGrid, vGrid, rGrid, dampingSteps,
                FdmSchemeDesc.Hundsdorfer()));

        final double npv = option.NPV();
        final double delta = option.delta();
        final double gamma = option.gamma();

        final double expNpv   = exp.getDouble("npv");
        final double expDelta = exp.getDouble("delta");
        final double expGamma = exp.getDouble("gamma");

        if (!Tolerance.tight(npv, expNpv)) {
            fail("NPV mismatch: exp=" + expNpv + " got=" + npv
                    + " absDiff=" + Math.abs(npv - expNpv));
        }
        if (!Tolerance.tight(delta, expDelta)) {
            fail("delta mismatch: exp=" + expDelta + " got=" + delta
                    + " absDiff=" + Math.abs(delta - expDelta));
        }
        if (!Tolerance.tight(gamma, expGamma)) {
            fail("gamma mismatch: exp=" + expGamma + " got=" + gamma
                    + " absDiff=" + Math.abs(gamma - expGamma));
        }
    }
}
