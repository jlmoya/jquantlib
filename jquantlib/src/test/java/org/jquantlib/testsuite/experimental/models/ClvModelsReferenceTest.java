/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.models;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.DoubleStream;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.models.NormalCLVModel;
import org.jquantlib.experimental.models.SquareRootCLVModel;
import org.jquantlib.math.Constants;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.SquareRootProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Test;

/**
 * Collocation points and mappings of the collocating local volatility models against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/clv_models_probe.cpp}.
 */
public class ClvModelsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/clv_models");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date[] DATES = {TODAY.add(365), TODAY.add(730)};

    private final ReferenceCheck check = new ReferenceCheck();
    private final SimpleQuote spot = new SimpleQuote(100.0);

    private GeneralizedBlackScholesProcess process() {
        final DayCounter dc = new Actual365Fixed();
        return new GeneralizedBlackScholesProcess(new Handle<>(spot),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), 0.25, dc)));
    }

    private void values(final String name, final double... calculated) {
        check.values(name, REFERENCE.getCase(name).expectedRaw(), 1.0e-12, () -> calculated);
    }

    private void results(final String name, final Function<Date, double[]> x, final Function<Date, double[]> y,
            final BiFunction<Double, Double, Double> g, final double at) {
        for ( int i = 0; i < DATES.length; ++i ) {
            values(name + ", " + i + ", x", x.apply(DATES[i]));
            values(name + ", " + i + ", y", y.apply(DATES[i]));
        }
        values(name + ", g", DoubleStream.of(1.0, 1.4, 2.0)
                .flatMap(t -> DoubleStream.of(-0.3, 0.0, 0.4).map(shift -> g.apply(t, at + shift))).toArray());
    }

    private void normal(final String name, final NormalCLVModel model) {
        results(name, model::collocationPointsX, model::collocationPointsY, model.g(), 0.15);
    }

    private void root(final String name, final SquareRootCLVModel model) {
        results(name, model::collocationPointsX, model::collocationPointsY, model.g(), 3.0);
    }

    @Test
    public void normalKernel() {
        final GeneralizedBlackScholesProcess bs = process();
        final OrnsteinUhlenbeckProcess ou = new OrnsteinUhlenbeckProcess(0.5, 0.4, 0.1, 0.2);
        normal("normal", new NormalCLVModel(bs, ou, DATES, 5));
        normal("normal, pMax", new NormalCLVModel(bs, ou, DATES, 5, 0.98));
        normal("normal, pMin", new NormalCLVModel(bs, ou, DATES, 4, Constants.NULL_REAL, 0.03));
        normal("normal, both", new NormalCLVModel(bs, ou, DATES, 4, 0.99, 0.03));
        check.error("normal, dates", REFERENCE.getCase("normal, dates").expectedRaw(),
                () -> new NormalCLVModel(bs, ou, new Date[] {DATES[0], DATES[0]}, 5));
        check.assertNoDifference();
    }

    /** C++ does not register the square-root model with its processes, so the mapping stays. */
    @Test
    public void squareRootKernel() {
        final GeneralizedBlackScholesProcess bs = process();
        final SquareRootProcess process = new SquareRootProcess(0.09, 1.2, 0.3, 0.1);
        final SquareRootCLVModel model = new SquareRootCLVModel(bs, process, new Date[] {DATES[1], DATES[0]}, 5, 0.99,
                0.01);
        root("root", model);
        root("root, no limits", new SquareRootCLVModel(bs, process, DATES, 5));
        check.error("root, small t", REFERENCE.getCase("root, small t").expectedRaw(), () -> model.g().apply(0.5, 3.0));
        spot.setValue(120.0);
        root("root, new spot", model);
        check.assertNoDifference();
    }
}
