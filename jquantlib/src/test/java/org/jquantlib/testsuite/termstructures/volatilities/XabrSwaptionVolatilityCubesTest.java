/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.NoArbSabrSwaptionVolatilityCube;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.experimental.volatility.ZabrSwaptionVolatilityCube;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityDiscrete;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.volatilities.swaption.XabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * SABR, no-arbitrage SABR and ZABR swaption cubes, calibrated in one pass and in two, mostly with fixed parameters, so
 * that no optimizer stands between the input and the result. Reference: {@code migration-harness/cpp/probes/termstructures/volatility/xabr_swaption_cubes_probe.cpp}.
 */
public class XabrSwaptionVolatilityCubesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/xabr_swaption_cubes");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static final class Market {
        private List<Period> optionTenors = new ArrayList<>(List.of(years(1), years(3), years(7)));
        private List<Period> swapTenors = new ArrayList<>(List.of(months(12), years(5), years(10)));
        private List<Double> strikes = new ArrayList<>(List.of(-0.02, -0.01, 0.0, 0.005, 0.02));
        private List<List<SimpleQuote>> spreads = new ArrayList<>();
        private final List<List<SimpleQuote>> guess = new ArrayList<>();
        private final SwaptionVolatilityMatrix atm;
        private final Handle<SwaptionVolatilityStructure> atmHandle;
        private SwapIndex longIndex;
        private SwapIndex shortIndex;
        private double tolerance = 1.0;
        private boolean[] fixed;
        private boolean atmCalibrated;
        private boolean backwardFlat;
        private boolean maxError;
        private boolean singlePass;
        private double cutoffStrike = 0.0001;
        private EndCriteria endCriteria;

        private Market(final int parameters) {
            this(parameters, VolatilityType.ShiftedLognormal, 0.0);
        }

        private Market(final int parameters, final VolatilityType type, final double shift) {
            fixed = new boolean[parameters];
            Arrays.fill(fixed, true);
            final Handle<YieldTermStructure> curve = new Handle<>(
                    new FlatForward(0, new Target(), 0.035, new Actual365Fixed()));
            longIndex = new EuriborSwapIsdaFixA(years(2), curve);
            shortIndex = new EuriborSwapIsdaFixA(years(1), curve);
            final double scale = type == VolatilityType.Normal ? 0.035 : 1.0;
            final Matrix vols = new Matrix(4, 4);
            final Matrix shifts = new Matrix(4, 4).fill(shift);
            for (int i = 0; i < 4; ++i) {
                for (int j = 0; j < 4; ++j) {
                    vols.set(i, j, scale * (0.2 - 0.01 * i - 0.007 * j + 0.0015 * i * j));
                }
            }
            atm = new SwaptionVolatilityMatrix(new Target(), BusinessDayConvention.Following,
                    List.of(years(1), years(2), years(4), years(7)), List.of(years(1), years(2), years(5), years(10)),
                    vols, new Actual365Fixed(), false, type, shifts);
            atmHandle = new Handle<>(atm);
            for (int i = 0; i < 9; ++i) {
                final List<SimpleQuote> row = new ArrayList<>();
                for (final double s : new double[] { 0.06, 0.02, 0.0, -0.002, 0.011 }) {
                    row.add(new SimpleQuote(scale * s * (1.0 - 0.05 * i)));
                }
                spreads.add(row);
                final double[] p = { 0.04 + 0.002 * i, 0.5 + 0.02 * i, 0.4 - 0.01 * i, -0.2 + 0.03 * i,
                    0.8 + 0.05 * i };
                final List<SimpleQuote> guesses = new ArrayList<>();
                for (int k = 0; k < parameters; ++k) {
                    guesses.add(new SimpleQuote(p[k]));
                }
                guess.add(guesses);
            }
        }

        private static List<List<Handle<Quote>>> handles(final List<List<SimpleQuote>> quotes) {
            final List<List<Handle<Quote>>> result = new ArrayList<>();
            for (final List<SimpleQuote> row : quotes) {
                final List<Handle<Quote>> handles = new ArrayList<>();
                row.forEach(q -> handles.add(new Handle<Quote>(q)));
                result.add(handles);
            }
            return result;
        }

        private SabrSwaptionVolatilityCube sabr() {
            return sabr(atmHandle);
        }

        private SabrSwaptionVolatilityCube sabr(final Handle<SwaptionVolatilityStructure> surface) {
            return new SabrSwaptionVolatilityCube(surface, optionTenors, swapTenors, strikes, handles(spreads),
                    longIndex, shortIndex, false, handles(guess), fixed, atmCalibrated, endCriteria, tolerance, null,
                    Constants.NULL_REAL, maxError, 50, backwardFlat, cutoffStrike, singlePass);
        }

        private NoArbSabrSwaptionVolatilityCube noArbitrage() {
            return new NoArbSabrSwaptionVolatilityCube(atmHandle, optionTenors, swapTenors, strikes, handles(spreads),
                    longIndex, shortIndex, false, handles(guess), fixed, atmCalibrated, endCriteria, tolerance, null,
                    Constants.NULL_REAL, maxError, 50, backwardFlat, cutoffStrike, singlePass);
        }

        private ZabrSwaptionVolatilityCube zabr(final Evaluation evaluation) {
            return new ZabrSwaptionVolatilityCube(atmHandle, optionTenors, swapTenors, strikes, handles(spreads),
                    longIndex, shortIndex, false, handles(guess), fixed, atmCalibrated, evaluation, endCriteria,
                    tolerance, null, Constants.NULL_REAL, maxError, 50, backwardFlat, cutoffStrike, singlePass);
        }

        private ZabrSwaptionVolatilityCube zabr() {
            return zabr(Evaluation.ShortMaturityLognormal);
        }

        private XabrSwaptionVolatilityCube cube() {
            return guess.get(0).size() == 4 ? sabr() : zabr();
        }
    }

    private static double[] rows(final Matrix m) {
        final double[] result = new double[m.rows() * m.columns()];
        for (int i = 0; i < m.rows(); ++i) {
            for (int j = 0; j < m.columns(); ++j) {
                result[i * m.columns() + j] = m.get(i, j);
            }
        }
        return result;
    }

    private static double[] volatilities(final XabrSwaptionVolatilityCube cube) {
        final double[] result = new double[32];
        int i = 0;
        for (final double t : new double[] { 0.5, 1.7, 5.0, 9.0 }) {
            for (final double length : new double[] { 0.5, 1.0, 3.0, 12.0 }) {
                for (final double k : new double[] { 0.02, 0.05 }) {
                    result[i++] = cube.volatility(t, length, k, true);
                }
            }
        }
        return result;
    }

    private void described(final String name, final JSONObject cpp, final Market market) {
        described(name, cpp, market.cube(), market.atmCalibrated || market.singlePass, Tolerance.TIGHT_REL);
    }

    private void described(final String name, final JSONObject cpp, final XabrSwaptionVolatilityCube cube,
            final boolean dense, final double tolerance) {
        check.values(name + ", sparse", cpp.get("sparse"), tolerance, () -> rows(cube.sparseSabrParameters()));
        if (dense) {
            check.values(name + ", dense", cpp.get("dense"), tolerance, () -> rows(cube.denseSabrParameters()));
            check.values(name + ", atm calibrated", cpp.get("atm calibrated"),
                    () -> rows(cube.volCubeAtmCalibrated()));
        }
        check.values(name + ", market", cpp.get("market"), () -> rows(cube.marketVolCube()));
        check.values(name + ", volatilities", cpp.get("volatilities"), tolerance, () -> volatilities(cube));
    }

    @Test
    public void cubes() {
        for (final int parameters : new int[] { 4, 5 }) {
            for (final boolean atmCalibrated : new boolean[] { false, true }) {
                for (final boolean backwardFlat : new boolean[] { false, true }) {
                    final Market market = new Market(parameters);
                    market.atmCalibrated = atmCalibrated;
                    market.backwardFlat = backwardFlat;
                    final String name = (parameters == 4 ? "sabr" : "zabr") + (atmCalibrated ? ", atm calibrated" : "")
                            + (backwardFlat ? ", backward flat" : "");
                    described(name, expected(name), market);
                }
            }
        }
        check.assertNoDifference();
    }

    private void kernel(final String name, final Evaluation evaluation) {
        final JSONObject cpp = expected("zabr kernel " + name);
        final ZabrSwaptionVolatilityCube cube = new Market(5).zabr(evaluation);
        check.values(name + ", sparse", cpp.get("sparse"), () -> rows(cube.sparseSabrParameters()));
        check.values(name + ", volatility", cpp.get("volatility"), () -> new double[] {
            cube.volatility(1.7, 3.0, 0.02, true), cube.volatility(5.0, 7.0, 0.05, true) });
    }

    @Test
    public void fitsWithTheEvaluationOfTheSmile() {
        kernel("short maturity lognormal", Evaluation.ShortMaturityLognormal);
        kernel("short maturity normal", Evaluation.ShortMaturityNormal);
        kernel("local volatility", Evaluation.LocalVolatility);
        check.assertNoDifference();
    }

    @Test
    public void normalAndShiftedSurfacesAtTheMoney() {
        final JSONObject cpp = expected("other volatility types");
        described("normal", cpp.getJSONObject("normal"), new Market(5, VolatilityType.Normal, 0.0));
        final Market shifted = new Market(5, VolatilityType.ShiftedLognormal, 0.01);
        final ZabrSwaptionVolatilityCube cube = shifted.zabr();
        check.values("shifted, sparse", cpp.get("shifted, sparse"), () -> rows(cube.sparseSabrParameters()));
        check.error("shifted, volatility", cpp.get("shifted, volatility"), () -> cube.volatility(1.7, 3.0, 0.02, true));
        shifted.atmCalibrated = true;
        check.error("shifted, atm calibrated", cpp.get("shifted, atm calibrated"),
                () -> shifted.zabr().sparseSabrParameters());
        final Market sabr = new Market(4, VolatilityType.ShiftedLognormal, 0.01);
        sabr.atmCalibrated = true;
        described("sabr shifted", cpp.getJSONObject("sabr shifted"), sabr);
        final Market sabrNormal = new Market(4, VolatilityType.Normal, 0.0);
        sabrNormal.atmCalibrated = true;
        described("sabr normal", cpp.getJSONObject("sabr normal"), sabrNormal);
        check.assertNoDifference();
    }

    private void singlePass(final String name, final Market market) {
        singlePass(name, market, market::cube, Tolerance.TIGHT_REL);
    }

    private void singlePass(final String name, final Market market, final Supplier<XabrSwaptionVolatilityCube> cube,
            final double tolerance) {
        market.singlePass = true;
        for (final boolean atmCalibrated : new boolean[] { false, true }) {
            market.atmCalibrated = atmCalibrated;
            final String full = "single pass, " + name + (atmCalibrated ? ", atm calibrated" : "");
            described(full, expected(full), cube.get(), true, tolerance);
        }
    }

    @Test
    public void oneCalibrationInsteadOfTwo() {
        singlePass("sabr", new Market(4));
        final Market flat = new Market(4);
        flat.backwardFlat = true;
        singlePass("sabr backward flat", flat);
        final Market cut = new Market(4, VolatilityType.ShiftedLognormal, 0.01);
        cut.cutoffStrike = 0.03;
        singlePass("sabr shifted", cut);
        singlePass("sabr normal", new Market(4, VolatilityType.Normal, 0.0));
        final Market one = new Market(4);
        one.strikes = List.of(0.0);
        one.spreads.replaceAll(row -> row.subList(1, 2));
        singlePass("one strike", one);
        singlePass("zabr", new Market(5));
        singlePass("zabr normal", new Market(5, VolatilityType.Normal, 0.0));
        final Market small = new Market(4);
        small.strikes = List.of(-0.01, 0.0, 0.005);
        small.spreads.replaceAll(row -> row.subList(1, 4));
        singlePass("no arbitrage", small, small::noArbitrage, Tolerance.TIGHT_REL);
        final Market free = new Market(4);
        free.fixed = new boolean[] { false, true, false, false };
        // C++'s own fits move by up to 5.9e-11 (relative) when the spreads change in the last bit
        singlePass("sabr fitted", free, free::cube, 1.0e-10);
        check.assertNoDifference();
    }

    @Test
    public void aRecalibrationInOnePassIsKept() {
        final JSONObject cpp = expected("single pass, recalibration");
        final Market market = new Market(4);
        market.singlePass = true;
        for (final boolean atmCalibrated : new boolean[] { false, true }) {
            market.atmCalibrated = atmCalibrated;
            final String suffix = atmCalibrated ? ", atm calibrated" : "";
            final SabrSwaptionVolatilityCube cube = market.sabr();
            cube.recalibration(new double[] { 0.6, 0.65, 0.75 }, years(5));
            sparse("recalibrated" + suffix, cpp, cube);
            check.values("recalibrated, dense" + suffix, cpp.get("recalibrated, dense" + suffix),
                    () -> rows(cube.denseSabrParameters()));
            check.values("recalibrated, market" + suffix, cpp.get("recalibrated, market" + suffix),
                    () -> rows(cube.volCubeAtmCalibrated()));
            market.spreads.get(4).get(1).setValue(0.03);
            cube.updateAfterRecalibration();
            sparse("updated" + suffix, cpp, cube);
            market.spreads.get(4).get(1).setValue(0.02);
        }
        check.assertNoDifference();
    }

    private void refusedInOnePass(final String what, final Market market) {
        market.singlePass = true;
        check.error(what, expected("single pass, refused").get(what), () -> market.cube().sparseSabrParameters());
    }

    @Test
    public void refusedInOnePass() {
        final JSONObject cpp = expected("single pass, refused");
        for (final boolean maxError : new boolean[] { false, true }) {
            final Market market = new Market(4);
            market.atmCalibrated = true;
            market.tolerance = 0.001;
            market.maxError = maxError;
            refusedInOnePass(maxError ? "max error" : "tolerance", market);
        }
        final Market iterations = new Market(4);
        iterations.atmCalibrated = true;
        iterations.fixed[0] = false;
        iterations.endCriteria = new EndCriteria(3, 2, 1e-8, 1e-8, 1e-8);
        refusedInOnePass("max iterations", iterations);
        final Market options = new Market(4);
        options.optionTenors.set(2, years(5));
        refusedInOnePass("option times", options);
        final Market swaps = new Market(4);
        swaps.swapTenors.set(2, years(7));
        refusedInOnePass("swap lengths", swaps);

        final Market shifted = new Market(5, VolatilityType.ShiftedLognormal, 0.01);
        shifted.singlePass = true;
        check.same("zabr shifted", cpp.get("zabr shifted"), () -> {
            shifted.zabr().sparseSabrParameters();
            return "no error";
        });
        shifted.atmCalibrated = true;
        refusedInOnePass("zabr shifted, atm calibrated", shifted);

        final Handle<SwaptionVolatilityStructure> constant = new Handle<>(new ConstantSwaptionVolatility(0,
                new Target(), BusinessDayConvention.Following, 0.2, new Actual365Fixed()));
        for (final boolean singlePass : new boolean[] { false, true }) {
            final Market market = new Market(4);
            market.singlePass = singlePass;
            market.atmCalibrated = !singlePass;
            final String what = singlePass ? "no pillars, single pass" : "no pillars";
            check.error(what, cpp.get(what), () -> market.sabr(constant).sparseSabrParameters());
        }

        final Market section = new Market(4);
        section.singlePass = true;
        section.atmCalibrated = true;
        section.tolerance = 0.5;
        final SabrSwaptionVolatilityCube cube = section.sabr();
        check.error("section tolerance", cpp.get("section tolerance"), () -> cube.recalibration(0.01, years(5)));
        check.assertNoDifference();
    }

    /** C++ has a matrix without rows too. */
    @Test
    public void denseParametersOfASparseCube() {
        final Matrix dense = new Market(4).sabr().denseSabrParameters();
        assertEquals(0, dense.rows() * dense.columns());
    }

    @Test
    public void aRecalibrationIsKept() {
        final JSONObject cpp = expected("recalibration");
        final Market market = new Market(4);
        final SabrSwaptionVolatilityCube cube = market.sabr();
        check.same("too early", cpp.get("too early"), () -> {
            cube.recalibration(0.7, years(5));
            return "no error";
        });
        sparse("sparse", cpp, cube);
        cube.recalibration(0.7, months(60));
        sparse("recalibrated", cpp, cube);
        cube.recalibration(new double[] { 0.6, 0.65, 0.75 }, years(1));
        cube.recalibration(List.of(years(2), years(5)), new double[] { 0.3, 0.45 }, years(10));
        sparse("again", cpp, cube);
        System.gc();
        market.spreads.get(0).get(0).setValue(0.05);
        sparse("after a new spread", cpp, cube);
        new Settings().setEvaluationDate(TODAY.add(200));
        sparse("at a later date", cpp, cube);
        market.guess.get(4).get(0).setValue(0.05);
        sparse("after a new guess", cpp, cube);
        new Settings().setEvaluationDate(TODAY.clone());
        check.error("beta size", cpp.get("beta size"),
                () -> cube.recalibration(new double[] { 0.6, 0.65 }, years(1)));
        check.error("beta size of terms", cpp.get("beta size of terms"),
                () -> cube.recalibration(List.of(years(2)), new double[] { 0.3, 0.45 }, years(10)));
        check.error("no such tenor", cpp.get("no such tenor"), () -> cube.recalibration(0.7, years(4)));
        market.atmCalibrated = true;
        final SabrSwaptionVolatilityCube dense = market.sabr();
        dense.sparseSabrParameters();
        dense.recalibration(0.7, years(5));
        check.values("dense, recalibrated", cpp.get("dense, recalibrated"), () -> rows(dense.denseSabrParameters()));
        dense.updateAfterRecalibration();
        check.values("dense, updated", cpp.get("dense, updated"), () -> rows(dense.denseSabrParameters()));
        final Market five = new Market(5);
        five.atmCalibrated = true;
        final ZabrSwaptionVolatilityCube zabr = five.zabr();
        zabr.sparseSabrParameters();
        zabr.recalibration(0.7, years(5));
        check.values("zabr dense, recalibrated", cpp.get("zabr dense, recalibrated"),
                () -> rows(zabr.denseSabrParameters()));
        check.assertNoDifference();
    }

    private void sparse(final String name, final JSONObject cpp, final XabrSwaptionVolatilityCube cube) {
        check.values(name, cpp.get(name), () -> rows(cube.sparseSabrParameters()));
    }

    @Test
    public void refusedFits() {
        final JSONObject cpp = expected("refused fits");
        for (final int parameters : new int[] { 4, 5 }) {
            final String prefix = parameters == 4 ? "" : "zabr ";
            for (final boolean maxError : new boolean[] { false, true }) {
                final String suffix = maxError ? ", max error" : "";
                final Market market = new Market(parameters);
                market.maxError = maxError;
                market.tolerance = 0.001;
                final String global = prefix + "tolerance" + suffix;
                check.error(global, cpp.get(global), () -> market.cube().sparseSabrParameters());
                market.tolerance = 0.5;
                final XabrSwaptionVolatilityCube cube = market.cube();
                cube.sparseSabrParameters();
                final String section = prefix + "section tolerance" + suffix;
                check.error(section, cpp.get(section), () -> cube.recalibration(0.01, years(5)));
            }
            final Market market = new Market(parameters);
            market.fixed[0] = false;
            market.endCriteria = new EndCriteria(3, 2, 1e-8, 1e-8, 1e-8);
            check.error(prefix + "max iterations", cpp.get(prefix + "max iterations"),
                    () -> market.cube().sparseSabrParameters());
        }
        final Market market = new Market(5);
        market.fixed = new boolean[] { true, true, true, true };
        check.error("four flags", cpp.get("four flags"), () -> market.zabr().sparseSabrParameters());
        check.assertNoDifference();
    }

    private void refused(final String what, final JSONObject cpp, final Consumer<Market> change) {
        final Market market = new Market(4);
        change.accept(market);
        check.error(what, cpp.get(what), () -> market.sabr().sparseSabrParameters());
    }

    @Test
    public void refusedCubes() {
        final JSONObject cpp = expected("refused cubes");
        refused("strikes", cpp, m -> m.strikes.set(3, -0.005));
        refused("no spreads", cpp, m -> m.spreads.clear());
        refused("rows of spreads", cpp, m -> m.spreads.remove(8));
        refused("columns of spreads", cpp, m -> m.spreads.get(1).remove(4));
        refused("indexes", cpp, m -> {
            final SwapIndex index = m.longIndex;
            m.longIndex = m.shortIndex;
            m.shortIndex = index;
        });
        refused("no strikes", cpp, m -> {
            m.strikes.clear();
            m.spreads.forEach(List::clear);
        });
        refused("first option tenor", cpp, m -> m.optionTenors.set(0, new Period(0, TimeUnit.Days)));
        refused("option tenors", cpp, m -> m.optionTenors.set(2, months(36)));
        refused("first swap tenor", cpp, m -> m.swapTenors.set(0, years(-1)));
        refused("swap tenors", cpp, m -> m.swapTenors.set(1, months(12)));
        refused("one option tenor", cpp, m -> {
            m.optionTenors = m.optionTenors.subList(0, 1);
            m.spreads = m.spreads.subList(0, 3);
        });
        refused("one swap tenor", cpp, m -> {
            m.swapTenors = m.swapTenors.subList(0, 1);
            m.spreads = m.spreads.subList(0, 3);
        });
        final Market far = new Market(4);
        far.swapTenors.set(2, years(20));
        final SabrSwaptionVolatilityCube beyond = far.sabr();
        far.atm.disableExtrapolation();
        check.error("beyond the surface at the money", cpp.get("beyond the surface at the money"),
                beyond::sparseSabrParameters);
        final Market one = new Market(4);
        one.strikes = one.strikes.subList(0, 1);
        one.spreads.replaceAll(row -> row.subList(0, 1));
        check.error("one strike", cpp.get("one strike"),
                () -> new InterpolatedSwaptionVolatilityCube(new Handle<SwaptionVolatilityStructure>(one.atm),
                        one.optionTenors, one.swapTenors, one.strikes, Market.handles(one.spreads), one.longIndex,
                        one.shortIndex, false).volatility(1.7, 3.0, 0.02, true));
        check.error("first option date", cpp.get("first option date"), () -> matrix(0, 100));
        check.error("option dates", cpp.get("option dates"), () -> matrix(100, 100));
        check.assertNoDifference();
    }

    private static SwaptionVolatilityMatrix matrix(final int first, final int second) {
        return new SwaptionVolatilityMatrix(TODAY, new Target(), BusinessDayConvention.Following,
                List.of(TODAY.add(first), TODAY.add(second)), SwaptionVolatilityDiscrete.FromDates.Marker,
                List.of(years(1), years(2)), new Matrix(2, 2).fill(0.2), new Actual365Fixed(), false,
                VolatilityType.ShiftedLognormal, new Matrix(2, 2));
    }
}
