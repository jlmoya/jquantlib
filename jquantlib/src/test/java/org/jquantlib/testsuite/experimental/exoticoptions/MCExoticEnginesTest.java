/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.testsuite.experimental.exoticoptions;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.exoticoptions.EverestOption;
import org.jquantlib.experimental.exoticoptions.HimalayaOption;
import org.jquantlib.experimental.exoticoptions.MakeMCEverestEngine;
import org.jquantlib.experimental.exoticoptions.MakeMCHimalayaEngine;
import org.jquantlib.experimental.exoticoptions.MakeMCPagodaEngine;
import org.jquantlib.experimental.exoticoptions.PagodaOption;
import org.jquantlib.instruments.MultiAssetOption;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The Monte Carlo engines of the Everest, Himalaya and pagoda options against
 * {@code migration-harness/cpp/probes/experimental/exoticoptions/mc_multi_asset_probe.cpp}. The cached values of the
 * C++ test suite are in {@link EverestOptionTest}, {@link HimalayaOptionTest} and {@link PagodaOptionTest}.
 */
public class MCExoticEnginesTest {

    private static final int SAMPLES = 1023;
    private static final long SEED = 42;

    @Test
    public void testEnginesMatchCpp() {
        final Date today = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        final StochasticProcessArray process = process(today);

        // six fixings are more than there are assets
        final List<Date> fixings = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            fixings.add(today.add(i * 60));
        }
        final EverestOption everest = new EverestOption(100.0, 0.10, new EuropeanExercise(today.add(540)));
        final HimalayaOption himalaya = new HimalayaOption(fixings, 95.0);
        final PagodaOption pagoda = new PagodaOption(fixings, 50.0, 0.5);

        final ReferenceReader reference =
                ReferenceReader.load("experimental/exoticoptions/mc_multi_asset");
        for (final String name : reference.caseNames()) {
            final PricingEngine engine = switch (name) {
                case "everest/one step" -> new MakeMCEverestEngine(process).withSteps(1)
                        .withSamples(SAMPLES).withSeed(SEED).value();
                case "everest/three steps a year, antithetic" -> new MakeMCEverestEngine(process)
                        .withStepsPerYear(3).withAntitheticVariate().withSamples(SAMPLES).withSeed(SEED).value();
                case "everest/two steps, low discrepancy" -> new MakeMCEverestEngine(process).withSteps(2)
                        .withLowDiscrepancy().withSamples(SAMPLES).withSeed(SEED).value();
                case "himalaya/plain" -> new MakeMCHimalayaEngine(process).withSamples(SAMPLES).withSeed(SEED)
                        .value();
                case "himalaya/antithetic" -> new MakeMCHimalayaEngine(process).withAntitheticVariate()
                        .withSamples(SAMPLES).withSeed(SEED).value();
                case "himalaya/low discrepancy" -> new MakeMCHimalayaEngine(process).withLowDiscrepancy()
                        .withSamples(SAMPLES).withSeed(SEED).value();
                case "pagoda/plain" -> new MakeMCPagodaEngine(process).withSamples(SAMPLES).withSeed(SEED).value();
                case "pagoda/antithetic" -> new MakeMCPagodaEngine(process).withAntitheticVariate()
                        .withSamples(SAMPLES).withSeed(SEED).value();
                default -> new MakeMCPagodaEngine(process).withLowDiscrepancy().withSamples(SAMPLES)
                        .withSeed(SEED).value();
            };
            final MultiAssetOption option =
                    name.startsWith("everest") ? everest : name.startsWith("himalaya") ? himalaya : pagoda;
            option.setPricingEngine(engine);

            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            check(name, expected.getDouble("value"), option.NPV());
            if (expected.has("error_estimate")) {
                check(name + ", error estimate", expected.getDouble("error_estimate"), option.errorEstimate());
            }
            if (option == everest) {
                check(name + ", yield", expected.getDouble("yield"), everest.yield());
            }
        }
    }

    private static void check(final String what, final double expected, final double actual) {
        assertEquals(what, expected, actual, 1e-12 * Math.abs(expected));
    }

    private static StochasticProcessArray process(final Date today) {
        final double[] spots = { 100.0, 110.0, 90.0, 105.0 };
        final double[] dividends = { 0.01, 0.05, 0.04, 0.03 };
        final double[] vols = { 0.30, 0.35, 0.25, 0.20 };
        final DayCounter dc = new Actual360();
        final List<StochasticProcess1D> assets = new ArrayList<>();
        for (int i = 0; i < spots.length; i++) {
            assets.add(new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spots[i])),
                    new Handle<YieldTermStructure>(new FlatForward(today, dividends[i], dc)),
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.05, dc)),
                    new Handle<BlackVolTermStructure>(new BlackConstantVol(today, new NullCalendar(), vols[i], dc))));
        }
        return new StochasticProcessArray(assets, new Matrix(new double[][] { { 1.0, 0.5, 0.3, 0.1 },
                { 0.5, 1.0, 0.2, 0.4 }, { 0.3, 0.2, 1.0, 0.6 }, { 0.1, 0.4, 0.6, 1.0 } }));
    }
}
