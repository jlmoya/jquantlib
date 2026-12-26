package org.jquantlib.samples.util;

import static org.junit.Assert.assertEquals;

import org.jquantlib.instruments.Option;
import org.jquantlib.math.statistics.Statistics;
import org.junit.Test;

/**
 * The profit and loss of discrete hedging with a fixed seed. The numbers come from
 * {@code migration-harness/cpp/probes/samples/discrete_hedging_probe.cpp}.
 */
public class ReplicationErrorTest {

    private static void check(final int trades, final double mean, final double standardDeviation,
            final double skewness, final double kurtosis) {
        final Statistics s = new ReplicationError(Option.Type.Call, 1.0 / 12.0, 100.0, 100.0, 0.20, 0.05)
                .simulate(trades, 5000, 42);
        // each profit and loss is what is left of positions of 100
        assertEquals("mean", mean, s.mean(), 1.0e-12);
        assertEquals("standard deviation", standardDeviation, s.standardDeviation(), 1.0e-12 * standardDeviation);
        assertEquals("skewness", skewness, s.skewness(), 1.0e-12 * Math.abs(skewness));
        assertEquals("kurtosis", kurtosis, s.kurtosis(), 1.0e-12 * kurtosis);
    }

    @Test
    public void matchesCpp() {
        check(21, -0.0013413321109493385, 0.4220863180885615, -0.29379104750898005, 1.3931227031032178);
        check(84, 0.002137879644427717, 0.21618534743509552, -0.20884195883011508, 1.2859627823159934);
    }
}
