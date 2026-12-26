/*
 Copyright (C) 2008 Richard Gomes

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

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.lang.annotation.Rate;
import org.jquantlib.lang.annotation.Real;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CubicRoots;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.VolatilityType;

import static org.jquantlib.math.Closeness.isClose;
import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.rate;

/**
 * Implements the Black equivalent volatility for the S.A.B.R. model.
 *
 * <p>Phase 4f.5 — extended to mirror the full QuantLib v1.42.1
 * {@code ql/termstructures/volatility/sabr.{hpp,cpp}} surface: lognormal, shifted-lognormal, normal (Bachelier),
 * Floc'h-Kennedy expansions, and the dispatcher overloads.
 *
 * @author <Richard Gomes>
 *
 */
public class Sabr {

    private static double squared(final double x) {
        return x * x;
    }

    /**
     * Computes the Black equivalent volatility without validating parameters
     *
     * @param strike
     * @param forward
     * @param expiryTime
     * @param alpha
     * @param beta
     * @param nu
     * @param rho
     * @return Black equivalent volatility
     * @see #validateSabrParameters(Real, Real, Real, Real)
     * @see #sabrVolatility(Rate, Rate, Time, Real, Real, Real, Real)
     */
    public double unsafeSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho) {
        return unsafeSabrLogNormalVolatility(strike, forward, expiryTime, alpha, beta, nu, rho);
    }

    /**
     * Black equivalent (lognormal) SABR volatility — mirrors C++ v1.42.1 {@code unsafeSabrLogNormalVolatility}
     * (sabr.cpp lines 37-76).
     *
     * <p>Hagan-Kumar-Lesniewski-Woodward 2002 closed-form. The Taylor branch
     * uses {@code 1.0 - 0.5*rho*z - (3.0*rho*rho-2.0)*z*z/12.0} (matches C++).
     */
    public double unsafeSabrLogNormalVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho) {

        final double oneMinusBeta = 1.0 - beta;
        final double A = JQuantMath.pow(forward * strike, oneMinusBeta);
        final double sqrtA = Math.sqrt(A);
        double logM;
        if ( !isClose(forward, strike) )
            logM = JQuantMath.log(forward / strike);
        else {
            final double epsilon = (forward - strike) / strike;
            logM = epsilon - .5 * epsilon * epsilon;
        }
        final double z = (nu / alpha) * sqrtA * logM;
        final double B = 1.0 - 2.0 * rho * z + z * z;
        final double C = oneMinusBeta * oneMinusBeta * logM * logM;
        final double tmp = (Math.sqrt(B) + z - rho) / (1.0 - rho);
        final double xx = JQuantMath.log(tmp);
        final double D = sqrtA * (1.0 + C / 24.0 + C * C / 1920.0);
        final double d = 1.0 + expiryTime * (oneMinusBeta * oneMinusBeta * alpha * alpha / (24.0 * A)
                + 0.25 * rho * beta * nu * alpha / sqrtA + (2.0 - 3.0 * rho * rho) * (nu * nu / 24.0));

        double multiplier;
        // computations become precise enough if the square of z is worth
        // slightly more than the precision machine (hence the m)
        final double m = 10;
        if ( Math.abs(z * z) > Constants.QL_EPSILON * m )
            multiplier = z / xx;
        else {
            multiplier = 1.0 - 0.5 * rho * z - (3.0 * rho * rho - 2.0) * z * z / 12.0;
        }
        return (alpha / D) * multiplier * d;
    }

    /**
     * Shifted-SABR equivalent volatility — mirrors C++ {@code unsafeShiftedSabrVolatility} (sabr.cpp lines 78-92).
     * Dispatches to lognormal or normal underlying based on volatilityType.
     */
    public double unsafeShiftedSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho, final double shift,
            final VolatilityType volatilityType) {
        if ( volatilityType == VolatilityType.Normal ) {
            return unsafeSabrNormalVolatility(strike + shift, forward + shift, expiryTime, alpha, beta, nu, rho);
        } else {
            return unsafeSabrLogNormalVolatility(strike + shift, forward + shift, expiryTime, alpha, beta, nu, rho);
        }
    }

    /**
     * Convenience overload: defaults volatilityType to ShiftedLognormal.
     */
    public double unsafeShiftedSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho, final double shift) {
        return unsafeShiftedSabrVolatility(strike, forward, expiryTime, alpha, beta, nu, rho, shift,
                VolatilityType.ShiftedLognormal);
    }

    /**
     * Normal (Bachelier-equivalent) SABR volatility — mirrors C++ v1.42.1 {@code unsafeSabrNormalVolatility} (sabr.cpp
     * lines 94-132).
     *
     * <p>Reference: <a
     * href="https://www2.deloitte.com/content/dam/Deloitte/global/Documents/Financial-Services/be-aers-fsi-sabr-sensitivities.pdf">Deloitte
     * SABR sensitivities</a>.
     */
    public double unsafeSabrNormalVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho) {
        final double oneMinusBeta = 1.0 - beta;
        final double minusBeta = -1.0 * beta;
        final double A = JQuantMath.pow(forward * strike, oneMinusBeta);
        final double sqrtA = Math.sqrt(A);
        double logM;
        if ( !isClose(forward, strike) )
            logM = JQuantMath.log(forward / strike);
        else {
            final double epsilon = (forward - strike) / strike;
            logM = epsilon - .5 * epsilon * epsilon;
        }
        final double z = (nu / alpha) * sqrtA * logM;
        final double B = 1.0 - 2.0 * rho * z + z * z;
        final double C = oneMinusBeta * oneMinusBeta * logM * logM;
        final double D = logM * logM;
        final double tmp = (Math.sqrt(B) + z - rho) / (1.0 - rho);
        final double xx = JQuantMath.log(tmp);
        final double E_1 = (1.0 + D / 24.0 + D * D / 1920.0);
        final double E_2 = (1.0 + C / 24.0 + C * C / 1920.0);
        final double E = E_1 / E_2;
        final double d = 1.0 + expiryTime * (minusBeta * (2 - beta) * alpha * alpha / (24.0 * A)
                + 0.25 * rho * beta * nu * alpha / sqrtA + (2.0 - 3.0 * rho * rho) * (nu * nu / 24.0));

        double multiplier;
        final double m = 10;
        if ( Math.abs(z * z) > Constants.QL_EPSILON * m )
            multiplier = z / xx;
        else {
            multiplier = 1.0 - 0.5 * rho * z - (3.0 * rho * rho - 2.0) * z * z / 12.0;
        }
        final double F = alpha * JQuantMath.pow(forward * strike, beta / 2.0);

        return F * E * multiplier * d;
    }

    /**
     * Generic SABR volatility (lognormal or normal) — mirrors C++ v1.42.1
     * {@code unsafeSabrVolatility(strike, forward, T, alpha, beta, nu, rho, volatilityType)}.
     */
    public double unsafeSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho,
            final VolatilityType volatilityType) {
        if ( volatilityType == VolatilityType.Normal ) {
            return unsafeSabrNormalVolatility(strike, forward, expiryTime, alpha, beta, nu, rho);
        } else {
            return unsafeSabrLogNormalVolatility(strike, forward, expiryTime, alpha, beta, nu, rho);
        }
    }

    /**
     * checks that the parameters are valid; specifically,
     * <ol>
     * <li><code>alpha</code> > 0.0</li>
     * <li><code>beta</code> >= 0.0 && <=1.0</li>
     * <li><code>nu</code> >= 0.0</li>
     * <li><code>rho*rho</code> < 1.0 </li>
     * </ol>
     *
     * @param alpha
     * @param beta
     * @param nu
     * @param rho
     */
    public void validateSabrParameters(final double alpha, final double beta, final double nu, final double rho) {
        if ( !(alpha > 0.0) ) {
            throw new LibraryException("alpha must be positive: " + number(alpha) + " not allowed");
        }
        if ( !(beta >= 0.0 && beta <= 1.0) ) {
            throw new LibraryException("beta must be in (0.0, 1.0): " + number(beta) + " not allowed");
        }
        if ( !(nu >= 0.0) ) {
            throw new LibraryException("nu must be non negative: " + number(nu) + " not allowed");
        }
        if ( !(rho * rho < 1.0) ) {
            throw new LibraryException("rho square must be less than one: " + number(rho) + " not allowed");
        }
    }

    /**
     *
     * Computes the S.A.B.R. volatility
     * <p>
     * Checks S.A.B.R. model parameters using {@code #validateSabrParameters(Real, Real, Real, Real)}
     * <p>
     * Checks the terms and conditions;
     * <ol>
     * <li><code>strike</code> > 0.0</li>
     * <li><code>forward</code> > 0.0</li>
     * <li><code>expiryTime</code> >= 0.0</li>
     * </ol>
     *  @param strike
     *
     * @param forward
     * @param expiryTime
     * @param alpha
     * @param beta
     * @param nu
     * @param rho
     * @return
     * @see #unsafeSabrVolatility(Rate, Rate, Time, Real, Real, Real, Real)
     * @see #validateSabrParameters(Real, Real, Real, Real)
     */
    public double sabrVolatility(final double strike, final double forward, final double expiryTime, final double alpha,
            final double beta, final double nu, final double rho) {
        return sabrVolatility(strike, forward, expiryTime, alpha, beta, nu, rho, VolatilityType.ShiftedLognormal);
    }

    /**
     * Generic SABR volatility with explicit {@code VolatilityType} — mirrors C++ v1.42.1
     * {@code sabrVolatility(strike, ..., volatilityType)} (sabr.cpp lines 163-180).
     */
    public double sabrVolatility(final double strike, final double forward, final double expiryTime, final double alpha,
            final double beta, final double nu, final double rho, final VolatilityType volatilityType) {
        if ( !(strike > 0.0) ) {
            throw new LibraryException("strike must be positive: " + rate(strike) + " not allowed");
        }
        if ( !(forward > 0.0) ) {
            throw new LibraryException("at the money forward rate must be positive: " + rate(forward) + " not allowed");
        }
        if ( !(expiryTime >= 0.0) ) {
            throw new LibraryException("expiry time must be non-negative: " + number(expiryTime) + " not allowed");
        }
        validateSabrParameters(alpha, beta, nu, rho);
        return unsafeSabrVolatility(strike, forward, expiryTime, alpha, beta, nu, rho, volatilityType);
    }

    /**
     * Shifted SABR volatility — mirrors C++ v1.42.1 {@code shiftedSabrVolatility} (sabr.cpp lines 182-200). Validates
     * inputs and dispatches.
     */
    public double shiftedSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho, final double shift,
            final VolatilityType volatilityType) {
        if ( !(strike + shift > 0.0) ) {
            throw new LibraryException("strike+shift must be positive: " + rate(strike) + "+" + rate(shift)
                    + " not allowed");
        }
        if ( !(forward + shift > 0.0) ) {
            throw new LibraryException("at the money forward rate + shift must be positive: " + rate(forward) + " "
                    + rate(shift) + " not allowed");
        }
        if ( !(expiryTime >= 0.0) ) {
            throw new LibraryException("expiry time must be non-negative: " + number(expiryTime) + " not allowed");
        }
        validateSabrParameters(alpha, beta, nu, rho);
        return unsafeShiftedSabrVolatility(strike, forward, expiryTime, alpha, beta, nu, rho, shift, volatilityType);
    }

    /**
     * Convenience overload: shifted SABR with default ShiftedLognormal type.
     */
    public double shiftedSabrVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho, final double shift) {
        return shiftedSabrVolatility(strike, forward, expiryTime, alpha, beta, nu, rho, shift,
                VolatilityType.ShiftedLognormal);
    }

    /**
     * Floc'h-Kennedy SABR expansion — mirrors C++ v1.42.1 {@code sabrFlochKennedyVolatility} (sabr.cpp lines 202-267).
     *
     * <p>Reference: Fabien Le Floc'h and Gary Kennedy,
     * "Explicit SABR Calibration through Simple Expansions",
     * <a href="https://papers.ssrn.com/sol3/papers.cfm?abstract_id=2467231">SSRN 2467231</a>.
     *
     * <p>Uses a Taylor expansion around {@code k=F} when {@code |F/k - 1| < 0.0025},
     * otherwise the omega0 expansion.
     */
    public double sabrFlochKennedyVolatility(final double strike, final double forward, final double expiryTime,
            final double alpha, final double beta, final double nu, final double rho) {
        return new SabrFlochKennedyVolatilityImpl(forward, alpha, beta, nu, rho, expiryTime).evaluate(strike);
    }

    /**
     * Initial guess for the calibration, from the volatilities at three strikes: {@code k_0} is the strike closest to
     * the forward, {@code k_m} the one before and {@code k_p} the one after. It solves for the parameters that give
     * the same at-the-money volatility, skew and curvature.
     *
     * <p>Reference: Fabien Le Floc'h and Gary Kennedy, "Explicit SABR Calibration through Simple Expansions",
     * <a href="https://papers.ssrn.com/sol3/papers.cfm?abstract_id=2467231">SSRN 2467231</a>. The equation numbers
     * below are the ones of the paper.
     *
     * @return alpha, beta, nu and rho; beta is the one given
     */
    public double[] sabrGuess(final double k_m, final double vol_m, final double k_0, final double vol_0,
            final double k_p, final double vol_p, final double forward, final double expiryTime, final double beta,
            final double shift, final VolatilityType volatilityType) {

        final double T = expiryTime;
        final double fb = forward + shift;

        // log-moneyness
        final double z_m = JQuantMath.log((k_m + shift) / fb);
        final double z_0 = JQuantMath.log((k_0 + shift) / fb);
        final double z_p = JQuantMath.log((k_p + shift) / fb);

        // at-the-money volatility, skew and curvature
        final double w_m = 1 / ((z_m - z_0) * (z_m - z_p)); // (42)
        final double w_0 = 1 / ((z_0 - z_m) * (z_0 - z_p)); // (43)
        final double w_p = 1 / ((z_p - z_m) * (z_p - z_0)); // (44)

        final double sigma_0 = z_0 * z_p * w_m * vol_m + z_m * z_p * w_0 * vol_0 + z_m * z_0 * w_p * vol_p; // (39)
        final double sigma_1 = -(z_0 + z_p) * w_m * vol_m - (z_m + z_p) * w_0 * vol_0
                - (z_m + z_0) * w_p * vol_p; // (40)
        final double sigma_2 = 2 * w_m * vol_m + 2 * w_0 * vol_0 + 2 * w_p * vol_p; // (41)

        final double alpha; // first approximation
        final double nu2;
        final double skew; // the product of nu and rho
        final double c1;
        switch (volatilityType) {
            case ShiftedLognormal: // (32), (33)
                alpha = sigma_0 * JQuantMath.pow(fb, 1.0 - beta);
                skew = 2 * sigma_1 + (1 - beta) * sigma_0;
                nu2 = 3 * sigma_0 * sigma_2 - 0.5 * squared(1 - beta) * sigma_0 * sigma_0 + 1.5 * squared(skew);
                c1 = squared(1 - beta) * T / (24 * JQuantMath.pow(fb, 2 - 2 * beta));
                break;
            case Normal: // (37), (38)
                alpha = sigma_0 * JQuantMath.pow(fb, -beta);
                skew = (1 / fb) * (2 * sigma_1 - beta * sigma_0);
                nu2 = squared(1 / fb) * (3 * sigma_0 * sigma_2 - 0.5 * (beta * beta + beta) * (sigma_0 * sigma_0)
                        - 3 * sigma_0 * (sigma_1 - 0.5 * beta * sigma_0)
                        + 1.5 * squared(2 * sigma_1 - beta * sigma_0));
                c1 = (beta * beta - 2 * beta) * T / (24 * JQuantMath.pow(fb, 2 - 2 * beta));
                break;
            default:
                throw new LibraryException("unknown volatility type: " + volatilityType);
        }

        final double nu;
        final double rho;
        if ( nu2 > 0.0 ) {
            nu = Math.sqrt(nu2);
            rho = (1 / nu) * skew;
        } else {
            rho = Math.signum(skew);
            nu = (1 / rho) * skew;
        }

        final double c2 = rho * beta * nu * T / (4 * JQuantMath.pow(fb, 1 - beta));
        final double c3 = 1 + ((2 - 3 * rho * rho) / 24) * nu * nu * T;
        final double root = smallestPositiveRoot(CubicRoots.cubicRoots(c1, c2, c3, -alpha));
        return new double[] { root > 0.0 ? root : alpha, beta, nu, rho };
    }

    /**
     * The smallest positive root, or something not positive. If the third root is missing only the first one counts,
     * as in C++. With beta = 1 the lognormal equation has just two roots, so a positive second one is not used.
     */
    private static double smallestPositiveRoot(final double[] roots) {
        if ( Double.isNaN(roots[2]) || roots[0] > 0.0 ) {
            return roots[0];
        }
        return roots[1] > 0.0 ? roots[1] : roots[2];
    }

    /**
     * Inner functor mirroring C++ anonymous namespace {@code SabrFlochKennedyVolatility} (sabr.cpp lines 202-253).
     */
    private static final class SabrFlochKennedyVolatilityImpl {
        private final double F, alpha, beta, nu, rho, t;

        SabrFlochKennedyVolatilityImpl(final double F, final double alpha, final double beta, final double nu,
                final double rho, final double t) {
            this.F = F;
            this.alpha = alpha;
            this.beta = beta;
            this.nu = nu;
            this.rho = rho;
            this.t = t;
        }

        double y(final double k) {
            return -1.0 / (1.0 - beta) * (JQuantMath.pow(F, 1 - beta) - JQuantMath.pow(k, 1 - beta));
        }

        double Dint(final double k) {
            final double yk = y(k);
            return 1 / nu * JQuantMath.log(
                    (Math.sqrt(1 + 2 * rho * nu / alpha * yk + squared(nu / alpha * yk)) - rho - nu / alpha * yk) / (1
                            - rho));
        }

        double D(final double k) {
            final double yk = y(k);
            return Math.sqrt(alpha * alpha + 2 * alpha * rho * nu * yk + squared(nu * yk)) * JQuantMath.pow(k, beta);
        }

        double omega0(final double k) {
            return JQuantMath.log(F / k) / Dint(k);
        }

        double evaluate(final double k) {
            final double m = F / k;
            if ( m > 1.0025 || m < 0.9975 ) {
                final double dInt = Dint(k);
                return omega0(k) * (1 + 0.25 * rho * nu * alpha * (JQuantMath.pow(k, beta) - JQuantMath.pow(F, beta))
                        / (k - F) * t)
                        - omega0(k) / squared(dInt)
                                * (JQuantMath.log(omega0(k)) + 0.5 * JQuantMath.log((F * k / (D(F) * D(k)))))
                        * t;
            } else {
                return taylorExpansion(k);
            }
        }

        double taylorExpansion(final double k) {
            final double F2 = F * F;
            final double alpha2 = alpha * alpha;
            final double rho2 = rho * rho;
            final double Fbeta = JQuantMath.pow(F, beta);
            return (alpha * JQuantMath.pow(F, -3 + beta)
                    * (alpha2 * squared(-1 + beta) * JQuantMath.pow(F, 2 * beta) * t
                    + 6 * alpha * beta * nu * JQuantMath.pow(F, 1 + beta) * rho * t + F2
                            * (24 + nu * nu * (2 - 3 * rho2)
                    * t))) / 24.0 +
                    (3 * alpha2 * alpha * JQuantMath.pow(-1 + beta, 3) * JQuantMath.pow(F, 3 * beta) * t + 3 * alpha2
                            * (-1 + beta)
                            * (-1 + 5 * beta) * nu * JQuantMath.pow(F, 1 + 2 * beta) * rho * t + nu * F2 * F * rho * (24
                            + nu * nu * (-4 + 3 * rho2) * t) + alpha * JQuantMath.pow(F, 2 + beta) * (24 * (-1 + beta)
                            + nu * nu * (2 * (-1 + beta) + 3 * (1 + beta) * rho2) * t)) / (48. * F2 * F2) * (k - F) +
                    (JQuantMath.pow(F, -5 - beta) * (
                            alpha2 * alpha2 * JQuantMath.pow(-1 + beta, 3) * (-209 + 119 * beta)
                                    * JQuantMath.pow(F, 4 * beta) * t
                                    + 30 * alpha2 * alpha * (-1 + beta) * (9 + beta * (-37 + 18 * beta)) * nu
                                    * JQuantMath.pow(F, 1 + 3 * beta) * rho * t - 30 * alpha * nu * JQuantMath.pow(F, 3 + beta)
                                    * rho * (24 + nu * nu * (-4 * (1 + beta) + 3 * (1 + 2 * beta) * rho2) * t)
                                    + 10 * alpha2 * JQuantMath.pow(F, 2 + 2 * beta) * (24 * (-4 + beta) * (-1 + beta)
                                    + nu * nu * (2 * (-1 + beta) * (-7 + 4 * beta) + 3 * (-4 + beta * (-7 + 5 * beta))
                                    * rho2) * t) + nu * nu * F2 * F2 * (480 - 720 * rho2 + nu * nu * (-64
                                    + 75 * rho2 * (4 - 3 * rho2)) * t))) / (2880 * alpha) * (k - F) * (k - F);
        }
    }
}
