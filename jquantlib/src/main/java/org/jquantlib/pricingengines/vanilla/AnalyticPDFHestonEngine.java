/*
 Copyright (C) 2014, 2015 Klaus Spanderen
 Copyright (C) 2026 JQuantLib migration contributors.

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

package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.finitedifferences.utilities.HestonRNDCalculator;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.GenericModelEngine;

/**
 * Analytic engine for arbitrary European payoffs under the Heston model.
 *
 * <p>Port of C++ {@code ql/pricingengines/vanilla/analyticpdfhestonengine.hpp}.
 *
 * <p>Reference: A. Dragulescu, V. Yakovenko, 2002. "Probability distribution
 * of returns in the Heston model with stochastic volatility."
 * <a href="http://arxiv.org/pdf/cond-mat/0203046.pdf">arXiv:cond-mat/0203046</a>.
 *
 * <p>Prices an arbitrary {@link Payoff} by integrating
 * {@code payoff(exp(x)) * pdf(x; t) * D_r(t)} over the log-spot grid using Gauss-Lobatto quadrature; pdf comes from
 * {@link HestonRNDCalculator}.
 */
public class AnalyticPDFHestonEngine
        extends GenericModelEngine< HestonModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    private final double integrationEps_;
    private final int maxIntegrationIterations_;

    /** Convenience constructor with C++ defaults: eps=1e-6, maxIter=10000. */
    public AnalyticPDFHestonEngine(final HestonModel model) {
        this(model, 1.0e-6);
    }

    public AnalyticPDFHestonEngine(final HestonModel model, final double integrationEps) {
        this(model, integrationEps, 10000);
    }

    public AnalyticPDFHestonEngine(final HestonModel model, final double integrationEps,
            final int maxIntegrationIterations) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        this.integrationEps_ = integrationEps;
        this.maxIntegrationIterations_ = maxIntegrationIterations;
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;

        QL.require(args.exercise.type() == Exercise.Type.European, "not an European option");

        final double t = model().process().time(args.exercise.lastDate());

        // 8-sigma grid in expected variance.
        final double xMax = 8.0 * Math.sqrt(model().process().theta() * t +
                (model().process().v0() - model().process().theta()) * (1.0 - JQuantMath.exp(
                        -model().process().kappa() * t)) / model().process().kappa());

        final double x0 = JQuantMath.log(model().process().s0().currentLink().value());
        final double rD = model().process().riskFreeRate().currentLink().discount(t);
        final double qD = model().process().dividendYield().currentLink().discount(t);
        final double drift = x0 + JQuantMath.log(rD / qD);

        final Payoff payoff = args.payoff;
        final Ops.DoubleOp integrand = new Ops.DoubleOp() {
            @Override
            public double op(final double x) {
                return weightedPayoff(payoff, x, t);
            }
        };

        final double value = new GaussLobattoIntegral(maxIntegrationIterations_, integrationEps_).op(integrand,
                -xMax + drift, xMax + drift);

        ((OneAssetOption.ResultsImpl) results_).value = value;
    }

    /** Probability density at log-spot {@code x_t} and time {@code t}. */
    public double Pv(final double x_t, final double t) {
        return new HestonRNDCalculator(model().process(), integrationEps_, maxIntegrationIterations_).pdf(x_t, t);
    }

    /** Cumulative distribution {@code Pr(S_T < S)} at time {@code t}. */
    public double cdf(final double s, final double t) {
        return new HestonRNDCalculator(model().process(), integrationEps_,
                maxIntegrationIterations_).cdf(JQuantMath.log(s), t);
    }

    private double weightedPayoff(final Payoff payoff, final double x_t, final double t) {
        final double rD = model().process().riskFreeRate().currentLink().discount(t);
        final double s_t = JQuantMath.exp(x_t);
        final double payoffVal = payoff.get(s_t);
        return (payoffVal != 0.0) ? payoffVal * Pv(x_t, t) * rD : 0.0;
    }
}
