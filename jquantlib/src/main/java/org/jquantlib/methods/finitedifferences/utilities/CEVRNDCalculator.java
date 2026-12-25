/*
 Copyright (C) 2018 Klaus Spanderen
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

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.BoostGamma;
import org.jquantlib.math.distributions.BoostNonCentralChiSquared;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Risk-neutral density calculator for the constant elasticity of variance (CEV) process with absorbing boundary at
 * {@code f = 0}.
 *
 * <p>Process:
 * <pre>  df_t = alpha * f_t^beta * dW_t</pre>
 *
 * <p>Java port of
 * {@code ql/methods/finitedifferences/utilities/cevrndcalculator.{hpp,cpp}}.
 *
 * <p>The distribution is non-central chi-squared after a change of variable. Below {@code delta = 2} the quantile starts
 * from Sankaran's approximation and is refined by a solver.
 */
public class CEVRNDCalculator extends RiskNeutralDensityCalculator {

    private final double f0_;
    private final double alpha_;
    private final double beta_;
    private final double delta_;
    private final double x0_;

    public CEVRNDCalculator(final double f0, final double alpha, final double beta) {
        QL.require(beta != 1.0, "beta can not be one");
        this.f0_ = f0;
        this.alpha_ = alpha;
        this.beta_ = beta;
        this.delta_ = (1.0 - 2.0 * beta) / (1.0 - beta);
        this.x0_ = X(f0);
    }

    private static double squared(final double x) {
        return x * x;
    }

    /** Mass absorbed at zero, which there is only for delta below two. */
    public double massAtZero(final double t) {
        return delta_ < 2.0 ? 1.0 - BoostGamma.gammaP(-0.5 * delta_ + 1.0, x0_ / (2.0 * t)) : 0.0;
    }

    @Override
    public double pdf(final double f, final double t) {
        final double y = X(f);
        if (delta_ < 2.0) {
            return new BoostNonCentralChiSquared(4.0 - delta_, y / t).pdf(x0_ / t) / t * 2.0 * (1.0 - beta_) * y / f;
        }
        return new BoostNonCentralChiSquared(delta_, x0_ / t).pdf(y / t) / t * 2.0 * (beta_ - 1.0) * y / f;
    }

    @Override
    public double cdf(final double f, final double t) {
        final double y = X(f);
        if (delta_ < 2.0) {
            return 1.0 - new BoostNonCentralChiSquared(2.0 - delta_, y / t).cdf(x0_ / t);
        }
        return 1.0 - new BoostNonCentralChiSquared(delta_, x0_ / t).cdf(y / t);
    }

    @Override
    public double invcdf(final double q, final double t) {
        if (delta_ >= 2.0) {
            return invX(t * new BoostNonCentralChiSquared(delta_, x0_ / t).quantile(1.0 - q));
        }
        if (f0_ < Constants.QL_EPSILON || q < massAtZero(t)) {
            return 0.0;
        }

        final double x = new InverseCumulativeNormal().op(1.0 - q);
        final double y0 = X(f0_) / t;
        try {
            final Brent brent = new Brent();
            brent.setMaxEvaluations(20);
            final double guess = invX(brent.solve(c -> sankaranApprox(c, t, x), 1.0e-8, y0, 0.02 * y0) * t);
            return new InvCDFHelper(this, guess, 1.0e-8, 100).inverseCDF(q, t);
        } catch (final ArithmeticException | LibraryException e) {
            return new InvCDFHelper(this, f0_, 1.0e-8, 100).inverseCDF(q, t);
        }
    }

    private double X(final double f) {
        final double ab = alpha_ * (1.0 - beta_);
        return JQuantMath.pow(f, 2.0 * (1.0 - beta_)) / (ab * ab);
    }

    private double invX(final double x) {
        final double ab = alpha_ * (1.0 - beta_);
        return JQuantMath.pow(x * ab * ab, 1.0 / (2.0 * (1.0 - beta_)));
    }

    /**
     * Sankaran approximation — maps candidate c (= y/t) back to a standard-normal deviate and subtracts the target
     * {@code x}. Used as objective function for the Brent solver.
     */
    private double sankaranApprox(final double c, final double t, final double x) {
        final double a = x0_ / t;
        final double b = 2.0 - delta_;

        final double cClamped = Math.max(c, -0.45 * b);

        final double h = 1 - 2 * (b + cClamped) * (b + 3 * cClamped) / (3 * squared(b + 2 * cClamped));
        final double p = (b + 2 * cClamped) / squared(b + cClamped);
        final double m = (h - 1) * (1 - 3 * h);

        final double u = (JQuantMath.pow(a / (b + cClamped), h) - (1 + h * p * (h - 1 - 0.5 * (2 - h) * m * p))) / (h
                * Math.sqrt(2 * p) * (1 + 0.5 * m * p));

        return u - x;
    }
}
