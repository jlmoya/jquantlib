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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.BaseCorrelationLossModel;
import org.jquantlib.experimental.credit.BaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.BilinearBaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.BinomialLossModel;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.InhomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * {@link BaseCorrelationLossModel} against C++ while the correlation surface and the evaluation date change: the
 * expected tranche losses, and how often an observer of the basket hears of each change.
 */
public class BaseCorrelationChangesTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date AS_OF = new Date(15, Month.June, 2010);
    private static final List<Double> NOTIONALS = List.of(100.0, 150.0, 80.0, 120.0, 50.0, 90.0);
    private static final double[] HAZARD_RATES = {0.01, 0.02, 0.015, 0.005, 0.03, 0.012};
    private static final List<Double> RECOVERIES = List.of(0.4, 0.3, 0.5, 0.4, 0.25, 0.35);
    private static final double[][] CORRELATIONS = {{0.20, 0.22, 0.25}, {0.35, 0.37, 0.40}, {0.55, 0.57, 0.60}};

    private final CppComparison comparison = new CppComparison();
    private final ReferenceReader reference =
            ReferenceReader.load("experimental/credit/base_correlation_changes");

    @Test
    public void followsTheSurfaceAndTheEvaluationDate() {
        for (final String name : reference.caseNames()) {
            new Changes(name, name.substring(0, name.lastIndexOf('_'))).run();
        }
        comparison.verify();
    }

    private static BaseCorrelationLossModel model(final Handle<BaseCorrelationTermStructure> surface,
            final String baseModel) {
        switch (baseModel) {
        case "lhp":
            return new BaseCorrelationLossModel(surface, RECOVERIES);
        case "gaussian_binomial":
            return new BaseCorrelationLossModel(surface, RECOVERIES, (correlation, recoveries) ->
                    new BinomialLossModel<>(gaussian(correlation, recoveries)));
        case "student_binomial":
            return new BaseCorrelationLossModel(surface, RECOVERIES, (correlation, recoveries) ->
                    new BinomialLossModel<>(new ConstantLossLatentModel<>(correlation, recoveries, recoveries.size(),
                            student(weights(correlation)), IntegrationType.GaussianQuadrature,
                            BaseCorrelationChangesTest::student)));
        case "inhomogeneous_pool":
            return new BaseCorrelationLossModel(surface, RECOVERIES, (correlation, recoveries) ->
                    new InhomogeneousPoolLossModel<>(gaussian(correlation, recoveries), 500));
        default:
            throw new IllegalArgumentException(baseModel);
        }
    }

    private static ConstantLossLatentModel<GaussianCopulaPolicy> gaussian(final Handle<Quote> correlation,
            final List<Double> recoveries) {
        return new ConstantLossLatentModel<>(correlation, recoveries, recoveries.size(),
                new GaussianCopulaPolicy(weights(correlation)), IntegrationType.GaussianQuadrature,
                GaussianCopulaPolicy::new);
    }

    private static TCopulaPolicy student(final List<List<Double>> weights) {
        return new TCopulaPolicy(weights, new TCopulaPolicy.InitTraits(5, 7));
    }

    private static List<List<Double>> weights(final Handle<Quote> correlation) {
        return Collections.nCopies(RECOVERIES.size(), List.of(Math.sqrt(correlation.currentLink().value())));
    }

    private final class Changes implements Observer {
        private final String name;
        private final JSONArray steps;
        private final SimpleQuote[][] quotes = new SimpleQuote[3][3];
        private final Basket basket;
        private int step;
        private int notified;

        Changes(final String name, final String baseModel) {
            this.name = name;
            this.steps = (JSONArray) reference.getCase(name).expectedRaw();
            new Settings().setEvaluationDate(AS_OF);
            final List<List<Handle<Quote>>> handles = new ArrayList<>();
            for (int i = 0; i < quotes.length; i++) {
                handles.add(new ArrayList<>());
                for (int j = 0; j < quotes[i].length; j++) {
                    quotes[i][j] = new SimpleQuote(CORRELATIONS[i][j]);
                    handles.get(i).add(new Handle<Quote>(quotes[i][j]));
                }
            }
            final Handle<BaseCorrelationTermStructure> surface = new Handle<>(new BilinearBaseCorrelationTermStructure(
                    0, new NullCalendar(), BusinessDayConvention.ModifiedFollowing,
                    List.of(new Period(1, TimeUnit.Years), new Period(3, TimeUnit.Years),
                            new Period(7, TimeUnit.Years)),
                    List.of(0.03, 0.10, 0.40), handles, new Actual360()));
            final Pool pool = new Pool();
            final List<String> names = new ArrayList<>();
            for (int i = 0; i < NOTIONALS.size(); i++) {
                final NorthAmericaCorpDefaultKey key =
                        new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec, new Period(), 1.0);
                names.add("issuer-" + i);
                final Handle<DefaultProbabilityTermStructure> curve =
                        new Handle<>(new FlatHazardRate(AS_OF, HAZARD_RATES[i], new Actual365Fixed()));
                pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, curve)),
                        new TreeSet<>(Issuer.EARLIER_THAN)), key);
            }
            final JSONObject in = reference.getCase(name).inputs();
            basket = baskets.track(new Basket(AS_OF, names, NOTIONALS, pool, in.getDouble("attachment"),
                    in.getDouble("detachment")));
            basket.setLossModel(model(surface, baseModel));
            basket.addObserver(this);
        }

        @Override
        public void update() {
            notified++;
        }

        void run() {
            losses();
            notifications();
            quotes[1][1].setValue(0.45);
            notifications();
            losses();
            new Settings().setEvaluationDate(new Date(1, Month.March, 2011));
            notifications();
            // the basket did not calculate since the last change
            new Settings().setEvaluationDate(new Date(1, Month.September, 2011));
            notifications();
            losses();
            quotes[2][2].setValue(0.7);
            notifications();
            quotes[0][1].setValue(0.1);
            notifications();
            losses();
            comparison.same(name + ": steps", step, steps.length());
        }

        private void losses() {
            for (final Date d : new Date[] {new Date(15, Month.June, 2012), new Date(20, Month.September, 2015)}) {
                final String what = name + ", step " + step + ": loss";
                final JSONObject cpp = steps.getJSONObject(step++);
                try {
                    comparison.tight(what, basket.expectedTrancheLoss(d), cpp.optDouble("loss"));
                } catch (final LibraryException e) {
                    comparison.same(what, e.getMessage(), cpp.opt("message"));
                }
            }
        }

        private void notifications() {
            comparison.same(name + ", step " + step + ": notifications", notified,
                    steps.getJSONObject(step).optInt("notified"));
            step++;
            notified = 0;
        }
    }
}
