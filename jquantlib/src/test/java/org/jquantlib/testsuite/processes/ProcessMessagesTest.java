/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.processes;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.legacy.libormarkets.LfmCovarianceProxy;
import org.jquantlib.legacy.libormarkets.LmExponentialCorrelationModel;
import org.jquantlib.legacy.libormarkets.LmLinearExponentialVolatilityModel;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.processes.GeometricBrownianMotionProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * What processes say when they refuse their arguments, against C++. Reference:
 * {@code migration-harness/cpp/probes/processes/process_messages_probe.cpp}.
 */
public class ProcessMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("processes/process_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static StochasticProcess1D process() {
        return new GeometricBrownianMotionProcess(100.0, 0.05, 0.2);
    }

    private static Matrix unit(final int n) {
        final Matrix m = new Matrix(n, n);
        for (int i = 0; i < n; ++i) {
            m.set(i, i, 1.0);
        }
        return m;
    }

    @Test
    public void processArrays() {
        refused("array, nothing", () -> new StochasticProcessArray(List.of(), new Matrix()));
        refused("array, no processes", () -> new StochasticProcessArray(List.of(), unit(2)));
        refused("array, correlation not square", () -> new StochasticProcessArray(List.of(), new Matrix(2, 3)));
        refused("array, size", () -> new StochasticProcessArray(List.of(process()), unit(2)));
        refused("array, null process", () -> new StochasticProcessArray(Arrays.asList(process(), null), unit(2)));
        check.assertNoDifference();
    }

    @Test
    public void ornsteinUhlenbeck() {
        refused("Ornstein-Uhlenbeck, volatility", () -> new OrnsteinUhlenbeckProcess(0.1, -0.2));
        check.assertNoDifference();
    }

    @Test
    public void liborForwardModels() {
        refused("covariance proxy, sizes",
                () -> new LfmCovarianceProxy(
                        new LmLinearExponentialVolatilityModel(List.of(0.5, 1.0, 1.5), 0.2, 0.3, 0.1, 0.4),
                        new LmExponentialCorrelationModel(4, 0.5)));
        check.assertNoDifference();
    }
}
