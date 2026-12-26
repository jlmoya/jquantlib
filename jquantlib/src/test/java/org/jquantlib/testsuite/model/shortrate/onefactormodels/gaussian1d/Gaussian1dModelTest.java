/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The methods of {@link Gaussian1dModel}, through a {@link Gsr} model, against the probes
 * {@code gaussian1d_model_probe.cpp} and {@code gaussian1d_bond_option_probe.cpp} in
 * {@code migration-harness/cpp/probes/models/shortrate/onefactormodels}.
 */
public class Gaussian1dModelTest {

    private static final Date TODAY = new Date(15, Month.May, 2026);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private Handle<YieldTermStructure> curve;
    private Gsr gsr;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<>(new FlatForward(TODAY, 0.03, new Actual360()));
        gsr = new Gsr(curve,
                List.of(TODAY.add(new Period(1, TimeUnit.Years)), TODAY.add(new Period(2, TimeUnit.Years))),
                new double[] { 0.01, 0.012, 0.015 }, 0.01);
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void testModelMatchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("models/shortrate/onefactormodels/gaussian1d_model");
        final EuriborSwapIsdaFixA swapIndex = new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve);
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            switch (name.substring(0, name.indexOf('_'))) {
                case "fm" -> {
                    final double t = in.getDouble("t");
                    final double x = in.getDouble("x");
                    check(name, expected.getDouble("numeraire"), gsr.numeraire(t, x));
                    check(name, expected.getDouble("zerobond"), gsr.zerobond(in.getDouble("T"), t, x));
                }
                case "mesh" -> check(name, expected.getDouble("numeraire"),
                        gsr.numeraire(in.getDouble("t"), in.getDouble("x")));
                case "gpi" -> check(name, expected.getDouble("value"),
                        Gaussian1dModel.gaussianPolynomialIntegral(in.getDouble("a"), in.getDouble("b"),
                                in.getDouble("c"), in.getDouble("d"), in.getDouble("e"), in.getDouble("x0"),
                                in.getDouble("x1")));
                case "gspi" -> check(name, expected.getDouble("value"),
                        Gaussian1dModel.gaussianShiftedPolynomialIntegral(in.getDouble("a"), in.getDouble("b"),
                                in.getDouble("c"), in.getDouble("d"), in.getDouble("e"), in.getDouble("h"),
                                in.getDouble("x0"), in.getDouble("x1")));
                case "sr" -> {
                    final Date fixing = new Date(in.getLong("expiry_serial"));
                    // the tenors of the probe are 1, 2 and 5 years
                    final Period tenor = new Period(in.getInt("tenor_length"), TimeUnit.Years);
                    final double x = in.getDouble("x");
                    check(name, expected.getDouble("swap_rate"), gsr.swapRate(fixing, tenor, null, x, swapIndex));
                    check(name, expected.getDouble("swap_annuity"),
                            gsr.swapAnnuity(fixing, tenor, null, x, swapIndex));
                }
                default -> fail(name);
            }
        }
    }

    @Test
    public void testBondOptionsAndGridsMatchCpp() {
        final ReferenceReader reference =
                ReferenceReader.load("models/shortrate/onefactormodels/gaussian1d_bond_option");
        final Handle<YieldTermStructure> other =
                new Handle<>(new FlatForward(TODAY, 0.045, new Actual365Fixed()));
        final Date expiry = TODAY.add(new Period(3, TimeUnit.Years));
        final Date value = expiry.add(2);
        final Date maturity = value.add(new Period(5, TimeUnit.Years));
        final Date midway = TODAY.add(new Period(18, TimeUnit.Months));
        for (final String name : reference.caseNames()) {
            if (!name.startsWith("option")) {
                continue;
            }
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final boolean later = in.getBoolean("later");
            final Date referenceDate = later ? midway : null;
            final double y = later ? 0.7 : 0.0;
            final Handle<YieldTermStructure> yts = in.getBoolean("own_curve") ? other : new Handle<>();
            final int tail = in.getInt("tail");
            checkOption(name + " " + in, expected.getDouble("option"),
                    gsr.zerobondOption(in.getBoolean("call") ? Option.Type.Call : Option.Type.Put, expiry, value,
                            maturity, in.getDouble("strike"), referenceDate, y, yts, 5.0, 24, tail > 0, tail > 1));
            check(name + ", bond", expected.getDouble("bond"), gsr.zerobond(maturity, referenceDate, y, yts));
            check(name + ", numeraire", expected.getDouble("numeraire"),
                    gsr.numeraire(later ? midway : TODAY, y, yts));
        }

        final JSONObject defaults = (JSONObject) reference.getCase("defaults").expectedRaw();
        checkOption("call", defaults.getDouble("call"),
                gsr.zerobondOption(Option.Type.Call, expiry, value, maturity, 0.86));
        checkOption("put", defaults.getDouble("put"),
                gsr.zerobondOption(Option.Type.Put, expiry, value, maturity, 0.86));
        check("bond", defaults.getDouble("bond"), gsr.zerobond(maturity));
        check("numeraire", defaults.getDouble("numeraire"), gsr.numeraire(midway, 0.0));

        final JSONArray grids = (JSONArray) reference.getCase("grids").expectedRaw();
        final Array[] actual = { gsr.yGrid(7.0, 4), gsr.yGrid(5.0, 3, 2.5), gsr.yGrid(5.0, 3, 2.5, 1.25, -0.4) };
        for (int i = 0; i < actual.length; i++) {
            assertEquals("grid " + i, grids.getJSONArray(i).length(), actual[i].size());
            for (int j = 0; j < actual[i].size(); j++) {
                check("grid " + i + ", point " + j, grids.getJSONArray(i).getDouble(j), actual[i].get(j));
            }
        }
    }

    /**
     * The integral multiplies the rounding of erf: C++'s own prices move by up to 1.6e-11 when its erf changes by the
     * last bit, and with the erf of {@code QuantLib::ErrorFunction}, which the port uses, they are the port's.
     */
    private static void checkOption(final String name, final double expected, final double actual) {
        assertEquals(name, expected, actual, 1.7e-11 * expected);
    }

    private static void check(final String name, final double expected, final double actual) {
        assertEquals(name, expected, actual, Math.max(1e-14, 1e-12 * Math.abs(expected)));
    }
}
