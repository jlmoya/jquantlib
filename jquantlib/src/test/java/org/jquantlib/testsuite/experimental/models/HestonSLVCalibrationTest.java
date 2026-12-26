/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.models;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.models.HestonSLVFDMModel;
import org.jquantlib.experimental.models.HestonSLVFokkerPlanckFdmParams;
import org.jquantlib.experimental.models.HestonSLVFokkerPlanckFdmParams.GreensFctAlgorithm;
import org.jquantlib.experimental.models.HestonSLVMCModel;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp.TransformationType;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGeneratorFactory;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

/**
 * Compares the leverage functions calibrated by {@link HestonSLVMCModel} and {@link HestonSLVFDMModel} with those of
 * C++ (probe {@code heston-slv/heston_slv_calibration_probe.cpp}).
 */
public class HestonSLVCalibrationTest {

    private static final ReferenceReader REF = ReferenceReader.load("heston-slv/heston_slv_calibration");

    private static final double[] SAMPLE_TIMES = { 0.0, 0.03, 0.1, 0.17, 0.25, 0.33, 0.42, 0.5 };
    private static final double[] SAMPLE_STRIKES = { 50, 70, 85, 95, 99.5, 100, 101, 107, 120, 150, 250 };

    private final Date today = new Date(15, Month.May, 2026);
    private final Date endDate = today.add(183);
    private final DayCounter dc = new Actual365Fixed();
    private final Handle<LocalVolTermStructure> localVol = new Handle<LocalVolTermStructure>(skewedLocalVol());
    private final Handle<HestonModel> hestonModel = new Handle<HestonModel>(new HestonModel(new HestonProcess(
            new Handle<YieldTermStructure>(new FlatForward(today, 0.03, dc)),
            new Handle<YieldTermStructure>(new FlatForward(today, 0.01, dc)),
            new Handle<Quote>(new SimpleQuote(100.0)), 0.06, 1.5, 0.08, 0.3, -0.6)));

    private LocalVolTermStructure skewedLocalVol() {
        final double[] times = { 0.05, 0.3, 1.0 };
        final double[] strikes = { 40, 70, 90, 100, 110, 140, 250 };
        final Matrix vols = new Matrix(strikes.length, times.length);
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < times.length; ++j) {
                vols.set(i, j, 0.25 - 0.1 * Math.log(strikes[i] / 100.0) + 0.02 * times[j]);
            }
        }
        final FixedLocalVolSurface surface = new FixedLocalVolSurface(today, times, strikes, vols, dc,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation);
        surface.enableExtrapolation();
        return surface;
    }

    private static void checkLeverage(final String name, final JSONArray expected, final LocalVolTermStructure leverage,
            final double relTol) {
        for (int i = 0; i < SAMPLE_TIMES.length; ++i) {
            for (int j = 0; j < SAMPLE_STRIKES.length; ++j) {
                check(name + ", t " + SAMPLE_TIMES[i] + ", strike " + SAMPLE_STRIKES[j],
                        expected.getJSONArray(i).getDouble(j),
                        leverage.localVol(SAMPLE_TIMES[i], SAMPLE_STRIKES[j], true), relTol);
            }
        }
    }

    private static void check(final String message, final double expected, final double calculated,
            final double relTol) {
        assertEquals(message, expected, calculated, relTol * Math.abs(expected) + Tolerance.TIGHT_ABS);
    }

    private void checkMonteCarlo(final String name, final double mixingFactor) {
        final HestonSLVMCModel model = new HestonSLVMCModel(localVol, hestonModel,
                new SobolBrownianGeneratorFactory(SobolBrownianGenerator.Ordering.Diagonal, 1234,
                        SobolRsg.DirectionIntegers.JoeKuoD7),
                endDate, 40, 13, 517, Arrays.asList(today.add(50)), mixingFactor);
        checkLeverage(name, REF.getCase(name).expectedArray(), model.leverageFunction(), Tolerance.TIGHT_REL);
    }

    private void checkFiniteDifferences(final String name, final double mixingFactor,
            final HestonSLVFokkerPlanckFdmParams params) {
        final HestonSLVFDMModel model = new HestonSLVFDMModel(localVol, hestonModel, endDate, params, true,
                new ArrayList<>(), mixingFactor);
        final JSONObject expected = (JSONObject) REF.getCase(name).expectedRaw();

        // asking for the log starts the calibration
        final List<HestonSLVFDMModel.LogEntry> log = model.logEntries();
        assertEquals(name, expected.getInt("nLogEntries"), log.size());

        final HestonSLVFDMModel.LogEntry last = log.get(log.size() - 1);
        check(name + ", last time", expected.getDouble("lastTime"), last.t, Tolerance.TIGHT_REL);

        // One ulp in Heston sigma moves C++ power-grid leverage by 2.0e-9 relative.
        final boolean power = name.equals("fdm_power");
        checkLeverage(name, expected.getJSONArray("leverage"), model.leverageFunction(), power ? 2.1e-9 : Tolerance.TIGHT_REL);

        final JSONArray prob = expected.getJSONArray("lastProb");
        double maxProb = 0.0;
        for (int i = 0; i < prob.length(); ++i) {
            maxProb = Math.max(maxProb, prob.getDouble(i));
        }
        // One ulp in 1 - vUpperEps (QuantLib 1.44.1 hestonslvfdmmodel.cpp:71).
        // Largest changes as fractions of the sampled peak and of each density, respectively:
        // power 1.34708e-9 / 3.14597e-8, plain 1.38199e-12 / 2.64867e-10, log 1.93206e-13 / 4.65362e-11.
        final boolean plain = name.equals("fdm_plain");
        final double peakLimit = maxProb * (power ? 1.35e-9 : 1.94e-13);
        final double relative = power ? 3.15e-8 : plain ? 2.65e-10 : 4.66e-11;
        for (int i = 0; i < prob.length(); ++i) {
            final double expectedDensity = prob.getDouble(i);
            final double pointLimit = relative * Math.abs(expectedDensity) + Tolerance.TIGHT_ABS;
            final double error = plain ? pointLimit : Math.min(peakLimit, pointLimit);
            assertEquals(name + ", density " + 37 * i, expectedDensity, last.prob.get(37 * i), error);
        }
    }

    @Test
    public void monteCarlo() {
        checkMonteCarlo("mc", 1.0);
    }

    @Test
    public void monteCarloWithMixing() {
        checkMonteCarlo("mc_mixing", 0.5);
    }

    @Test
    public void finiteDifferencesLog() {
        checkFiniteDifferences("fdm_log", 1.0, new HestonSLVFokkerPlanckFdmParams(51, 41, 500, 50, 2.0, 0, 2, 0.1,
                1e-4, 10000, 1e-5, 1e-5, 0.0000025, 1.0, 0.1, 0.9, 1e-5, GreensFctAlgorithm.Gaussian,
                TransformationType.Log, FdmSchemeDesc.ModifiedCraigSneyd()));
    }

    @Test
    public void finiteDifferencesPlain() {
        checkFiniteDifferences("fdm_plain", 0.7, new HestonSLVFokkerPlanckFdmParams(51, 41, 500, 50, 2.0, 0, 2, 0.1,
                1e-4, 10000, 1e-5, 1e-5, 0.0, 1.0, 1.0, 1.0, 1e-6, GreensFctAlgorithm.ZeroCorrelation,
                TransformationType.Plain, FdmSchemeDesc.Hundsdorfer()));
    }

    @Test
    public void finiteDifferencesPower() {
        checkFiniteDifferences("fdm_power", 1.0, new HestonSLVFokkerPlanckFdmParams(51, 41, 500, 50, 2.0, 0, 2, 0.1,
                1e-3, 10000, 1e-6, 1e-6, 0.001, 1.0, 0.001, 1.0, 1e-5, GreensFctAlgorithm.Gaussian,
                TransformationType.Power, FdmSchemeDesc.Hundsdorfer()));
    }
}
