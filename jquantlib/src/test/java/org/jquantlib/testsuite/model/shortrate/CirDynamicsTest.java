/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.ExtendedCoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorModel;
import org.jquantlib.pricingengines.capfloor.TreeCapFloorEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Dynamics and trees of the Cox-Ingersoll-Ross models against C++. Reference:
 * {@code migration-harness/cpp/probes/model/shortrate/cir_dynamics_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CirDynamicsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("model/shortrate/cir_dynamics");
    private static final Date TODAY = new Date(15, Month.February, 2027);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final JSONObject cpp;
    private final Handle<YieldTermStructure> curve;
    private final CoxIngersollRoss model;

    public CirDynamicsTest(final String name) {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        curve = new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { TODAY, TODAY.add(years(20)) }, new double[] { 0.03, 0.06 }, new Actual365Fixed()));
        final double theta = in.getDouble("theta");
        final double k = in.getDouble("k");
        final double sigma = in.getDouble("sigma");
        final double x0 = in.getDouble("x0");
        model = in.getBoolean("extended") ? new ExtendedCoxIngersollRoss(curve, theta, k, sigma, x0)
                : new CoxIngersollRoss(x0, theta, k, sigma);
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    @Test
    public void processAndStateVariable() {
        final OneFactorModel.ShortRateDynamics dynamics = model.dynamics();
        final StochasticProcess1D process = dynamics.process();
        check("x0", process.x0(), cpp);
        check("discount", model.discount(2.0), cpp);
        final JSONArray points = cpp.getJSONArray("points");
        for (int i = 0; i < points.length(); i++) {
            final JSONObject p = points.getJSONObject(i);
            final double t = p.getDouble("t");
            final double x = p.getDouble("x");
            checkFitted("variable", dynamics.variable(t, x), p);
            checkFitted("short_rate", dynamics.shortRate(t, x), p);
            check("drift", process.drift(t, x), p);
            check("diffusion", process.diffusion(t, x), p);
            check("expectation", process.expectation(t, x, 0.25), p);
            check("variance", process.variance(t, x, 0.25), p);
        }
    }

    @Test
    public void treeNodes() {
        final TimeGrid grid = new TimeGrid(3.0, 6);
        final OneFactorModel.ShortRateTree tree = (OneFactorModel.ShortRateTree) model.tree(grid);
        final JSONArray nodes = cpp.getJSONArray("nodes");
        int count = 0;
        for (int i = 0; i + 1 < grid.size(); i++) {
            count += tree.size(i);
        }
        assertEquals(nodes.length(), count);
        for (int n = 0; n < nodes.length(); n++) {
            final JSONObject node = nodes.getJSONObject(n);
            check("underlying", tree.underlying(node.getInt("i"), node.getInt("j")), node);
            check("discount", tree.discount(node.getInt("i"), node.getInt("j")), node);
        }
    }

    @Test
    public void swaptionAndCapOnTheTree() {
        final Euribor6M index = new Euribor6M(curve);
        final VanillaSwap swap = new MakeVanillaSwap(years(4), index, 0.045, years(1))
                .withFixedLegDayCount(new Thirty360(Thirty360.Convention.BondBasis)).value();
        final Swaption swaption = new Swaption(swap, new EuropeanExercise(TODAY.add(years(1))));
        swaption.setPricingEngine(new TreeSwaptionEngine(model, 50, curve));
        check("swaption", swaption.NPV(), cpp);
        final CapFloor cap = new MakeCapFloor(CapFloor.Type.Cap, years(3), index, 0.05)
                .withPricingEngine(new TreeCapFloorEngine(model, 50, curve)).value();
        check("cap", cap.NPV(), cpp);
    }

    private static void check(final String what, final double java, final JSONObject cpp) {
        assertTrue(what + " " + java + ", C++ " + cpp, Tolerance.tight(java, cpp.getDouble(what)));
    }

    /** 1e-11: the fitted forward rate is a difference of discounts over 1e-4 years, so one ulp becomes 1e-12. */
    private static void checkFitted(final String what, final double java, final JSONObject cpp) {
        assertTight(what, cpp.getDouble(what), java, 1.0e-11);
    }
}
