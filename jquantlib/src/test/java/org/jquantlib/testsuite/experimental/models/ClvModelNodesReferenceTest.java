/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.models;

import java.util.Arrays;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.models.NormalCLVModel;
import org.jquantlib.experimental.models.SquareRootCLVModel;
import org.jquantlib.math.Constants;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.processes.SquareRootProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Collocation points and mapping of the two CLV models, with and without limits of the quantiles. Reference:
 * {@code migration-harness/cpp/probes/experimental/models/clv_model_nodes_probe.cpp}.
 */
public class ClvModelNodesReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/models/clv_model_nodes");
    private static final double[] TIMES = {0.75, 1.5};
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date[] DATES = {new Date(16, 3, 2016), new Date(16, 9, 2016), new Date(16, 9, 2017)};

    private final ReferenceCheck check = new ReferenceCheck();
    private GeneralizedBlackScholesProcess blackScholes;
    private final OrnsteinUhlenbeckProcess ornsteinUhlenbeck = new OrnsteinUhlenbeckProcess(2.3, 0.35, 100.0, 100.0);
    private final SquareRootProcess squareRoot = new SquareRootProcess(0.09, 1.2, 0.3, 0.1);

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        final DayCounter dc = new Actual365Fixed();
        blackScholes = new GeneralizedBlackScholesProcess(new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.04, dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.10, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY.clone(), new NullCalendar(), 0.25, dc)));
    }

    private void compare(final String name, final double nodes, final Function<Date, double[]> x,
            final Function<Date, double[]> y, final BiFunction<Double, Double, Double> g, final double[] arguments) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        for (int i = 0; i < DATES.length; i++) {
            final Date d = DATES[i];
            check.values(name + ", x of date " + i, ((JSONArray) cpp.get("x")).get(i), nodes, () -> x.apply(d));
            check.values(name + ", y of date " + i, ((JSONArray) cpp.get("y")).get(i), () -> y.apply(d));
        }
        final double[] mapped = new double[TIMES.length * arguments.length];
        for (int i = 0; i < mapped.length; i++) {
            mapped[i] = g.apply(TIMES[i / arguments.length], arguments[i % arguments.length]);
        }
        check.values(name + ", g", cpp.get("g"), () -> mapped);
    }

    private void compareModels(final String limits, final double pMax, final double pMin) {
        final NormalCLVModel normal =
                new NormalCLVModel(blackScholes, ornsteinUhlenbeck, DATES, 5, pMax, pMin);
        compare("normal, " + limits, Tolerance.TIGHT_REL, normal::collocationPointsX, normal::collocationPointsY, normal.g(),
                new double[] {99.9, 100.0, 100.2});
        final SquareRootCLVModel root = new SquareRootCLVModel(blackScholes, squareRoot, DATES, 5, pMax, pMin);
        // C++ itself moves these nodes by 1.3e-12 of their value when kappa changes by one ulp
        compare("square root, " + limits, 1.4e-12, root::collocationPointsX, root::collocationPointsY, root.g(),
                new double[] {4.0, 8.0, 15.0});
    }

    @Test
    public void collocationPointsAndMapping() {
        compareModels("no limits", Constants.NULL_REAL, Constants.NULL_REAL);
        compareModels("upper", 0.99, Constants.NULL_REAL);
        compareModels("lower", Constants.NULL_REAL, 0.02);
        compareModels("both", 0.99, 0.02);
        check.assertNoDifference();
    }

    /** Far below the forward C++ gives a tiny negative probability. */
    @Test
    public void distributionOfTheAssetPrice() {
        final SquareRootCLVModel root = new SquareRootCLVModel(blackScholes, squareRoot, DATES, 5);
        final NormalCLVModel normal = new NormalCLVModel(blackScholes, ornsteinUhlenbeck, DATES, 5);
        final double[] strikes = IntStream.range(0, 15).mapToDouble(i -> 10.0 + 20.0 * i).toArray();
        final double[] quantiles = {1e-10, 0.01, 0.3, 0.5, 0.9, 0.9999};
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("distribution").expectedRaw();
        check.values("square root, cdf", cpp.get("cdf"), () -> Arrays.stream(DATES)
                .flatMapToDouble(d -> Arrays.stream(strikes).map(k -> root.cdf(d, k))).toArray());
        check.values("square root, inverse", cpp.get("inverse"), () -> Arrays.stream(DATES)
                .flatMapToDouble(d -> Arrays.stream(quantiles).map(q -> root.invCDF(d, q))).toArray());
        check.values("normal, cdf", cpp.get("cdf"), () -> Arrays.stream(DATES)
                .flatMapToDouble(d -> Arrays.stream(strikes).map(k -> normal.cdf(d, k))).toArray());
        check.values("normal, inverse", cpp.get("inverse"), () -> Arrays.stream(DATES)
                .flatMapToDouble(d -> Arrays.stream(quantiles).map(q -> normal.invCDF(d, q))).toArray());
        check.assertNoDifference();
    }

    @Test
    public void wrongDatesAndTimesAreRefused() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("errors").expectedRaw();
        check.error("dates in the wrong order", cpp.get("dates in the wrong order"),
                () -> new NormalCLVModel(blackScholes, ornsteinUhlenbeck, new Date[] {DATES[1], DATES[0]}, 5));
        final BiFunction<Double, Double, Double> g = new SquareRootCLVModel(blackScholes, squareRoot, DATES, 5).g();
        check.error("time before the first date", cpp.get("time before the first date"), () -> g.apply(0.25, 1.0));
        // C++ has the same check for this, but looks behind the end of its map first
        check.error("time after the last date", cpp.get("time before the first date"), () -> g.apply(2.5, 1.0));
        check.assertNoDifference();
    }
}
