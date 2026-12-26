package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

public class HestonCurveRangeTest {

    @Test
    public void evolveHonoursBothCurveLimits() {
        final ReferenceReader reference = ReferenceReader.load("processes/heston_curve_range");
        final Date today = new Date(16, Month.September, 2015);
        final Array state = new Array(new double[] { 95.0, 0.04 });
        for (final HestonProcess.Discretization scheme : HestonProcess.Discretization.values()) {
            for (final boolean shortRiskFree : new boolean[] { true, false }) {
                final HestonProcess process = new HestonProcess(curve(today, shortRiskFree ? 3 : 5),
                        curve(today, shortRiskFree ? 5 : 3), new Handle<>(new SimpleQuote(100.0)),
                        0.04, 1.2, 0.05, 0.3, -0.6, scheme);
                final Array dw = new Array(java.util.Arrays.copyOf(new double[] { 0.3, -0.8, 0.4 }, process.factors()));
                final String where = scheme + (shortRiskFree ? " risk-free" : " dividend");
                final var step = reference.getCase(where);
                final double t0 = step.inputs().getDouble("t0");
                final double dt = step.inputs().getDouble("dt");
                final LibraryException error = assertThrows(where, LibraryException.class,
                        () -> process.evolve(t0, state, dt, dw));
                assertEquals(where, step.expectedString(), error.getMessage());
            }
        }
    }

    private static Handle<YieldTermStructure> curve(final Date today, final int years) {
        return new Handle<>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] { today, today.add(365), today.add(years * 365) },
                new double[] { 0.02, 0.04, 0.05 }, new Actual365Fixed()));
    }
}
