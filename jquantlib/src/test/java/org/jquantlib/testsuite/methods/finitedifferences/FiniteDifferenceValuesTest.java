/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.finitedifferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.CrankNicolson;
import org.jquantlib.methods.finitedifferences.FiniteDifferenceModel;
import org.jquantlib.methods.finitedifferences.StepCondition;
import org.jquantlib.methods.finitedifferences.TridiagonalOperator;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonLocalVolatilityVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmBatesOp;
import org.jquantlib.methods.finitedifferences.utilities.BoundaryCondition;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmDirichletBoundary;
import org.jquantlib.methods.finitedifferences.utilities.FdmTimeDepDirichletBoundary;
import org.jquantlib.methods.finitedifferences.utilities.GBSMRNDCalculator;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The model that rolls back with stopping times, the variance meshers of Heston, boundaries that change with time, the
 * jumps of Bates near a boundary and the inverse of the distribution of a Black-Scholes process, against C++.
 * Reference: {@code migration-harness/cpp/probes/methods/finitedifferences/finite_difference_values_probe.cpp}.
 */
public class FiniteDifferenceValuesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader
            .load("methods/finitedifferences/finite_difference_values");

    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date saved;

    @Before
    public void setUp() {
        saved = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(saved);
    }

    private static double[] numbers(final Array a) {
        final double[] r = new double[a.size()];
        for (int i = 0; i < r.length; ++i) {
            r[i] = a.get(i);
        }
        return r;
    }

    /** Writes down when it is called. */
    private static final class Floor implements StepCondition<Array> {
        private final List<Double> times = new ArrayList<>();

        @Override
        public void applyTo(final Array a, final double t) {
            times.add(t);
            for (int i = 0; i < a.size(); ++i) {
                a.set(i, Math.max(a.get(i), 1.5 - t));
            }
        }
    }

    private void model(final String name, final double from, final double to, final int steps, final Double... stops) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final TridiagonalOperator op = new TridiagonalOperator(5);
        op.setFirstRow(1.0, -0.5);
        op.setMidRows(-0.5, 1.0, -0.5);
        op.setLastRow(-0.5, 1.0);
        final FiniteDifferenceModel<TridiagonalOperator, CrankNicolson<TridiagonalOperator>> model =
                new FiniteDifferenceModel<>(TridiagonalOperator.class, CrankNicolson.class, op, new ArrayList<>(),
                        Arrays.asList(stops));
        final Array a = new Array(new double[] {1.0, 1.5, 1.0, 2.5, 1.0});
        final Floor floor = new Floor();
        check.values(name + ", values", expected.get("values"),
                () -> numbers(model.rollback(a, from, to, steps, floor)));
        check.values(name + ", times", expected.get("times"),
                () -> floor.times.stream().mapToDouble(Double::doubleValue).toArray());
    }

    @Test
    public void models() {
        model("model, no stops", 1.0, 0.0, 3);
        model("model, stops", 1.0, 0.0, 3, 0.75, 0.125, 0.5, 0.75, 1.0, 0.0);
        model("model, stop at a time that is not reached exactly", 1.0, 0.1, 9, 0.1, 0.4, 0.3);
        model("model, no time", 0.5, 0.5, 2, 0.5);
        check.assertNoDifference();
    }

    private static Handle<YieldTermStructure> flat(final double r) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), r, new Actual365Fixed()));
    }

    private static Handle<Quote> spot() {
        return new Handle<Quote>(new SimpleQuote(100.0));
    }

    private void described(final String name, final Fdm1dMesher mesher, final double vola) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check.values(name + ", locations", expected.get("locations"), () -> mesher.locations().clone());
        check.value(name + ", vola", expected.get("vola"), () -> vola);
    }

    private void mesher(final String name, final double v0, final double kappa, final double theta,
            final double sigma, final double maturity, final int size, final int steps, final double epsilon,
            final double mixing) {
        final HestonProcess process = new HestonProcess(flat(0.03), flat(0.01), spot(), v0, kappa, theta, sigma, -0.5);
        final FdmHestonVarianceMesher plain = new FdmHestonVarianceMesher(size, process, maturity, steps, epsilon,
                mixing);
        described("variance, " + name, plain, plain.volaEstimate());
        final FdmHestonLocalVolatilityVarianceMesher local = new FdmHestonLocalVolatilityVarianceMesher(size, process,
                new LocalConstantVol(TODAY.clone(), 0.8, new Actual365Fixed()), maturity, steps, epsilon, mixing);
        described("local variance, " + name, local, local.volaEstimate());
    }

    @Test
    public void meshers() {
        mesher("usual", 0.04, 1.5, 0.05, 0.4, 1.0, 10, 10, 1.0e-4, 1.0);
        mesher("much volatility", 0.04, 3.0, 0.04, 1.2, 2.0, 25, 10, 1.0e-4, 0.9);
        mesher("little volatility", 0.09, 1.0, 0.09, 1.0e-2, 1.0, 10, 10, 1.0e-4, 1.0);
        mesher("hardly any volatility", 0.09, 1.0, 0.09, 1.0e-3, 1.0, 10, 10, 1.0e-4, 1.0);
        mesher("no volatility", 0.09, 1.0, 0.09, 1.0e-6, 8.0, 10, 10, 1.0e-4, 1.0);
        mesher("start above", 0.3, 5.0, 0.04, 0.3, 1.0, 15, 5, 1.0e-3, 1.0);
        mesher("start above, little volatility", 0.3, 5.0, 0.04, 0.02, 1.0, 15, 5, 1.0e-3, 1.0);
        mesher("start below, little volatility", 0.01, 5.0, 0.09, 0.02, 1.0, 15, 5, 1.0e-3, 1.0);
        mesher("start on the bound of two cells", 0.09, 1.0, 0.09, 1.0e-6, 8.0, 11, 10, 1.0e-4, 1.0);
        check.assertNoDifference();
    }

    @Test
    public void boundaries() {
        final FdmMesher grid = new FdmMesherComposite(new Uniform1dMesher(4.0, 5.2, 5),
                new Uniform1dMesher(0.01, 0.1, 4));
        final BatesProcess bates = new BatesProcess(flat(0.03), flat(0.01), spot(), 0.04, 1.5, 0.05, 0.4, -0.6, 0.3,
                -0.1, 0.2);
        final Array a = new Array(20);
        for (int i = 0; i < 20; ++i) {
            a.set(i, 1.0 + 0.25 * i * (i % 3));
        }
        final FdmBatesOp free = new FdmBatesOp(grid, bates, new FdmBoundaryConditionSet(), 12);
        free.setTime(0.1, 0.2);
        check.values("Bates, no boundary", REFERENCE.getCase("Bates, no boundary").expectedRaw(),
                () -> numbers(free.apply(a)));
        final FdmBoundaryConditionSet both = new FdmBoundaryConditionSet();
        both.add(new FdmDirichletBoundary(grid, 0.5, 0, BoundaryCondition.Side.Lower));
        both.add(new FdmDirichletBoundary(grid, 2.5, 0, BoundaryCondition.Side.Upper));
        final FdmBatesOp bound = new FdmBatesOp(grid, bates, both, 12);
        bound.setTime(0.1, 0.2);
        check.values("Bates, boundaries", REFERENCE.getCase("Bates, boundaries").expectedRaw(),
                () -> numbers(bound.apply(a)));
        check.values("Bates, boundaries, mixed", REFERENCE.getCase("Bates, boundaries, mixed").expectedRaw(),
                () -> numbers(bound.applyMixed(a)));

        final FdmTimeDepDirichletBoundary along = FdmTimeDepDirichletBoundary.withValuesAlong(grid,
                t -> new Array(new double[] {t, 2 * t, 3 * t, 4 * t}), 0, BoundaryCondition.Side.Upper);
        along.setTime(0.75);
        final Array b = a.clone();
        along.applyAfterApplying(b);
        check.values("boundary, values along it", REFERENCE.getCase("boundary, values along it").expectedRaw(),
                () -> numbers(b));
        check.assertNoDifference();
    }

    @Test
    public void distribution() {
        final Matrix vols = new Matrix(new double[][] {{0.35}, {0.25}, {0.2}});
        final BlackVarianceSurface surface = new BlackVarianceSurface(TODAY.clone(), new Date[] {TODAY.add(365)},
                new Array(new double[] {50.0, 100.0, 150.0}), vols, new Actual365Fixed());
        surface.enableExtrapolation();
        final GBSMRNDCalculator calculator = new GBSMRNDCalculator(new GeneralizedBlackScholesProcess(spot(),
                flat(0.01), flat(0.03), new Handle<BlackVolTermStructure>(surface)));
        check.values("inverse distribution", REFERENCE.getCase("inverse distribution").expectedRaw(),
                () -> Arrays.stream(new double[] {0.01, 0.1, 0.5, 0.75, 0.99}).map(q -> calculator.invcdf(q, 1.0))
                        .toArray());
        check.assertNoDifference();
    }

    private void compare(final String what, final JSONArray expected, final double[] arguments,
            final DoubleUnaryOperator function) {
        for (int i = 0; i < arguments.length; ++i) {
            final double x = arguments[i];
            final Object value = expected.remove(0);
            if (value instanceof String) {
                check.error(what + " at " + x, value, () -> function.applyAsDouble(x));
            } else {
                check.value(what + " at " + x, value, () -> function.applyAsDouble(x));
            }
        }
    }

    @Test
    public void distributionsInsideAndOutsideOfTheSurface() {
        final double[] strikes = {40.0, 80.0, 100.0, 120.0, 200.0};
        final Date[] dates = {TODAY.add(182), TODAY.add(365), TODAY.add(1095)};
        final Matrix vols = new Matrix(strikes.length, dates.length);
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < dates.length; ++j) {
                vols.set(i, j, 0.25 - 0.0006 * (strikes[i] - 100.0) + 0.01 * j);
            }
        }
        for (final boolean extrapolate : new boolean[] {true, false}) {
            final BlackVarianceSurface surface = new BlackVarianceSurface(TODAY.clone(), new NullCalendar(), dates,
                    new Array(strikes), vols, new Actual365Fixed(),
                    BlackVarianceSurface.Extrapolation.ConstantExtrapolation,
                    BlackVarianceSurface.Extrapolation.ConstantExtrapolation);
            if (extrapolate) {
                surface.enableExtrapolation();
            }
            final GBSMRNDCalculator calculator = new GBSMRNDCalculator(new GeneralizedBlackScholesProcess(spot(),
                    flat(0.02), flat(0.05), new Handle<BlackVolTermStructure>(surface)));
            final String name = extrapolate ? "extrapolated" : "not extrapolated";
            final JSONObject expected = (JSONObject) REFERENCE.getCase("distribution, " + name).expectedRaw();
            for (final double t : new double[] {0.0, 0.25, 1.0, 2.7, 4.0}) {
                final double[] k = {40.02, 90.0, 100.0, 130.0, 199.9, 230.0};
                compare(name + ", pdf, " + t, expected.getJSONArray("pdf"), k, x -> calculator.pdf(x, t));
                compare(name + ", cdf, " + t, expected.getJSONArray("cdf"), k, x -> calculator.cdf(x, t));
                compare(name + ", invcdf, " + t, expected.getJSONArray("invcdf"),
                        new double[] {0.0, 0.05, 0.3, 0.5, 0.8, 0.97, 1.0}, q -> calculator.invcdf(q, t));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void operators() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("tridiagonal, copies").expectedRaw();
        final Array mid = new Array(3).fill(4.0);
        final TridiagonalOperator op = new TridiagonalOperator(new Array(2).fill(1.0), mid, new Array(2).fill(2.0));
        final TridiagonalOperator copy = new TridiagonalOperator(op);
        op.setFirstRow(8.0, 0.5);
        check.values("given", expected.get("given"), () -> numbers(mid));
        check.values("changed", expected.get("changed"), () -> numbers(op.diagonal()));
        check.values("copied", expected.get("copied"), () -> numbers(copy.diagonal()));
        check.assertNoDifference();
    }
}
