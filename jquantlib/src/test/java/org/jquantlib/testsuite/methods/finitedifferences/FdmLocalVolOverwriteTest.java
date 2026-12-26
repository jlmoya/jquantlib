package org.jquantlib.testsuite.methods.finitedifferences;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.Fdm2dBlackScholesOp;
import org.jquantlib.methods.finitedifferences.operators.FdmBlackScholesFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmBlackScholesOp;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpComposite;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

public class FdmLocalVolOverwriteTest {

    private final Uniform1dMesher axis = new Uniform1dMesher(4.0, 5.0, 3);
    private final FdmMesherComposite mesh = new FdmMesherComposite(axis);
    private final FdmMesherComposite grid = new FdmMesherComposite(axis, axis);
    private final IllegalStateException failure = new IllegalStateException("vol");

    private GeneralizedBlackScholesProcess process(final int validCalls, final RuntimeException error) {
        final Date date = new Date(15, 6, 2026);
        final Actual365Fixed dc = new Actual365Fixed();
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(date, 0.02, dc));
        final LocalVolTermStructure local = new LocalVolTermStructure(date) {
            private int calls;

            @Override public double minStrike() { return 0.0; }
            @Override public double maxStrike() { return 1e6; }
            @Override public Date maxDate() { return Date.maxDate(); }

            @Override
            protected double localVolImpl(final double t, final double strike) {
                if (++calls > validCalls) {
                    throw error;
                }
                return 0.2;
            }
        };
        return new GeneralizedBlackScholesProcess(new Handle<>(new SimpleQuote(100.0)), curve, curve,
                new Handle<>(new BlackConstantVol(date, new NullCalendar(), 0.2, dc)), new Handle<>(local));
    }

    @Test
    public void backwardPropagatesUnrelatedFailure() {
        final FdmBlackScholesOp op = new FdmBlackScholesOp(mesh, process(0, failure), 100.0, true, 0.3);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> op.setTime(0, 1)));
    }

    @Test
    public void forwardPropagatesUnrelatedFailure() {
        final FdmBlackScholesFwdOp op = new FdmBlackScholesFwdOp(mesh, process(0, failure), 100.0, true, 0.3);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> op.setTime(0, 1)));
    }

    @Test
    public void firstMixedVolPropagatesUnrelatedFailure() {
        checkMixedFailure(true);
    }

    @Test
    public void secondMixedVolPropagatesUnrelatedFailure() {
        checkMixedFailure(false);
    }

    private void checkMixedFailure(final boolean first) {
        // Each asset is sampled once per node for its directional map before the mixed term.
        final GeneralizedBlackScholesProcess bad = process(grid.layout().size(), failure);
        final GeneralizedBlackScholesProcess good = process(Integer.MAX_VALUE, failure);
        final Fdm2dBlackScholesOp op = new Fdm2dBlackScholesOp(grid, first ? bad : good, first ? good : bad,
                0.2, 1.0, true, 0.3);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> op.setTime(0, 1)));
    }

    @Test
    public void libraryErrorRequiresEnabledOverwrite() {
        final LibraryException error = new LibraryException("vol");
        final GeneralizedBlackScholesProcess p = process(0, error);
        // QuantLib v1.44.1 setTime(0,1) followed by apply on a unit vector at the center.
        final double[] expected = {-0.37999999999999995, -0.35999999999999999, -0.73999999999999988};
        for (final double overwrite : new double[]{-1.0, 0.3}) {
            final FdmLinearOpComposite[] ops = {
                    new FdmBlackScholesOp(mesh, p, 100.0, true, overwrite),
                    new FdmBlackScholesFwdOp(mesh, p, 100.0, true, overwrite),
                    new Fdm2dBlackScholesOp(grid, p, p, 0.2, 1.0, true, overwrite)
            };
            for (int i = 0; i < ops.length; ++i) {
                final FdmLinearOpComposite op = ops[i];
                if (overwrite < 0.0) {
                    assertSame(error, assertThrows(LibraryException.class, () -> op.setTime(0, 1)));
                } else {
                    op.setTime(0, 1);
                    final int size = op.size() == 2 ? 9 : 3;
                    final Array input = new Array(size).fill(0.0);
                    input.set(size / 2, 1.0);
                    assertEquals(expected[i], op.apply(input).get(size / 2), 1e-14);
                }
            }
        }
    }
}
