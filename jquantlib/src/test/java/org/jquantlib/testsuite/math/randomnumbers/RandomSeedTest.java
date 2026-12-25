/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.randomnumbers;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

import org.jquantlib.math.randomnumbers.KnuthUniformRng;
import org.jquantlib.math.randomnumbers.LecuyerUniformRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomNumberGenerator;
import org.jquantlib.math.randomnumbers.Xoshiro256StarStarUniformRng;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Generators with seed 0 take a seed of their own from {@code SeedGenerator}, as in C++. Reference:
 * {@code migration-harness/cpp/probes/math/randomnumbers/random_seed_probe.cpp}.
 */
public class RandomSeedTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/randomnumbers/random_seed");

    private final ReferenceCheck check = new ReferenceCheck();

    private void differentNumbers(final String name, final Supplier<RandomNumberGenerator> zero,
            final Supplier<RandomNumberGenerator> byDefault) {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final int generators = reference.inputs().getInt("generators");
        final JSONObject cpp = (JSONObject) reference.expectedRaw();
        check.same(name + ", seed zero", cpp.get("seed zero"), () -> firstNumbers(generators, zero));
        check.same(name + ", no seed", cpp.get("no seed"), () -> firstNumbers(generators, byDefault));
    }

    private static int firstNumbers(final int generators, final Supplier<RandomNumberGenerator> generator) {
        final Set<Double> numbers = new HashSet<>();
        for (int i = 0; i < generators; ++i) {
            numbers.add(generator.get().next().value());
        }
        return numbers.size();
    }

    @Test
    public void seedZeroIsRandom() {
        differentNumbers("mersenne twister", () -> new MersenneTwisterUniformRng(0L), MersenneTwisterUniformRng::new);
        differentNumbers("mersenne twister", () -> new MersenneTwisterUniformRng(0), MersenneTwisterUniformRng::new);
        differentNumbers("knuth", () -> new KnuthUniformRng(0L), KnuthUniformRng::new);
        differentNumbers("lecuyer", () -> new LecuyerUniformRng(0L), LecuyerUniformRng::new);
        differentNumbers("xoshiro", () -> new Xoshiro256StarStarUniformRng(0L), Xoshiro256StarStarUniformRng::new);
        check.assertNoDifference();
    }
}
