/*
 Copyright (C) 2009 Mark Joshi

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.samples;

import static org.jquantlib.util.DataFormatters.number;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.statistics.SequenceStatisticsInc;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.methods.montecarlo.GenericLongstaffSchwartzRegression;
import org.jquantlib.methods.montecarlo.NodeData;
import org.jquantlib.model.marketmodels.AccountingEngine;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelEvolver;
import org.jquantlib.model.marketmodels.MarketModelMultiProduct;
import org.jquantlib.model.marketmodels.MarketModelPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.PathwiseVegasOuterAccountingEngine;
import org.jquantlib.model.marketmodels.Utilities;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGenerator;
import org.jquantlib.model.marketmodels.browniangenerators.SobolBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.callability.CollectNodeData;
import org.jquantlib.model.marketmodels.callability.LongstaffSchwartzExerciseStrategy;
import org.jquantlib.model.marketmodels.callability.MarketModelBasisSystem;
import org.jquantlib.model.marketmodels.callability.NothingExerciseValue;
import org.jquantlib.model.marketmodels.callability.SwapBasisSystem;
import org.jquantlib.model.marketmodels.callability.SwapForwardBasisSystem;
import org.jquantlib.model.marketmodels.callability.SwapRateTrigger;
import org.jquantlib.model.marketmodels.callability.UpperBoundEngine;
import org.jquantlib.model.marketmodels.correlations.ExponentialForwardCorrelation;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRateEuler;
import org.jquantlib.model.marketmodels.evolvers.LogNormalFwdRatePc;
import org.jquantlib.model.marketmodels.models.FlatVol;
import org.jquantlib.model.marketmodels.pathwisegreeks.OrthogonalizedBumpFinder;
import org.jquantlib.model.marketmodels.pathwisegreeks.VegaBumpCollection;
import org.jquantlib.model.marketmodels.pathwisegreeks.VolatilityBumpInstrumentJacobian.Cap;
import org.jquantlib.model.marketmodels.pathwisegreeks.VolatilityBumpInstrumentJacobian.Swaption;
import org.jquantlib.model.marketmodels.products.MultiProductComposite;
import org.jquantlib.model.marketmodels.products.multistep.CallSpecifiedMultiProduct;
import org.jquantlib.model.marketmodels.products.multistep.ExerciseAdapter;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepInverseFloater;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepNothing;
import org.jquantlib.model.marketmodels.products.multistep.MultiStepSwap;
import org.jquantlib.model.marketmodels.products.pathwise.CallSpecifiedPathwiseMultiProduct;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseInverseFloater;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseSwap;

/**
 * Values callable products in a LIBOR market model using a Longstaff-Schwartz exercise strategy.
 * The default run prices an inverse floater at five rate levels. The separate Bermudan example
 * prices a swaption and a callable swap. Both report pathwise sensitivities and an upper bound.
 *
 * @see "QuantLib v1.44.1, Examples/MarketModels/MarketModels.cpp"
 */
public class MarketModels implements Runnable {

    /** Path counts for training, pricing, pathwise sensitivities and the two levels of nested simulation. */
    public record Paths(int training, int pricing, int vegas, int outer, int inner) {
        private void print() {
            System.out.println("training paths, " + training);
            System.out.println("paths, " + pricing);
            System.out.println("vega Paths, " + vegas);
        }
    }

    private static final int RATES = 20;
    private static final int SEED = 12332;
    private static final double INITIAL_NUMERAIRE = 0.95;
    private static final double FIXED_RATE = 0.05;
    private static final double ACCRUAL = 0.5;

    private final Paths paths;
    private final double[] rateTimes = new double[RATES + 1];
    private final double[] paymentTimes;
    private final double[] exerciseTimes;
    private final double[] accruals = constant(ACCRUAL);

    public MarketModels() {
        this(new Paths(65536, 65536, 16384, 256, 255));
    }

    public MarketModels(final Paths paths) {
        this.paths = paths;
        for ( int i = 0; i <= RATES; ++i ) {
            rateTimes[i] = 0.5 + i * ACCRUAL;
        }
        paymentTimes = Arrays.copyOfRange(rateTimes, 1, RATES + 1);
        exerciseTimes = Arrays.copyOf(rateTimes, RATES);
    }

    public static void main(final String[] args) {
        new MarketModels().run();
    }

    @Override
    public void run() {
        for ( int i = 5; i < 10; ++i ) {
            inverseFloater(i / 100.0);
        }
    }

    private void inverseFloater(final double rateLevel) {
        final double strike = 0.15;
        final double[] strikes = constant(strike);
        final double[] multipliers = constant(2.0);
        final double[] spreads = constant(0.0);
        final MultiStepInverseFloater floater = new MultiStepInverseFloater(rateTimes, accruals, accruals,
                strikes, multipliers, spreads, paymentTimes, true);
        System.out.println(" inverse floater ");
        System.out.println(" fixed strikes :  " + number(strike));
        System.out.println(" number rates :  " + RATES);
        paths.print();
        System.out.println(" rate level " + number(rateLevel));

        final Valuation valuation = new Valuation(floater, new SwapForwardBasisSystem(rateTimes, exerciseTimes),
                rateLevel);
        valuation.price(floater, valuation.callable());
        valuation.greeks(new MarketModelPathwiseInverseFloater(rateTimes, accruals, accruals, strikes, multipliers,
                spreads, paymentTimes, true));
        valuation.upperBound();
    }

    public static void bermudan() {
        bermudan(new Paths(65536, 16384, 16384 * 64, 256, 255));
    }

    public static void bermudan(final Paths paths) {
        new MarketModels(paths).bermudanSwaption();
    }

    private void bermudanSwaption() {
        final MultiStepSwap payer = new MultiStepSwap(rateTimes, accruals, accruals, paymentTimes, FIXED_RATE, true);
        final MultiStepSwap receiver = new MultiStepSwap(rateTimes, accruals, accruals, paymentTimes, FIXED_RATE, false);
        paths.print();
        final Valuation valuation = new Valuation(receiver, new SwapBasisSystem(rateTimes, exerciseTimes), 0.05);
        final CallSpecifiedMultiProduct swaption = new CallSpecifiedMultiProduct(
                new MultiStepNothing(valuation.model.evolution()), valuation.strategy, payer);
        valuation.price(payer, receiver, swaption, valuation.callable());
        valuation.greeks(new MarketModelPathwiseSwap(rateTimes, accruals, constant(FIXED_RATE), -1.0));
        valuation.upperBound();
    }

    private static double[] constant(final double value) {
        final double[] values = new double[RATES];
        Arrays.fill(values, value);
        return values;
    }

    private final class Valuation {
        private final MarketModelMultiProduct product;
        private final NothingExerciseValue rebate = new NothingExerciseValue(rateTimes);
        private final MarketModel model;
        private final SobolBrownianGeneratorFactory generator =
                new SobolBrownianGeneratorFactory(SobolBrownianGenerator.Ordering.Diagonal, SEED);
        private final int[] numeraires;
        private final LogNormalFwdRatePc evolver;
        private final LongstaffSchwartzExerciseStrategy strategy;
        private final long start, trained;

        Valuation(final MarketModelMultiProduct product, final MarketModelBasisSystem basis, final double rateLevel) {
            this.product = product;
            // A simple trigger determines the evolution schedule before the exercise strategy is known.
            final SwapRateTrigger trigger = new SwapRateTrigger(rateTimes, constant(FIXED_RATE), exerciseTimes);
            final EvolutionDescription evolution = new CallSpecifiedMultiProduct(product, trigger,
                    new ExerciseAdapter(rebate)).evolution();
            final double vol = 0.11;
            final ExponentialForwardCorrelation correlation = new ExponentialForwardCorrelation(
                    Arrays.stream(rateTimes).boxed().toList(), vol, 0.2, 1.0);
            model = new FlatVol(constant(vol), correlation, evolution, Math.min(5, RATES), constant(rateLevel),
                    constant(0.02));
            numeraires = EvolutionDescription.moneyMarketMeasure(evolution);
            evolver = new LogNormalFwdRatePc(model, generator, numeraires);

            final NothingExerciseValue control = new NothingExerciseValue(rateTimes);
            start = System.nanoTime();
            final List<List<NodeData>> nodes = CollectNodeData.collect(evolver, product, basis, rebate, control,
                    paths.training());
            trained = System.nanoTime();
            final NodeData[][] data = nodes.stream().map(row -> row.toArray(NodeData[]::new)).toArray(NodeData[][]::new);
            final double[][] coefficients = new double[data.length - 1][];
            GenericLongstaffSchwartzRegression.evaluate(data, coefficients);
            strategy = new LongstaffSchwartzExerciseStrategy(basis, Arrays.asList(coefficients), evolution,
                    numeraires, rebate, control);
        }

        CallSpecifiedMultiProduct callable() {
            return new CallSpecifiedMultiProduct(product, strategy, new ExerciseAdapter(rebate));
        }

        void price(final MarketModelMultiProduct... products) {
            final MultiProductComposite composite = new MultiProductComposite();
            for ( final MarketModelMultiProduct item : products ) {
                composite.add(item);
            }
            composite.finalizeComposite();
            // Continue the Sobol sequence after the paths used for training.
            final SequenceStatisticsInc stats = new SequenceStatisticsInc();
            new AccountingEngine(evolver, composite, INITIAL_NUMERAIRE).multiplePathValues(stats, paths.pricing());
            final long priced = System.nanoTime();
            for ( final double mean : stats.mean() ) {
                System.out.println(number(mean));
            }
            System.out.println(" time to build strategy, " + number((trained - start) * 1e-9) + ", seconds.");
            System.out.println(" time to price, " + number((priced - trained) * 1e-9) + ", seconds.");
        }

        void greeks(final MarketModelPathwiseMultiProduct underlying) {
            for ( int i = 0; i < 4; ++i ) {
                final boolean factorwise = i % 2 != 0;
                final boolean doCaps = i >= 2;
                final LogNormalFwdRateEuler euler = new LogNormalFwdRateEuler(model, generator, numeraires);
                final CallSpecifiedPathwiseMultiProduct callable =
                        new CallSpecifiedPathwiseMultiProduct(underlying, strategy);
                final List<List<Matrix>> bumps = vegaBumps(model, factorwise, doCaps);
                final PathwiseVegasOuterAccountingEngine engine = new PathwiseVegasOuterAccountingEngine(euler,
                        callable, model, bumps, INITIAL_NUMERAIRE);
                final double[] values = new double[1 + RATES + bumps.get(0).size()];
                final double[] errors = new double[values.length];
                engine.multiplePathValues(values, errors, paths.vegas());

                System.out.println("vega output ");
                System.out.println(" factorwise bumping " + (factorwise ? 1 : 0));
                System.out.println(" doCaps " + (doCaps ? 1 : 0));
                System.out.println(" price estimate, " + number(values[0]));
                for ( int r = 1; r <= RATES; ++r ) {
                    System.out.println(" Delta, " + (r - 1) + ", " + number(values[r]) + ", " + number(errors[r]));
                }
                double totalVega = 0.0;
                for ( int r = RATES + 1; r < values.length; ++r ) {
                    System.out.println(" vega, " + (r - 1 - RATES) + ", " + number(values[r]) + " ," + number(errors[r]));
                    totalVega += values[r];
                }
                System.out.println(" total Vega, " + number(totalVega));
            }
        }

        void upperBound() {
            // The C++ example uses the outer factory for every inner evolver too.
            final MTBrownianGeneratorFactory factory = new MTBrownianGeneratorFactory(SEED + 142);
            final LogNormalFwdRatePc outer = new LogNormalFwdRatePc(model, factory, numeraires);
            final List<MarketModelEvolver> inner = new ArrayList<>();
            final boolean[] exercise = Utilities.isInSubset(model.evolution().evolutionTimes(), strategy.exerciseTimes());
            for ( int s = 0; s < exercise.length; ++s ) {
                if ( exercise[s] ) {
                    inner.add(new LogNormalFwdRatePc(model, factory, numeraires, s));
                }
            }
            final UpperBoundEngine engine = new UpperBoundEngine(outer, inner, product, rebate, product, rebate,
                    strategy, INITIAL_NUMERAIRE);
            final Statistics stats = new Statistics();
            final long before = System.nanoTime();
            engine.multiplePathValues(stats, paths.outer(), paths.inner());
            final long after = System.nanoTime();
            System.out.println(" Upper - lower is, " + number(stats.mean()) + ", with standard error "
                    + number(stats.errorEstimate()));
            System.out.println(" time to compute upper bound is,  " + number((after - before) * 1e-9) + ", seconds.");
        }
    }

    private static List<List<Matrix>> vegaBumps(final MarketModel model, final boolean factorwise, final boolean doCaps) {
        final List<Cap> caps = new ArrayList<>();
        if ( doCaps ) {
            final double strike = model.initialRates()[0];
            for ( int i = 0; i < RATES - 1; ++i ) {
                caps.add(new Cap(i, i + 1, strike));
            }
        }
        final List<Swaption> swaptions = new ArrayList<>();
        for ( int i = 0; i < RATES; ++i ) {
            swaptions.add(new Swaption(i, RATES));
        }
        final VegaBumpCollection bumps = new VegaBumpCollection(model, factorwise);
        final OrthogonalizedBumpFinder finder = new OrthogonalizedBumpFinder(bumps, swaptions, caps, 50.0, 1e-4);
        final List<List<Matrix>> result = new ArrayList<>();
        finder.getVegaBumps(result);
        return result;
    }
}
