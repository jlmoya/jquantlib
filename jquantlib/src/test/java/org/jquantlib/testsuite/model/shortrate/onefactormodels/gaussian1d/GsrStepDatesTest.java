package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

public class GsrStepDatesTest {

    @Test
    public void recalculationKeepsTheOriginalStepDate() {
        final Date today = new Date(16, Month.September, 2015);
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        final Date step = today.add(365);
        final List<Date> dates = List.of(step);
        final double[] vols = { 0.01, 0.02 };
        final double[] reversions = { 0.03, 0.04 };
        final List<Handle<Quote>> v = List.of(quote(vols[0]), quote(vols[1]));
        final List<Handle<Quote>> r = List.of(quote(reversions[0]), quote(reversions[1]));
        final List<Gsr> models = List.of(new Gsr(curve, dates, vols, reversions[0]),
                new Gsr(curve, dates, vols, reversions), new Gsr(curve, dates, v, r.get(0)),
                new Gsr(curve, dates, v, r));

        // Gsr::updateTimes recomputes the step from its own vector<Date> (gsr.cpp:100-105).
        step.addAssign(365);
        for (final Gsr model : models) {
            model.recalculate();
            assertEquals(vols[1], model.stateProcess().diffusion(1.5, 0.0), 0.0);
        }
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }
}
