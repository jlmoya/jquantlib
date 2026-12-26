/*
 Copyright (C) 2009 Ueli Hofstetter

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

package org.jquantlib.processes;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.BoostNonCentralChiSquared;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.integrals.SegmentIntegral;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

public class HestonProcess extends StochasticProcess {

    private final Handle< YieldTermStructure > riskFreeRate_, dividendYield_;
    private final Handle< Quote > s0_;
    private final double v0_, kappa_, theta_, sigma_, rho_;
    private final Discretization discretization_;


    public HestonProcess(final Handle< YieldTermStructure > riskFreeRate,
            final Handle< YieldTermStructure > dividendYield, final Handle< Quote > s0, final double v0,
            final double kappa, final double theta, final double sigma, final double rho) {
        this(riskFreeRate, dividendYield, s0, v0, kappa, theta, sigma, rho, Discretization.QuadraticExponentialMartingale);
    }

    public HestonProcess(final Handle< YieldTermStructure > riskFreeRate,
            final Handle< YieldTermStructure > dividendYield, final Handle< Quote > s0, final double v0,
            final double kappa, final double theta, final double sigma, final double rho, final Discretization d) {

        // Seems like constructor which takes a Discretization must belong to
        // StochasticProcess and not StochasticProcess1D

        this.riskFreeRate_ = (riskFreeRate);
        this.dividendYield_ = (dividendYield);
        this.s0_ = (s0);
        this.v0_ = v0;
        this.kappa_ = kappa;
        this.theta_ = theta;
        this.sigma_ = sigma;
        this.rho_ = rho;
        this.discretization_ = (d);

        this.riskFreeRate_.addObserver(this);
        this.dividendYield_.addObserver(this);
        this.s0_.addObserver(this);
    }

    public final double v0() {
        return v0_;
    }

    public final double rho() {
        return rho_;
    }

    public final double kappa() {
        return kappa_;
    }

    public final double theta() {
        return theta_;
    }

    public final double sigma() {
        return sigma_;
    }

    public final Handle< Quote > s0() {
        return s0_;
    }

    public final Handle< YieldTermStructure > dividendYield() {
        return dividendYield_;
    }

    public Handle< YieldTermStructure > riskFreeRate() {
        return riskFreeRate_;
    }

    @Override
    public Array initialValues() {
        return new Array(new double[] { s0_.currentLink().value(), v0_ });
    }

    //
    // Overrides StochasticProcess
    //

    @Override
    public int size() {
        return 2;
    }

    /**
     * Number of Brownian factors driving the process. The three BroadieKaya exact schemes need an extra independent
     * normal draw for the conditional integrated-variance Fourier inversion (see {@link HestonHelpers#cdfNuDs}); all
     * other discretizations use 2 factors. Mirrors C++ HestonProcess::factors().
     */
    public int factors() {
        switch ( discretization_ ) {
        case BroadieKayaExactSchemeLobatto:
        case BroadieKayaExactSchemeLaguerre:
        case BroadieKayaExactSchemeTrapezoidal:
            return 3;
        default:
            return 2;
        }
    }

    @Override
    public final/* @Time */double time(final Date d) {
        return riskFreeRate_.currentLink().dayCounter().yearFraction(riskFreeRate_.currentLink().referenceDate(), d);
    }

    @Override
    public Array drift(/* Time */final double t, final Array x) {
        final double x1 = x.get(1);
        final double vol = (x1 > 0.0)
                ? Math.sqrt(x1)
                : (discretization_ == Discretization.Reflection) ? -Math.sqrt(-x1) : 0.0;

        final double[] result = new double[2];
        result[0] = riskFreeRate_.currentLink().forwardRate(t, t, Compounding.Continuous).rate()
                - dividendYield_.currentLink().forwardRate(t, t, Compounding.Continuous).rate() - 0.5 * vol * vol;

        result[1] = kappa_ * (theta_ - ((discretization_ == Discretization.PartialTruncation) ? x1 : vol * vol));
        return new Array(result);
    }

    @Override
    public Matrix diffusion(/* @Time */final double time, final Array x) {
        /*
         * the correlation matrix is | 1 rho | | rho 1 | whose square root (which is used here) is | 1 0 | | rho sqrt(1-rho^2) |
         */
        final double x1 = x.get(1);
        final double vol = (x1 > 0.0)
                ? Math.sqrt(x1)
                : (discretization_ == Discretization.Reflection) ? -Math.sqrt(-x1) : 1e-8; // almost zero, but still showing the correlation
        final double sigma2 = sigma_ * vol;

        final Matrix result = new Matrix(2, 2);
        result.set(0, 0, vol);
        result.set(0, 1, 0.0);
        result.set(1, 0, rho_ * sigma2);
        result.set(1, 1, Math.sqrt(1.0 - rho_ * rho_) * sigma2);
        return result;
    }

    @Override
    public Array apply(final Array x0, final Array dx) {
        final double[] tmp = new double[2];
        tmp[0] = x0.get(0) * JQuantMath.exp(dx.get(0));
        tmp[1] = x0.get(1) + dx.get(1);
        return new Array(tmp);
    }

    /**
     * Exact non-central chi-squared sampling for the variance leg. Port of C++ v1.42.1 hestonprocess.cpp lines
     * 569-582.
     */
    private double varianceDistribution(final double v, final double dw, final double dt) {
        final double df = 4.0 * theta_ * kappa_ / (sigma_ * sigma_);
        final double ncp =
                4.0 * kappa_ * JQuantMath.exp(-kappa_ * dt) / (sigma_ * sigma_ * (1.0 - JQuantMath.exp(-kappa_ * dt)))
                        * v;

        final double cn = new org.jquantlib.math.distributions.CumulativeNormalDistribution().op(dw);
        final double p = CppMath.min(1.0 - Constants.QL_EPSILON, CppMath.max(0.0, cn));

        final double x = new org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution(df, ncp,
                100, 1.0e-8).op(p);
        return sigma_ * sigma_ * (1.0 - JQuantMath.exp(-kappa_ * dt)) / (4.0 * kappa_) * x;
    }

    /** Joint probability density, with an accuracy of 1.0e-3 for the integration bound. */
    public double pdf(final double x, final double v, final double t) {
        return pdf(x, v, t, 1.0e-3);
    }

    /**
     * Joint probability density of the logarithm of the spot and the variance.
     *
     * @param x   logarithm of the spot
     * @param v   variance
     * @param t   time
     * @param eps accuracy of the integration bound
     */
    public double pdf(final double x, final double v, final double t, final double eps) {
        final double k = sigma_ * sigma_ * (1.0 - JQuantMath.exp(-kappa_ * t)) / (4.0 * kappa_);
        final double a = JQuantMath.log(dividendYield_.currentLink().discount(t)
                / riskFreeRate_.currentLink().discount(t))
                + rho_ / sigma_ * (v - v0_ - kappa_ * theta_ * t);
        // C++ also searches for a bound with eps here, but does not use what it finds
        final double upper = 2.0 * HestonHelpers.cornishFisherEps(this, v0_, v, t, 1.0e-3);
        final double ncp = 4.0 * kappa_ * JQuantMath.exp(-kappa_ * t) / ((sigma_ * sigma_) * (1.0 - JQuantMath.exp(-kappa_ * t))) * v0_;
        return new SegmentIntegral(100).op(xi -> HestonHelpers.intPh(this, a, x, xi, v0_, v, t), Constants.QL_EPSILON, upper)
                * new BoostNonCentralChiSquared(4.0 * theta_ * kappa_ / (sigma_ * sigma_), ncp).pdf(v / k) / k;
    }

    @Override
    public Array evolve(/* @Time */final double t0, final Array x0, /* @Time */final double dt, final Array dw) {
        final double[] retVal = new double[2];
        double vol, vol2, mu, nu;

        final double sdt = Math.sqrt(dt);

        final double x00 = x0.get(0);
        final double x01 = x0.get(1);
        final double dw0 = dw.get(0);
        final double dw1 = dw.get(1);

        switch ( discretization_ ) {
        // For the definition of PartialTruncation, FullTruncation
        // and Reflection see Lord, R., R. Koekkoek and D. van Dijk (2006),
        // "A Comparison of biased simulation schemes for
        // stochastic volatility models",
        // Working Paper, Tinbergen Institute
        case PartialTruncation:
            vol = (x01 > 0.0) ? Math.sqrt(x01) : 0.0;
            vol2 = sigma_ * vol;
            mu = riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate() - 0.5 * vol * vol;
            nu = kappa_ * (theta_ - x01);

            retVal[0] = x00 * JQuantMath.exp(mu * dt + vol * dw0 * sdt);
            retVal[1] = x01 + nu * dt + vol2 * sdt * (rho_ * dw0 + Math.sqrt(1.0 - rho_ * rho_) * dw1);
            break;
        case FullTruncation:
            vol = (x01 > 0.0) ? Math.sqrt(x01) : 0.0;
            vol2 = sigma_ * vol;
            mu = riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate() - 0.5 * vol * vol;
            nu = kappa_ * (theta_ - vol * vol);

            retVal[0] = x00 * JQuantMath.exp(mu * dt + vol * dw0 * sdt);
            retVal[1] = x01 + nu * dt + vol2 * sdt * (rho_ * dw0 + Math.sqrt(1.0 - rho_ * rho_) * dw1);
            break;
        case Reflection:
            vol = Math.sqrt(Math.abs(x01));
            vol2 = sigma_ * vol;
            mu = riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate() - 0.5 * vol * vol;
            nu = kappa_ * (theta_ - vol * vol);

            retVal[0] = x00 * JQuantMath.exp(mu * dt + vol * dw0 * sdt);
            retVal[1] = vol * vol + nu * dt + vol2 * sdt * (rho_ * dw0 + Math.sqrt(1.0 - rho_ * rho_) * dw1);
            break;
        case NonCentralChiSquareVariance: {
            // Alan Lewis decorrelation trick — exact sampling for the
            // variance process, equity process driven by Ito-correction.
            // Mirrors C++ v1.42.1 hestonprocess.cpp lines 444-460.
            vol = (x01 > 0.0) ? Math.sqrt(x01) : 0.0;
            mu = riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - 0.5 * vol * vol;

            retVal[1] = varianceDistribution(x01, dw1, dt);
            final double dy = (mu - rho_ / sigma_ * kappa_ * (theta_ - vol * vol)) * dt + vol * Math.sqrt(1.0 - rho_ * rho_) * dw0 * sdt;
            retVal[0] = x00 * JQuantMath.exp(dy + rho_ / sigma_ * (retVal[1] - x01));
            break;
        }
        case QuadraticExponential:
        case QuadraticExponentialMartingale: {
            // Port of QuantLib v1.42.1 QuadraticExponential /
            // QuadraticExponentialMartingale branch,
            // ql/processes/hestonprocess.cpp 461-516. See Leif
            // Andersen, "Efficient Simulation of the Heston Stochastic
            // Volatility Model" (2008) for the derivation.
            final double ex = JQuantMath.exp(-kappa_ * dt);
            final double m = theta_ + (x01 - theta_) * ex;
            final double s2 =
                    x01 * sigma_ * sigma_ * ex / kappa_ * (1 - ex) + theta_ * sigma_ * sigma_ / (2 * kappa_) * (1
                            - ex) * (1 - ex);
            final double psi = s2 / (m * m);

            final double g1 = 0.5;
            final double g2 = 0.5;
            double k0 = -rho_ * kappa_ * theta_ * dt / sigma_;
            final double k1 = g1 * dt * (kappa_ * rho_ / sigma_ - 0.5) - rho_ / sigma_;
            final double k2 = g2 * dt * (kappa_ * rho_ / sigma_ - 0.5) + rho_ / sigma_;
            final double k3 = g1 * dt * (1 - rho_ * rho_);
            final double k4 = g2 * dt * (1 - rho_ * rho_);
            final double A = k2 + 0.5 * k4;

            if ( psi < 1.5 ) {
                final double b2 = 2 / psi - 1 + Math.sqrt(2 / psi * (2 / psi - 1));
                final double b = Math.sqrt(b2);
                final double a = m / (1 + b2);

                if ( discretization_ == Discretization.QuadraticExponentialMartingale ) {
                    // martingale correction; mirrors hestonprocess.cpp 488-493
                    QL.require(A < 1 / (2 * a), "illegal value");
                    k0 = -A * b2 * a / (1 - 2 * A * a) + 0.5 * JQuantMath.log(1 - 2 * A * a) - (k1 + 0.5 * k3) * x01;
                }
                retVal[1] = a * (b + dw1) * (b + dw1);
            } else {
                final double pp = (psi - 1) / (psi + 1);
                final double beta = (1 - pp) / m;
                final double u = new CumulativeNormalDistribution().op(dw1);

                if ( discretization_ == Discretization.QuadraticExponentialMartingale ) {
                    // martingale correction; mirrors hestonprocess.cpp 502-506
                    QL.require(A < beta, "illegal value");
                    k0 = -JQuantMath.log(pp + beta * (1 - pp) / (beta - A)) - (k1 + 0.5 * k3) * x01;
                }
                retVal[1] = (u <= pp) ? 0.0 : JQuantMath.log((1 - pp) / (1 - u)) / beta;
            }

            mu = riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate();

            retVal[0] = x00 * JQuantMath.exp(
                    mu * dt + k0 + k1 * x01 + k2 * retVal[1] + Math.sqrt(k3 * x01 + k4 * retVal[1]) * dw0);
            break;
        }
        case BroadieKayaExactSchemeLobatto:
        case BroadieKayaExactSchemeLaguerre:
        case BroadieKayaExactSchemeTrapezoidal: {
            // Exact simulation per Broadie-Kaya 2006. Phase 2f WI-3
            // C.4-C.6 port of C++ hestonprocess.cpp lines 517-543.
            // Variance leg via non-central chi-squared inversion;
            // conditional integrated-variance via Fourier inversion
            // dispatched on the three subschemes (HestonHelpers).
            final double nu_0 = x01;
            final double nu_t = varianceDistribution(nu_0, dw1, dt);

            final double dw2 = dw.get(2);
            final double cnX = new CumulativeNormalDistribution().op(dw2);
            final double xVal = CppMath.min(1.0 - Constants.QL_EPSILON, CppMath.max(0.0, cnX));

            // Brent solve cdf_nu_ds_minus_x for vds. Mirrors
            // C++:  Brent().solve(lambda, 1e-5, theta_*dt, 0.1*theta_*dt)
            final HestonProcess self = this;
            final Ops.DoubleOp resid = new Ops.DoubleOp() {
                public double op(final double xi) {
                    return HestonHelpers.cdfNuDsMinusX(self, xi, nu_0, nu_t, dt, discretization_, xVal);
                }
            };
            final double vds = new Brent().solve(resid, 1.0e-5, theta_ * dt, 0.1 * theta_ * dt);

            final double vdw = (nu_t - nu_0 - kappa_ * theta_ * dt + kappa_ * vds) / sigma_;

            final double muLocal = (riskFreeRate_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()
                    - dividendYield_.currentLink().forwardRate(t0, t0 + dt, Compounding.Continuous).rate()) * dt
                    - 0.5 * vds + rho_ * vdw;

            final double sig = Math.sqrt((1 - rho_ * rho_) * vds);
            final double s = x00 * JQuantMath.exp(muLocal + sig * dw0);

            retVal[0] = s;
            retVal[1] = nu_t;
            break;
        }
        default:
            throw new LibraryException("unknown discretization schema");
        }

        return new Array(retVal);
    }

    public enum Discretization {
        PartialTruncation, FullTruncation, Reflection, NonCentralChiSquareVariance, QuadraticExponential,
        QuadraticExponentialMartingale, BroadieKayaExactSchemeLobatto, BroadieKayaExactSchemeLaguerre,
        BroadieKayaExactSchemeTrapezoidal
    }

}
