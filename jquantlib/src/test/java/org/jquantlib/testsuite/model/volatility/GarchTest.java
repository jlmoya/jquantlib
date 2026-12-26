/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2012 Liquidnet Holdings, Inc.

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/
package org.jquantlib.testsuite.model.volatility;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Iterator;

import org.jquantlib.QL;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.model.volatility.Garch11;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Java port of QuantLib v1.44.1 test-suite/garch.cpp.
 *
 * <p>The C++ file has two test cases:
 * <ol>
 *   <li>{@code testCalibration} (lines 85-167) — exercises Garch11
 *       calibration in five modes (default, MomentMatchingGuess,
 *       GammaGuess, DoubleOptimization, LevenbergMarquardt) against
 *       expected alpha/beta/omega/logLikelihood reference values.</li>
 *   <li>{@code testCalculation} (lines 169-183) — runs Garch11.calculate
 *       on a 10-element constant TimeSeries and verifies the resulting
 *       volatility series matches a 10-element reference array
 *       {@code expected_calc[]} to tolerance 1e-6.</li>
 * </ol>
 *
 * <p>Calibrated values are compared with {@code migration-harness/cpp/probes/models/garch11_probe.cpp}, which runs the
 * C++ test case and writes full precision.
 */
public class GarchTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("models/volatility/garch11");

    public GarchTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    private static void checkCalibration(final String caseName, final Garch11 garch) {
        // The four rounded sets from test-suite/garch.cpp use the same CHECK macro.
        final double[] rounded;
        switch (caseName) {
            case "m1_dummy":
                rounded = new double[] {0.265749, 0.156956, 0.230964, -0.0227179};
                break;
            case "m2_dummy":
                rounded = new double[] {0.269896, 0.211373, 0.207534, -0.022798};
                break;
            case "levenberg_marquardt":
                rounded = new double[] {0.265196, 0.277364, 0.678812, -0.216313};
                break;
            default:
                rounded = new double[] {0.207592, 0.281979, 0.204647, -0.0217413};
        }
        final JSONObject expected = (JSONObject) REFERENCE.getCase(caseName).expectedRaw();
        final String[] fields = {"alpha", "beta", "omega", "logLikelihood"};
        final double[] values = {garch.alpha(), garch.beta(), garch.omega(), garch.logLikelihood()};
        final double tolerance;
        if (caseName.endsWith("_dummy")) {
            // In C++ direct autocovariances versus FFT move the two starts by 2.1794e-12 and 3.8792e-13.
            tolerance = caseName.equals("m1_dummy") ? 2.18e-12 : 3.89e-13;
        } else if (caseName.equals("levenberg_marquardt")) {
            // With one ulp in the returns, the C++ LM fit moves by 1.1461e-10.
            tolerance = 1.15e-10;
        } else {
            // One-ulp changes to returns move C++ simplex parameters by up to 1.175e-7,
            // but the fitted log likelihood by only 1.11e-16.
            tolerance = 3.1e-8;
        }
        for (int i = 0; i < fields.length; ++i) {
            final String what = caseName + " " + fields[i];
            org.junit.Assert.assertEquals(what, rounded[i], values[i], 1.0e-6);
            final double cpp = expected.getDouble(fields[i]);
            final boolean tightLikelihood = fields[i].equals("logLikelihood")
                    && !caseName.equals("m1_dummy") && !caseName.equals("levenberg_marquardt");
            final boolean tightOmega = fields[i].equals("omega") && caseName.equals("m2_dummy");
            final double limit = tightLikelihood || tightOmega ? Math.max(1e-14, 1e-12 * Math.abs(cpp)) : tolerance;
            org.junit.Assert.assertEquals(what + " probe", cpp, values[i], limit);
        }
    }

    /**
     * Dummy optimization method that evaluates the cost at the current value
     * once and reports it. Port of C++ {@code DummyOptimizationMethod}
     * (garch.cpp:36-42).
     */
    private static final class DummyOptimizationMethod extends OptimizationMethod {
        @Override
        public EndCriteria.Type minimize(final Problem p, final EndCriteria endCriteria) {
            p.setFunctionValue(p.value(p.currentValue()));
            return EndCriteria.Type.None;
        }
    }

    @Test
    public void testCalibration() {
        QL.info("Testing GARCH model calibration...");

        Date d = new Date(7, Month.July, 1962);
        final TimeSeries<Double> ts = new TimeSeries<Double>(Double.class);
        final Garch11 garch = new Garch11(0.2, 0.3, 0.4);

        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(48);
        final InverseCumulativeNormal icn = new InverseCumulativeNormal();

        double r = 0.0;
        double v = 0.0;
        for (int i = 0; i < 50000; ++i) {
            v = garch.forecast(r, v);
            // C++: rng.next().value * sqrt(v) where rng is
            //  InverseCumulativeRng<MT, InverseCumulativeNormal>(MT(48))
            final double u = rng.next().value();
            r = icn.op(u) * Math.sqrt(v);
            ts.put(d, r);
            d = d.add(1);
        }

        // Default calibration
        final Garch11 cgarch1 = new Garch11(ts);
        checkCalibration("default_calibration", cgarch1);

        // Type 1 initial guess + DummyOptimizationMethod (no real optimization).
        final Garch11 cgarch2 = new Garch11(ts, Garch11.Mode.MomentMatchingGuess);
        final DummyOptimizationMethod dummy = new DummyOptimizationMethod();
        cgarch2.calibrate(ts, dummy, new EndCriteria(3, 2, 0.0, 0.0, 0.0));
        checkCalibration("m1_dummy", cgarch2);

        // Outer Simplex from M1 initial guess — should match C++ default optimum.
        cgarch2.calibrate(ts);
        checkCalibration("m1_simplex", cgarch2);

        // Type 2 initial guess + DummyOptimizationMethod.
        final Garch11 cgarch3 = new Garch11(ts, Garch11.Mode.GammaGuess);
        cgarch3.calibrate(ts, dummy, new EndCriteria(3, 2, 0.0, 0.0, 0.0));
        checkCalibration("m2_dummy", cgarch3);

        // Outer Simplex from M2 initial guess — should match C++ default optimum.
        cgarch3.calibrate(ts);
        checkCalibration("m2_simplex", cgarch3);

        // Double optimization — converges to same C++ optimum.
        final Garch11 cgarch4 = new Garch11(ts, Garch11.Mode.DoubleOptimization);
        cgarch4.calibrate(ts);
        checkCalibration("double_optimization", cgarch4);

        // LevenbergMarquardt gradient-based optimization.
        final LevenbergMarquardt lm = new LevenbergMarquardt();
        cgarch4.calibrate(ts, lm, new EndCriteria(100000, 500, 1e-8, 1e-8, 1e-8));
        checkCalibration("levenberg_marquardt", cgarch4);
    }

    @Test
    public void testCalculation() {
        QL.info("Testing GARCH model calculation...");

        // C++: Date(7, July, 1962). QL Date epoch (Dec 30, 1899) gives
        // serialNumber 22834 for July 7, 1962 (verified via C++ probe).
        // Input dates: 22834..22843 (10 entries). Output dates: 22835..22844
        // (9 emitted inside the recurrence loop + 1 trailing forecast).
        Date d = new Date(7, Month.July, 1962);
        final TimeSeries<Double> ts = new TimeSeries<Double>(Double.class);
        final double r = 0.1;
        for (int i = 0; i < 10; ++i) {
            ts.put(d, r);
            d = d.add(1);
        }

        final Garch11 garch = new Garch11(0.2, 0.3, 0.4);
        final TimeSeries<Double> tsout = garch.calculate(ts);

        // Reference array (C++ garch.cpp:55-58): expected_calc[i] is the
        // calculated volatility at date with serialNumber 22835+i for i=0..9.
        final double[] expected = {
                0.452769, 0.513323, 0.530141, 0.5350841, 0.536558,
                0.536999, 0.537132, 0.537171, 0.537183, 0.537187
        };

        int seen = 0;
        for (final Iterator<Date> it = tsout.navigableKeySet().iterator(); it.hasNext();) {
            final Date date = it.next();
            final long sn = date.serialNumber();
            assertTrue("date out of range: " + sn,
                    sn >= 22835 && sn <= 22844);
            final double calculated = tsout.get(date);
            final double exp = expected[(int)(sn - 22835)];
            if (Math.abs(calculated - exp) > 1.0e-6) {
                fail("Failed to reproduce calculated GARCH value at " + sn
                        + ": calculated=" + calculated + " expected=" + exp);
            }
            ++seen;
        }
        if (seen != 10) {
            fail("Expected 10 entries in tsout, saw " + seen);
        }
    }
}
