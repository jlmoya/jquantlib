/*
 Copyright (C) 2026 Jose Moya. JQuantLib migration Phase 1.3 closure
 — d5-C-math-misc worktree.

 This source code is release under the BSD License.

 This file is a faithful Java port of v1.42.1
 test-suite/marketmodel_cms.cpp::testMultiStepCmSwapsAndSwaptions
 @ 099987f0ca2c11c505dc4348cdb9ce01a598e1e5.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.
 */
package org.jquantlib.testsuite.model.marketmodels;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.SimpleDayCounter;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.statistics.SequenceStatisticsInc;
import org.jquantlib.model.marketmodels.AccountingEngine;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelEvolver;
import org.jquantlib.model.marketmodels.MarketModelMultiProduct;
import org.jquantlib.model.marketmodels.PiecewiseConstantCorrelation;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.correlations.TimeHomogeneousForwardCorrelation;
import org.jquantlib.model.marketmodels.curvestates.LMMCurveState;
import org.jquantlib.model.marketmodels.evolvers.LogNormalCmSwapRatePc;
import org.jquantlib.model.marketmodels.models.AbcdVol;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.products.MultiProductComposite;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepCoterminalSwaps;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepCoterminalSwaptions;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Port of the C++ test suite {@code marketmodel_cms.cpp}. */
public class MarketModelCmsTest {

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    public MarketModelCmsTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    // ------------------------------------------------------------------
    // File-scope fixture
    // ------------------------------------------------------------------
    private Date todaysDate;
    private Date endDate;
    private double[] rateTimes;
    private double[] accruals;
    private Calendar calendar;
    private SimpleDayCounter dayCounter;
    private double[] todaysForwards;
    private double[] todaysCMSwapRates;
    private double displacement;
    private double[] todaysDiscounts;
    private double[] volatilities;
    private double longTermCorrelation;
    private double beta;
    private long seed_;
    private int paths_;
    private int spanningForwards;

    @Before
    public void setup() {
        // Times
        calendar = new NullCalendar();
        todaysDate = new Settings().evaluationDate().clone();
        endDate = todaysDate.add(new Period(10, TimeUnit.Years));
        final Schedule dates = new Schedule(todaysDate, endDate,
                new Period(Frequency.Semiannual),
                calendar, BusinessDayConvention.Following,
                BusinessDayConvention.Following,
                DateGeneration.Rule.Backward, false);
        rateTimes = new double[dates.size() - 1];
        accruals = new double[rateTimes.length - 1];
        dayCounter = new SimpleDayCounter();
        for (int i = 1; i < dates.size(); ++i) {
            rateTimes[i - 1] = dayCounter.yearFraction(todaysDate, dates.dates().get(i));
        }
        for (int i = 1; i < rateTimes.length; ++i) {
            accruals[i - 1] = rateTimes[i] - rateTimes[i - 1];
        }

        // Rates & displacement
        todaysForwards = new double[accruals.length];
        displacement = 0.02;
        for (int i = 0; i < todaysForwards.length; ++i) {
            todaysForwards[i] = 0.03 + 0.0010 * i;
        }
        final LMMCurveState cs = new LMMCurveState(rateTimes);
        cs.setOnForwardRates(todaysForwards);
        // until ConstantMaturitySwap is ready
        spanningForwards = todaysForwards.length;
        todaysCMSwapRates = cs.cmSwapRates(spanningForwards).clone();

        // Discounts
        todaysDiscounts = new double[rateTimes.length];
        todaysDiscounts[0] = 0.95;
        for (int i = 1; i < rateTimes.length; ++i) {
            todaysDiscounts[i] = todaysDiscounts[i - 1]
                    / (1.0 + todaysForwards[i - 1] * accruals[i - 1]);
        }

        // Swaption vols
        final double[] mktVols = {
                0.15541283, 0.18719678, 0.20890740, 0.22318179,
                0.23212717, 0.23731450, 0.23988649, 0.24066384,
                0.24023111, 0.23900189, 0.23726699, 0.23522952,
                0.23303022, 0.23076564, 0.22850101, 0.22627951,
                0.22412881, 0.22206569, 0.22009939
        };
        volatilities = new double[todaysCMSwapRates.length];
        for (int i = 0; i < todaysCMSwapRates.length; ++i) {
            volatilities[i] = todaysCMSwapRates[i] * mktVols[i]
                    / (todaysCMSwapRates[i] + displacement);
        }

        // Correlation / MC
        longTermCorrelation = 0.5;
        beta = 0.2;
        seed_ = 42L;
        paths_ = 32767;
    }

    /**
     * Port of {@code makeMarketModel}. Returns {@link FlatVol}
     * for {@code ExponentialCorrelationFlatVolatility} or {@link AbcdVol}
     * for {@code ExponentialCorrelationAbcdVolatility}, both driven by the
     * CM-swap-rate (rather than coterminal) initial-rate vector.
     */
    private MarketModel makeMarketModel(final EvolutionDescription evolution,
            final int numberOfFactors, final boolean abcdNotFlat) {
        final LMMCurveState cs = new LMMCurveState(rateTimes);
        cs.setOnForwardRates(todaysForwards);
        final double[] usedRates = cs.cmSwapRates(spanningForwards).clone();
        final double[] bumpedRates = usedRates.clone();
        final double[] bumpedVols = volatilities.clone();

        final Matrix correlations = ExponentialForwardCorrelation.exponentialCorrelations(
                doubleArrayToList(evolution.rateTimes()), longTermCorrelation, beta, 1.0, 0.0);
        final PiecewiseConstantCorrelation corr = new TimeHomogeneousForwardCorrelation(
                correlations, doubleArrayToList(evolution.rateTimes()));

        final double[] displacements = new double[bumpedRates.length];
        for (int i = 0; i < displacements.length; ++i) {
            displacements[i] = displacement;
        }
        if (abcdNotFlat) {
            return new AbcdVol(0.0, 0.0, 1.0, 1.0, bumpedVols, corr, evolution,
                    numberOfFactors, bumpedRates, displacements);
        }
        return new FlatVol(bumpedVols, corr, evolution, numberOfFactors, bumpedRates, displacements);
    }

    private static List<Double> doubleArrayToList(final double[] in) {
        final List<Double> out = new ArrayList<>(in.length);
        for (final double v : in) {
            out.add(v);
        }
        return out;
    }

    private SequenceStatisticsInc simulate(final MarketModelEvolver evolver,
            final MarketModelMultiProduct product) {
        final int initialNumeraire = evolver.numeraires()[0];
        final double initialNumeraireValue = todaysDiscounts[initialNumeraire];
        final AccountingEngine engine = new AccountingEngine(evolver, product, initialNumeraireValue);
        final SequenceStatisticsInc stats = new SequenceStatisticsInc(product.numberOfProducts());
        engine.multiplePathValues(stats, paths_);
        return stats;
    }

    /** Port of {@code checkCMSAndSwaptions}. */
    private void checkCMSAndSwaptions(final SequenceStatisticsInc stats,
            final double fixedRate, final StrikedTypePayoff[] displacedPayoff, final String config) {

        final Array results = stats.mean();
        final Array errors = stats.errorEstimate();
        final int N = todaysForwards.length;
        final double[] discrepancies = new double[N];

        final LMMCurveState cs = new LMMCurveState(rateTimes);
        cs.setOnForwardRates(todaysForwards);

        // Check CM swaps
        double maxError = -Double.MAX_VALUE;
        final double[] expectedNPVs = new double[todaysCMSwapRates.length];
        final double errorThresholdSwap = 0.5;
        for (int i = 0; i < N; ++i) {
            final double expectedNPV = cs.cmSwapAnnuity(i, i, spanningForwards)
                    * (todaysCMSwapRates[i] - fixedRate) * todaysDiscounts[i];
            expectedNPVs[i] = expectedNPV;
            discrepancies[i] = (results.get(i) - expectedNPVs[i]) / errors.get(i);
            maxError = Math.max(Math.abs(discrepancies[i]), maxError);
        }
        if (maxError > errorThresholdSwap) {
            final StringBuilder msg = new StringBuilder(config).append("\n");
            for (int i = 0; i < N; ++i) {
                msg.append(String.format("  CMS %d: NPV=%.6f +- %.6f, exp=%.6f, disc=%.4f stderr%n",
                        i + 1, results.get(i), errors.get(i), expectedNPVs[i], discrepancies[i]));
            }
            fail("CMS NPV test failed:\n" + msg.toString());
        }

        // Check swaptions
        maxError = 0.0;
        final double[] expectedSwaptions = new double[N];
        final double errorThresholdSwaption = 2.0;
        for (int i = 0; i < N; ++i) {
            final double expectedSwaption =
                    new BlackCalculator(displacedPayoff[i],
                            todaysCMSwapRates[i] + displacement,
                            volatilities[i] * Math.sqrt(rateTimes[i]),
                            cs.cmSwapAnnuity(i, i, spanningForwards) * todaysDiscounts[i]).value();
            expectedSwaptions[i] = expectedSwaption;
            discrepancies[i] = (results.get(N + i) - expectedSwaptions[i]) / errors.get(N + i);
            maxError = Math.max(Math.abs(discrepancies[i]), maxError);
        }
        if (maxError > errorThresholdSwaption) {
            final StringBuilder msg = new StringBuilder(config).append("\n");
            for (int i = 1; i <= N; ++i) {
                msg.append(String.format("  Swaption %d: %.6f +- %.6f, exp=%.6f, disc=%.4f stderr%n",
                        i, results.get(2 * N - i), errors.get(2 * N - i),
                        expectedSwaptions[N - i], discrepancies[N - i]));
            }
            fail("CMS swaption test failed:\n" + msg.toString());
        }
    }

    /** C++ leaves out the money market measure: its loop over the evolvers is empty then. It is tested here too. */
    @Test
    public void testMultiStepCmSwapsAndSwaptions() {
        final double fixedRate = 0.04;

        // Swaps: "until ConstantMaturitySwap is ready"
        // — uses MultiStepCoterminalSwaps as a stand-in.
        final double[] swapPaymentTimes = new double[rateTimes.length - 1];
        System.arraycopy(rateTimes, 1, swapPaymentTimes, 0, swapPaymentTimes.length);
        final MultiStepCoterminalSwaps swaps = new MultiStepCoterminalSwaps(
                rateTimes, accruals, accruals, swapPaymentTimes, fixedRate);

        // Swaptions: same "until ConstantMaturitySwap is ready" note.
        final double[] swaptionPaymentTimes = new double[rateTimes.length - 1];
        System.arraycopy(rateTimes, 0, swaptionPaymentTimes, 0, swaptionPaymentTimes.length);
        final StrikedTypePayoff[] displacedPayoff = new StrikedTypePayoff[todaysForwards.length];
        final StrikedTypePayoff[] undisplacedPayoff = new StrikedTypePayoff[todaysForwards.length];
        for (int i = 0; i < undisplacedPayoff.length; ++i) {
            displacedPayoff[i] = new PlainVanillaPayoff(Option.Type.Call, fixedRate + displacement);
            undisplacedPayoff[i] = new PlainVanillaPayoff(Option.Type.Call, fixedRate);
        }
        final MultiStepCoterminalSwaptions swaptions = new MultiStepCoterminalSwaptions(
                rateTimes, swaptionPaymentTimes, undisplacedPayoff);

        final MultiProductComposite product = new MultiProductComposite();
        product.add(swaps);
        product.add(swaptions);
        product.finalizeComposite();
        final EvolutionDescription evolution = product.evolution();

        // Loop over market models and measures
        final boolean[] abcdFlavors = {false, true};
        final int factors = todaysForwards.length; // full factors only

        for (final boolean abcd : abcdFlavors) {
            // ProductSuggested for MultiProductComposite is Terminal, so we
            // explicitly enumerate {Terminal, MoneyMarket} as in C++.
            final int[][] measures = {
                    EvolutionDescription.terminalMeasure(evolution),
                    EvolutionDescription.moneyMarketMeasure(evolution)
            };
            assertTrue(EvolutionDescription.isInTerminalMeasure(evolution, measures[0]));
            assertTrue(EvolutionDescription.isInMoneyMarketMeasure(evolution, measures[1]));
            for (final int[] numeraires : measures) {
                EvolutionDescription.checkCompatibility(evolution, numeraires);
                final MarketModel marketModel = makeMarketModel(evolution, factors, abcd);
                final SobolBrownianGeneratorFactory generatorFactory = new SobolBrownianGeneratorFactory(
                        SobolBrownianGenerator.Ordering.Diagonal, seed_);
                final MarketModelEvolver evolver = new LogNormalCmSwapRatePc(
                        spanningForwards, marketModel, generatorFactory, numeraires, 0);
                final String config = (abcd ? "Exp. Corr. Abcd Vol." : "Exp. Corr. Flat Vol.")
                        + ", " + factors + " (full) factors, "
                        + (EvolutionDescription.isInTerminalMeasure(evolution, numeraires)
                                ? "Terminal measure" : "Money Market measure")
                        + ", predictor corrector, MT BGF";
                final SequenceStatisticsInc stats = simulate(evolver, product);
                checkCMSAndSwaptions(stats, fixedRate, displacedPayoff, config);
            }
        }
    }
}
