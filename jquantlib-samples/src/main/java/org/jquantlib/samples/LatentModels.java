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

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.DefaultLatentModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RandomDefaultLM;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * This sample code shows basic usage of a Latent variable model. The data and correlation problem presented is the same
 * as in: <i>Modelling Dependent Defaults: Asset Correlations Are Not Enough!</i> Frey R., A. J. McNeil and M. A.
 * Nyfeler, RiskLab publications March 2001
 *
 * @see http://quantlib.org/reference/_latent_model_8cpp-example.html
 */
public class LatentModels implements Runnable {

    private static final int NAMES = 3;

    public static void main(final String[] args) {
        new LatentModels().run();
    }

    /** Defaults of the names, given by an integrated or by a simulated model. */
    private interface JointDefaults {
        double probAtLeastNEvents(int n, Date date);

        double correlation(Date date, int iName, int jName);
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

        try (final Basket basket = basket(todaysDate)) {
            calculate(basket, calendar, todaysDate);
        }
        clock.stopClock();
        clock.log();
    }

    private static void calculate(final Basket basket, final Calendar calendar, final Date todaysDate) {
        /* --------------------------------------------------------------
                        SET UP JOINT DEFAULT EVENT LATENT MODELS
        -------------------------------------------------------------- */
        // Latent model factors, corresponds to the first entry in Table1 of the
        //   publication mentioned. It is a single factor model
        final List<List<Double>> factorWeights = Collections.nCopies(NAMES, List.of(Math.sqrt(0.1)));

        // Gaussian integrable joint default model:
        final DefaultLatentModel<GaussianCopulaPolicy> gaussian = new DefaultLatentModel<GaussianCopulaPolicy>(
                factorWeights, new GaussianCopulaPolicy(factorWeights), IntegrationType.GaussianQuadrature);
        // StudentT integrable joint default model. This is as far as we
        // can be from the Gaussian, 2 T_3 factors:
        final DefaultLatentModel<TCopulaPolicy> student = new DefaultLatentModel<TCopulaPolicy>(factorWeights,
                new TCopulaPolicy(factorWeights, new TCopulaPolicy.InitTraits(3, 3)), IntegrationType.Trapezoid);

        // Random joint default models, with a Sobol sequence:
        final int numSimulations = 100000;
        final long seed = 2863311530L;
        final RandomDefaultLM<GaussianCopulaPolicy> randomGaussian = new RandomDefaultLM<GaussianCopulaPolicy>(
                gaussian, Collections.<Double> emptyList(), numSimulations, 1.0e-6, seed);
        final RandomDefaultLM<TCopulaPolicy> randomStudent = new RandomDefaultLM<TCopulaPolicy>(
                student, Collections.<Double> emptyList(), numSimulations, 1.0e-6, seed);

        /* --------------------------------------------------------------
                        DUMP SOME RESULTS
        -------------------------------------------------------------- */
        /* Default correlations in a T copula should be below those of the
        gaussian for the same factors.
        The calculations on the MC show dispersion on both copulas (thats
        ok) and too large values with very large dispersions on the T case.
        Computations are ok, within the dispersion, for the gaussian; compare
        with the direct integration in both cases.
        However the T does converge to the gaussian value for large value of
        the parameters.
        */
        final List<JointDefaults> models = List.of(integrated(gaussian, basket), integrated(student, basket),
                simulated(randomGaussian, basket), simulated(randomStudent, basket));

        System.out.println();
        System.out.println(" Gaussian versus T prob of extreme event (random and integrable)-");
        final Date eventDate = calendar.advance(todaysDate, new Period(120, TimeUnit.Months));
        for (int events = 0; events <= NAMES; events++) {
            final List<String> probabilities = new ArrayList<String>();
            for (final JointDefaults model : models) {
                probabilities.add(DataFormatters.number(model.probAtLeastNEvents(events, eventDate)));
            }
            System.out.println("-Prob of " + events + " events... " + String.join(" ** ", probabilities));
        }

        System.out.println();
        System.out.println("-- Default correlations G,T,GRand,TRand--");
        System.out.println("-----------------------------------------");
        final Date correlationDate = calendar.advance(todaysDate, new Period(12, TimeUnit.Months));
        for (int m = 0; m < models.size(); m++) {
            if (m > 0) {
                System.out.println();
            }
            for (int iName = 0; iName < NAMES; iName++) {
                for (int jName = 0; jName < NAMES; jName++) {
                    System.out.print(DataFormatters.number(
                            models.get(m).correlation(correlationDate, iName, jName)) + " , ");
                }
                System.out.println();
            }
        }
    }

    /** Builds curves and issuers into a basket of three names. */
    private static Basket basket(final Date today) {
        final double hazardRate = -JQuantMath.log(1.0 - 0.01);
        final NorthAmericaCorpDefaultKey key = new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec,
                new Period(), 1.0 /* amount threshold */);
        final List<String> names = new ArrayList<String>();
        final Pool pool = new Pool();
        for (int i = 0; i < NAMES; i++) {
            final Handle<DefaultProbabilityTermStructure> curve = new Handle<DefaultProbabilityTermStructure>(
                    new FlatHazardRate(0, new Target(), hazardRate, new Actual365Fixed()));
            names.add("Acme" + i);
            pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, curve))), key);
        }
        return new Basket(today, names, Collections.nCopies(NAMES, 100.0), pool);
    }

    private static JointDefaults integrated(final DefaultLatentModel<?> model, final Basket basket) {
        return new JointDefaults() {
            @Override
            public double probAtLeastNEvents(final int n, final Date date) {
                model.resetBasket(basket);
                return model.probAtLeastNEvents(n, date);
            }

            @Override
            public double correlation(final Date date, final int iName, final int jName) {
                model.resetBasket(basket);
                return model.defaultCorrelation(date, iName, jName);
            }
        };
    }

    private static JointDefaults simulated(final RandomDefaultLM<?> model, final Basket basket) {
        return new JointDefaults() {
            @Override
            public double probAtLeastNEvents(final int n, final Date date) {
                basket.setLossModel(model);
                return basket.probAtLeastNEvents(n, date);
            }

            @Override
            public double correlation(final Date date, final int iName, final int jName) {
                basket.setLossModel(model);
                return basket.defaultCorrelation(date, iName, jName);
            }
        };
    }
}
