package org.jquantlib.testsuite.methods.montecarlo;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.randomnumbers.Burley2020SobolBrownianBridgeRsg;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.math.randomnumbers.SobolBrownianBridgeRsg;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator.Ordering;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.time.TimeGrid;
import org.junit.Test;

@SuppressWarnings("deprecation")
public class StreamOwnershipTest {

    private final OrnsteinUhlenbeckProcess process = new OrnsteinUhlenbeckProcess(0.1, 0.2);
    private final TimeGrid grid = new TimeGrid(10.0, 12);

    @Test
    public void scalarPaths() {
        checkPaths(false, -0.24733391120682563);
    }

    @Test
    public void bridgedPaths() {
        checkPaths(true, -0.20693910601551307);
    }

    private void checkPaths(final boolean bridge, final double end) {
        final var source = PseudoRandom.makeSequenceGenerator(12, 42);
        final var a = new PathGenerator<>(process, 10.0, 12, source, bridge);
        final var b = new PathGenerator<>(process, grid, source, bridge);
        assertEquals(end, a.next().value().back(), 1e-14);
        assertEquals(end, b.next().value().back(), 1e-14);
        assertEquals(-end, a.antithetic().value().back(), 1e-14);
        assertEquals(-0.31985239197154675, source.nextSequence().value()[0], 1e-14);
    }

    @Test
    public void multiPaths() {
        final var source = PseudoRandom.makeSequenceGenerator(12, 42);
        final var a = new MultiPathGenerator<>(process, grid, source);
        final var b = new MultiPathGenerator<>(process, grid, source, false);
        assertEquals(-0.24733391120682563, a.next().value().get(0).back(), 1e-14);
        assertEquals(-0.24733391120682563, b.next().value().get(0).back(), 1e-14);
        assertEquals(0.24733391120682563, a.antithetic().value().get(0).back(), 1e-14);
        assertEquals(-0.31985239197154675, source.nextSequence().value()[0], 1e-14);
    }

    @Test
    public void advancedSobolBridge() {
        checkBridge(new SobolBrownianBridgeRsg(3, 5, Ordering.Factors, 42), -0.54472854090191103);
    }

    @Test
    public void advancedBurleyBridge() {
        checkBridge(new Burley2020SobolBrownianBridgeRsg(3, 5, Ordering.Factors, 42), 1.011344748800318);
    }

    private void checkBridge(final RandomSequenceGeneratorIntf source, final double second) {
        source.nextSequence();
        final var path = new PathGenerator<>(process, 1.0, 15, source, false);
        path.next();
        assertEquals(second, source.nextSequence().value()[0], 1e-14);
    }

    @Test
    public void sourceAdvanceDoesNotChangeAnAntitheticPath() {
        final var source = PseudoRandom.makeSequenceGenerator(12, 42);
        source.nextSequence();
        final var path = new PathGenerator<>(process, grid, source, false);
        source.nextSequence();
        assertEquals(0.24733391120682563, path.antithetic().value().back(), 1e-14);
    }
}
