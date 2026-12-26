package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.RandomizedLDS;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.junit.Test;

public class SequenceWeightTest {

    private static final class Weighted extends MersenneTwisterUniformRng {
        Weighted() {
            super(42);
        }

        @Override
        public Sample<Double> next() {
            return new Sample<>(nextReal(), 0.5);
        }
    }

    @Test
    public void lastDrawAndAntitheticKeepProductWeight() {
        final var process = new OrnsteinUhlenbeckProcess(0.1, 0.2, 0.03, 0.05);
        for (final int dimension : new int[] { 3, 20, 21 }) {
            final var source = new RandomSequenceGenerator<>(Weighted.class, dimension, new Weighted());
            final double weight = Math.scalb(1.0, -dimension);
            assertEquals(1.0, source.lastSequence().weight(), 0.0);
            assertEquals(weight, source.nextSequence().weight(), 0.0);
            assertEquals(weight, source.lastSequence().weight(), 0.0);
            final var path = new PathGenerator<>(process, 1.0, dimension, source, false);
            assertEquals(weight, path.next().weight(), 0.0);
            assertEquals(weight, path.antithetic().weight(), 0.0);
        }
    }

    private static final class WeightedPoints implements RandomizedLDS.Lds {
        private int draws;

        @Override
        public int dimension() {
            return 1;
        }

        @Override
        public double[] nextSequence() {
            return new double[] { ++draws == 1 ? 0.25 : 0.75 };
        }

        @Override
        public double lastWeight() {
            return draws == 1 ? 0.25 : 0.75;
        }
    }

    @Test
    public void randomizedWeightsUseTheCurrentPointAndShift() {
        final var shift = new RandomSequenceGenerator<>(Weighted.class, 1, new Weighted());
        final var sequence = new RandomizedLDS(WeightedPoints::new, shift);
        assertEquals(1.0, sequence.lastWeight(), 0.0);
        assertEquals(0.62454011442605406, sequence.nextSequence()[0], 0.0);
        assertEquals(0.125, sequence.lastWeight(), 0.0);
        assertEquals(0.12454011442605406, sequence.nextSequence()[0], 0.0);
        assertEquals(0.375, sequence.lastWeight(), 0.0);
        sequence.nextRandomizer();
        assertEquals(0.375, sequence.lastWeight(), 0.0);
        assertEquals(0.046542984317056835, sequence.nextSequence()[0], 0.0);
        assertEquals(0.125, sequence.lastWeight(), 0.0);

        final var unit = new RandomizedLDS(() -> RandomizedLDS.sobolAdapter(1, 42), shift);
        unit.nextSequence();
        assertEquals(0.5, unit.lastWeight(), 0.0);
    }
}
