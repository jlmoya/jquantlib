/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.UsdLiborSwapIsdaFixAm;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Swap rate, annuity and forward rate of a Gaussian 1d model whose index has no curve, the model's curve or another one.
 * Reference: {@code migration-harness/cpp/probes/models/shortrate/onefactormodels/gaussian1d_model_two_curves_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class Gaussian1dTwoCurvesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load(
            "models/shortrate/onefactormodels/gaussian1d_model_two_curves");
    private static final Date TODAY = new Date(15, Month.May, 2026);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;

    public Gaussian1dTwoCurvesTest(final String name) {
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

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();

        final Handle<YieldTermStructure> modelCurve = flat(0.03);
        final Gsr gsr = new Gsr(modelCurve, Arrays.asList(TODAY.add(new Period(1, TimeUnit.Years)),
                TODAY.add(new Period(2, TimeUnit.Years))), new double[] { 0.01, 0.012, 0.015 }, 0.01);
        final Handle<YieldTermStructure> indexCurve = switch (in.getString("curve")) {
            case "none" -> new Handle<YieldTermStructure>();
            case "model" -> modelCurve;
            default -> flat(0.045);
        };
        final Period tenor = new Period(in.getInt("tenor_years"), TimeUnit.Years);
        final SwapIndex index = in.getString("index").equals("EuriborSwapIsdaFixA")
                ? new EuriborSwapIsdaFixA(tenor, indexCurve)
                : new UsdLiborSwapIsdaFixAm(tenor, indexCurve);
        final Date fixing = new Date(in.getLong("fixing"));
        final Date reference = in.getBoolean("reference_is_fixing") ? fixing : null;
        final double y = in.getDouble("y");

        check("rate", gsr.swapRate(fixing, tenor, reference, y, index), cpp);
        check("annuity", gsr.swapAnnuity(fixing, tenor, reference, y, index), cpp);
        check("forward", gsr.forwardRate(fixing, reference, y, new Euribor6M(indexCurve)), cpp);
    }

    private static void check(final String what, final double java, final JSONObject cpp) {
        final double expected = cpp.getDouble(what);
        assertTrue(what + " " + java + ", C++ " + expected, Tolerance.tight(java, expected));
    }
}
