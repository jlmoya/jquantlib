/*
 Copyright (C) 2015 Johannes Göttker-Schnetmann
 Copyright (C) 2015 Klaus Spanderen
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

package org.jquantlib.methods.finitedifferences.utilities;

import org.jquantlib.math.distributions.BoostGamma;
import org.jquantlib.math.distributions.BoostNonCentralChiSquared;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Risk-neutral density calculator for the square-root process
 * <pre>  dV_t = kappa*(theta - V_t)*dt + sigma*sqrt(V_t)*dW_t  </pre>.
 *
 * <p>Java port of QuantLib {@code ql/methods/finitedifferences/utilities/squarerootprocessrndcalculator.{hpp,cpp}}. The
 * conditional distribution is non-central chi-squared and the stationary one a gamma distribution.
 */
public class SquareRootProcessRNDCalculator implements RiskNeutralDensityCalculator {

    private final double v0_;
    private final double kappa_;
    private final double theta_;
    private final double d_;
    private final double df_;

    public SquareRootProcessRNDCalculator(final double v0, final double kappa, final double theta, final double sigma) {
        this.v0_ = v0;
        this.kappa_ = kappa;
        this.theta_ = theta;
        this.d_ = 4.0 * kappa / (sigma * sigma);
        this.df_ = d_ * theta;
    }

    @Override
    public double pdf(final double v, final double t) {
        final double k = scale(t);
        return distribution(k, t).pdf(v * k) * k;
    }

    @Override
    public double cdf(final double v, final double t) {
        final double k = scale(t);
        return distribution(k, t).cdf(v * k);
    }

    @Override
    public double invcdf(final double q, final double t) {
        final double k = scale(t);
        return distribution(k, t).quantile(q) / k;
    }

    public double stationary_pdf(final double v) {
        final double alpha = 0.5 * df_;
        final double beta = alpha / theta_;
        return JQuantMath.pow(beta, alpha) * JQuantMath.pow(v, alpha - 1.0)
                * JQuantMath.exp(-beta * v - BoostGamma.lgamma(alpha));
    }

    public double stationary_cdf(final double v) {
        final double alpha = 0.5 * df_;
        return BoostGamma.gammaP(alpha, alpha / theta_ * v);
    }

    public double stationary_invcdf(final double q) {
        final double alpha = 0.5 * df_;
        return BoostGamma.gammaPInv(alpha, q) / (alpha / theta_);
    }

    private double scale(final double t) {
        return d_ / (1.0 - JQuantMath.exp(-kappa_ * t));
    }

    private BoostNonCentralChiSquared distribution(final double k, final double t) {
        return new BoostNonCentralChiSquared(df_, k * v0_ * JQuantMath.exp(-kappa_ * t));
    }
}
