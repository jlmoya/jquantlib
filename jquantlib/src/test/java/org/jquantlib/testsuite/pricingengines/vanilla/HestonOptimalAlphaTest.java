package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** {@link AnalyticHestonEngine.OptimalAlpha} against C++, see heston_optimal_alpha_probe. */
public class HestonOptimalAlphaTest {

    /**
     * Compares the value at a minimum. Its position is not compared: the function is flat there, so that the search, which
     * stops at a relative accuracy of 2^-25, ends where rounding decides.
     */
    private static void checkMinimum(final String name, final JSONArray expected, final double[] actual) {
        assertTrue(name + ": expected " + expected.getDouble(1) + ", got " + actual[1],
                Tolerance.tight(actual[1], expected.getDouble(1)));
    }

    private static void check(final String name, final double expected, final double actual) {
        assertTrue(name + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }

    @Test
    public void matchesCpp() {
        final Date saved = new Settings().evaluationDate().clone();
        try {
            final Date today = new Date(15, Month.January, 2026);
            final DayCounter dc = new Actual365Fixed();
            new Settings().setEvaluationDate(today);
            final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));
            final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(today, 0.05, dc));
            final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(new FlatForward(today, 0.02, dc));

            final ReferenceReader reference = ReferenceReader.load("pricingengines/vanilla/heston_optimal_alpha");
            for (final String name : reference.caseNames()) {
                final JSONObject in = reference.getCase(name).inputs();
                final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
                final JSONArray p = in.getJSONArray("parameters");
                final double strike = in.getDouble("strike");
                final AnalyticHestonEngine engine = new AnalyticHestonEngine(new HestonModel(new HestonProcess(r, q, s0,
                        p.getDouble(0), p.getDouble(1), p.getDouble(2), p.getDouble(3), p.getDouble(4))));
                final AnalyticHestonEngine.OptimalAlpha alpha =
                        new AnalyticHestonEngine.OptimalAlpha(in.getDouble("t"), engine);

                final String what = in + " ";
                check(what + "alphaMax", expected.getDouble("alphaMax"), alpha.alphaMax(strike));
                check(what + "alphaMin", expected.getDouble("alphaMin"), alpha.alphaMin(strike));
                final double[] above = alpha.alphaGreaterZero(strike);
                final double[] below = alpha.alphaSmallerMinusOne(strike);
                checkMinimum(what + "greaterZero", expected.getJSONArray("greaterZero"), above);
                checkMinimum(what + "smallerMinusOne", expected.getJSONArray("smallerMinusOne"), below);
                final double optimal = alpha.operator(strike);
                assertEquals(what + "alpha", expected.getDouble("alpha") > 0.0 ? above[0] : below[0], optimal, 0.0);
                assertEquals(what + "evaluations", expected.getInt("evaluations"), alpha.numberOfEvaluations());
            }
        } finally {
            new Settings().setEvaluationDate(saved);
        }
    }
}
