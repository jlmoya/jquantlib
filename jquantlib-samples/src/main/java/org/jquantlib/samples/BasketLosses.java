/*
 Copyright (C) 2014 Jose Aparicio

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.samples;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.BaseCorrelationLossModel;
import org.jquantlib.experimental.credit.BaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BilinearBaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.BinomialLossModel;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.DefaultLossModel;
import org.jquantlib.experimental.credit.GaussianLHPLossModel;
import org.jquantlib.experimental.credit.InhomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RandomDefaultLM;
import org.jquantlib.experimental.credit.RandomLossLM;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.credit.SpotRecoveryLatentModel;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.PolarStudentTRng;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.math.randomnumbers.BoxMullerGaussianRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.methods.montecarlo.Sample;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * Expected loss of a tranche of a basket of ten names, with several models of the joint defaults
 *
 * @see http://quantlib.org/reference/_basket_losses_8cpp-example.html
 */
public class BasketLosses implements Runnable {

    private static final double[] HAZARD_RATES = { 0.001, 0.01, 0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08, 0.09 };
    private static final int NAMES = HAZARD_RATES.length;
    private static final int SIMULATIONS = 100000;
    private static final double ACCURACY = 1.0e-6;
    private static final long SEED = 2863311530L;

    public static void main(final String[] args) {
        new BasketLosses().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        final Calendar calendar = new Target();
        // must be a business day
        final Date todaysDate = calendar.adjust(new Date(19, Month.March, 2014));
        new Settings().setEvaluationDate(todaysDate);
        final Date calcDate = calendar.advance(todaysDate, new Period(60, TimeUnit.Months));

        /* --------------------------------------------------------------
                        SET UP BASKET PORTFOLIO
        -------------------------------------------------------------- */
        // build curves and issuers into a basket of ten names
        final NorthAmericaCorpDefaultKey key = new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec,
                new Period(), 1.0 /* amount threshold */);
        final List<Handle<DefaultProbabilityTermStructure>> curves =
                new ArrayList<Handle<DefaultProbabilityTermStructure>>();
        final List<String> names = new ArrayList<String>();
        final Pool pool = new Pool();
        for (int i = 0; i < NAMES; i++) {
            final FlatHazardRate curve = new FlatHazardRate(0, new Target(), HAZARD_RATES[i], new Actual365Fixed());
            curve.enableExtrapolation();
            curves.add(new Handle<DefaultProbabilityTermStructure>(curve));
            names.add("Acme" + i);
            pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, curves.get(i)))), key);
        }
        final Basket basket = new Basket(todaysDate, names, Collections.nCopies(NAMES, 100.0), pool, 0.03, 0.06);

        /* --------------------------------------------------------------
                        SET UP DEFAULT LOSS MODELS
        -------------------------------------------------------------- */
        final List<Double> recoveries = Collections.nCopies(NAMES, 0.4);
        final double factorWeight = Math.sqrt(0.05);
        final List<List<Double>> factorWeights = Collections.nCopies(NAMES, List.of(factorWeight));
        final TCopulaPolicy.InitTraits orders = new TCopulaPolicy.InitTraits(3, 3);

        System.out.println();

        // --- LHP model --------------------------
        print("GLHP", basket, calcDate, new GaussianLHPLossModel(factorWeight * factorWeight, recoveries));

        // --- G Binomial model --------------------
        final ConstantLossLatentModel<GaussianCopulaPolicy> gaussian =
                new ConstantLossLatentModel<GaussianCopulaPolicy>(factorWeights, recoveries,
                        new DirectGaussian(factorWeights), IntegrationType.GaussianQuadrature);
        print("Gaussian Binomial", basket, calcDate, new BinomialLossModel<GaussianCopulaPolicy>(gaussian));

        // --- T Binomial model --------------------
        final ConstantLossLatentModel<TCopulaPolicy> student = new ConstantLossLatentModel<TCopulaPolicy>(
                factorWeights, recoveries, new DirectStudent(factorWeights, orders), IntegrationType.Trapezoid);
        print("T Binomial", basket, calcDate, new BinomialLossModel<TCopulaPolicy>(student));

        // --- G Inhomogeneous model ---------------
        final int numBuckets = 100;
        print("G Inhomogeneous", basket, calcDate,
                new InhomogeneousPoolLossModel<GaussianCopulaPolicy>(gaussian, numBuckets));

        // --- G Random model ---------------------
        // Gaussian random joint default model:
        print("Random G", basket, calcDate, new RandomDefaultLM<GaussianCopulaPolicy>(gaussian, recoveries,
                SIMULATIONS, ACCURACY, SEED, BasketLosses::boxMuller));

        // --- StudentT Random model ---------------------
        print("Random T", basket, calcDate, new RandomDefaultLM<TCopulaPolicy>(student, recoveries,
                SIMULATIONS, ACCURACY, SEED,
                (dimension, seed) -> polarStudent(student.copula().varianceFactors(), dimension, seed)));

        // Spot Loss latent model:
        final List<List<Double>> factorWeightsRR = Collections.nCopies(2 * NAMES, List.of(factorWeight));
        final double modelA = 2.2;

        // --- G Random Loss model ---------------------
        // Gaussian random joint default model, with a Sobol sequence:
        print("Random Loss G", basket, calcDate, new RandomLossLM<GaussianCopulaPolicy>(
                new SpotRecoveryLatentModel<GaussianCopulaPolicy>(factorWeightsRR, recoveries, modelA,
                        new GaussianCopulaPolicy(factorWeightsRR), IntegrationType.GaussianQuadrature),
                SIMULATIONS, ACCURACY, SEED));

        // --- T Random Loss model ---------------------
        print("Random Loss T", basket, calcDate, new RandomLossLM<TCopulaPolicy>(
                new SpotRecoveryLatentModel<TCopulaPolicy>(factorWeightsRR, recoveries, modelA,
                        new TCopulaPolicy(factorWeightsRR, orders), IntegrationType.GaussianQuadrature),
                SIMULATIONS, ACCURACY, SEED));

        // Base Correlation model set up to test coherence with base LHP model
        final List<Period> bcTenors = List.of(new Period(1, TimeUnit.Years), new Period(5, TimeUnit.Years));
        final List<Double> bcLossPercentages = List.of(0.03, 0.12);
        final List<List<Handle<Quote>>> correlations = new ArrayList<List<Handle<Quote>>>();
        for (int i = 0; i < 2; i++) {
            final List<Handle<Quote>> row = new ArrayList<Handle<Quote>>();
            for (int j = 0; j < 2; j++) {
                row.add(new Handle<Quote>(new SimpleQuote(factorWeight * factorWeight)));
            }
            correlations.add(row);
        }
        // first one would do, all should be the same.
        final DefaultProbabilityTermStructure first = curves.get(0).currentLink();
        final Handle<BaseCorrelationTermStructure> correlationSurface = new Handle<BaseCorrelationTermStructure>(
                new BilinearBaseCorrelationTermStructure(first.settlementDays(), first.calendar(),
                        BusinessDayConvention.Unadjusted, bcTenors, bcLossPercentages, correlations,
                        new Actual365Fixed()));
        print("Base Correlation GLHP", basket, calcDate,
                new BaseCorrelationLossModel(correlationSurface, recoveries));

        clock.stopClock();
        clock.log();
    }

    private static void print(final String name, final Basket basket, final Date date, final DefaultLossModel model) {
        basket.setLossModel(model);
        System.out.println(name + " Expected 5-Yr Losses: ");
        System.out.println(DataFormatters.number(basket.expectedTrancheLoss(date)));
    }

    /** A copula whose factors are sampled directly, not by inversion of uniform numbers. */
    private static final class DirectGaussian extends GaussianCopulaPolicy {
        DirectGaussian(final List<List<Double>> factorWeights) {
            super(factorWeights);
        }

        @Override
        public double[] allFactorCumulInverter(final double[] factors) {
            return factors;
        }
    }

    /** A copula whose factors are sampled directly, not by inversion of uniform numbers. */
    private static final class DirectStudent extends TCopulaPolicy {
        DirectStudent(final List<List<Double>> factorWeights, final TCopulaPolicy.InitTraits orders) {
            super(factorWeights, orders);
        }

        @Override
        public double[] allFactorCumulInverter(final double[] factors) {
            return factors;
        }
    }

    private static UniformRandomSequenceGenerator boxMuller(final int dimension, final long seed) {
        final BoxMullerGaussianRng<MersenneTwisterUniformRng> rng =
                new BoxMullerGaussianRng<MersenneTwisterUniformRng>(new MersenneTwisterUniformRng(seed));
        return new FactorSequence(Collections.nCopies(dimension, rng::next));
    }

    /** One generator for each systemic factor and one for all idiosyncratic factors, each with its own numbers. */
    private static UniformRandomSequenceGenerator polarStudent(final List<Double> varianceFactors, final int dimension,
            final long seed) {
        final List<Supplier<Sample<Double>>> generators = new ArrayList<Supplier<Sample<Double>>>();
        for (final double factor : varianceFactors) {
            generators.add(new PolarStudentTRng(2.0 / (1.0 - factor * factor),
                    new MersenneTwisterUniformRng(seed))::next);
        }
        while (generators.size() < dimension) {
            generators.add(generators.get(generators.size() - 1));
        }
        return new FactorSequence(generators);
    }

    /** Takes each factor of a sample from its own generator. */
    private static final class FactorSequence implements UniformRandomSequenceGenerator {
        private final List<Supplier<Sample<Double>>> generators;
        private Sample<double[]> last;

        FactorSequence(final List<Supplier<Sample<Double>>> generators) {
            this.generators = generators;
        }

        @Override
        public Sample<double[]> nextSequence() {
            final double[] factors = new double[generators.size()];
            double weight = 1.0;
            for (int i = 0; i < factors.length; i++) {
                final Sample<Double> sample = generators.get(i).get();
                factors[i] = sample.value();
                weight *= sample.weight();
            }
            last = new Sample<double[]>(factors, weight);
            return last;
        }

        @Override
        public Sample<double[]> lastSequence() {
            return last;
        }

        @Override
        public long[] nextInt32Sequence() {
            throw new UnsupportedOperationException("factors are not integers");
        }

        @Override
        public int dimension() {
            return generators.size();
        }
    }
}
