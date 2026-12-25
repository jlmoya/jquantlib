/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.processes;

import static org.junit.Assert.assertEquals;

import org.jquantlib.experimental.processes.GemanRoncoroniProcess;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link GemanRoncoroniProcess} against
 * {@code migration-harness/cpp/probes/experimental/processes/geman_roncoroni_probe.cpp}. The case of
 * {@code test-suite/vpp.cpp} is in {@code VppTest}.
 */
public class GemanRoncoroniProcessTest {

    private static final double DT = 0.05;

    @Test
    public void testProcessMatchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("experimental/processes/geman_roncoroni");
        for (final String name : reference.caseNames()) {
            final JSONArray p = reference.getCase(name).inputs().getJSONArray("parameters");
            final GemanRoncoroniProcess process = new GemanRoncoroniProcess(p.getDouble(0), p.getDouble(1),
                    p.getDouble(2), p.getDouble(3), p.getDouble(4), p.getDouble(5), p.getDouble(6), p.getDouble(7),
                    p.getDouble(8), p.getDouble(9), p.getDouble(10), p.getDouble(11), p.getDouble(12),
                    p.getDouble(13), p.getDouble(14), p.getDouble(15), p.getDouble(16));
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            check(name + ": x0", expected.getDouble("x0"), process.x0());

            for (final Object point : expected.getJSONArray("points")) {
                final JSONArray e = (JSONArray) point;
                final double t = e.getDouble(0);
                final double x = e.getDouble(1);
                final String where = name + ", t " + t + ", x " + x + ": ";
                check(where + "drift", e.getDouble(2), process.drift(t, x));
                check(where + "diffusion", e.getDouble(3), process.diffusion(t, x));
                check(where + "expectation", e.getDouble(4), process.expectation(t, x, DT));
                check(where + "standard deviation", e.getDouble(5), process.stdDeviation(t, x, DT));
                check(where + "variance", e.getDouble(6), process.variance(t, x, DT));
            }
            for (final Object point : expected.getJSONArray("evolved")) {
                final JSONArray e = (JSONArray) point;
                final Array du = new Array(new double[] { e.getDouble(2), 0.3, 0.0 });
                check(name + ", evolved " + e, e.getDouble(3),
                        process.evolve(e.getDouble(0), e.getDouble(1), DT, -0.7, du));
            }
            // the process draws the jumps itself, seeded by the first Gaussian number
            double x = process.x0();
            final JSONArray path = expected.getJSONArray("path");
            for (int step = 0; step < path.length(); step++) {
                x = process.evolve(step * 0.02, x, 0.02, Math.sin(1.0 + step));
                check(name + ", step " + step, path.getDouble(step), x);
            }
        }
    }

    private static void check(final String what, final double expected, final double actual) {
        assertEquals(what, expected, actual, Math.max(1e-14, 1e-12 * Math.abs(expected)));
    }
}
