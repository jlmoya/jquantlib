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
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.OneFactorCopula;
import org.jquantlib.experimental.credit.OneFactorGaussianCopula;
import org.jquantlib.experimental.credit.OneFactorGaussianStudentCopula;
import org.jquantlib.experimental.credit.OneFactorStudentCopula;
import org.jquantlib.experimental.credit.OneFactorStudentGaussianCopula;
import org.jquantlib.experimental.credit.ProbabilityOfAtLeastNEvents;
import org.jquantlib.experimental.credit.SpotRecoveryLatentModel;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.InverseCumulativeStudent;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

/**
 * The one-factor copulas, the probability of n or more events, the conditional spot recovery and simulations with them.
 * Expected values: {@code migration-harness/cpp/probes/python/experimental_onefactormodels.cpp}.
 */
public class OneFactorModelsReferenceTest {

    private static final double[] POOL = {0.02, 0.1, 0.2, 0.35, 0.05};
    private static final double[] NOTIONALS = {100.0, 50.0, 80.0, 120.0, 60.0};
    private static final double[] RECOVERIES = {0.4, 0.55, 0.2, 0.0, 1.0};
    private static final double[] PROBABILITIES = {0.0, 1e-12, 1e-3, 0.05, 0.2, 0.9, 1.0};
    private static final double[] FACTORS = {-6.0, -2.5, -1.0, 0.0, 0.5, 2.0, 4.5};
    private static final double[] MODEL_A = {0.1, 2.2};
    private static final List<Double> SPOT_RECOVERIES = List.of(0.4, 0.55, 0.2);
    private static final double[] RECOVERY_LOADINGS = {0.3, 0.6, 0.0};
    private static final int PATHS = 200;

    private final ReferenceReader reference = ReferenceReader.load("python/experimental_onefactormodels");
    private final Set<String> untouched = new TreeSet<>(reference.caseNames());
    private final CppComparison comparison = new CppComparison();

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static List<Double> list(final double... values) {
        return Arrays.stream(values).boxed().toList();
    }

    private void tight(final String name, final List<Double> java) {
        untouched.remove(name);
        comparison.tight(name, java.stream().mapToDouble(Double::doubleValue).toArray(),
                CppComparison.numbers((JSONArray) reference.getCase(name).expectedRaw()));
    }

    private void probabilities(final String tag, final OneFactorCopula copula) {
        final List<Double> conditional = new ArrayList<>();
        final List<Double> integral = new ArrayList<>();
        final List<Double> atLeast = new ArrayList<>();
        final List<Double> correlation = new ArrayList<>();
        final List<Double> loss = new ArrayList<>();
        for (final double m : FACTORS) {
            conditional.addAll(copula.conditionalProbability(list(POOL), m));
        }
        for (final double p : PROBABILITIES) {
            integral.add(copula.integral(p));
        }
        for (int n = 0; n <= POOL.length + 1; n++) {
            atLeast.add(copula.integral(new ProbabilityOfAtLeastNEvents(n)::op, list(POOL)));
        }
        for (int i = 0; i < POOL.length; i++) {
            for (int j = i + 1; j < POOL.length; j++) {
                final double both = copula.integral(p -> p.get(0) * p.get(1), list(POOL[i], POOL[j]));
                final double product = POOL[i] * POOL[j];
                correlation.add((both - product) / Math.sqrt(product * (1. - POOL[i]) * (1. - POOL[j])));
            }
        }
        for (int i = 0; i < POOL.length; i++) {
            loss.add(copula.integral(POOL[i]) * (1. - RECOVERIES[i]));
        }
        tight(tag + "_conditional", conditional);
        tight(tag + "_prob_of_default", integral);
        tight(tag + "_prob_at_least_n", atLeast);
        tight(tag + "_default_correlation", correlation);
        tight(tag + "_constant_expected_loss", loss);
    }

    private void simulations(final String tag, final OneFactorCopula copula, final DoubleUnaryOperator inverseM,
            final DoubleUnaryOperator inverseZ, final long seed) {
        final double a = Math.sqrt(copula.correlation());
        final double b = Math.sqrt(1. - copula.correlation());
        final double[] thresholds = Arrays.stream(POOL).map(copula::inverseCumulativeY).toArray();
        final List<Double> counts = new ArrayList<>();
        final List<Double> constant = new ArrayList<>();
        final List<Double> spot = new ArrayList<>();
        MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(seed);
        for (int path = 0; path < PATHS; path++) {
            final double m = inverseM.applyAsDouble(rng.next().value());
            double count = 0.0;
            for (final double threshold : thresholds) {
                if (a * m + b * inverseZ.applyAsDouble(rng.next().value()) < threshold) {
                    count += 1.0;
                }
            }
            counts.add(count);
        }
        final CumulativeNormalDistribution phi = new CumulativeNormalDistribution();
        final InverseCumulativeNormal inversePhi = new InverseCumulativeNormal();
        rng = new MersenneTwisterUniformRng(seed);
        for (int path = 0; path < PATHS; path++) {
            final double m = inverseM.applyAsDouble(rng.next().value());
            double constantLoss = 0.0;
            double spotLoss = 0.0;
            for (int i = 0; i < thresholds.length; i++) {
                final double y = a * m + b * inverseZ.applyAsDouble(rng.next().value());
                final double u = rng.next().value();
                if (y < thresholds[i]) {
                    constantLoss += NOTIONALS[i] * (1. - RECOVERIES[i]);
                    spotLoss += NOTIONALS[i] * (1. - phi.op(0.25 * m + 0.5 * inversePhi.op(u)));
                }
            }
            constant.add(constantLoss);
            spot.add(spotLoss);
        }
        tight(tag + "_default_counts", counts);
        tight(tag + "_constant_losses", constant);
        tight(tag + "_random_recovery_losses", spot);
    }

    private void spotRecovery(final String tag, final double rho) {
        final OneFactorCopula copula = new OneFactorGaussianCopula(quote(rho));
        final List<List<Double>> weights = new ArrayList<>();
        for (int i = 0; i < SPOT_RECOVERIES.size(); i++) {
            weights.add(List.of(Math.sqrt(rho)));
        }
        for (final double loading : RECOVERY_LOADINGS) {
            weights.add(List.of(loading));
        }
        for (int k = 0; k < MODEL_A.length; k++) {
            final SpotRecoveryLatentModel<GaussianCopulaPolicy> model = new SpotRecoveryLatentModel<>(weights,
                    SPOT_RECOVERIES, MODEL_A[k], new GaussianCopulaPolicy(weights), IntegrationType.GaussianQuadrature);
            final List<Double> recovery = new ArrayList<>();
            final List<Double> loss = new ArrayList<>();
            for (int i = 0; i < SPOT_RECOVERIES.size(); i++) {
                for (final double p : PROBABILITIES) {
                    for (final double m : FACTORS) {
                        recovery.add(model.expCondRecoveryP(p, i, new double[] {m}));
                    }
                    double sum = 0.0;
                    for (int j = 0; j < copula.steps(); j++) {
                        final double m = copula.m(j);
                        sum += copula.conditionalProbability(p, m)
                                * (1. - model.expCondRecoveryP(p, i, new double[] {m})) * copula.densitydm(j);
                    }
                    loss.add(sum);
                }
            }
            tight(tag + "_a" + k + "_exp_cond_recovery", recovery);
            tight(tag + "_a" + k + "_spot_expected_loss", loss);
        }
    }

    private static DoubleUnaryOperator student(final int n) {
        final InverseCumulativeStudent inverse = new InverseCumulativeStudent(n);
        final double scale = Math.sqrt((n - 2.0) / n);
        return u -> scale * inverse.op(u);
    }

    @Test
    public void everyValue() {
        final DoubleUnaryOperator gauss = new InverseCumulativeNormal()::op;
        long seed = 42;
        for (final double rho : new double[] {0.0, 0.2, 0.5, 0.95, 1.0}) {
            final String tag = "gauss" + (int) (100 * rho + 0.5);
            final OneFactorCopula copula = new OneFactorGaussianCopula(quote(rho));
            probabilities(tag, copula);
            if (rho < 1.0) { // no idiosyncratic factor is left at 1
                spotRecovery(tag, rho);
            }
            simulations(tag, copula, gauss, gauss, seed++);
        }
        final OneFactorCopula student = new OneFactorStudentCopula(quote(0.5), 5, 4);
        probabilities("student", student);
        simulations("student", student, student(4), student(5), seed++);
        final OneFactorCopula gaussStudent = new OneFactorGaussianStudentCopula(quote(0.5), 5);
        probabilities("gaussstudent", gaussStudent);
        simulations("gaussstudent", gaussStudent, gauss, student(5), seed++);
        final OneFactorCopula studentGauss = new OneFactorStudentGaussianCopula(quote(0.5), 4);
        probabilities("studentgauss", studentGauss);
        simulations("studentgauss", studentGauss, student(4), gauss, seed++);

        // the square root of a negative correlation is not a number
        String message = "no error";
        try {
            new OneFactorGaussianCopula(quote(-0.2)).conditionalProbability(0.1, 0.0);
        } catch (final LibraryException e) {
            message = e.getMessage().replace("NaN", "nan");
        }
        untouched.remove("negative_correlation_error");
        comparison.same("negative correlation", message,
                reference.getCase("negative_correlation_error").expectedRaw());
        comparison.same("cases without a comparison", untouched, Set.of());
        comparison.verify();
    }

    /**
     * The lower end of the integration stays at -5 whatever the maximum is. Expected values:
     * {@code migration-harness/cpp/probes/experimental/credit/one_factor_copula_range_probe.cpp}.
     */
    @Test
    public void maximumOfTheIntegration() {
        final ReferenceReader range = ReferenceReader.load("experimental/credit/one_factor_copula_range");
        final Handle<Quote> rho = quote(0.3);
        for (final String name : range.caseNames()) {
            final double maximum = range.getCase(name).inputs().getDouble("maximum");
            final int steps = range.getCase(name).inputs().getInt("steps");
            final OneFactorCopula copula = switch (name.substring(0, name.lastIndexOf('_'))) {
                case "gaussian" -> new OneFactorGaussianCopula(rho, maximum, steps);
                case "student" -> new OneFactorStudentCopula(rho, 5, 4, maximum, steps);
                case "gaussian_student" -> new OneFactorGaussianStudentCopula(rho, 5, maximum, steps);
                case "student_gaussian" -> new OneFactorStudentGaussianCopula(rho, 4, maximum, steps);
                default -> throw new IllegalArgumentException(name);
            };
            comparison.tight(name, Arrays.stream(new double[] {0.001, 0.05, 0.4, 0.9}).map(copula::integral).toArray(),
                    CppComparison.numbers(range.getCase(name).expectedArray()));
        }
        comparison.verify();
    }
}
