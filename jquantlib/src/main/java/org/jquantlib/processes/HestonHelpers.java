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
 */
package org.jquantlib.processes;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.ModifiedBesselFunction;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.integrals.ExponentialIntegral;
import org.jquantlib.math.integrals.GaussLaguerreIntegration;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Static helpers for the Heston process Fourier-inversion machinery used by the BroadieKaya exact-simulation
 * discretizations. Port of the anonymous-namespace functions in C++ v1.44.1 {@code ql/processes/hestonprocess.cpp} (lines
 * 113-291).
 *
 * <p>Public methods are static and pure (no shared state) so they can
 * be called freely from {@link HestonProcess#evolve}. The expensive {@link GaussLaguerreIntegration}{@code (128)}
 * instance is created once per call site rather than memoized statically — the cost is dwarfed by the integrand
 * evaluations.
 */
public final class HestonHelpers {

    private static final double M_2_PI = 2.0 / Math.PI;
    private static final GaussLaguerreIntegration GAUSS_LAGUERRE = new GaussLaguerreIntegration(128);

    private HestonHelpers() {
    }

    /**
     * Continuous Heston characteristic function (Broadie/Kaya 2006, formula 13). Returns the complex value used by the
     * Fourier inversion of the conditional integrated-variance distribution. Mirrors the {@code Phi} lambda in C++
     * hestonprocess.cpp.
     */
    public static Complex phi(final HestonProcess process, final Complex a, final double nu_0, final double nu_t,
            final double dt) {
        final double theta = process.theta();
        final double kappa = process.kappa();
        final double sigma = process.sigma();
        final double sigma2 = sigma * sigma;

        // ga = sqrt(kappa^2 - 2*sigma^2 * a * i)
        final Complex i = Complex.I;
        final Complex ga = Complex.real(kappa * kappa).sub(a.mul(i).mul(2.0 * sigma2)).sqrt();

        final double d = 4.0 * theta * kappa / sigma2;
        final double nu = 0.5 * d - 1.0;

        // z = ga*exp(-0.5*ga*dt) / (1 - exp(-ga*dt))
        final Complex egaDt = ga.mul(-dt).exp();             // e^{-ga*dt}
        final Complex eGa05Dt = ga.mul(-0.5 * dt).exp();       // e^{-0.5*ga*dt}
        final Complex oneMinus = Complex.ONE.sub(egaDt);
        final Complex z = ga.mul(eGa05Dt).div(oneMinus);
        // log_z = -0.5*ga*dt + log(ga / (1 - exp(-ga*dt)))
        final Complex logZ = ga.mul(-0.5 * dt).add(ga.div(oneMinus).log());

        // alpha = 4*ga*exp(-0.5*ga*dt) / (sigma2 * (1 - exp(-ga*dt)))
        final Complex alpha = ga.mul(eGa05Dt).mul(4.0).div(oneMinus.mul(sigma2));
        // beta = 4*kappa*exp(-0.5*kappa*dt) / (sigma2 * (1 - exp(-kappa*dt)))
        final double ekDt = JQuantMath.exp(-kappa * dt);
        final double ek05Dt = JQuantMath.exp(-0.5 * kappa * dt);
        final double beta = 4.0 * kappa * ek05Dt / (sigma2 * (1.0 - ekDt));

        // Prefactor: ga * exp(-0.5*(ga - kappa)*dt) * (1 - exp(-kappa*dt))
        //           / (kappa * (1 - exp(-ga*dt)))
        final Complex prefac = ga.mul(ga.sub(kappa).mul(-0.5 * dt).exp()).mul(1.0 - ekDt).div(oneMinus.mul(kappa));

        // exp((nu_0 + nu_t)/sigma2 *
        //   (kappa*(1+e^{-kappa dt})/(1-e^{-kappa dt})
        //    - ga*(1+e^{-ga dt})/(1-e^{-ga dt})))
        final double sumNu = (nu_0 + nu_t) / sigma2;
        final Complex bracket = Complex.real(kappa * (1.0 + ekDt) / (1.0 - ekDt))
                .sub(ga.mul(Complex.ONE.add(egaDt)).div(oneMinus));
        final Complex expBracket = bracket.mul(sumNu).exp();

        // exp(nu * log_z) / z^nu
        final Complex expNuLogZ = logZ.mul(nu).exp();
        final Complex zPowNu = z.pow(nu);

        // Bessel ratio for nu_t > 1e-8, else (alpha/beta)^nu
        final Complex besselFactor;
        if ( nu_t > 1e-8 ) {
            final Complex sqrtNu = Complex.real(Math.sqrt(nu_0 * nu_t));
            final Complex num = ModifiedBesselFunction.i(nu, sqrtNu.mul(alpha));
            final Complex den = ModifiedBesselFunction.i(nu, sqrtNu.mul(beta));
            besselFactor = num.div(den);
        } else {
            besselFactor = alpha.div(beta).pow(nu);
        }

        return prefac.mul(expBracket).mul(expNuLogZ).div(zPowNu).mul(besselFactor);
    }

    /**
     * Real kernel for the Fourier inversion of the conditional integrated-variance CDF. Mirrors {@code ch} in C++.
     */
    public static double ch(final HestonProcess process, final double x, final double u, final double nu_0,
            final double nu_t, final double dt) {
        return M_2_PI * JQuantMath.sin(u * x) / u * phi(process, Complex.real(u), nu_0, nu_t, dt).real();
    }

    /** Kernel of the density of the integrated variance y, times the density of x given y. Mirrors {@code int_ph} in C++. */
    static double intPh(final HestonProcess process, final double a, final double x, final double y, final double nu_0,
            final double nu_t, final double t) {
        final double rho = process.rho();
        final double kappa = process.kappa();
        final double sigma = process.sigma();
        final double x0 = JQuantMath.log(process.s0().currentLink().value());
        final double d = x - x0 - a + y * (0.5 - rho * kappa / sigma);
        return GAUSS_LAGUERRE.op(u -> M_2_PI * JQuantMath.cos(u * y)
                * phi(process, Complex.real(u), nu_0, nu_t, t).real())
                / Math.sqrt(2.0 * Math.PI * (1.0 - rho * rho) * y)
                        * JQuantMath.exp(-0.5 * (d * d) / (y * (1.0 - rho * rho)));
    }

    /**
     * Cornish-Fisher upper-tail quantile estimate for the conditional integrated-variance distribution, used to set the
     * integration bounds for {@link #cdfNuDs}. Mirrors {@code cornishFisherEps}.
     */
    public static double cornishFisherEps(final HestonProcess process, final double nu_0, final double nu_t,
            final double dt, final double eps) {
        final double d = 1e-2;
        final double p2 = phi(process, Complex.of(0.0, -2 * d), nu_0, nu_t, dt).real();
        final double p1 = phi(process, Complex.of(0.0, -d), nu_0, nu_t, dt).real();
        final double p0 = phi(process, Complex.of(0.0, 0.0), nu_0, nu_t, dt).real();
        final double pm1 = phi(process, Complex.of(0.0, d), nu_0, nu_t, dt).real();
        final double pm2 = phi(process, Complex.of(0.0, 2 * d), nu_0, nu_t, dt).real();

        final double avg = (pm2 - 8 * pm1 + 8 * p1 - p2) / (12 * d);
        final double m2 = (-pm2 + 16 * pm1 - 30 * p0 + 16 * p1 - p2) / (12 * d * d);
        final double var = m2 - avg * avg;
        final double stdDev = Math.sqrt(var);

        final double m3 = (-0.5 * pm2 + pm1 - p1 + 0.5 * p2) / (d * d * d);
        final double skew = (m3 - 3 * var * avg - avg * avg * avg) / (var * stdDev);

        final double m4 = (pm2 - 4 * pm1 + 6 * p0 - 4 * p1 + p2) / (d * d * d * d);
        final double kurt = (m4 - 4 * m3 * avg + 6 * m2 * avg * avg - 3 * avg * avg * avg * avg) / (var * var);

        final double q = new InverseCumulativeNormal().op(1.0 - eps);
        final double w = q + (q * q - 1) / 6 * skew + (q * q * q - 3 * q) / 24 * (kurt - 3)
                - (2 * q * q * q - 5 * q) / 36 * skew * skew;

        return avg + w * stdDev;
    }

    /**
     * Fourier-inverted conditional integrated-variance CDF evaluated at point {@code x}, dispatched on the BroadieKaya
     * integration method. Mirrors {@code cdf_nu_ds} in C++.
     */
    public static double cdfNuDs(final HestonProcess process, final double x, final double nu_0, final double nu_t,
            final double dt, final HestonProcess.Discretization discretization) {
        final double eps = 1e-4;
        final double u_eps = CppMath.min(100.0, CppMath.max(0.1, cornishFisherEps(process, nu_0, nu_t, dt, eps)));

        switch ( discretization ) {
        case BroadieKayaExactSchemeLaguerre: {
            double upper = u_eps / 2.0;
            while ( Math.abs(phi(process, Complex.real(upper), nu_0, nu_t, dt).abs() / upper) > eps ) {
                upper *= 2.0;
            }
            if ( x < upper ) {
                final double upperFinal = upper;
                final double v = GAUSS_LAGUERRE.op(new Ops.DoubleOp() {
                    public double op(double u) {
                        return ch(process, x, u, nu_0, nu_t, dt);
                    }
                });
                return CppMath.max(0.0, CppMath.min(1.0, v));
            } else {
                return 1.0;
            }
        }
        case BroadieKayaExactSchemeLobatto: {
            double upper = u_eps / 2.0;
            while ( Math.abs(phi(process, Complex.real(upper), nu_0, nu_t, dt).abs() / upper) > eps ) {
                upper *= 2.0;
            }
            if ( x < upper ) {
                final double upperFinal = upper;
                final GaussLobattoIntegral lobatto = new GaussLobattoIntegral(Integer.MAX_VALUE, eps);
                final double v = lobatto.op(new Ops.DoubleOp() {
                    public double op(double xi) {
                        return ch(process, x, xi, nu_0, nu_t, dt);
                    }
                }, Constants.QL_EPSILON, upperFinal);
                return CppMath.max(0.0, CppMath.min(1.0, v));
            } else {
                return 1.0;
            }
        }
        case BroadieKayaExactSchemeTrapezoidal: {
            final double h = 0.05;
            double si = ExponentialIntegral.Si(0.5 * h * x);
            double s = M_2_PI * si;
            Complex f;
            int j = 0;
            do {
                ++j;
                final double u = h * j;
                final double si_n = ExponentialIntegral.Si(x * (u + 0.5 * h));
                f = phi(process, Complex.real(u), nu_0, nu_t, dt);
                s += M_2_PI * f.real() * (si_n - si);
                si = si_n;
            } while ( M_2_PI * f.abs() / j > eps );
            return s;
        }
        default:
            throw new LibraryException("unknown integration method");
        }
    }

    /**
     * Solve {@code cdf_nu_ds(xi) - x0 == 0} for {@code xi} via Brent. Helper for {@link HestonProcess#evolve}
     * BroadieKaya branches. Mirrors {@code cdf_nu_ds_minus_x} + the Brent call site in C++.
     */
    public static double cdfNuDsMinusX(final HestonProcess process, final double x, final double nu_0,
            final double nu_t, final double dt, final HestonProcess.Discretization discretization, final double x0) {
        return cdfNuDs(process, x, nu_0, nu_t, dt, discretization) - x0;
    }
}
