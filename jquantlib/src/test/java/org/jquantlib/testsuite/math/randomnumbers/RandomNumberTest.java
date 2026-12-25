/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.InverseCumulativePoisson;
import org.jquantlib.math.randomnumbers.GenericLowDiscrepancy;
import org.jquantlib.math.randomnumbers.GenericPseudoRandom;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.LecuyerUniformRng;
import org.jquantlib.math.randomnumbers.LowDiscrepancy;
import org.jquantlib.math.randomnumbers.PoissonPseudoRandom;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * The first three cases of {@code test-suite/rngtraits.cpp}, and every sample that the random-number traits produce
 * against C++. Reference: {@code migration-harness/cpp/probes/math/randomnumbers/rng_traits_probe.cpp}.
 */
public class RandomNumberTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/randomnumbers/rng_traits");

    @After
    public void restoreTraits() {
        PseudoRandom.icInstance = null;
        PoissonPseudoRandom.icInstance = null;
        LowDiscrepancy.icInstance = null;
    }

    private static double sum(final double[] values) {
        double sum = 0.0;
        for (final double value : values) {
            sum += value;
        }
        return sum;
    }

    private static void check(final String name, final InverseCumulativeRsg<?, ?> rsg, final boolean errorEstimate) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        assertEquals(name + " dimension", cpp.getInt("dimension"), rsg.dimension());
        assertEquals(name + " error estimate", cpp.getBoolean("allows_error_estimate"), errorEstimate);
        checkValues(name + " first", cpp.getJSONArray("first"), rsg.nextSequence().value());
        final Sample<double[]> second = rsg.nextSequence();
        checkValues(name + " second", cpp.getJSONArray("second"), second.value());
        assertEquals(name + " weight", cpp.getDouble("weight"), second.weight(), 0.0);
    }

    private static void checkValues(final String name, final JSONArray cpp, final double[] java) {
        assertEquals(name + " size", cpp.length(), java.length);
        for (int i = 0; i < java.length; i++) {
            assertTrue(name + " [" + i + "] " + java[i] + ", C++ " + cpp.getDouble(i),
                    Tolerance.tight(java[i], cpp.getDouble(i)));
        }
    }

    @Test
    public void testGaussian() {
        assertEquals(4.09916, sum(PseudoRandom.makeSequenceGenerator(100, 1234).nextSequence().value()), 1.0e-5);

        check("PseudoRandom", PseudoRandom.makeSequenceGenerator(100, 1234), PseudoRandom.ALLOWS_ERROR_ESTIMATE);
        PseudoRandom.icInstance = new InverseCumulativeNormal(1.0, 2.0);
        check("PseudoRandom/custom", PseudoRandom.makeSequenceGenerator(100, 1234),
                PseudoRandom.ALLOWS_ERROR_ESTIMATE);
    }

    @Test
    public void testDefaultPoisson() {
        assertEquals(108.0, sum(PoissonPseudoRandom.makeSequenceGenerator(100, 1234).nextSequence().value()), 0.0);

        check("PoissonPseudoRandom", PoissonPseudoRandom.makeSequenceGenerator(100, 1234),
                PoissonPseudoRandom.ALLOWS_ERROR_ESTIMATE);
    }

    @Test
    public void testCustomPoisson() {
        PoissonPseudoRandom.icInstance = new InverseCumulativePoisson(4.0);
        assertEquals(409.0, sum(PoissonPseudoRandom.makeSequenceGenerator(100, 1234).nextSequence().value()), 0.0);

        check("PoissonPseudoRandom/custom", PoissonPseudoRandom.makeSequenceGenerator(100, 1234),
                PoissonPseudoRandom.ALLOWS_ERROR_ESTIMATE);
    }

    @Test
    public void testLowDiscrepancy() {
        check("LowDiscrepancy", LowDiscrepancy.makeSequenceGenerator(7, 1234), LowDiscrepancy.ALLOWS_ERROR_ESTIMATE);
        LowDiscrepancy.icInstance = new InverseCumulativeNormal(1.0, 2.0);
        check("LowDiscrepancy/custom", LowDiscrepancy.makeSequenceGenerator(7, 1234),
                LowDiscrepancy.ALLOWS_ERROR_ESTIMATE);
    }

    @Test
    public void testGenericTraits() {
        final GenericPseudoRandom<LecuyerUniformRng, InverseCumulativeNormal> lecuyer = new GenericPseudoRandom<>(
                LecuyerUniformRng.class, InverseCumulativeNormal.class);
        check("Lecuyer", lecuyer.makeSequenceGenerator(7, 1234), GenericPseudoRandom.ALLOWS_ERROR_ESTIMATE);
        lecuyer.icInstance = new InverseCumulativeNormal(1.0, 2.0);
        check("Lecuyer/custom", lecuyer.makeSequenceGenerator(7, 1234), GenericPseudoRandom.ALLOWS_ERROR_ESTIMATE);

        final GenericLowDiscrepancy<SobolRsg, InverseCumulativePoisson> sobol = new GenericLowDiscrepancy<>(
                SobolRsg.class, InverseCumulativePoisson.class);
        check("PoissonSobol", sobol.makeSequenceGenerator(7, 1234), GenericLowDiscrepancy.ALLOWS_ERROR_ESTIMATE);
        sobol.icInstance = new InverseCumulativePoisson(4.0);
        check("PoissonSobol/custom", sobol.makeSequenceGenerator(7, 1234),
                GenericLowDiscrepancy.ALLOWS_ERROR_ESTIMATE);
    }
}
