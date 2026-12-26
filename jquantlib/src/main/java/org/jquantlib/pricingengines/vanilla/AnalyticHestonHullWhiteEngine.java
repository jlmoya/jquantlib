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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2007 Klaus Spanderen
 Copyright (C) 2007 StatPro Italia srl
*/
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;

/**
 * Analytic Heston engine including stochastic interest rates (Hull-White).
 *
 * <p>Port of C++ {@code ql/pricingengines/vanilla/analytichestonhullwhiteengine.hpp}.
 *
 * <p>Prices a European option on the joint dynamics
 * <pre>
 *   dS = (r - d) S dt + sqrt(v) S dW1
 *   dv = kappa (theta - v) dt + sigma sqrt(v) dW2
 *   dr = (theta(t) - a r) dt + eta dW3
 *   dW1 dW2 = rho dt,   dW1 dW3 = 0,   dW2 dW3 = 0
 * </pre>
 *
 * <p>The engine adds the term {@code (-m * u^2, u * (m - 2 m (j - 1)))} to the exponent of the Heston integrand, where
 * {@code m} is half the variance of the integrated short rate.
 *
 * <p>References:
 * <ul>
 *   <li>K. in't Hout, J. Bierkens, A. von der Ploeg, J. in't Panhuis,
 *       <i>A semi closed-form analytic pricing formula for call options in a
 *       hybrid Heston-Hull-White model</i>.</li>
 *   <li>A. Sepp, <i>Pricing European-Style Options under Jump Diffusion
 *       Processes with Stochastic Volatility: Applications of Fourier
 *       Transform</i>.</li>
 * </ul>
 *
 * @category vanillaengines
 */
public class AnalyticHestonHullWhiteEngine extends AnalyticHestonEngine {

    protected final HullWhite hullWhiteModel_;

    /** Set by {@link #calculate()}. */
    private double m_;
    private double a_;
    private double sigma_;

    /** Gauss-Laguerre integration of order 144. */
    public AnalyticHestonHullWhiteEngine(final HestonModel hestonModel, final HullWhite hullWhiteModel) {
        this(hestonModel, hullWhiteModel, 144);
    }

    public AnalyticHestonHullWhiteEngine(final HestonModel hestonModel, final HullWhite hullWhiteModel,
            final int integrationOrder) {
        this(hestonModel, hullWhiteModel, Integration.gaussLaguerre(integrationOrder));
    }

    /** Adaptive Gauss-Lobatto integration. */
    public AnalyticHestonHullWhiteEngine(final HestonModel hestonModel, final HullWhite hullWhiteModel,
            final double relTolerance, final int maxEvaluations) {
        this(hestonModel, hullWhiteModel,
                Integration.gaussLobatto(relTolerance, Constants.NULL_REAL, maxEvaluations, false));
    }

    private AnalyticHestonHullWhiteEngine(final HestonModel hestonModel, final HullWhite hullWhiteModel,
            final Integration integration) {
        super(hestonModel, ComplexLogFormula.Gatheral, integration);
        this.hullWhiteModel_ = hullWhiteModel;
        setParameters();
        this.hullWhiteModel_.addObserver(this);
    }

    @Override
    public void update() {
        setParameters();
        super.update();
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;
        final double t = process().time(args.exercise.lastDate());
        if ( a_ * t > JQuantMath.pow(Constants.QL_EPSILON, 0.25) ) {
            m_ = sigma_ * sigma_ / (2.0 * a_ * a_)
                    * (t + 2.0 / a_ * JQuantMath.exp(-a_ * t) - 1.0 / (2.0 * a_) * JQuantMath.exp(
                    -2.0 * a_ * t) - 3.0 / (2.0 * a_));
        } else {
            // limit for small a
            m_ = 0.5 * sigma_ * sigma_ * t * t * t * (1.0 / 3.0 - 0.25 * a_ * t + 7.0 / 60.0 * a_ * a_ * t * t);
        }
        super.calculate();
    }

    @Override
    protected Complex addOnTerm(final double u, final double t, final int j) {
        return new Complex(-m_ * u * u, u * (m_ - 2.0 * m_ * (j - 1)));
    }

    /** The mean reversion of the Hull-White model. */
    protected double aHW() {
        return a_;
    }

    /** The volatility of the Hull-White model. */
    protected double sigmaHW() {
        return sigma_;
    }

    private void setParameters() {
        a_ = hullWhiteModel_.params().get(0);
        sigma_ = hullWhiteModel_.params().get(1);
    }
}
