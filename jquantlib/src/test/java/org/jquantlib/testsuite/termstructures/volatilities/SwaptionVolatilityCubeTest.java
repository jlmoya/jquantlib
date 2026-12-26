/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.ATM_OPTION_TENORS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.ATM_SWAP_TENORS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.OPTION_TENORS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.STRIKE_SPREADS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.SWAP_TENORS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.VOL_SPREADS;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.parametersGuess;
import static org.jquantlib.testsuite.termstructures.volatilities.SwaptionVolatilityMarket.years;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrSwaptionVolatilityCube;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SpreadedSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityCube;
import org.jquantlib.termstructures.yieldcurves.ZeroCurve;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

/** C++ {@code test-suite/swaptionvolatilitycube.cpp}. */
public class SwaptionVolatilityCubeTest {

    private final SwaptionVolatilityMarket vars = new SwaptionVolatilityMarket();
    private final Handle<SwaptionVolatilityStructure> atmVolMatrix = SwaptionVolatilityMarket.handle(
            SwaptionVolatilityMarket.atmVolatilities(VolatilityType.ShiftedLognormal, 0.0));
    private final Handle<SwaptionVolatilityStructure> normalVolMatrix =
            SwaptionVolatilityMarket.handle(SwaptionVolatilityMarket.atmVolatilities(VolatilityType.Normal, 0.0));

    private InterpolatedSwaptionVolatilityCube interpolatedCube() {
        return new InterpolatedSwaptionVolatilityCube(atmVolMatrix, OPTION_TENORS, SWAP_TENORS, STRIKE_SPREADS,
                vars.volSpreads, vars.swapIndexBase, vars.shortSwapIndexBase, false);
    }

    private SabrSwaptionVolatilityCube sabrCube(final Handle<SwaptionVolatilityStructure> atm) {
        return new SabrSwaptionVolatilityCube(atm, OPTION_TENORS, SWAP_TENORS, STRIKE_SPREADS, vars.volSpreads,
                vars.swapIndexBase, vars.shortSwapIndexBase, false, parametersGuess(0.2, 0.5, 0.4, 0.0),
                new boolean[4], true);
    }

    private ZabrSwaptionVolatilityCube zabrCube(final Handle<SwaptionVolatilityStructure> atm, final double gamma,
            final boolean gammaIsFixed, final Evaluation kernel) {
        return new ZabrSwaptionVolatilityCube(atm, OPTION_TENORS, SWAP_TENORS, STRIKE_SPREADS, vars.volSpreads,
                vars.swapIndexBase, vars.shortSwapIndexBase, false, parametersGuess(0.2, 0.5, 0.4, 0.0, gamma),
                new boolean[] {false, true, false, false, gammaIsFixed}, true, kernel);
    }

    private ZabrSwaptionVolatilityCube zabrCube(final double gamma) {
        return zabrCube(atmVolMatrix, gamma, true, Evaluation.ShortMaturityLognormal);
    }

    /** The at-the-money volatilities, always compared with those of the lognormal matrix. */
    private void makeAtmVolTest(final SwaptionVolatilityCube volCube, final double tolerance) {
        for (final Period option : ATM_OPTION_TENORS) {
            for (final Period swap : ATM_SWAP_TENORS) {
                final double strike = volCube.atmStrike(option, swap);
                assertEquals("atm vol, option " + option + ", swap " + swap,
                        atmVolMatrix.currentLink().volatility(option, swap, strike, true),
                        volCube.volatility(option, swap, strike, true), tolerance);
            }
        }
    }

    private void makeVolSpreadsTest(final SwaptionVolatilityCube volCube, final double tolerance) {
        for (int i = 0; i < OPTION_TENORS.size(); i++) {
            for (int j = 0; j < SWAP_TENORS.size(); j++) {
                final Period option = OPTION_TENORS.get(i);
                final Period swap = SWAP_TENORS.get(j);
                final double atmStrike = volCube.atmStrike(option, swap);
                final double atmVol = atmVolMatrix.currentLink().volatility(option, swap, atmStrike, true);
                for (int k = 0; k < STRIKE_SPREADS.size(); k++) {
                    final double vol = volCube.volatility(option, swap, atmStrike + STRIKE_SPREADS.get(k), true);
                    assertEquals("vol spread, option " + option + ", swap " + swap + ", strike spread "
                            + STRIKE_SPREADS.get(k), VOL_SPREADS[i * SWAP_TENORS.size() + j][k], vol - atmVol,
                            tolerance);
                }
            }
        }
    }

    /** A cube made before the evaluation date changes gives the volatilities of one made after the change. */
    private static void makeObservabilityTest(final Supplier<SwaptionVolatilityCube> cube) {
        final SwaptionVolatilityCube before = cube.get();
        final Settings settings = new Settings();
        final Date referenceDate = settings.evaluationDate().clone();
        settings.setEvaluationDate(SwaptionVolatilityMarket.CALENDAR.advance(referenceDate,
                new Period(1, TimeUnit.Days), SwaptionVolatilityMarket.OPTION_BDC));
        final SwaptionVolatilityCube after = cube.get();
        for (final Period option : OPTION_TENORS) {
            for (final Period swap : SWAP_TENORS) {
                for (final double spread : STRIKE_SPREADS) {
                    assertEquals("option " + option + ", swap " + swap + ", strike " + (0.03 + spread),
                            before.volatility(option, swap, 0.03 + spread, false),
                            after.volatility(option, swap, 0.03 + spread, false), 1e-14);
                }
            }
        }
        settings.setEvaluationDate(referenceDate);
    }

    @Test
    public void testSabrNormalVolatility() {
        makeAtmVolTest(sabrCube(normalVolMatrix), 7.0e-4);
    }

    private static int findRow(final Matrix matrix, final double optionTime, final double swapLength) {
        for (int row = 0; row < matrix.rows(); ++row) {
            if (Closeness.isCloseEnough(matrix.get(row, 0), swapLength)
                    && Closeness.isCloseEnough(matrix.get(row, 1), optionTime)) {
                return row;
            }
        }
        throw new AssertionError("parameter row not found");
    }

    private static double[] parameters(final Matrix matrix, final int row) {
        return new double[] {matrix.get(row, 2), matrix.get(row, 3), matrix.get(row, 4), matrix.get(row, 5)};
    }

    @Test
    public void testSabrNormalTwoPassUsesStrikeSpreadMoneyness() {
        final Date today = new Settings().evaluationDate().clone();
        final int[] tenors = {1, 5, 15, 70};
        final Date[] dates = new Date[tenors.length + 1];
        dates[0] = today;
        for (int i = 0; i < tenors.length; ++i) {
            dates[i + 1] = SwaptionVolatilityMarket.CALENDAR.advance(today, years(tenors[i]));
        }
        final Handle<YieldTermStructure> termStructure = new Handle<>(new ZeroCurve(dates,
                new double[] {0.01, 0.015, 0.025, 0.035, 0.045}, new Actual365Fixed(),
                SwaptionVolatilityMarket.CALENDAR));
        final SwapIndex swapIndex = new EuriborSwapIsdaFixA(years(2), termStructure);
        final SwapIndex shortSwapIndex = new EuriborSwapIsdaFixA(years(1), termStructure);
        final Handle<SwaptionVolatilityStructure> normalAtm = SwaptionVolatilityMarket.handle(
                SwaptionVolatilityMarket.atmVolatilities(VolatilityType.Normal, 0.05, null));
        final double[][] volSpreads = new double[VOL_SPREADS.length][STRIKE_SPREADS.size()];
        for (int section = 0; section < volSpreads.length; ++section) {
            for (int strike = 0; strike < STRIKE_SPREADS.size(); ++strike) {
                volSpreads[section][strike] = 0.03 * VOL_SPREADS[section][strike];
            }
        }
        final SabrSwaptionVolatilityCube volCube = new SabrSwaptionVolatilityCube(normalAtm, OPTION_TENORS,
                SWAP_TENORS, STRIKE_SPREADS, SwaptionVolatilityMarket.quotes(volSpreads), swapIndex, shortSwapIndex,
                false, parametersGuess(0.05, 0.5, 0.4, 0.0), new boolean[] {false, true, false, false}, true);

        final SwaptionVolatilityStructure atm = normalAtm.currentLink();
        final double targetTime = atm.timeFromReference(atm.optionDateFromTenor(years(5)));
        final double targetLength = atm.swapLength(years(5));
        final double targetForward = volCube.atmStrike(years(5), years(5));
        final double targetStrikeSpread = 0.02;
        final double targetStrike = targetForward + targetStrikeSpread;

        final Matrix sparseParameters = volCube.sparseSabrParameters();
        final double[] optionNodes = {atm.timeFromReference(atm.optionDateFromTenor(years(1))),
                atm.timeFromReference(atm.optionDateFromTenor(years(10)))};
        final double[] swapNodes = {atm.swapLength(years(2)), atm.swapLength(years(10))};
        final double[] interpolatedSpread = new double[2];
        for (int moneyness = 0; moneyness < 2; ++moneyness) {
            final double[][] cornerSpreads = new double[2][2];
            for (int i = 0; i < 2; ++i) {
                for (int j = 0; j < 2; ++j) {
                    final int row = findRow(sparseParameters, optionNodes[i], swapNodes[j]);
                    final double sourceForward = sparseParameters.get(row, 6);
                    final SabrSmileSection smile = new SabrSmileSection(optionNodes[i], sourceForward,
                            parameters(sparseParameters, row), 0.0, VolatilityType.Normal);
                    final double sourceStrike = moneyness == 1 ? sourceForward * targetStrike / targetForward
                            : sourceForward + targetStrikeSpread;
                    cornerSpreads[i][j] = smile.volatility(sourceStrike)
                            - atm.volatility(optionNodes[i], swapNodes[j], sourceForward, true);
                }
            }
            final double optionWeight = (targetTime - optionNodes[0]) / (optionNodes[1] - optionNodes[0]);
            final double swapWeight = (targetLength - swapNodes[0]) / (swapNodes[1] - swapNodes[0]);
            interpolatedSpread[moneyness] =
                    (1.0 - optionWeight) * ((1.0 - swapWeight) * cornerSpreads[0][0] + swapWeight * cornerSpreads[0][1])
                    + optionWeight * ((1.0 - swapWeight) * cornerSpreads[1][0] + swapWeight * cornerSpreads[1][1]);
        }

        final Matrix denseMarketVols = volCube.volCubeAtmCalibrated();
        final double targetAtm = atm.volatility(targetTime, targetLength, targetForward, true);
        final double actual = denseMarketVols.get(findRow(denseMarketVols, targetTime, targetLength), 6);
        assertTight(targetAtm + interpolatedSpread[0], actual, 1.0e-12);
        final double oldRatioResult = targetAtm + interpolatedSpread[1];
        assertTrue("ratio moneyness " + oldRatioResult + ", actual " + actual,
                Math.abs(actual - oldRatioResult) > 1.0e-8);
    }

    @Test
    public void testSabrAtmCalibrationWithAsymmetricSmile() {
        final List<List<Double>> shifts = new ArrayList<>();
        for (int i = 0; i < ATM_OPTION_TENORS.size(); ++i) {
            final List<Double> row = new ArrayList<>();
            for (int j = 0; j < ATM_SWAP_TENORS.size(); ++j) {
                row.add(0.001 * (i + 2 * j));
            }
            shifts.add(row);
        }
        checkAtmRecovery(SwaptionVolatilityMarket.atmVolatilities(VolatilityType.ShiftedLognormal, 1.0, shifts),
                0.045, 0.015, 0.0, 0.010, 0.030);
        checkAtmRecovery(SwaptionVolatilityMarket.atmVolatilities(VolatilityType.Normal, 0.05, null), 0.00135,
                0.00045, 0.0, 0.00030, 0.00090);
    }

    private SabrSwaptionVolatilityCube asymmetricCube(final SwaptionVolatilityStructure atmVols,
            final double[] smileSpreads, final boolean isAtmCalibrated, final double maxErrorTolerance,
            final double errorAccept, final boolean singlePass) {
        final double[][] spreads = Collections.nCopies(VOL_SPREADS.length, smileSpreads).toArray(new double[0][]);
        return new SabrSwaptionVolatilityCube(SwaptionVolatilityMarket.handle(atmVols), OPTION_TENORS, SWAP_TENORS,
                STRIKE_SPREADS, SwaptionVolatilityMarket.quotes(spreads), vars.swapIndexBase, vars.shortSwapIndexBase,
                false, parametersGuess(0.05, 0.5, 0.4, 0.0), new boolean[] {false, true, false, false},
                isAtmCalibrated, null, maxErrorTolerance, null, errorAccept, false, 50, false, 0.0001, singlePass);
    }

    private static boolean hasUnanchoredAtmNode(final SwaptionVolatilityCube cube,
            final SwaptionVolatilityStructure atmVols) {
        boolean result = false;
        for (final Period option : OPTION_TENORS) {
            for (final Period swap : SWAP_TENORS) {
                final double strike = cube.atmStrike(option, swap);
                result = result || Math.abs(cube.volatility(option, swap, strike, true)
                        - atmVols.volatility(option, swap, strike, true)) > 1.0e-8;
            }
        }
        return result;
    }

    private void checkAtmRecovery(final SwaptionVolatilityStructure atmVols, final double... smileSpreads) {
        final boolean lognormal = atmVols.volatilityType() == VolatilityType.ShiftedLognormal;
        final SabrSwaptionVolatilityCube volCube = asymmetricCube(atmVols, smileSpreads, true, Constants.NULL_REAL,
                Constants.NULL_REAL, true);
        for (final Period option : OPTION_TENORS) {
            for (final Period swap : SWAP_TENORS) {
                final double strike = volCube.atmStrike(option, swap);
                assertEquals("atm vol, option " + option + ", swap " + swap,
                        atmVols.volatility(option, swap, strike, true),
                        volCube.volatility(option, swap, strike, true), 1.0e-10);
                assertTight(0.5, ((SabrSmileSection) volCube.smileSection(option, swap)).beta(), 1.0e-12);
            }
        }

        final Matrix parameters = volCube.denseSabrParameters();
        final Matrix marketVols = volCube.volCubeAtmCalibrated();
        boolean hasRatioMoneynessAdjustment = false;
        for (int row = 0; row < parameters.rows(); ++row) {
            final double optionTime = parameters.get(row, 1);
            final double swapLength = parameters.get(row, 0);
            final double forward = parameters.get(row, 6);
            final SabrSmileSection smile = new SabrSmileSection(optionTime, forward, parameters(parameters, row),
                    atmVols.shift(optionTime, swapLength), atmVols.volatilityType());
            double squaredError = 0.0;
            double maxError = 0.0;
            final int n = STRIKE_SPREADS.size();
            for (int i = 0; i < n; ++i) {
                final double error = smile.volatility(forward + STRIKE_SPREADS.get(i)) - marketVols.get(row, i + 2);
                squaredError += error * error;
                maxError = Math.max(maxError, Math.abs(error));
            }
            assertTight("rms error, row " + row, Math.sqrt(squaredError / (n - 1)), parameters.get(row, 7), 1.0e-12);
            assertTight("max error, row " + row, maxError, parameters.get(row, 8), 1.0e-12);

            final double atmVol = atmVols.volatility(optionTime, swapLength, forward, true);
            for (int i = 0; i < smileSpreads.length; ++i) {
                final double adjustment = marketVols.get(row, i + 2) - atmVol - smileSpreads[i];
                if (lognormal) {
                    hasRatioMoneynessAdjustment = hasRatioMoneynessAdjustment || Math.abs(adjustment) > 1.0e-10;
                } else {
                    assertTight("row " + row + ", strike " + i, 0.0, adjustment, 1.0e-12);
                }
            }
        }
        if (lognormal) {
            assertTrue("no adjustment for the moneyness", hasRatioMoneynessAdjustment);
        }

        assertTrue("two passes", hasUnanchoredAtmNode(asymmetricCube(atmVols, smileSpreads, true,
                Constants.NULL_REAL, Constants.NULL_REAL, false), atmVols));
        final SabrSwaptionVolatilityCube unanchored = asymmetricCube(atmVols, smileSpreads, false,
                Constants.NULL_REAL, Constants.NULL_REAL, true);
        assertTrue("single pass", hasUnanchoredAtmNode(unanchored, atmVols));

        if (lognormal) {
            final Matrix calibrationParameters = unanchored.denseSabrParameters();
            double largestCalibrationError = 0.0;
            double largestAnchoredError = 0.0;
            for (int row = 0; row < parameters.rows(); ++row) {
                largestCalibrationError = Math.max(largestCalibrationError, calibrationParameters.get(row, 7));
                largestAnchoredError = Math.max(largestAnchoredError, parameters.get(row, 7));
            }
            assertTrue(largestAnchoredError > largestCalibrationError);
            // the tolerance is for the errors of the fit, not for those with the level at the money
            asymmetricCube(atmVols, smileSpreads, true, 0.5 * (largestCalibrationError + largestAnchoredError),
                    0.0020, true).denseSabrParameters();
        }
    }

    @Test
    public void testAtmVols() {
        makeAtmVolTest(interpolatedCube(), 1.0e-16);
    }

    @Test
    public void testSmile() {
        makeVolSpreadsTest(interpolatedCube(), 1.0e-16);
    }

    @Test
    public void testSabrVols() {
        final SabrSwaptionVolatilityCube volCube = sabrCube(atmVolMatrix);
        makeAtmVolTest(volCube, 3.0e-4);
        makeVolSpreadsTest(volCube, 12.0e-4);
    }

    @Test
    public void testSpreadedCube() {
        final SabrSwaptionVolatilityCube volCube = sabrCube(atmVolMatrix);
        final SimpleQuote spread = new SimpleQuote(0.0001);
        final SpreadedSwaptionVolatility spreadedVolCube = new SpreadedSwaptionVolatility(
                SwaptionVolatilityMarket.handle(volCube), new Handle<Quote>(spread));
        for (final Period option : OPTION_TENORS) {
            for (final Period swap : SWAP_TENORS) {
                final SmileSection section = volCube.smileSection(option, swap);
                final SmileSection spreadedSection = spreadedVolCube.smileSection(option, swap);
                for (int k = 1; k < 100; k++) {
                    final double strike = k * .01;
                    final String point = "option " + option + ", swap " + swap + ", strike " + strike;
                    assertEquals(point, spread.value(), spreadedVolCube.volatility(option, swap, strike)
                            - volCube.volatility(option, swap, strike), 1e-16);
                    assertEquals("section, " + point, spread.value(),
                            spreadedSection.volatility(strike) - section.volatility(strike), 1e-16);
                }
            }
        }

        final Flag f = new Flag();
        spreadedVolCube.addObserver(f);
        volCube.update();
        assertTrue("the spreaded volatility does not pass on a change of the cube", f.isUp());
        f.lower();
        assertFalse(f.isUp());
        spread.setValue(.001);
        assertTrue("the spreaded volatility does not pass on a change of the spread", f.isUp());
    }

    @Test
    public void testObservability() {
        makeObservabilityTest(() -> sabrCube(atmVolMatrix));
        makeObservabilityTest(this::interpolatedCube);
    }

    @Test
    public void testSabrParameters() {
        final SabrSwaptionVolatilityCube volCube = sabrCube(atmVolMatrix);
        final SabrSmileSection section1 = (SabrSmileSection) volCube.smileSection(years(10), years(2));
        final SabrSmileSection section2 = (SabrSmileSection) volCube.smileSection(years(10), years(4));
        final SabrSmileSection section3 = (SabrSmileSection) volCube.smileSection(years(10), years(3));
        final double tolerance = 1.0e-4;
        assertTight("alpha", 0.5 * (section1.alpha() + section2.alpha()), section3.alpha(), tolerance);
        assertTight("beta", 0.5 * (section1.beta() + section2.beta()), section3.beta(), tolerance);
        assertTight("rho", 0.5 * (section1.rho() + section2.rho()), section3.rho(), tolerance);
        assertTight("nu", 0.5 * (section1.nu() + section2.nu()), section3.nu(), tolerance);
        assertTight("forward", 0.5 * (section1.atmLevel() + section2.atmLevel()), section3.atmLevel(), tolerance);
    }

    @Test
    public void testZabrVols() {
        final ZabrSwaptionVolatilityCube volCube = zabrCube(1.0);
        makeAtmVolTest(volCube, 5.0e-4);
        makeVolSpreadsTest(volCube, 15.0e-4);
        assertTrue(volCube.volatility(years(10), years(2), volCube.atmStrike(years(10), years(2)), true) > 0.0);
    }

    @Test
    public void testZabrSmileSection() {
        final SmileSection section = zabrCube(1.0).smileSection(years(5), years(5));
        final double atmStrike = section.atmLevel();
        assertTrue(atmStrike > 0.0);
        for (final double strike : new double[] {atmStrike * 0.8, atmStrike, atmStrike * 1.2}) {
            assertTrue("volatility at strike " + strike, section.volatility(strike) > 0.0);
        }
    }

    @Test
    public void testZabrParameters() {
        final ZabrSwaptionVolatilityCube volCube = zabrCube(1.0);
        final ZabrSmileSection section1 = (ZabrSmileSection) volCube.smileSection(years(10), years(2));
        final ZabrSmileSection section2 = (ZabrSmileSection) volCube.smileSection(years(10), years(4));
        final ZabrSmileSection section3 = (ZabrSmileSection) volCube.smileSection(years(10), years(3));
        final double forward1 = section1.atmLevel();
        final double forward2 = section2.atmLevel();
        final double forward3 = section3.atmLevel();
        final double tolerance = 1.0e-4;
        assertTight("forward", 0.5 * (forward1 + forward2), forward3, tolerance);
        assertEquals("atm volatility", 0.5 * (section1.volatility(forward1) + section2.volatility(forward2)),
                section3.volatility(forward3), 5.0e-3);
        final ZabrModel model1 = section1.model();
        final ZabrModel model2 = section2.model();
        final ZabrModel model3 = section3.model();
        assertTight("alpha", 0.5 * (model1.alpha() + model2.alpha()), model3.alpha(), tolerance);
        assertTight("nu", 0.5 * (model1.nu() + model2.nu()), model3.nu(), tolerance);
        assertTight("rho", 0.5 * (model1.rho() + model2.rho()), model3.rho(), tolerance);
    }

    @Test
    public void testZabrWithNonUnitGamma() {
        final ZabrSwaptionVolatilityCube volCube = zabrCube(0.75);
        makeAtmVolTest(volCube, 8.0e-4);
        final SmileSection section = volCube.smileSection(years(5), years(5));
        final double atmStrike = section.atmLevel();
        assertTrue(section.volatility(atmStrike) > 0.0);
        assertTrue(section.volatility(atmStrike * 1.2) > 0.0);
        assertTrue(section.volatility(atmStrike * 0.8) > 0.0);
    }

    @Test
    public void testZabrWithFreeGamma() {
        final ZabrSmileSection section =
                (ZabrSmileSection) zabrCube(atmVolMatrix, 1.0, false, Evaluation.ShortMaturityLognormal)
                        .smileSection(OPTION_TENORS.get(0), SWAP_TENORS.get(0));
        final double gamma = section.model().gamma();
        assertTrue("gamma " + gamma, gamma > 0.1 && gamma < 1.9);
        assertTrue("gamma did not move from its guess", Math.abs(gamma - 1.0) > 1e-6);
        assertTrue(section.volatility(section.atmLevel()) > 0.0);
    }

    @Test
    public void testZabrShiftedVolThrows() {
        final ZabrSwaptionVolatilityCube volCube = zabrCube(SwaptionVolatilityMarket.handle(
                SwaptionVolatilityMarket.atmVolatilities(VolatilityType.ShiftedLognormal, 0.02)), 1.0, true,
                Evaluation.ShortMaturityLognormal);
        final Period option = OPTION_TENORS.get(0);
        final Period swap = SWAP_TENORS.get(0);
        final double strike = volCube.atmStrike(option, swap);
        assertThrows(LibraryException.class, () -> volCube.volatility(option, swap, strike, true));
    }

    @Test
    public void testZabrAlternativeKernel() {
        final SmileSection section = zabrCube(atmVolMatrix, 1.0, true, Evaluation.ShortMaturityNormal)
                .smileSection(years(5), years(5));
        final double atmStrike = section.atmLevel();
        assertTrue(atmStrike > 0.0);
        assertTrue(section.volatility(atmStrike) > 0.0);
    }

    @Test
    public void testZabrObservability() {
        makeObservabilityTest(() -> zabrCube(1.0));
    }
}
