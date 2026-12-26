/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities;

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

import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrSwaptionVolatilityCube;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SabrSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SpreadedSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityCube;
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
        assertEquals("alpha", 0.5 * (section1.alpha() + section2.alpha()), section3.alpha(), tolerance);
        assertEquals("beta", 0.5 * (section1.beta() + section2.beta()), section3.beta(), tolerance);
        assertEquals("rho", 0.5 * (section1.rho() + section2.rho()), section3.rho(), tolerance);
        assertEquals("nu", 0.5 * (section1.nu() + section2.nu()), section3.nu(), tolerance);
        assertEquals("forward", 0.5 * (section1.atmLevel() + section2.atmLevel()), section3.atmLevel(), tolerance);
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
        assertEquals("forward", 0.5 * (forward1 + forward2), forward3, tolerance);
        assertEquals("atm volatility", 0.5 * (section1.volatility(forward1) + section2.volatility(forward2)),
                section3.volatility(forward3), 5.0e-3);
        final ZabrModel model1 = section1.model();
        final ZabrModel model2 = section2.model();
        final ZabrModel model3 = section3.model();
        assertEquals("alpha", 0.5 * (model1.alpha() + model2.alpha()), model3.alpha(), tolerance);
        assertEquals("nu", 0.5 * (model1.nu() + model2.nu()), model3.nu(), tolerance);
        assertEquals("rho", 0.5 * (model1.rho() + model2.rho()), model3.rho(), tolerance);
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
