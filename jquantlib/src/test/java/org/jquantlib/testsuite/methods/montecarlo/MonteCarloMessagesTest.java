/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.montecarlo;

import java.util.List;

import org.jquantlib.instruments.DiscretizedDiscountBond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.RandomSequenceGeneratorIntf;
import org.jquantlib.methods.lattices.BlackScholesLattice;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.methods.lattices.Tree;
import org.jquantlib.methods.lattices.TreeLattice;
import org.jquantlib.methods.lattices.TsiveriotisFernandesLattice;
import org.jquantlib.methods.montecarlo.BrownianBridge;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.processes.GeometricBrownianMotionProcess;
import org.jquantlib.processes.StochasticProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.TimeGrid;
import org.junit.Test;

/**
 * What paths, path generators and lattices say when they refuse their arguments, against C++. Reference:
 * {@code migration-harness/cpp/probes/methods/montecarlo/monte_carlo_messages_probe.cpp}.
 */
public class MonteCarloMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("methods/montecarlo/monte_carlo_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static final class Zeros implements RandomSequenceGeneratorIntf {
        private final double[] zeros;

        Zeros(final int dimension) {
            zeros = new double[dimension];
        }

        @Override
        public Sample<double[]> nextSequence() {
            return new Sample<>(zeros, 1.0);
        }

        @Override
        public Sample<double[]> lastSequence() {
            return nextSequence();
        }

        @Override
        public long[] nextInt32Sequence() {
            return new long[zeros.length];
        }

        @Override
        public int dimension() {
            return zeros.length;
        }
    }

    private static StochasticProcess1D process() {
        return new GeometricBrownianMotionProcess(100.0, 0.05, 0.2);
    }

    private static StochasticProcess two() {
        final Matrix correlation = new Matrix(2, 2);
        correlation.set(0, 0, 1.0);
        correlation.set(1, 1, 1.0);
        return new StochasticProcessArray(List.of(process(), process()), correlation);
    }

    @Test
    public void paths() {
        final TimeGrid grid = new TimeGrid(1.0, 4);
        refused("path, values", () -> new Path(grid, new double[] {1.0, 1.0, 1.0}));
        refused("path, at", () -> new Path(grid).at(7));
        refused("multipath, no asset", () -> new MultiPath(0, grid));
        refused("path generator, length", () -> new PathGenerator<>(process(), 1.0, 4, new Zeros(3), false));
        refused("path generator, grid", () -> new PathGenerator<>(process(), grid, new Zeros(5), false));
        refused("multipath generator, dimension", () -> new MultiPathGenerator<>(two(), grid, new Zeros(4), false));
        refused("multipath generator, no times",
                () -> new MultiPathGenerator<>(two(), new TimeGrid(new Array(1)), new Zeros(0), false));
        refused("multipath generator, bridge",
                () -> new MultiPathGenerator<>(two(), grid, new Zeros(8), true).next());
        refused("bridge, size", () -> new BrownianBridge(4).transform(new double[3], new double[4]));
        refused("bridge, empty", () -> new BrownianBridge(4).transform(new double[0], new double[4]));
        check.assertNoDifference();
    }

    @Test
    public void pathsHoldValuesOfTheirOwn() {
        final double[] values = {1.0, 1.0, 1.0};
        final Path path = new Path(new TimeGrid(1.0, 2), values);
        values[1] = 5.0;
        final MultiPath multi = new MultiPath(List.of(path, path));
        path.set(2, 7.0);
        multi.get(0).set(0, 3.0);
        check.values("path, copies", REFERENCE.getCase("path, copies").expectedRaw(),
                () -> new double[] {path.get(1), path.get(2), multi.get(0).get(0), multi.get(0).get(2),
                    multi.get(1).get(0), multi.get(1).get(2)});
        check.assertNoDifference();
    }

    private static final class NoBranches extends TreeLattice {
        NoBranches() {
            super(new TimeGrid(1.0, 2), 0);
        }

        @Override
        public Array grid(final double t) {
            return new Array(0);
        }

        @Override
        public int size(final int i) {
            return 1;
        }

        @Override
        public double discount(final int i, final int index) {
            return 1.0;
        }

        @Override
        public double probability(final int i, final int index, final int branch) {
            return 1.0;
        }

        @Override
        public int descendant(final int i, final int index, final int branch) {
            return 0;
        }
    }

    private static final class FixedTree extends Tree {
        private final double up;

        FixedTree(final double up) {
            super(5);
            this.up = up;
        }

        @Override
        public int size(final int i) {
            return i + 1;
        }

        @Override
        public double underlying(final int i, final int index) {
            return 1.0;
        }

        @Override
        public int descendant(final int i, final int index, final int branch) {
            return index + branch;
        }

        @Override
        public double probability(final int i, final int index, final int branch) {
            return branch == 1 ? up : 1.0 - up;
        }
    }

    private static Lattice withSpread(final double up) {
        return new TsiveriotisFernandesLattice<>(new FixedTree(up), 0.05, 1.0, 4, 0.01, 0.2, 0.0);
    }

    private static void backwards(final Lattice lattice) {
        final DiscretizedDiscountBond bond = new DiscretizedDiscountBond();
        bond.initialize(lattice, 0.5);
        bond.partialRollback(0.75);
    }

    @Test
    public void lattices() {
        refused("lattice, no branches", NoBranches::new);
        refused("lattice, roll forward",
                () -> backwards(new BlackScholesLattice<>(new FixedTree(0.5), 0.05, 1.0, 4)));
        refused("spread lattice, above one", () -> withSpread(1.25));
        refused("spread lattice, negative", () -> withSpread(-0.25));
        refused("spread lattice, roll forward", () -> backwards(withSpread(0.5)));
        check.assertNoDifference();
    }
}
