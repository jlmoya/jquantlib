/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.STRIKE_SPREADS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.months;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.quotes;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.years;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.experimental.volatility.ZabrSwaptionVolatilityCube;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Period;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The ZABR volatility cube for swaptions. Reference:
 * {@code migration-harness/cpp/probes/experimental/volatility/zabr_cube_probe.cpp}.
 */
public class ZabrSwaptionVolatilityCubeReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/volatility/zabr_cube");
    private static final double TIGHT = 1e-12;

    private final ReferenceCheck check = new ReferenceCheck();

    private final List<Period> optionTenors = Arrays.asList(years(1), years(10), years(30));
    private final List<Period> swapTenors = Arrays.asList(years(2), years(10), years(30));
    private Evaluation kernel = Evaluation.ShortMaturityLognormal;
    private VolatilityType type = VolatilityType.ShiftedLognormal;
    private double shift = 0.0;
    private boolean atmCalibrated = true;
    private boolean fixed = true;
    private int flags = 5;
    private boolean useMaxError = false;
    private boolean backwardFlat = false;
    private double maxErrorTolerance = 1.0;

    private static JSONObject reference(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private ZabrSwaptionVolatilityCube cube() {
        final double[][] guess = new double[9][];
        for (int i = 0; i < 9; i++) {
            guess[i] = new double[] {type == VolatilityType.Normal ? 0.02 : 0.035 - 0.001 * i, 0.5 + 0.01 * i,
                    0.4 - 0.02 * i, -0.02 * i, 1.0 - 0.03 * i};
        }
        final boolean[] isFixed = new boolean[flags];
        Arrays.fill(isFixed, fixed);
        isFixed[1] = true;
        if (flags > 4) {
            isFixed[4] = true;
        }
        final SwaptionVolatilityMarket market = new SwaptionVolatilityMarket();
        return new ZabrSwaptionVolatilityCube(
                SwaptionVolatilityMarket.handle(SwaptionVolatilityMarket.atmVolatilities(type, shift)), optionTenors,
                swapTenors, STRIKE_SPREADS, market.volSpreads, market.swapIndexBase, market.shortSwapIndexBase, false,
                quotes(guess), isFixed, atmCalibrated, kernel, null, maxErrorTolerance, null, Constants.NULL_REAL,
                useMaxError, 50, backwardFlat, 0.0001);
    }

    private static double[] row(final Matrix m, final int i) {
        final double[] row = new double[m.columns()];
        for (int j = 0; j < row.length; j++) {
            row[j] = m.get(i, j);
        }
        return row;
    }

    private void compare(final String what, final Object cpp, final double tolerance, final Supplier<Matrix> f) {
        if (cpp instanceof String) {
            check.error(what, cpp, f::get);
            return;
        }
        final JSONArray rows = (JSONArray) cpp;
        for (int i = 0; i < rows.length(); i++) {
            final int row = i;
            check.values(what + " " + i, rows.get(i), tolerance, () -> row(f.get(), row));
        }
        check.same(what + " rows", rows.length(), () -> f.get().rows());
    }

    private void volatilities(final String what, final JSONArray cpp, final double tolerance,
            final ZabrSwaptionVolatilityCube cube) {
        int n = 0;
        for (final double t : new double[] {0.05, 1.0, 1.5, 3.0, 7.0, 10.2, 25.0}) {
            for (final double l : new double[] {1.0, 2.0, 4.0, 10.0, 20.0}) {
                for (final double k : new double[] {0.025, 0.045, 0.05, 0.08}) {
                    final Object expected = cpp.get(n++);
                    final String point = what + " volatility " + t + " " + l + " " + k;
                    if (expected instanceof String) {
                        check.error(point, expected, () -> cube.volatility(t, l, k, true));
                    } else {
                        check.value(point, expected, tolerance, () -> cube.volatility(t, l, k, true));
                    }
                }
            }
        }
    }

    private void compare(final String name, final double tolerance) {
        final JSONObject cpp = reference(name);
        final ZabrSwaptionVolatilityCube cube = cube();
        compare(name + " sparse", cpp.get("sparse"), tolerance, cube::sparseSabrParameters);
        volatilities(name, cpp.getJSONArray("volatility"), tolerance, cube);
        if (cpp.has("dense")) {
            compare(name + " dense", cpp.get("dense"), tolerance, cube::denseSabrParameters);
        }
        if (atmCalibrated) {
            compare(name + " at the money", cpp.get("atmCalibrated"), tolerance, cube::volCubeAtmCalibrated);
        }
    }

    @Test
    public void kernelsAndInterpolation() {
        compare("lognormal kernel", TIGHT);
        kernel = Evaluation.ShortMaturityNormal;
        compare("normal kernel", TIGHT);
        type = VolatilityType.Normal;
        // in C++ the errors of the fit move by 2.9e-10 for a change of the rate by one unit in the last place
        compare("normal volatilities", 3e-10);
        type = VolatilityType.ShiftedLognormal;
        kernel = Evaluation.ShortMaturityLognormal;
        atmCalibrated = false;
        backwardFlat = true;
        compare("backward flat", TIGHT);
        backwardFlat = false;
        compare("sparse parameters only", TIGHT);
        check.assertNoDifference();
    }

    @Test
    public void tenors() {
        swapTenors.set(1, months(120));
        compare("swap tenor in months", TIGHT);
        swapTenors.set(1, years(10));
        optionTenors.set(2, years(40));
        compare("option tenor after the last volatility", TIGHT);
        check.assertNoDifference();
    }

    @Test
    public void calibration() {
        fixed = false;
        // in C++ the parameters move by 4.1e-10 for a change of the rate by one unit in the last place
        compare("calibrated", 4.2e-10);
        fixed = true;
        maxErrorTolerance = 1e-5;
        compare("tolerance exceeded", TIGHT);
        useMaxError = true;
        compare("maximum error exceeded", TIGHT);
        useMaxError = false;
        maxErrorTolerance = 1.0;
        flags = 4;
        compare("four fixed flags", TIGHT);
        check.assertNoDifference();
    }

    @Test
    public void shiftIsRefusedByTheSmiles() {
        shift = 0.02;
        compare("shifted", TIGHT);
        atmCalibrated = false;
        compare("shifted, sparse parameters only", TIGHT);
        check.assertNoDifference();
    }

    private void recalibrated(final String what, final JSONObject cpp, final ZabrSwaptionVolatilityCube cube) {
        compare(what + " sparse", cpp.get("sparse"), TIGHT, cube::sparseSabrParameters);
        volatilities(what, cpp.getJSONArray("volatility"), TIGHT, cube);
    }

    @Test
    public void recalibration() {
        for (final String name : new String[] {"recalibration", "recalibration, sparse parameters only"}) {
            atmCalibrated = name.equals("recalibration");
            final JSONObject cpp = reference(name);
            final ZabrSwaptionVolatilityCube cube = cube();
            check.error(name + " before the calculation", cpp.get("notFound"), () -> cube.recalibration(0.6, years(5)));
            cube.sparseSabrParameters();
            check.error(name + " wrong size", cpp.get("wrongSize"),
                    () -> cube.recalibration(new double[] {0.6, 0.7}, years(10)));
            check.error(name + " wrong lengths", cpp.get("wrongLengths"),
                    () -> cube.recalibration(Arrays.asList(years(1)), new double[] {0.6, 0.7}, years(10)));
            cube.recalibration(0.6, years(10));
            recalibrated(name + " one", cpp.getJSONObject("one"), cube);
            cube.recalibration(new double[] {0.55, 0.6, 0.65}, years(2));
            recalibrated(name + " several", cpp.getJSONObject("several"), cube);
            cube.recalibration(Arrays.asList(years(2), years(20)), new double[] {0.5, 0.7}, years(30));
            recalibrated(name + " interpolated", cpp.getJSONObject("interpolated"), cube);
            cube.updateAfterRecalibration();
            recalibrated(name + " updated", cpp.getJSONObject("updated"), cube);
            cube.update();
            recalibrated(name + " again", cpp.getJSONObject("again"), cube);
        }
        check.assertNoDifference();
    }

    @Test
    public void errorsOfOneSection() {
        final JSONObject cpp = reference("section errors");
        atmCalibrated = false;
        maxErrorTolerance = 0.05;
        final ZabrSwaptionVolatilityCube cube = cube();
        cube.sparseSabrParameters();
        check.error("section", cpp.get("section"), () -> cube.recalibration(0.9, years(10)));
        useMaxError = true;
        final ZabrSwaptionVolatilityCube cubeMax = cube();
        cubeMax.sparseSabrParameters();
        check.error("section, maximum error", cpp.get("sectionMax"), () -> cubeMax.recalibration(0.9, years(10)));
        check.assertNoDifference();
    }
}
