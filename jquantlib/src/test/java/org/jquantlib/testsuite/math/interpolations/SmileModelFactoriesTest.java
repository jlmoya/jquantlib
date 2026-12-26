/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.interpolations;

import java.util.stream.DoubleStream;

import org.jquantlib.experimental.barrieroption.VannaVolga;
import org.jquantlib.experimental.volatility.NoArbSabr;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.SABR;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The interpolations that the factories SABR, NoArbSabr and VannaVolga make, with their default arguments and with all
 * of them, against C++. Reference:
 * {@code migration-harness/cpp/probes/math/interpolations/smile_model_factories_probe.cpp}.
 */
public class SmileModelFactoriesTest {

    private static final double[] STRIKES = {0.02, 0.025, 0.03, 0.035, 0.045};
    private static final double[] VOLS = {0.24, 0.215, 0.20, 0.195, 0.20};

    private final ReferenceCheck check = new ReferenceCheck();
    private final JSONObject cpp = (JSONObject) ReferenceReader.load("math/interpolations/smile_model_factories")
            .getCase("smiles").expectedRaw();

    private static EndCriteria criteria() {
        return new EndCriteria(1000, 50, 1e-8, 1e-8, 1e-8);
    }

    private static LevenbergMarquardt method() {
        return new LevenbergMarquardt(1e-8, 1e-8, 1e-8);
    }

    /** A calibration may differ by as much as C++ moves if its input changes by a few units in the last place. */
    private void smile(final String name, final Interpolation.Interpolator factory) {
        final Interpolation smile = factory.interpolate(new Array(STRIKES.clone()), new Array(VOLS.clone()));
        smile.update();
        final double relative = Math.max(Tolerance.TIGHT_REL, cpp.optDouble("movement of " + name, 0.0));
        check.values(name, cpp.get(name), relative, () -> DoubleStream.of(0.015, 0.02, 0.0225, 0.03, 0.04, 0.045, 0.055)
                .map(k -> smile.op(k, true)).toArray());
    }

    @Test
    public void sabr() {
        smile("SABR, fixed", new SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true));
        smile("SABR, calibrated", new SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, false, false));
        smile("SABR, all arguments", new SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, false, false, true,
                criteria(), method(), 0.0001, true, 5, 0.01));
        final Interpolation single = new SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, true, true)
                .interpolate(new Array(new double[] {0.03}), new Array(new double[] {0.2}));
        single.update();
        check.values("SABR, one point", cpp.get("SABR, one point"),
                () -> new double[] {single.op(0.03), single.op(0.04, true)});
        check.assertNoDifference();
    }

    @Test
    public void noArbSabr() {
        smile("NoArbSabr, fixed", new NoArbSabr(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true));
        smile("NoArbSabr, all arguments", new NoArbSabr(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, false, true, true, false,
                true, criteria(), method(), 0.01, true, 2));
        check.assertNoDifference();
    }

    @Test
    public void vannaVolga() {
        final VannaVolga factory = new VannaVolga(1.3, 0.98, 0.97, 0.75);
        final Interpolation smile = factory.interpolate(new Array(new double[] {1.2, 1.3, 1.45}),
                new Array(new double[] {0.11, 0.10, 0.12}));
        check.values("VannaVolga", cpp.get("VannaVolga"),
                () -> DoubleStream.of(1.1, 1.25, 1.4).map(k -> smile.op(k, true)).toArray());
        check.same("points of VannaVolga", cpp.get("points of VannaVolga"), factory::requiredPoints);
        check.same("global", cpp.get("global").toString(), () -> new JSONArray(new boolean[] {
                new SABR(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true).global(),
                new NoArbSabr(2.0, 0.03, 0.035, 0.5, 0.5, -0.1, true, true, true, true).global()}).toString());
        check.assertNoDifference();
    }
}
