/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.asian;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.processes.HestonStochasticLocalVolProcess;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.asian.MCDiscreteGeometricAPHestonEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.junit.Test;

public class GeometricAsianHestonSlvTest {
    @Test
    public void priceAndErrorEstimate() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/heston_slv_engines");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, 9, 2015);
        final Date saved = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
        try {
            final Actual365Fixed dc = new Actual365Fixed();
            final Matrix vols = new Matrix(4, 3);
            for (int i = 0; i < 4; ++i) {
                for (int j = 0; j < 3; ++j) {
                    vols.set(i, j, 1.3 - 0.15 * i + 0.05 * j);
                }
            }
            final FixedLocalVolSurface leverage = new FixedLocalVolSurface(today, new double[]{0, 0.5, 1},
                    new double[]{60, 90, 110, 160}, vols, dc);
            for (final String name : reference.caseNames()) {
                final var inputs = reference.getCase(name).inputs();
                final HestonProcess heston = new HestonProcess(new Handle<>(new FlatForward(today, 0.05, dc)),
                        new Handle<>(new FlatForward(today, 0.02, dc)), new Handle<>(new SimpleQuote(100)),
                        0.06, 1.5, 0.05, inputs.getDouble("sigma"), -0.6);
                final var process = new HestonStochasticLocalVolProcess(heston, leverage, inputs.getDouble("mixing"));
                final var option = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                        List.of(today.add(90), today.add(180), today.add(270), today.add(360)),
                        new PlainVanillaPayoff(Option.Type.Call, 105), new EuropeanExercise(today.add(360)));
                final Object expected = reference.getCase(name).expectedRaw();
                option.setPricingEngine(new MakeMCDiscreteGeometricAPHestonEngine(process)
                        .withSteps(12).withSamples(300).withSeed(42).value());
                check.values(name + " builder", expected, () -> new double[]{option.NPV(), option.errorEstimate()});
                option.setPricingEngine(new MCDiscreteGeometricAPHestonEngine(process, false, 300,
                        McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, 42, 12));
                check.values(name + " direct", expected, () -> new double[]{option.NPV(), option.errorEstimate()});
            }
            check.assertNoDifference();
        } finally {
            new Settings().setEvaluationDate(saved);
        }
    }
}
