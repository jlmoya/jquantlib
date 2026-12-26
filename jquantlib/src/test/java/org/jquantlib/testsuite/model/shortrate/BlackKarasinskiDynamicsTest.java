package org.jquantlib.testsuite.model.shortrate;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.model.shortrate.onefactormodels.BlackKarasinski;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;
import org.junit.Test;

public class BlackKarasinskiDynamicsTest {
    @Test
    public void dynamicsShareTheMostRecentFit() {
        final ReferenceReader ref = ReferenceReader.load("model/shortrate/blackkarasinski_dynamics");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, 9, 2015);
        final var curve = new InterpolatedDiscountCurve<>(LogLinear.class,
                new Date[] {today, today.add(730), today.add(1825)}, new double[] {1., 0.94, 0.8},
                new Actual365Fixed());
        final var model = new BlackKarasinski(new Handle<>(curve), 0.1, 0.1);
        final var dynamics = model.dynamics();
        final TimeGrid grid = new TimeGrid(curve.maxTime(), 50);
        final double[] rates = new double[50];
        final double[] states = new double[50];
        for ( int i = 0; i < rates.length; ++i ) {
            rates[i] = dynamics.shortRate(grid.at(i), 0.125);
            states[i] = dynamics.variable(grid.at(i), 0.045);
        }
        check.values("short rates", ref.getCase("short rates").expectedArray(), () -> rates);
        check.values("states", ref.getCase("states").expectedArray(), () -> states);
        model.tree(new TimeGrid(1., 4));
        check.value("refit", ref.getCase("refit").expectedRaw(), () -> dynamics.shortRate(0.25, 0.125));
        check.error("old grid", ref.getCase("old grid").expectedRaw(), () -> dynamics.shortRate(grid.at(1), 0.125));
        check.assertNoDifference();
    }
}
