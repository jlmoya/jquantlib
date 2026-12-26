/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.quanto;

import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.QuantoForwardVanillaOption;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.pricingengines.quanto.QuantoForwardVanillaEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/**
 * Phase 5i.5-MGR — JQuantLib port of {@code QuantoEngine<ForwardVanillaOption,
 * ForwardVanillaEngine<AnalyticEuropeanEngine>>} cross-validated against
 * C++ QuantLib v1.42.1.
 *
 * <p>References:
 * {@code migration-harness/references/pricingengines/quanto/quanto_forward_vanilla_engine.json}.
 *
 * Comparisons use 1e-12 relative and 1e-14 absolute accuracy.
 */
public class QuantoForwardVanillaEngineTest {

    private static final String GROUP =
            "pricingengines/quanto/quanto_forward_vanilla_engine";

    private static final ReferenceReader REF = ReferenceReader.load(GROUP);

    public QuantoForwardVanillaEngineTest() {
        QL.info("::::: " + getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testAllCases() {
        int run = 0;
        for (final String name : REF.caseNames()) {
            runCase(name);
            run++;
        }
        assertTrue("expected at least 8 reference cases, got " + run, run >= 8);
    }

    private void runCase(final String name) {
        final Case c = REF.getCase(name);
        final JSONObject in = c.inputs();
        final JSONObject ex = (JSONObject) c.expectedRaw();

        final double S = in.getDouble("S");
        final double r = in.getDouble("r");
        final double q = in.getDouble("q");
        final double vol = in.getDouble("vol");
        final double moneyness = in.getDouble("moneyness");
        final int resetDays = in.getInt("reset_days");
        final int expiryDays = in.getInt("expiry_days");
        final String typeStr = in.getString("option_type");
        final double rf = in.getDouble("foreign_r");
        final double exVol = in.getDouble("exchange_vol");
        final double rho = in.getDouble("correlation");

        final Date eval = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(eval);
        final DayCounter dc = new Actual365Fixed();

        final GeneralizedBlackScholesProcess process = makeGBS(eval, S, r, q, vol, dc);

        final Handle<YieldTermStructure> foreignR =
                new Handle<YieldTermStructure>(new FlatForward(eval, rf, dc,
                        org.jquantlib.termstructures.Compounding.Continuous, Frequency.Annual));
        final Calendar cal = new NullCalendar();
        final Handle<BlackVolTermStructure> exchangeVol =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(eval, cal, exVol, dc));
        final Handle<? extends Quote> corrQ =
                new Handle<SimpleQuote>(new SimpleQuote(rho));

        final Date resetDate = eval.add(resetDays);
        final Date exDate = eval.add(expiryDays);
        final Exercise exercise = new EuropeanExercise(exDate);

        final Option.Type type = "Call".equals(typeStr) ? Option.Type.Call : Option.Type.Put;
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(type, 0.0);

        final QuantoForwardVanillaOption option = new QuantoForwardVanillaOption(
                moneyness, resetDate, payoff, exercise);
        option.setPricingEngine(new QuantoForwardVanillaEngine(process, foreignR, exchangeVol, corrQ));

        check("npv " + name, ex.getDouble("npv"), option.NPV());
        check("delta " + name, ex.getDouble("delta"), option.delta());
        check("gamma " + name, ex.getDouble("gamma"), option.gamma());
        check("theta " + name, ex.getDouble("theta"), option.theta());
        check("rho " + name, ex.getDouble("rho"), option.rho());
        check("dividendRho " + name, ex.getDouble("dividendRho"), option.dividendRho());
        check("vega " + name, ex.getDouble("vega"), option.vega());
        check("qvega " + name, ex.getDouble("qvega"), option.qvega());
        check("qrho " + name, ex.getDouble("qrho"), option.qrho());
        check("qlambda " + name, ex.getDouble("qlambda"), option.qlambda());
    }

    private static void check(final String label, final double expected, final double actual) {
        final double err = Math.abs(actual - expected);
        final double bound = Math.max(1.0e-14, 1.0e-12 * Math.abs(expected));
        assertTrue(label + ": expected=" + expected + " actual=" + actual
                + " err=" + err + " bound=" + bound,
                err < bound);
    }

    private static GeneralizedBlackScholesProcess makeGBS(
            final Date eval, final double S, final double r, final double q,
            final double vol, final DayCounter dc) {
        final Handle<? extends Quote> spot =
                new Handle<SimpleQuote>(new SimpleQuote(S));
        final Handle<YieldTermStructure> rTS =
                new Handle<YieldTermStructure>(new FlatForward(eval, r, dc,
                        org.jquantlib.termstructures.Compounding.Continuous, Frequency.Annual));
        final Handle<YieldTermStructure> qTS =
                new Handle<YieldTermStructure>(new FlatForward(eval, q, dc,
                        org.jquantlib.termstructures.Compounding.Continuous, Frequency.Annual));
        final Calendar cal = new NullCalendar();
        final Handle<BlackVolTermStructure> volTS =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(eval, cal, vol, dc));
        return new GeneralizedBlackScholesProcess(spot, qTS, rTS, volTS);
    }
}
