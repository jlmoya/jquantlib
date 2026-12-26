/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.jquantlib.experimental.credit.FactorSampler;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Tests for {@link FactorSampler}: properties of the samples, and the samples of
 * {@code cpp/probes/experimental/credit/factor_sampler_probe.cpp}.
 */
public class FactorSamplerTest {

    @Test
    public void factorSamplerRespectsDimension() {
        final List<List<Double>> w = Arrays.asList(
                Arrays.asList(0.5, 0.3),
                Arrays.asList(0.4, 0.6));
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(w);
        // numFactors = systemic + idiosyncratic. Inspect the policy.
        final int dim = copula.numFactors();
        assertTrue("copula must have at least 1 factor", dim >= 1);

        final SobolRsg rsg = new SobolRsg(dim, 42);
        final var sampler = new FactorSampler<GaussianCopulaPolicy>(rsg, copula);
        assertEquals(dim, sampler.dimension());

        final Sample<double[]> s = sampler.nextSequence();
        assertNotNull(s);
        assertEquals(dim, s.value().length);
    }

    @Test
    public void factorSamplerProducesGaussianSamples() {
        final List<List<Double>> w = Arrays.asList(Arrays.asList(0.5));
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(w);
        final int dim = copula.numFactors();

        final SobolRsg rsg = new SobolRsg(dim, 42);
        final var sampler = new FactorSampler<GaussianCopulaPolicy>(rsg, copula);

        // Draw N samples; first component should be ~ N(0,1) when the copula
        // is gaussian (since allFactorCumulInverter is the inverse of the
        // standard normal CDF for each factor).
        final int n = 4096;
        final CumulativeNormalDistribution F = new CumulativeNormalDistribution();
        double sum = 0.0;
        double sumSq = 0.0;
        // Quick KS-lite: bin 10 buckets uniformly in [0,1] via F(x) and check
        // each bucket is roughly N/10.
        final int nBuckets = 10;
        final int[] hist = new int[nBuckets];
        for (int i = 0; i < n; ++i) {
            final double[] v = sampler.nextSequence().value();
            final double x = v[0];
            sum += x;
            sumSq += x * x;
            final double u = F.op(x);
            final int b = Math.min((int) (u * nBuckets), nBuckets - 1);
            hist[b]++;
        }
        final double mean = sum / n;
        final double var = sumSq / n - mean * mean;
        assertEquals("C++ Sobol mean", -0.00082449851137839363, mean, 1e-14);
        assertEquals("C++ Sobol variance", 0.99897127097306182, var, 1e-13);
        assertTrue("mean ~ 0 (got " + mean + ")", Math.abs(mean) < 5e-2);
        assertTrue("variance ~ 1 (got " + var + ")", Math.abs(var - 1.0) < 5e-2);

        // Each bucket should be N/10 ± a few percent.
        for (int b = 0; b < nBuckets; ++b) {
            final double frac = hist[b] / (double) n;
            assertTrue("bucket " + b + " frac=" + frac + " not close to 0.1",
                    Math.abs(frac - 0.1) < 0.02);
        }
    }

    @Test
    public void factorSamplerIsDeterministicWithSeed() {
        final List<List<Double>> w = Arrays.asList(
                Arrays.asList(0.5, 0.3),
                Arrays.asList(0.4, 0.6));
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(w);
        final int dim = copula.numFactors();

        final var a = new FactorSampler<GaussianCopulaPolicy>(new SobolRsg(dim, 17), copula);
        final var b = new FactorSampler<GaussianCopulaPolicy>(new SobolRsg(dim, 17), copula);

        for (int i = 0; i < 20; ++i) {
            final double[] va = a.nextSequence().value();
            final double[] vb = b.nextSequence().value();
            assertEquals(va.length, vb.length);
            for (int j = 0; j < va.length; ++j) {
                // Bit-exact: same seed → same uniform sequence → same inversion.
                assertEquals("seq " + i + " comp " + j, va[j], vb[j], 0.0);
            }
        }
    }

    @Test
    public void factorSamplerRejectsDimensionMismatch() {
        final List<List<Double>> w = Arrays.asList(Arrays.asList(0.5));
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(w);
        final SobolRsg rsg = new SobolRsg(copula.numFactors() + 1, 0);
        try {
            new FactorSampler<>(rsg, copula);
            fail("Expected exception for dimension mismatch");
        } catch (final LibraryException ex) {
            assertTrue(ex.getMessage().toLowerCase().contains("dimension"));
        }
    }

    private static UniformRandomSequenceGenerator uniform(final int dimension) {
        return new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, dimension,
                new MersenneTwisterUniformRng(42L));
    }

    @Test
    public void samplesOfCpp() {
        final JSONObject cpp = (JSONObject) ReferenceReader.load("experimental/credit/factor_sampler")
                .getCase("samples").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : cpp.keySet()) {
            final boolean one = name.equals("one");
            final List<List<Double>> weights = one ? Collections.nCopies(3, List.of(0.4))
                    : List.of(List.of(0.5, 0.3), List.of(0.4, 0.6), List.of(0.2, 0.1));
            final GaussianCopulaPolicy gaussian = new GaussianCopulaPolicy(weights);
            final TCopulaPolicy student = new TCopulaPolicy(weights,
                    one ? new TCopulaPolicy.InitTraits(3, 5) : new TCopulaPolicy.InitTraits(3, 5, 7));
            final int n = gaussian.numFactors();
            final Map<String, FactorSampler<?>> samplers = Map.of(
                    "gaussian, sobol", new FactorSampler<>(new SobolRsg(n, 42), gaussian),
                    "gaussian, uniform", new FactorSampler<>(uniform(n), gaussian),
                    "gaussian, box muller", new FactorSampler<>(
                            FactorSampler.boxMuller(MersenneTwisterUniformRng::new).apply(n, 42L), gaussian),
                    "student, uniform", new FactorSampler<>(uniform(n), student),
                    "student, polar", new FactorSampler<>(
                            FactorSampler.polarStudent(student, MersenneTwisterUniformRng::new).apply(n, 42L), student));
            for (final String kind : cpp.getJSONObject(name).keySet()) {
                final JSONArray expected = cpp.getJSONObject(name).getJSONArray(kind);
                for (int i = 0; i < expected.length(); ++i) {
                    final Sample<double[]> sample = samplers.get(kind).nextSequence();
                    final String what = name + ", " + kind + " " + i;
                    check.values(what, expected.getJSONObject(i).getJSONArray("value"), sample::value);
                    check.value(what + ", weight", expected.getJSONObject(i).get("weight"), sample::weight);
                }
            }
        }
        check.assertNoDifference();
    }

    /** In C++ neither specialization compiles for the other copula. */
    @Test
    public void factorsAreThoseOfTheCopula() {
        final List<List<Double>> weights = Collections.nCopies(3, List.of(0.4));
        final GaussianCopulaPolicy gaussian = new GaussianCopulaPolicy(weights);
        final TCopulaPolicy student = new TCopulaPolicy(weights, new TCopulaPolicy.InitTraits(3, 5));
        final UniformRandomSequenceGenerator normals = FactorSampler.boxMuller(MersenneTwisterUniformRng::new)
                .apply(4, 42L);
        final UniformRandomSequenceGenerator ts = FactorSampler.polarStudent(student, MersenneTwisterUniformRng::new)
                .apply(4, 42L);
        assertThrows(LibraryException.class, () -> new FactorSampler<>(normals, student));
        assertThrows(LibraryException.class, () -> new FactorSampler<>(ts, gaussian));
    }

    /** A seed of zero is a random one, and all the generators get the same. */
    @Test
    public void randomSeedIsShared() {
        final TCopulaPolicy student = new TCopulaPolicy(List.of(List.of(0.4)), new TCopulaPolicy.InitTraits(5, 5));
        final UniformRandomSequenceGenerator rsg = FactorSampler.polarStudent(student, MersenneTwisterUniformRng::new)
                .apply(2, 0L);
        for (int i = 0; i < 10; ++i) {
            final double[] factors = rsg.nextSequence().value();
            assertEquals(factors[0], factors[1], 0.0);
        }
    }
}
