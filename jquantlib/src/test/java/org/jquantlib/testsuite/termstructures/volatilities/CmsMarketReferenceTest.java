/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarket;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarketCalibration;
import org.jquantlib.termstructures.volatilities.swaption.CmsMarketCalibration.CalibrationType;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.SabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The market of CMS spreads and the three ways of its calibration to move the betas of a SABR cube, with and without
 * mean reversion. An optimizer that only visits given points shows the objective functions without the noise of a fit.
 */
public class CmsMarketReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/volatility/cms_market");
    private static final EndCriteria END = new EndCriteria(100, 10, 1e-8, 1e-8, 1e-8);
    private static final double NONE = Constants.NULL_REAL;

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
    }

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static List<Period> years(final int... n) {
        return Arrays.stream(n).mapToObj(CmsMarketReferenceTest::years).toList();
    }

    private static Handle<YieldTermStructure> curve(final double spread) {
        final double[] rates = { 0.020, 0.023, 0.027, 0.031, 0.034, 0.036 };
        for (int i = 0; i < rates.length; ++i) {
            rates[i] += spread;
        }
        return new Handle<>(new ZeroCurve(new Date[] { new Date(16, Month.September, 2015),
            new Date(16, Month.September, 2016), new Date(17, Month.September, 2018),
            new Date(16, Month.September, 2021), new Date(16, Month.September, 2025),
            new Date(16, Month.September, 2041) }, rates, new Actual365Fixed()));
    }

    private static Handle<Quote> quote(final double x) {
        return new Handle<Quote>(new SimpleQuote(x));
    }

    private static List<List<Handle<Quote>>> quotes(final double[][] values) {
        return Arrays.stream(values)
                .map(row -> Arrays.stream(row).mapToObj(CmsMarketReferenceTest::quote).toList()).toList();
    }

    private static Matrix column(final double... values) {
        final Matrix result = new Matrix(values.length, 1);
        for (int i = 0; i < values.length; ++i) {
            result.set(i, 0, values[i]);
        }
        return result;
    }

    private static double[] flat(final Matrix m) {
        final double[] result = new double[m.rows() * m.columns()];
        for (int i = 0; i < m.rows(); ++i) {
            for (int j = 0; j < m.columns(); ++j) {
                result[i * m.columns() + j] = m.get(i, j);
            }
        }
        return result;
    }

    private static double[] doubles(final Array a) {
        final double[] result = new double[a.size()];
        for (int i = 0; i < result.length; ++i) {
            result[i] = a.get(i);
        }
        return result;
    }

    private void table(final String what, final Object cpp, final Matrix m) {
        table(what, cpp, Tolerance.TIGHT_REL, m);
    }

    private void table(final String what, final Object cpp, final double tolerance, final Matrix m) {
        final JSONArray rows = (JSONArray) cpp;
        check.same(what + " rows", rows.length(), m::rows);
        final JSONArray values = new JSONArray();
        rows.forEach(row -> ((JSONArray) row).forEach(values::put));
        check.values(what, values, tolerance, () -> flat(m));
    }

    /** Visits the guess and points around it, and stays at the last one. */
    private static final class Visits extends OptimizationMethod {
        private final List<double[]> points = new ArrayList<>();
        private final List<Double> value = new ArrayList<>();
        private final List<double[]> values = new ArrayList<>();

        @Override
        public EndCriteria.Type minimize(final Problem problem, final EndCriteria endCriteria) {
            final Array x = problem.currentValue().clone();
            for (int step = 0; step < 3; ++step) {
                points.add(doubles(x));
                value.add(problem.value(x));
                values.add(doubles(problem.values(x)));
                problem.setCurrentValue(x.clone());
                for (int i = 0; i < x.size(); ++i) {
                    x.set(i, x.get(i) + 0.01 * (i + 1));
                }
            }
            return EndCriteria.Type.StationaryPoint;
        }
    }

    /** A pricer that does not know mean reversion. */
    private static final class Plain extends CmsCouponPricer {
        private Plain() {
            super(new Handle<SwaptionVolatilityStructure>());
        }

        @Override
        public double swapletPrice() {
            return 0.0;
        }

        @Override
        public double swapletRate() {
            return 0.0;
        }

        @Override
        public double capletPrice(final double effectiveCap) {
            return 0.0;
        }

        @Override
        public double capletRate(final double effectiveCap) {
            return 0.0;
        }

        @Override
        public double floorletPrice(final double effectiveFloor) {
            return 0.0;
        }

        @Override
        public double floorletRate(final double effectiveFloor) {
            return 0.0;
        }

        @Override
        public void initialize(final FloatingRateCoupon coupon) {
            // nothing to prepare
        }
    }

    private static final class Setup {
        private final SimpleQuote firstBid = new SimpleQuote(0.0);
        private final List<CmsCouponPricer> pricers = new ArrayList<>();
        private final CmsMarket market;
        private final Handle<SwaptionVolatilityStructure> cube;
        private final Matrix weights;

        private Setup() {
            this(years(2, 5), years(1, 2, 3), false);
        }

        /** @param mids of the quoted spreads, or none for some that no beta can reach */
        private Setup(final List<Period> swapTenors, final List<Period> swapLengths, final boolean atmCalibrated,
                final double... mids) {
            final Handle<YieldTermStructure> forwarding = curve(0.0);
            final Handle<SwaptionVolatilityStructure> constant = new Handle<>(new ConstantSwaptionVolatility(0,
                    new Target(), BusinessDayConvention.Following, quote(0.3), new Actual365Fixed()));
            final List<SwapIndex> indexes = new ArrayList<>();
            for (final Period tenor : swapTenors) {
                indexes.add(new EuriborSwapIsdaFixA(tenor, forwarding));
                pricers.add(new AnalyticHaganPricer(constant, GFunctionFactory.YieldCurveModel.NonParallelShifts,
                        quote(0.01)));
            }
            weights = new Matrix(swapLengths.size(), swapTenors.size());
            final List<List<Handle<Quote>>> spreads = new ArrayList<>();
            for (int i = 0; i < swapLengths.size(); ++i) {
                final List<Handle<Quote>> row = new ArrayList<>();
                for (int j = 0; j < swapTenors.size(); ++j) {
                    final double bid = mids.length == 0 ? 0.0010 + 0.0008 * j + 0.0003 * i
                            : mids[i * swapTenors.size() + j] - 0.0001;
                    if (i + j == 0) {
                        firstBid.setValue(bid);
                    }
                    row.add(i + j == 0 ? new Handle<Quote>(firstBid) : quote(bid));
                    row.add(quote(bid + 0.0002 + 0.0001 * (i * j)));
                    weights.set(i, j, 1.0 + 0.5 * i + 0.25 * j);
                }
                spreads.add(row);
            }
            market = new CmsMarket(swapLengths, indexes, new Euribor6M(forwarding), spreads, pricers, curve(-0.004));

            final double[][] vols = { { 0.31, 0.30, 0.285, 0.27 }, { 0.30, 0.29, 0.275, 0.262 },
                { 0.28, 0.272, 0.26, 0.25 }, { 0.262, 0.255, 0.246, 0.238 } };
            final Handle<SwaptionVolatilityStructure> atm = new Handle<>(new SwaptionVolatilityMatrix(
                    new Date(16, Month.September, 2015), new Target(), BusinessDayConvention.Following,
                    List.of(months(6), years(1), years(2), years(3)), years(1, 2, 3, 5), new Matrix(vols),
                    new Actual365Fixed(), false, VolatilityType.ShiftedLognormal, (Matrix) null));
            // With fixed parameters the cube is a function of the betas without the noise of a fit.
            final SabrSwaptionVolatilityCube volCube = new SabrSwaptionVolatilityCube(atm, years(1, 3), years(2, 5),
                    List.of(-0.015, -0.0075, 0.0, 0.0075, 0.015),
                    quotes(new double[][] { { 0.071, 0.024, 0.001, -0.009, -0.007 },
                        { 0.064, 0.022, 0.0, -0.008, -0.006 }, { 0.052, 0.019, 0.0, -0.007, -0.0065 },
                        { 0.047, 0.017, -0.001, -0.0065, -0.006 } }),
                    new EuriborSwapIsdaFixA(years(5), forwarding), new EuriborSwapIsdaFixA(years(1), forwarding), false,
                    quotes(new double[][] { { 0.05, 0.5, 0.45, -0.1 }, { 0.045, 0.55, 0.4, -0.15 },
                        { 0.048, 0.45, 0.35, -0.05 }, { 0.04, 0.5, 0.3, -0.2 } }),
                    new boolean[] { true, true, true, true }, atmCalibrated, null, 10.0, null, NONE, false, 50, false,
                    0.0001);
            volCube.enableExtrapolation();
            volCube.sparseSabrParameters();
            cube = new Handle<SwaptionVolatilityStructure>(volCube);
        }

        private CmsMarketCalibration calibration(final CalibrationType type) {
            return new CmsMarketCalibration(cube, market, weights, type);
        }
    }

    private void state(final String name, final Setup s) {
        final JSONObject cpp = (JSONObject) expected(name);
        table(name + ", browse", cpp.get("browse"), s.market.browse());
        table(name + ", spreads", cpp.get("spreads"), s.market.impliedCmsSpreads());
        table(name + ", spread errors", cpp.get("spread_errors"), s.market.spreadErrors());
        check.values(name + ", errors", cpp.get("errors"),
                () -> new double[] { s.market.weightedSpreadError(s.weights), s.market.weightedSpotNpvError(s.weights),
                    s.market.weightedFwdNpvError(s.weights) });
        final JSONArray weighted = cpp.getJSONArray("weighted");
        check.values(name + ", weighted spreads", weighted.get(0),
                () -> doubles(s.market.weightedSpreadErrors(s.weights)));
        check.values(name + ", weighted spot", weighted.get(1),
                () -> doubles(s.market.weightedSpotNpvErrors(s.weights)));
        check.values(name + ", weighted forward", weighted.get(2),
                () -> doubles(s.market.weightedFwdNpvErrors(s.weights)));
    }

    @Test
    public void market() {
        final Setup s = new Setup();
        state("market: as built", s);
        s.market.reprice(s.cube, 0.03);
        state("market: repriced with mean reversion", s);
        s.market.reprice(s.cube, NONE);
        state("market: repriced without mean reversion", s);
        s.firstBid.setValue(0.0030);
        state("market: another bid", s);
        check.assertNoDifference();
    }

    private void visited(final String name, final CalibrationType type, final Setup s,
            final Function<CmsMarketCalibration, Function<OptimizationMethod, Object>> compute) {
        final JSONObject cpp = (JSONObject) expected("calibration: " + name);
        final Visits visits = new Visits();
        final CmsMarketCalibration c = s.calibration(type);
        final Object result;
        try {
            result = compute.apply(c).apply(visits);
        } catch (final RuntimeException e) {
            check.same(name, "a result", e::toString);
            return;
        }
        final JSONArray points = cpp.getJSONArray("visited");
        check.same(name + ", points", points.length(), visits.points::size);
        for (int i = 0; i < points.length(); ++i) {
            final int k = i;
            final JSONObject point = points.getJSONObject(i);
            check.values(name + ", x " + i, point.get("x"), () -> visits.points.get(k));
            check.value(name + ", value " + i, point.get("value"), () -> visits.value.get(k));
            check.values(name + ", values " + i, point.get("values"), () -> visits.values.get(k));
        }
        if (result instanceof Matrix m) {
            table(name + ", result", cpp.get("result"), m);
        } else {
            check.values(name + ", result", cpp.get("result"), () -> doubles((Array) result));
        }
        check.value(name + ", error", cpp.get("error"), c::error);
        check.same(name + ", end criteria", cpp.get("end_criteria"), () -> c.endCriteria().ordinal());
        table(name + ", sparse", cpp.get("sparse"), c.sparseSabrParameters_);
        table(name + ", dense", cpp.get("dense"), c.denseSabrParameters_);
        table(name + ", browse", cpp.get("browse"), c.browseCmsMarket_);
    }

    @Test
    public void aBetaForEachTenor() {
        final Array withReversion = new Array(new double[] { 0.5, 0.6, 0.02 });
        visited("a beta per tenor", CalibrationType.OnSpread, new Setup(),
                c -> v -> c.compute(END, v, withReversion, false));
        visited("a beta per tenor, fixed mean reversion", CalibrationType.OnPrice, new Setup(),
                c -> v -> c.compute(END, v, withReversion, true));
        visited("a beta per tenor, no mean reversion", CalibrationType.OnForwardCmsPrice,
                new Setup(years(2, 5), years(1, 2, 3), true),
                c -> v -> c.compute(END, v, new Array(new double[] { 0.5, 0.6 }), true));
        check.assertNoDifference();
    }

    @Test
    public void aBetaForEachTenorAndLength() {
        final Matrix guess = new Matrix(new double[][] { { 0.5, 0.6 }, { 0.45, 0.55 }, { 0.4, 0.65 } });
        visited("a beta per tenor and length", CalibrationType.OnForwardCmsPrice, new Setup(),
                c -> v -> c.compute(END, v, guess, false, 0.02));
        visited("a beta per tenor and length, fixed mean reversion", CalibrationType.OnSpread, new Setup(),
                c -> v -> c.compute(END, v, guess, true, 0.02));
        visited("a beta per tenor and length, no mean reversion", CalibrationType.OnPrice, new Setup(),
                c -> v -> c.compute(END, v, guess, true, NONE));
        visited("one tenor, free mean reversion", CalibrationType.OnSpread,
                new Setup(years(new int[] { 5 }), years(1, 2, 3), false),
                c -> v -> c.compute(END, v, column(0.5, 0.45, 0.4), false, 0.02));
        check.assertNoDifference();
    }

    @Test
    public void curvesOfBetas() {
        final Matrix single = column(0.5, 0.7, 0.3);
        final Matrix both = new Matrix(new double[][] { { 0.5, 0.6 }, { 0.7, 0.45 }, { 0.3, 0.2 } });
        final List<Period> five = years(new int[] { 5 });
        visited("parametric betas, fixed mean reversion", CalibrationType.OnSpread,
                new Setup(five, years(1, 2, 3), false), c -> v -> c.computeParametric(END, v, single, true, 0.02));
        visited("parametric betas, no mean reversion", CalibrationType.OnPrice,
                new Setup(five, years(1, 2, 3), false), c -> v -> c.computeParametric(END, v, single, true));
        visited("parametric betas, free mean reversion", CalibrationType.OnSpread,
                new Setup(five, years(1, 2, 3), false), c -> v -> c.computeParametric(END, v, single, false, 0.02));
        visited("two curves of betas, fixed mean reversion", CalibrationType.OnForwardCmsPrice, new Setup(),
                c -> v -> c.computeParametric(END, v, both, true, 0.02));
        visited("two curves of betas, no mean reversion", CalibrationType.OnSpread, new Setup(),
                c -> v -> c.computeParametric(END, v, both, true));
        visited("two curves of betas, free mean reversion", CalibrationType.OnPrice, new Setup(),
                c -> v -> c.computeParametric(END, v, both, false, 0.02));
        visited("two curves of betas, four swap lengths", CalibrationType.OnSpread,
                new Setup(years(2, 5), years(1, 2, 3, 5), false),
                c -> v -> c.computeParametric(END, v, both, false, 0.02));
        check.assertNoDifference();
    }

    @Test
    public void fit() {
        // quotes that betas inside of (0, 1) can reach
        final Setup s = new Setup(years(2, 5), years(1, 2, 3), false, 0.004195, 0.00844, 0.00403, 0.00782, 0.003535,
                0.00693);
        final CmsMarketCalibration c = s.calibration(CalibrationType.OnSpread);
        final JSONObject cpp = (JSONObject) expected("fit");
        final Array result = c.compute(END, new LevenbergMarquardt(1e-8, 1e-10, 1e-10),
                new Array(new double[] { 0.7, 0.7, 0.02 }), true);
        check.values("result", cpp.get("result"), () -> doubles(result));
        check.value("error", cpp.get("error"), c::error);
        check.same("end criteria", cpp.get("end_criteria"), () -> c.endCriteria().ordinal());
        // the errors that remain in C++ move by up to 1.03e-10 (relative) when the rates change in the last bit
        table("browse", cpp.get("browse"), 1.1e-10, c.browseCmsMarket_);
        check.assertNoDifference();
    }

    private void refused(final String name, final Consumer<Setup> f) {
        final Setup s = new Setup();
        check.error(name, expected("refused: " + name), () -> f.accept(s));
    }

    private static CmsMarket market(final Setup s, final int rows, final int columns, final int pricers,
            final CmsCouponPricer last) {
        final Handle<YieldTermStructure> forwarding = curve(0.0);
        final List<CmsCouponPricer> p = new ArrayList<>();
        for (int i = 0; i < pricers; ++i) {
            p.add(last != null && i == pricers - 1 ? last : s.pricers.get(0));
        }
        final double[][] spreads = new double[rows][columns];
        Arrays.stream(spreads).forEach(row -> Arrays.fill(row, 0.001));
        return new CmsMarket(years(1, 2),
                List.of(new EuriborSwapIsdaFixA(years(2), forwarding), new EuriborSwapIsdaFixA(years(5), forwarding)),
                new Euribor6M(forwarding), quotes(spreads), p, forwarding);
    }

    private static Matrix filled(final int rows, final int columns, final double x) {
        return new Matrix(rows, columns).fill(x);
    }

    @Test
    public void refused() {
        refused("columns of spreads", s -> market(s, 3, 3, 1, null));
        refused("rows of spreads", s -> market(s, 3, 4, 1, null));
        refused("pricers", s -> market(s, 2, 4, 1, null));
        refused("mean reversion of another pricer",
                s -> market(s, 2, 4, 2, new Plain()).reprice(s.cube, 0.02));
        refused("rows of weights",
                s -> new CmsMarketCalibration(s.cube, s.market, filled(2, 3, 1.0), CalibrationType.OnSpread));
        refused("columns of weights",
                s -> new CmsMarketCalibration(s.cube, s.market, filled(3, 3, 1.0), CalibrationType.OnSpread));
        final Visits v = new Visits();
        final CalibrationType type = CalibrationType.OnSpread;
        refused("no guess of the mean reversion",
                s -> s.calibration(type).compute(END, v, new Array(2).fill(0.5), false));
        refused("size of the guess", s -> s.calibration(type).compute(END, v, new Array(4).fill(0.5), true));
        refused("grid without guess of the mean reversion",
                s -> s.calibration(type).compute(END, v, filled(3, 2, 0.5), false));
        refused("columns of the grid", s -> s.calibration(type).compute(END, v, filled(2, 3, 0.5), true));
        refused("rows of the grid", s -> s.calibration(type).compute(END, v, filled(2, 2, 0.5), true));
        refused("parametric without guess of the mean reversion",
                s -> s.calibration(type).computeParametric(END, v, filled(3, 2, 0.5), false));
        refused("columns of the parameters",
                s -> s.calibration(type).computeParametric(END, v, filled(2, 3, 0.5), true));
        refused("rows of the parameters",
                s -> s.calibration(type).computeParametric(END, v, filled(2, 2, 0.5), true));
        check.assertNoDifference();
    }
}
