/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.ExtendedCoxIngersollRoss;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Bonds, bond options and swaptions of the extended Cox-Ingersoll-Ross model against C++. Reference:
 * {@code migration-harness/cpp/probes/model/shortrate/extended_cir_options_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class ExtendedCirOptionsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("model/shortrate/extended_cir_options");
    private static final Date TODAY = new Date(15, Month.February, 2027);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;
    private final List<String> failures = new ArrayList<>();

    public ExtendedCirOptionsTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(
                Linear.class, new Date[] { TODAY, TODAY.add(new Period(20, TimeUnit.Years)) },
                new double[] { in.getDouble("z1"), in.getDouble("z2") }, new Actual365Fixed()));
        final ExtendedCoxIngersollRoss model = new ExtendedCoxIngersollRoss(curve, in.getDouble("theta"),
                in.getDouble("k"), in.getDouble("sigma"), in.getDouble("x0"));

        if (name.startsWith("options/")) {
            final JSONArray options = cpp.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                final JSONObject o = options.getJSONObject(i);
                final double t = o.getDouble("t");
                final double s = o.getDouble("s");
                final double strike = o.getDouble("strike");
                final double bond = model.discountBond(t, s, 0.03);
                // 1e-11: the fitted forward rate is a difference of discounts over 1e-4 years, so one ulp becomes 1e-12
                if (Math.abs(bond - o.getDouble("bond")) > 1.0e-11 * o.getDouble("bond")) {
                    failures.add("bond " + bond + ", C++ " + o);
                }
                check("call", o, model.discountBondOption(Option.Type.Call, strike, t, s));
                check("put", o, model.discountBondOption(Option.Type.Put, strike, t, s));
            }
        } else {
            final JSONArray swaptions = cpp.getJSONArray("swaptions");
            for (int i = 0; i < swaptions.length(); i++) {
                final JSONObject o = swaptions.getJSONObject(i);
                final SwaptionHelper h = new SwaptionHelper(new Period(o.getInt("start"), TimeUnit.Years),
                        new Period(o.getInt("length"), TimeUnit.Years), new Handle<Quote>(new SimpleQuote(0.20)),
                        new Euribor6M(curve), new Period(1, TimeUnit.Years),
                        new Thirty360(Thirty360.Convention.BondBasis), new Actual360(), curve);
                // the engine gets no curve and has to take it from the model
                h.setPricingEngine(new JamshidianSwaptionEngine(model));
                check("value", o, h.modelValue());
            }
        }
        assertTrue(failures.size() + " differences: " + failures, failures.isEmpty());
    }

    private void check(final String what, final JSONObject cpp, final double java) {
        final double expected = cpp.getDouble(what);
        // a put worth nothing is the rounding residue of terms close to 1, in C++ too, where it is often negative
        final boolean residue = what.equals("put") && Math.abs(expected) < 1.0e-12;
        if (residue ? Math.abs(java - expected) > 1.0e-13 : !Tolerance.tight(java, expected)) {
            failures.add(what + " " + java + ", C++ " + cpp);
        }
    }
}
