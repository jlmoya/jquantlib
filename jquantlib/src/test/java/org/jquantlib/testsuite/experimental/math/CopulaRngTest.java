/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.math;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.jquantlib.experimental.math.ClaytonCopulaRng;
import org.jquantlib.experimental.math.FarlieGumbelMorgensternCopulaRng;
import org.jquantlib.experimental.math.FrankCopulaRng;
import org.jquantlib.math.copulas.ClaytonCopula;
import org.jquantlib.math.copulas.Copula;
import org.jquantlib.math.copulas.FarlieGumbelMorgensternCopula;
import org.jquantlib.math.copulas.FrankCopula;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * The copula random-number generators of {@code org.jquantlib.experimental.math}: basic invariants, the draws of C++, and the
 * cases of {@code test-suite/copulas.cpp}.
 */
public class CopulaRngTest {

    @Test
    public void testClaytonProducesValidSamples() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(42L);
        final ClaytonCopulaRng clayton = new ClaytonCopulaRng(rng, 2.0);
        for (int i = 0; i < 100; ++i) {
            final Sample<double[]> s = clayton.next();
            assertNotNull(s);
            assertEquals("dim", 2, s.value().length);
            assertTrue("u1 in (0,1)", s.value()[0] > 0.0 && s.value()[0] < 1.0);
            assertTrue("u2 in (0,1)", s.value()[1] > 0.0 && s.value()[1] < 1.0);
            assertTrue("weight positive", s.weight() > 0.0);
        }
    }

    @Test
    public void testClaytonRejectsBadTheta() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(1L);
        try {
            new ClaytonCopulaRng(rng, 0.0);
            fail("Expected exception for theta == 0");
        } catch (final Exception e) {
            // expected
        }
        try {
            new ClaytonCopulaRng(rng, -2.0);
            fail("Expected exception for theta < -1");
        } catch (final Exception e) {
            // expected
        }
    }

    @Test
    public void testFrankProducesValidSamples() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(42L);
        final FrankCopulaRng frank = new FrankCopulaRng(rng, 1.5);
        for (int i = 0; i < 100; ++i) {
            final Sample<double[]> s = frank.next();
            assertEquals(2, s.value().length);
            assertTrue("u1 in (0,1)", s.value()[0] > 0.0 && s.value()[0] < 1.0);
            // Frank copula u2 is in (0,1) for theta != 0 inputs
            assertTrue("u2 finite", !Double.isNaN(s.value()[1]) && !Double.isInfinite(s.value()[1]));
        }
    }

    @Test
    public void testFrankRejectsZeroTheta() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(1L);
        try {
            new FrankCopulaRng(rng, 0.0);
            fail("Expected exception for theta == 0");
        } catch (final Exception e) {
            // expected
        }
    }

    @Test
    public void testFgmProducesValidSamples() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(42L);
        final FarlieGumbelMorgensternCopulaRng fgm =
                new FarlieGumbelMorgensternCopulaRng(rng, 0.5);
        for (int i = 0; i < 100; ++i) {
            final Sample<double[]> s = fgm.next();
            assertEquals(2, s.value().length);
            assertTrue("u1 in (0,1)", s.value()[0] > 0.0 && s.value()[0] < 1.0);
            // FGM second variate by construction lies in [0,1]
            assertTrue("u2 finite", !Double.isNaN(s.value()[1]) && !Double.isInfinite(s.value()[1]));
        }
    }

    @Test
    public void testFgmRejectsBadTheta() {
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(1L);
        try {
            new FarlieGumbelMorgensternCopulaRng(rng, 1.5);
            fail("Expected exception for theta > 1");
        } catch (final Exception e) {
            // expected
        }
        try {
            new FarlieGumbelMorgensternCopulaRng(rng, -1.5);
            fail("Expected exception for theta < -1");
        } catch (final Exception e) {
            // expected
        }
    }

    /** The first draws of C++, at the ends of the range of theta too; cpp/probes/experimental/math/copula_rng_probe.cpp. */
    @Test
    public void drawsOfCpp() {
        final ReferenceReader reference = ReferenceReader.load("experimental/math/copula_rng");
        final ReferenceCheck check = new ReferenceCheck();
        compare(check, reference, "farlie gumbel morgenstern",
                (rng, theta) -> new FarlieGumbelMorgensternCopulaRng(rng, theta)::next);
        compare(check, reference, "clayton", (rng, theta) -> new ClaytonCopulaRng(rng, theta)::next);
        compare(check, reference, "frank", (rng, theta) -> new FrankCopulaRng(rng, theta)::next);
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final ReferenceReader reference, final String name,
            final BiFunction<MersenneTwisterUniformRng, Double, Supplier<Sample<double[]>>> copula) {
        for (final Object o : (JSONArray) reference.getCase(name).expectedRaw()) {
            final double theta = ((JSONArray) o).getDouble(0);
            final Object cpp = ((JSONArray) o).get(1);
            final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(42L);
            final String what = name + ", theta " + theta;
            if (cpp instanceof String) {
                check.error(what, ((String) cpp).substring("error: ".length()), () -> copula.apply(rng, theta));
            } else {
                final Supplier<Sample<double[]>> generator = copula.apply(rng, theta);
                for (final Object draw : (JSONArray) cpp) {
                    check.values(what, draw, () -> {
                        final Sample<double[]> sample = generator.get();
                        return new double[] { sample.value()[0], sample.value()[1], sample.weight() };
                    });
                }
            }
        }
    }

    // the cases of test-suite/copulas.cpp

    /**
     * The empirical copula of 50000 draws against the analytical one on a grid, copulas.cpp:41-108. Its standard error is below
     * 0.0023, the tolerance is about four times that.
     */
    private static void checkSamples(final String name, final Supplier<Sample<double[]>> generator, final Copula copula) {
        final int samples = 50000;
        final double tolerance = 0.01;
        final double[] u = new double[samples];
        final double[] v = new double[samples];
        double meanU = 0.0;
        double meanV = 0.0;
        for (int i = 0; i < samples; i++) {
            final double[] s = generator.get().value();
            assertEquals(name, 2, s.length);
            assertTrue(name + ": (" + s[0] + ", " + s[1] + ") lies outside the unit square",
                    s[0] >= 0.0 && s[0] <= 1.0 && s[1] >= 0.0 && s[1] <= 1.0);
            u[i] = s[0];
            v[i] = s[1];
            meanU += s[0];
            meanV += s[1];
        }
        assertEquals(name + ": mean of u", 0.5, meanU / samples, tolerance);
        assertEquals(name + ": mean of v", 0.5, meanV / samples, tolerance);

        final double step = 1.0 / 5;
        for (int i = 1; i <= 4; i++) {
            for (int j = 1; j <= 4; j++) {
                final double x = step * i;
                final double y = step * j;
                int count = 0;
                for (int k = 0; k < samples; k++) {
                    if (u[k] <= x && v[k] <= y) {
                        count++;
                    }
                }
                assertEquals(name + " at (" + x + ", " + y + ")", copula.apply(x, y), (double) count / samples, tolerance);
            }
        }
    }

    @Test
    public void testFarlieGumbelMorgensternCopulaRng() {
        for (final double theta : new double[] { -1.0, -0.5, 0.0, 0.5, 1.0 }) {
            checkSamples("Farlie-Gumbel-Morgenstern, theta " + theta,
                    new FarlieGumbelMorgensternCopulaRng(new MersenneTwisterUniformRng(42L), theta)::next,
                    new FarlieGumbelMorgensternCopula(theta));
        }
    }

    @Test
    public void testClaytonCopulaRng() {
        // the conditional inversion is only valid for a positive theta
        for (final double theta : new double[] { 0.5, 2.0, 5.0 }) {
            checkSamples("Clayton, theta " + theta,
                    new ClaytonCopulaRng(new MersenneTwisterUniformRng(42L), theta)::next, new ClaytonCopula(theta));
        }
    }

    @Test
    public void testFrankCopulaRng() {
        for (final double theta : new double[] { -5.0, -1.0, 1.0, 5.0 }) {
            checkSamples("Frank, theta " + theta,
                    new FrankCopulaRng(new MersenneTwisterUniformRng(42L), theta)::next, new FrankCopula(theta));
        }
    }
}
