/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate.twofactormodels;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.model.shortrate.twofactormodels.TwoFactorModel;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The joint process of the two state variables of a two-factor model, against C++. Reference:
 * {@code migration-harness/cpp/probes/model/shortrate/twofactormodels/two_factor_dynamics_probe.cpp}.
 */
public class TwoFactorDynamicsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("model/shortrate/twofactormodels/two_factor_dynamics");

    private static double[] values(final Array a) {
        final double[] result = new double[a.size()];
        for (int i = 0; i < result.length; ++i) {
            result[i] = a.get(i);
        }
        return result;
    }

    private static double[] values(final Matrix m) {
        final double[] result = new double[m.rows() * m.cols()];
        for (int i = 0; i < result.length; ++i) {
            result[i] = m.get(i / m.cols(), i % m.cols());
        }
        return result;
    }

    @Test
    public void jointProcess() {
        final Date today = new Date(16, 9, 2015);
        new Settings().setEvaluationDate(today.clone());
        final ReferenceReader.Case c = REFERENCE.getCase("joint process");
        final JSONObject in = c.inputs();
        final JSONObject cpp = (JSONObject) c.expectedRaw();
        final G2 model = new G2(new Handle<YieldTermStructure>(new FlatForward(today, 0.04, new Actual365Fixed())),
                in.getDouble("a"), in.getDouble("sigma"), in.getDouble("b"), in.getDouble("eta"), in.getDouble("rho"));
        final TwoFactorModel.ShortRateDynamics dynamics = model.dynamics();
        final StochasticProcess process = dynamics.process();
        final Array x = new Array(new double[] {0.01, -0.02});
        final Array dw = new Array(new double[] {0.7, -1.3});

        final ReferenceCheck check = new ReferenceCheck();
        check.same("size", cpp.get("size"), process::size);
        check.same("factors", cpp.get("factors"), process::factors);
        check.values("initialValues", cpp.get("initialValues"), () -> values(process.initialValues()));
        check.values("drift", cpp.get("drift"), () -> values(process.drift(0.5, x)));
        check.values("diffusion", cpp.get("diffusion"), () -> values(process.diffusion(0.5, x)));
        check.values("expectation", cpp.get("expectation"), () -> values(process.expectation(0.5, x, 0.25)));
        check.values("stdDeviation", cpp.get("stdDeviation"), () -> values(process.stdDeviation(0.5, x, 0.25)));
        check.values("covariance", cpp.get("covariance"), () -> values(process.covariance(0.5, x, 0.25)));
        check.values("evolve", cpp.get("evolve"), () -> values(process.evolve(0.5, x, 0.25, dw)));
        check.value("correlation", cpp.get("correlation"), dynamics::correlation);
        check.assertNoDifference();
    }
}
