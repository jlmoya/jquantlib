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
package org.jquantlib.testsuite.math.ode;

import static org.jquantlib.math.ode.RiemannLiouvilleWeights.riemannLiouvilleIntegral;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jquantlib.math.Complex;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.ode.FractionalAdams;
import org.jquantlib.math.ode.FractionalKernelApproximation;
import org.jquantlib.math.ode.RiemannLiouvilleWeights;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Digits and messages of {@link FractionalAdams}, {@link RiemannLiouvilleWeights} and {@link FractionalKernelApproximation}.
 * The cases of the C++ test suite are in {@code RoughHestonModelTest}. Reference: {@code cpp/probes/math/ode/fractional_probe.cpp}.
 */
public class FractionalAdamsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/ode/fractional");

    private final ReferenceCheck check = new ReferenceCheck();

    private static Object cpp(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static List<JSONObject> rows(final String name) {
        final List<JSONObject> rows = new ArrayList<>();
        ((JSONArray) cpp(name)).forEach(row -> rows.add((JSONObject) row));
        return rows;
    }

    private void complex(final String what, final Object cpp, final Supplier<Complex> calculated) {
        check.values(what, cpp, () -> {
            final Complex z = calculated.get();
            return new double[] { z.real(), z.imag() };
        });
    }

    @Test
    public void solutionsOfNonlinearEquations() {
        for (final JSONObject row : rows("adams real")) {
            final double alpha = row.getDouble("alpha");
            final int steps = row.getInt("steps");
            check.values("real, alpha " + alpha + ", steps " + steps, row.get("y"), () -> new FractionalAdams(alpha)
                    .solve((t, y) -> 1.3 * t - y * (1.0 - 0.4 * y), 0.7, 1.7, steps));
        }
        final Complex c0 = new Complex(-0.45, 0.3);
        final Complex c1 = new Complex(-0.8, -0.35);
        for (final JSONObject row : rows("adams complex")) {
            final double alpha = row.getDouble("alpha");
            final int steps = row.getInt("steps");
            final String what = "complex, alpha " + alpha + ", steps " + steps;
            final Complex[] y = new FractionalAdams(alpha).solveComplex(
                    (t, x) -> c0.add(c1.add(x.mul(0.08)).mul(x)), new Complex(0.1, -0.2), 1.7, steps);
            final JSONArray expected = row.getJSONArray("y");
            check.same(what + ", size", expected.length(), () -> y.length);
            for (int i = 0; i < y.length; ++i) {
                final Complex value = y[i];
                complex(what + ", " + i, expected.get(i), () -> value);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void manySteps() {
        final double alpha = 0.6;
        final GammaFunction gamma = new GammaFunction();
        final double g = gamma.value(5.0) / gamma.value(5.0 - alpha);
        final FractionalAdams adams = new FractionalAdams(alpha);
        final JSONArray expected = (JSONArray) cpp("adams scheme");
        check.value("t^4, 100 steps", expected.get(0), () -> powerEquation(adams, g, alpha, 100));
        check.value("t^4, 200 steps", expected.get(1), () -> powerEquation(adams, g, alpha, 200));
        check.value("Mittag-Leffler", expected.get(2), () -> adams.solve((t, x) -> -x, 1.0, 1.0, 400)[400]);
        complex("complex Mittag-Leffler", expected.get(3),
                () -> adams.solveComplex((t, x) -> new Complex(0.0, 1.5).mul(x), Complex.ONE, 1.0, 400)[400]);
        check.assertNoDifference();
    }

    private static double powerEquation(final FractionalAdams adams, final double g, final double alpha, final int steps) {
        return adams.solve((t, x) -> g * Math.pow(t, 4 - alpha) + t * t * t * t - x, 0.0, 1.0, steps)[steps];
    }

    @Test
    public void integrals() {
        for (final JSONObject row : rows("riemann liouville")) {
            final int steps = row.getInt("steps");
            final double alpha = row.getDouble("alpha");
            final double dt = row.getDouble("dt");
            final double[] y = new double[steps + 1];
            final Complex[] z = new Complex[steps + 1];
            for (int i = 0; i <= steps; ++i) {
                final double x = (double) i / steps;
                y[i] = Math.exp(-0.7 * x) * (1.0 + x * x);
                z[i] = new Complex(y[i], Math.sin(37.0 * x));
            }
            final String what = "alpha " + alpha + ", steps " + steps + ", dt " + dt;
            check.value(what, row.get("real"), () -> riemannLiouvilleIntegral(y, alpha, dt));
            complex(what + ", complex", row.get("complex"), () -> riemannLiouvilleIntegral(z, alpha, dt));
            check.value(what + ", order", row.get("order"), () -> new RiemannLiouvilleWeights(alpha, steps).alpha());
        }

        final JSONArray powers = (JSONArray) cpp("integrals of powers");
        int k = 0;
        for (final double p : new double[] { 1.0, 2.0, 3.0 }) {
            final double[] y = new double[501];
            for (int i = 0; i <= 500; ++i) {
                y[i] = Math.pow(i * (2.0 / 500), p);
            }
            for (final double alpha : new double[] { 0.0, 0.25, 0.6, 1.0 }) {
                check.value("t^" + p + ", alpha " + alpha, powers.get(k++),
                        () -> riemannLiouvilleIntegral(y, alpha, 2.0 / 500));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void kernels() {
        for (final JSONObject row : rows("kernel")) {
            final double alpha = row.getDouble("alpha");
            final int n = row.getInt("n");
            final double tMax = row.getDouble("tMax");
            final String what = "alpha " + alpha + ", n " + n + ", tMax " + tMax;
            final FractionalKernelApproximation kernel = new FractionalKernelApproximation(alpha, n, tMax);
            check.same(what + ", size", row.get("size"), kernel::size);
            check.values(what + ", weights", row.get("weights"), () -> values(kernel.weights()));
            check.values(what + ", rates", row.get("rates"), () -> values(kernel.rates()));
            check.values(what + ", values", row.get("values"),
                    () -> Arrays.stream(new double[] { 0.0, 1e-4, 0.1, 1.0, 3.0 }).map(kernel::op).toArray());
        }
        check.assertNoDifference();
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = a.get(i);
        }
        return values;
    }

    @Test
    public void messages() {
        final double[] five = { 1.0, 1.0, 1.0, 1.0, 1.0 };
        final FractionalAdams.OdeFct decay = (t, x) -> -x;
        final Map<String, Runnable> refused = Map.ofEntries(
                Map.entry("adams order zero", () -> new FractionalAdams(0.0)),
                Map.entry("adams order above one", () -> new FractionalAdams(1.0123456789)),
                Map.entry("adams order nan", () -> new FractionalAdams(Double.NaN)),
                Map.entry("adams time", () -> new FractionalAdams(0.5).solve(decay, 1.0, 0.0, 10)),
                Map.entry("adams steps", () -> new FractionalAdams(0.5).solve(decay, 1.0, 1.0, 0)),
                Map.entry("weights order", () -> new RiemannLiouvilleWeights(-1e-8, 64)),
                Map.entry("weights steps", () -> new RiemannLiouvilleWeights(0.6, 0)),
                Map.entry("weights grid", () -> new RiemannLiouvilleWeights(0.6, 63).integrate(five, 0.01)),
                Map.entry("weights spacing", () -> new RiemannLiouvilleWeights(0.6, 4).integrate(five, 0.0)),
                Map.entry("integral order", () -> riemannLiouvilleIntegral(five, -0.5, 0.0)),
                Map.entry("integral values", () -> riemannLiouvilleIntegral(new double[] { 1.0 }, 0.5, 0.0)),
                Map.entry("integral spacing", () -> riemannLiouvilleIntegral(five, 0.5, -0.1)),
                Map.entry("kernel time", () -> new FractionalKernelApproximation(2.0, 0, 0.0)),
                Map.entry("kernel factors", () -> new FractionalKernelApproximation(2.0, 0, 1.0)),
                Map.entry("kernel order", () -> new FractionalKernelApproximation(1.0123456789, 2, 1.0)),
                Map.entry("kernel infinite time",
                        () -> new FractionalKernelApproximation(0.6, 2, Double.POSITIVE_INFINITY)));
        refused.forEach((name, f) -> check.error(name, cpp(name), f));
        check.same("messages of C++", REFERENCE.caseNames().stream().filter(n -> cpp(n) instanceof String).count(),
                refused::size);
        check.assertNoDifference();
    }
}
