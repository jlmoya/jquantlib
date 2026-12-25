/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Compares one step of one-dimensional processes with C++.
 */
public class BlackScholesProcessTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("processes/black_scholes_process");
    private static final double X = 105.0;
    private static final double DW = 0.7;

    public BlackScholesProcessTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /** The covariance of any one-dimensional process is its own variance, not that of a discretization. */
    @Test
    public void testProcessWithoutDiscretization() {
        check("ornsteinUhlenbeck", new OrnsteinUhlenbeckProcess(0.5, 0.3, 100.0, 90.0));
    }

    private static void check(final String name, final StochasticProcess1D process) {
        final JSONArray steps = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        for (int i = 0; i < steps.length(); i++) {
            final JSONObject step = steps.getJSONObject(i);
            final double t = step.getDouble("t");
            final double dt = step.getDouble("dt");
            final String where = name + ", t " + t + ", ";
            assertClose(where + "drift", step.getDouble("drift"), process.drift(t, X));
            assertClose(where + "diffusion", step.getDouble("diffusion"), process.diffusion(t, X));
            if (step.isNull("expectation")) {
                assertThrows(where + "expectation", LibraryException.class, () -> process.expectation(t, X, dt));
            } else {
                assertClose(where + "expectation", step.getDouble("expectation"), process.expectation(t, X, dt));
            }
            assertClose(where + "stdDeviation", step.getDouble("stdDeviation"), process.stdDeviation(t, X, dt));
            assertClose(where + "variance", step.getDouble("variance"), process.variance(t, X, dt));
            assertClose(where + "evolve", step.getDouble("evolve"), process.evolve(t, X, dt, DW));
            assertClose(where + "covariance", step.getDouble("covariance"),
                    process.covariance(t, new Array(1).fill(X), dt).get(0, 0));
        }
    }

    private static void assertClose(final String message, final double expected, final double calculated) {
        assertEquals(message, expected, calculated, Math.max(1.0e-12 * Math.abs(expected), 1.0e-14));
    }
}
