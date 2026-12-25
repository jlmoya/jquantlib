/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.
 */

package org.jquantlib.testsuite.model.marketmodels.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.model.marketmodels.models.AlphaFinder;
import org.jquantlib.model.marketmodels.models.AlphaForm;
import org.jquantlib.model.marketmodels.models.AlphaFormInverseLinear;
import org.jquantlib.model.marketmodels.models.AlphaFormLinearHyperbolic;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Compares {@link AlphaFinder} with C++, for targets on every path of the algorithm. Reference:
 * {@code migration-harness/cpp/probes/models/marketmodels/alpha_finder_probe.cpp}.
 */
public class AlphaFinderTest {

    private static final double[] TIMES = {0.5, 1.0, 1.5, 2.0};
    private static final double[] RATE_ONE = {0.20, 0.21, 0.19};
    private static final double[] CORRELATIONS = {0.9, 0.85, 0.95};

    public AlphaFinderTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testSolve() {
        compare(false);
    }

    @Test
    public void testSolveWithMaxHomogeneity() {
        compare(true);
    }

    private static void compare(final boolean homogeneous) {
        final ReferenceReader ref = ReferenceReader.load("models/marketmodels/alpha_finder");
        final List<String> failures = new ArrayList<>();
        int solved = 0;
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            if (in.getBoolean("homogeneous") != homogeneous) {
                continue;
            }
            final AlphaForm form = in.getBoolean("hyperbolic")
                    ? new AlphaFormLinearHyperbolic(TIMES, 0.0) : new AlphaFormInverseLinear(TIMES, 0.0);
            final AlphaFinder finder = new AlphaFinder(form);
            final double[] rateTwo = in.getJSONArray("rateTwo").toList().stream()
                    .mapToDouble(x -> ((Number) x).doubleValue()).toArray();
            final int step = in.getInt("step");
            final double target = in.getDouble("target");
            final double[] alpha = {-1.0};
            final double[] a = {-1.0};
            final double[] b = {-1.0};
            final double[] vols = new double[4];
            Arrays.fill(vols, -1.0);
            final boolean found = homogeneous
                    ? finder.solveWithMaxHomogeneity(0.5, step, RATE_ONE, rateTwo, CORRELATIONS, 1.0, 1.0, target,
                            1e-10, 10.0, -0.4, 100, alpha, a, b, vols)
                    : finder.solve(0.5, step, RATE_ONE, rateTwo, CORRELATIONS, 1.0, 1.0, target,
                            1e-10, 10.0, -0.4, 100, alpha, a, b, vols);

            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            if (found != cpp.getBoolean("found")) {
                failures.add(name + " found: " + found);
                continue;
            }
            if (found) {
                solved++;
            }
            check(failures, name + " alpha", alpha[0], cpp.getDouble("alpha"));
            check(failures, name + " a", a[0], cpp.getDouble("a"));
            check(failures, name + " b", b[0], cpp.getDouble("b"));
            final JSONArray cppVols = cpp.getJSONArray("vols");
            assertEquals(cppVols.length(), vols.length);
            for (int i = 0; i < vols.length; i++) {
                check(failures, name + " vol " + i, vols[i], cppVols.getDouble(i));
            }
        }
        assertEquals("solved cases", homogeneous ? 18 : 26, solved);
        if (!failures.isEmpty()) {
            fail(failures.size() + " differences\n" + String.join("\n", failures));
        }
    }

    private static void check(final List<String> failures, final String what, final double java, final double cpp) {
        if (!Tolerance.tight(java, cpp)) {
            failures.add(what + ": " + java + ", C++ " + cpp);
        }
    }
}
