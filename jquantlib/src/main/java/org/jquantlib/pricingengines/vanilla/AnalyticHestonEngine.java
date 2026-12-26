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
package org.jquantlib.pricingengines.vanilla;

import java.util.function.DoubleSupplier;

import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.*;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.time.Date;

/**
 * Analytic Heston-model engine based on Fourier transform.
 *
 * <p>References:
 * <ul>
 *   <li>Heston (1993), <i>A Closed-Form Solution for Options with Stochastic
 *       Volatility...</i>, Review of Financial Studies, 6(2), 327-343.</li>
 *   <li>J. Gatheral (2005), <i>The Volatility Surface: A Practitioner's Guide</i>.</li>
 *   <li>Albrecher, Mayer, Schoutens, Tistaert, <i>The Little Heston Trap</i>.</li>
 * </ul>
 */
public class AnalyticHestonEngine
        extends GenericModelEngine< HestonModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    private final ComplexLogFormula cpxLog_;
    private final Integration integration_;
    private final double andersenPiterbargEpsilon_;
    private final double alpha_;
    private int evaluations_;

    /** Gauss-Laguerre integration of order 144 with the optimal control variate. */
    public AnalyticHestonEngine(final HestonModel model) {
        this(model, 144);
    }

    /** Gauss-Laguerre integration of the given order with the optimal control variate. */
    public AnalyticHestonEngine(final HestonModel model, final int integrationOrder) {
        this(model, ComplexLogFormula.OptimalCV, Integration.gaussLaguerre(integrationOrder), Constants.NULL_REAL, -0.5);
    }

    /** Adaptive Gauss-Lobatto integration with the optimal control variate. */
    public AnalyticHestonEngine(final HestonModel model, final double relTolerance, final int maxEvaluations) {
        this(model, ComplexLogFormula.OptimalCV,
                Integration.gaussLobatto(relTolerance, Constants.NULL_REAL, maxEvaluations, false), 1e-40, -0.5);
    }

    public AnalyticHestonEngine(final HestonModel model, final ComplexLogFormula cpxLog,
            final Integration integration) {
        this(model, cpxLog, integration, 1e-25);
    }

    public AnalyticHestonEngine(final HestonModel model, final ComplexLogFormula cpxLog, final Integration integration,
            final double andersenPiterbargEpsilon) {
        this(model, cpxLog, integration, andersenPiterbargEpsilon, -0.5);
    }

    /**
     * Full control over the Fourier integration.
     *
     * @param cpxLog                   formula for the complex logarithm or the control variate
     * @param integration              integration algorithm
     * @param andersenPiterbargEpsilon accuracy that decides where the integration of the Andersen-Piterbarg formulas ends
     * @param alpha                    shift of the integration contour in the Andersen-Piterbarg formulas
     */
    public AnalyticHestonEngine(final HestonModel model, final ComplexLogFormula cpxLog, final Integration integration,
            final double andersenPiterbargEpsilon, final double alpha) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        QL.require(cpxLog != ComplexLogFormula.BranchCorrection || !integration.isAdaptiveIntegration(),
                "Branch correction does not work in conjunction with adaptive integration methods");
        this.cpxLog_ = cpxLog;
        this.integration_ = integration;
        this.andersenPiterbargEpsilon_ = andersenPiterbargEpsilon;
        this.alpha_ = alpha;
    }

    /** Helper: scalar squared. */
    private static double squared(final double x) {
        return x * x;
    }

    /** Helper: complex squared. */
    private static Complex squared(final Complex x) {
        return x.mul(x);
    }

    /** {@code exp(z) - 1} without cancellation for small {@code z}. */
    static Complex complexExpm1(final Complex z) {
        if ( z.abs() < 1.0 ) {
            final double a = z.real();
            final double b = z.imag();
            final double exp1 = Math.expm1(a);
            final double cos1 = -2.0 * squared(JQuantMath.sin(0.5 * b));
            return new Complex(exp1 * cos1 + exp1 + cos1, JQuantMath.sin(b) * JQuantMath.exp(a));
        }
        return z.exp().sub(1.0);
    }

    /** {@code log(1 + z)} without cancellation for small {@code z}. */
    static Complex complexLog1p(final Complex z) {
        final double a = z.real();
        final double b = z.imag();
        if ( Math.abs(a) < 0.5 && Math.abs(b) < 0.5 ) {
            return new Complex(0.5 * Math.log1p(a * a + 2.0 * a + b * b), z.add(1.0).arg());
        }
        return z.add(1.0).log();
    }

    /**
     * Complex sine: {@code sin(a + ib) = sin(a)·cosh(b) + i·cos(a)·sinh(b)}. Used by
     * {@link AP_Helper#controlVariateValue()} for the AsymptoticChF branch; not in {@link Complex} core.
     */
    static Complex csin(final Complex z) {
        final double a = z.real();
        final double b = z.imag();
        return new Complex(JQuantMath.sin(a) * JQuantMath.cosh(b), JQuantMath.cos(a) * JQuantMath.sinh(b));
    }

    /**
     * Complex cosine: {@code cos(a + ib) = cos(a)·cosh(b) - i·sin(a)·sinh(b)}.
     */
    static Complex ccos(final Complex z) {
        final double a = z.real();
        final double b = z.imag();
        return new Complex(JQuantMath.cos(a) * JQuantMath.cosh(b), -JQuantMath.sin(a) * JQuantMath.sinh(b));
    }

    /**
     * Selects the optimal {@link ComplexLogFormula} control variate for the given Heston parameter tuple, mirroring C++
     * {@code AnalyticHestonEngine::optimalControlVariate(t, v0, kappa, theta, sigma, rho)}.
     *
     * <p>Returns {@link ComplexLogFormula#AsymptoticChF} when the
     * asymptotic-characteristic-function expansion is expected to dominate the angled-contour shift (small
     * {@code sigma}, large {@code t}); otherwise returns {@link ComplexLogFormula#AngledContour}.
     */
    public static ComplexLogFormula optimalControlVariate(final double t, final double v0, final double kappa,
            final double theta, final double sigma, final double rho) {
        if ( t > 0.15 && (v0 + t * kappa * theta) / sigma * Math.sqrt(1.0 - rho * rho) < 0.15 &&
                ((kappa - 0.5 * rho * sigma) * (v0 + t * kappa * theta) + kappa * theta * JQuantMath.log(
                        4.0 * (1.0 - rho * rho))) / (sigma * sigma) < 0.1 ) {
            return ComplexLogFormula.AsymptoticChF;
        }
        return ComplexLogFormula.AngledContour;
    }

    /**
     * Number of integrand evaluations consumed by the most recent {@link #calculate()} call. For Gauss-Laguerre this is
     * just {@code 2 * integrationOrder} (one pass per Fj integrand, j=1,2).
     */
    public int numberOfEvaluations() {
        return evaluations_;
    }

    /** The process of the model, with the model's current parameters. */
    public HestonProcess process() {
        return model().process();
    }

    /** The formula for the complex logarithm or the control variate. */
    public ComplexLogFormula complexLogFormula() {
        return cpxLog_;
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;

        QL.require(args.exercise.type() == Exercise.Type.European, "not an European option");

        QL.require(args.payoff instanceof PlainVanillaPayoff, "non plain vanilla payoff given");
        final PlainVanillaPayoff payoff = (PlainVanillaPayoff) args.payoff;

        final Date exerciseDate = args.exercise.lastDate();

        final OneAssetOption.ResultsImpl res = (OneAssetOption.ResultsImpl) results_;
        res.value = priceVanillaPayoff(payoff, exerciseDate);
    }

    /**
     * Price a plain-vanilla payoff for the supplied {@code maturity} date. Mirrors C++
     * {@code AnalyticHestonEngine::priceVanillaPayoff(payoff, Date)}.
     */
    public double priceVanillaPayoff(final PlainVanillaPayoff payoff, final Date maturity) {
        final double t = process().time(maturity);
        final double fwd =
                process().s0().currentLink().value() * process().dividendYield().currentLink().discount(maturity)
                        / process().riskFreeRate().currentLink().discount(maturity);
        return priceVanillaPayoff(payoff, t, fwd);
    }

    /**
     * Price a plain-vanilla payoff for the supplied {@code maturity} time (year fraction). Mirrors C++
     * {@code AnalyticHestonEngine::priceVanillaPayoff(payoff, Time)}.
     */
    public double priceVanillaPayoff(final PlainVanillaPayoff payoff, final double maturity) {
        final double fwd =
                process().s0().currentLink().value() * process().dividendYield().currentLink().discount(maturity)
                        / process().riskFreeRate().currentLink().discount(maturity);
        return priceVanillaPayoff(payoff, maturity, fwd);
    }

    private double priceVanillaPayoff(final PlainVanillaPayoff payoff, final double maturity, final double fwd) {
        final double dr = process().riskFreeRate().currentLink().discount(maturity);

        final double strike = payoff.strike();
        final double spot = process().s0().currentLink().value();
        QL.require(spot > 0.0, "negative or null underlying given");

        final double df = spot / fwd;
        final double dd = dr / df;

        final double kappa = model().kappa();
        final double sigma = model().sigma();
        final double theta = model().theta();
        final double rho = model().rho();
        final double v0 = model().v0();

        evaluations_ = 0;

        final double value;
        switch ( cpxLog_ ) {
        case Gatheral:
        case BranchCorrection: {
            final double c_inf = CppMath.min(0.2, CppMath.max(0.0001, Math.sqrt(1.0 - rho * rho) / sigma)) * (v0
                    + kappa * theta * maturity);

            final Fj_Helper f1 = new Fj_Helper(kappa, theta, sigma, v0, spot, rho, this, cpxLog_, maturity, strike, df,
                    1);
            final Fj_Helper f2 = new Fj_Helper(kappa, theta, sigma, v0, spot, rho, this, cpxLog_, maturity, strike, df,
                    2);

            final double p1 = integration_.calculate(c_inf, f1) / Math.PI;
            evaluations_ += integration_.numberOfEvaluations();
            final double p2 = integration_.calculate(c_inf, f2) / Math.PI;
            evaluations_ += integration_.numberOfEvaluations();

            switch ( payoff.optionType() ) {
            case Call:
                value = spot * dd * (p1 + 0.5) - strike * dr * (p2 + 0.5);
                break;
            case Put:
                value = spot * dd * (p1 - 0.5) - strike * dr * (p2 - 0.5);
                break;
            default:
                throw new LibraryException("unknown option type");
            }
            break;
        }

        case AndersenPiterbarg:
        case AndersenPiterbargOptCV:
        case AsymptoticChF:
        case AngledContour:
        case AngledContourNoCV:
        case OptimalCV: {
            final double c_inf = Math.sqrt(1.0 - rho * rho) * (v0 + kappa * theta * maturity) / sigma;

            final double epsilon = andersenPiterbargEpsilon_ * Math.PI / (Math.sqrt(strike * fwd) * dr);

            final DoubleSupplier uM = () -> Integration.andersenPiterbargIntegrationLimit(c_inf, epsilon, v0, maturity);

            final ComplexLogFormula finalLog = (cpxLog_ == ComplexLogFormula.OptimalCV) ? optimalControlVariate(
                    maturity, v0, kappa, theta, sigma, rho) : cpxLog_;

            final AP_Helper cvHelper = new AP_Helper(maturity, fwd, strike, finalLog, this, alpha_);

            final double cvValue = cvHelper.controlVariateValue();

            final double vAvg = (1.0 - JQuantMath.exp(-kappa * maturity)) * (v0 - theta) / (kappa * maturity) + theta;

            final double scalingFactor = (cpxLog_ != ComplexLogFormula.OptimalCV
                    && cpxLog_ != ComplexLogFormula.AsymptoticChF) ? CppMath.max(0.25,
                    CppMath.min(1000.0, 0.25 / Math.sqrt(0.5 * vAvg * maturity))) : 1.0;

            final double h_cv = fwd / Math.PI * integration_.calculate(c_inf, cvHelper, uM, scalingFactor);
            evaluations_ += integration_.numberOfEvaluations();

            switch ( payoff.optionType() ) {
            case Call:
                value = (cvValue + h_cv) * dr;
                break;
            case Put:
                value = (cvValue + h_cv - (fwd - strike)) * dr;
                break;
            default:
                throw new LibraryException("unknown option type");
            }
            break;
        }

        default:
            throw new LibraryException("unknown complex log formula: " + cpxLog_);
        }
        return value;
    }

    /**
     * Normalized characteristic function {@code φ(z, t)} of the log-spot (Gatheral form). Mirrors C++
     * {@code AnalyticHestonEngine::chF(z, t)}, including the small-sigma truncation at
     * {@code sigma <= 1e-6 && kappa >= 1e-8} that uses the Taylor expansion in {@code sigma} to avoid catastrophic
     * cancellation.
     */
    public Complex chF(final Complex z, final double t) {
        if ( model().sigma() > 1e-6 || model().kappa() < 1e-8 ) {
            return lnChF(z, t).exp();
        }
        // Small-sigma Taylor series — matches C++ verbatim.
        final double kappa = model().kappa();
        final double sigma = model().sigma();
        final double theta = model().theta();
        final double rho = model().rho();
        final double v0 = model().v0();

        final double sigma2 = sigma * sigma;

        final double kt = kappa * t;
        final double ekt = JQuantMath.exp(kt);
        final double e2kt = JQuantMath.exp(2.0 * kt);
        final double rho2 = rho * rho;
        final Complex zpi = z.add(Complex.I);

        final Complex term1Arg = z.mul(zpi).mul(-(theta - v0 + ekt * ((-1.0 + kt) * theta + v0)) / ekt)
                .div(2.0 * kappa);
        final Complex term1 = term1Arg.exp();

        final Complex term2Arg = z.mul(zpi).mul(-(theta - v0 + ekt * ((-1.0 + kt) * theta + v0)) / (2.0 * ekt * kappa))
                .add(-kt);
        final double term2Coef = rho * (2.0 * theta + kt * theta - v0 - kt * v0 + ekt * ((-2.0 + kt) * theta + v0));
        // (1 - i*z) — note (-z.imag(), z.real()) is i*z so 1-i*z = 1 - (-z.imag()+z.real()*i)
        final Complex iz = new Complex(-z.imag(), z.real());
        final Complex one_minus_iz = Complex.ONE.sub(iz);
        final Complex term2 = term2Arg.exp().mul(term2Coef).mul(one_minus_iz).mul(z.mul(z)).div(2.0 * kappa * kappa)
                .mul(sigma);

        final Complex term3Arg = z.mul(zpi).mul(-(theta - v0 + ekt * ((-1.0 + kt) * theta + v0)) / (2.0 * ekt * kappa))
                .add(-2.0 * kt);
        final double thetaTermSq = squared(2.0 * theta + kt * theta - v0 - kt * v0 + ekt * ((-2.0 + kt) * theta + v0));
        // -2*rho2*sq(...)*z*z*zpi
        final Complex p1 = z.mul(z).mul(zpi).mul(-2.0 * rho2 * thetaTermSq);
        // 2*kappa*v0*( -zpi + e2kt*(zpi + 4*rho2*z) - 2*ekt*(2*rho2*z + kt*(zpi + rho2*(2+kt)*z)) )
        final Complex p2a = zpi.neg();
        final Complex p2b = zpi.add(z.mul(4.0 * rho2)).mul(e2kt);
        final Complex p2c = z.mul(2.0 * rho2).add(zpi.add(z.mul(rho2 * (2.0 + kt))).mul(kt)).mul(2.0 * ekt);
        final Complex p2 = p2a.add(p2b).sub(p2c).mul(2.0 * kappa * v0);
        // kappa*theta*( zpi + e2kt*(-5*zpi - 24*rho2*z + 2*kt*(zpi + 4*rho2*z))
        //             + 4*ekt*(zpi + 6*rho2*z + kt*(zpi + rho2*(4+kt)*z)) )
        final Complex p3a = zpi;
        final Complex p3b = zpi.mul(-5.0).sub(z.mul(24.0 * rho2)).add(zpi.add(z.mul(4.0 * rho2)).mul(2.0 * kt))
                .mul(e2kt);
        final Complex p3c = zpi.add(z.mul(6.0 * rho2)).add(zpi.add(z.mul(rho2 * (4.0 + kt))).mul(kt)).mul(4.0 * ekt);
        final Complex p3 = p3a.add(p3b).add(p3c).mul(kappa * theta);
        final Complex term3 = term3Arg.exp().mul(z.mul(z).mul(zpi)).mul(p1.add(p2).add(p3))
                .div(16.0 * squared(squared(kappa))).mul(sigma2);

        return term1.add(term2).add(term3);
    }

    /**
     * Logarithm of the normalized characteristic function (Gatheral / Andersen-Lake form). Mirrors C++
     * {@code AnalyticHestonEngine::lnChF(z, t)}.
     */
    public Complex lnChF(final Complex z, final double t) {
        final double kappa = model().kappa();
        final double sigma = model().sigma();
        final double theta = model().theta();
        final double rho = model().rho();
        final double v0 = model().v0();

        final double sigma2 = sigma * sigma;

        // g = kappa + rho*sigma*(im*z, -re*z) — i.e. + i*(rho*sigma)*z*(-i)
        // C++: kappa + rho*sigma * std::complex<Real>(z.imag(), -z.real())
        final Complex g = new Complex(kappa + rho * sigma * z.imag(), -rho * sigma * z.real());

        // D = sqrt(g*g + (z*z + (-z.imag(), z.real()))*sigma2)
        final Complex iz = new Complex(-z.imag(), z.real());
        final Complex inner = z.mul(z).add(iz).mul(sigma2);
        final Complex D = g.mul(g).add(inner).sqrt();

        // r = g - D, but use cancellation-safe form when g*conj(D) > 0
        Complex r = g.sub(D);
        if ( g.real() * D.real() + g.imag() * D.imag() > 0.0 ) {
            // r = -sigma2*z*(z.real(), z.imag()+1)/(g+D)
            final Complex zPlusI = new Complex(z.real(), z.imag() + 1.0);
            r = z.mul(-sigma2).mul(zPlusI).div(g.add(D));
        }

        // y = expm1(-D*t) / (2 D), or -t/2 if D == 0
        final Complex y;
        if ( D.real() != 0.0 || D.imag() != 0.0 ) {
            y = complexExpm1(D.mul(-t)).div(D.mul(2.0));
        } else {
            y = Complex.real(-0.5 * t);
        }

        // A = kappa*theta/sigma2 * ( r*t - 2*log1p(-r*y) )
        final Complex log1p_neg_ry = complexLog1p(r.mul(y).neg());
        final Complex A = r.mul(t).sub(log1p_neg_ry.mul(2.0)).mul(kappa * theta / sigma2);

        // B = z*(z.real(), z.imag()+1)*y/(1 - r*y)
        final Complex zPlusI2 = new Complex(z.real(), z.imag() + 1.0);
        final Complex B = z.mul(zPlusI2).mul(y).div(Complex.ONE.sub(r.mul(y)));

        return A.add(B.mul(v0));
    }

    /**
     * Hook for extended SV+jump-diffusion engines (Bates et al.). Returns zero in the base AnalyticHestonEngine.
     */
    protected Complex addOnTerm(final double phi, final double t, final int j) {
        return Complex.ZERO;
    }

    /** Formula for the complex logarithm, or control variate, that the engine integrates with. */
    public enum ComplexLogFormula {
        /** Gatheral's form without discontinuities, as in "The Little Heston Trap". */
        Gatheral,
        /** Heston's form with a correction of the branch of the logarithm. */
        BranchCorrection,
        /** Gatheral's form with Andersen and Piterbarg's control variate. */
        AndersenPiterbarg,
        /** Same as {@link #AndersenPiterbarg} with a slightly better control variate. */
        AndersenPiterbargOptCV,
        /** Gatheral's form with the asymptotic expansion of the characteristic function as control variate. */
        AsymptoticChF,
        /** Angled contour shift integral with control variate. */
        AngledContour,
        /** Angled contour shift integral without control variate. */
        AngledContourNoCV,
        /** Selects one of the control variates above, see {@link AnalyticHestonEngine#optimalControlVariate}. */
        OptimalCV
    }

    /**
     * Andersen-Piterbarg / Angled-Contour integrand helper used by Andersen-Piterbarg-style Fourier engines (in
     * particular {@code ExponentialFittingHestonEngine}). Mirrors C++ {@code AnalyticHestonEngine::AP_Helper}.
     *
     * <p>Constructed with the forward, strike, maturity, control-variate
     * choice, owning {@link AnalyticHestonEngine} (used for its {@link #chF(Complex, double)}), and the {@code alpha}
     * shift parameter (C++ default {@code -0.5}). The {@link #op(double)} method returns the real part of the integrand
     * at frequency {@code u}, and {@link #controlVariateValue()} returns the closed-form correction added back at the
     * end of integration.
     */
    public static final class AP_Helper implements Ops.DoubleOp {
        private final double term_;
        private final double fwd_;
        private final double strike_;
        private final double freq_;
        private final ComplexLogFormula cpxLog_;
        private final AnalyticHestonEngine engine_;
        private final double alpha_;
        private final double s_alpha_;

        private double vAvg_;
        private double tanPhi_;
        private Complex phi_;
        private Complex psi_;

        public AP_Helper(final double term, final double fwd, final double strike, final ComplexLogFormula cpxLog,
                final AnalyticHestonEngine engine, final double alpha) {
            QL.require(engine != null, "pricing engine required");
            this.term_ = term;
            this.fwd_ = fwd;
            this.strike_ = strike;
            this.freq_ = JQuantMath.log(fwd / strike);
            this.cpxLog_ = cpxLog;
            this.engine_ = engine;
            this.alpha_ = alpha;
            this.s_alpha_ = JQuantMath.exp(alpha * freq_);

            final double v0 = engine.model().v0();
            final double kappa = engine.model().kappa();
            final double theta = engine.model().theta();
            final double sigma = engine.model().sigma();
            final double rho = engine.model().rho();

            switch ( cpxLog ) {
            case AndersenPiterbarg:
                vAvg_ = (1.0 - JQuantMath.exp(-kappa * term)) * (v0 - theta) / (kappa * term) + theta;
                break;
            case AndersenPiterbargOptCV:
                vAvg_ = -8.0 * JQuantMath.log(engine.chF(new Complex(0.0, alpha_), term).real()) / term;
                break;
            case AsymptoticChF: {
                final double sqrt1mrho2 = Math.sqrt(1.0 - rho * rho);
                phi_ = new Complex(sqrt1mrho2, rho).mul(-(v0 + term * kappa * theta) / sigma);
                final double psiRe =
                        (kappa - 0.5 * rho * sigma) * (v0 + term * kappa * theta) + kappa * theta * JQuantMath.log(
                                4.0 * (1.0 - rho * rho));
                final double psiIm = -(
                        (0.5 * rho * rho * sigma - kappa * rho) / sqrt1mrho2 * (v0 + kappa * theta * term)
                                - 2.0 * kappa * theta * Math.atan(rho / sqrt1mrho2));
                psi_ = new Complex(psiRe / (sigma * sigma), psiIm / (sigma * sigma));
                // fallthrough to AngledContour to also set vAvg_ + tanPhi_
            }
            // fallthrough
            case AngledContour: {
                vAvg_ = (1.0 - JQuantMath.exp(-kappa * term)) * (v0 - theta) / (kappa * term) + theta;
                // fallthrough to AngledContourNoCV to set tanPhi_
            }
            // fallthrough
            case AngledContourNoCV: {
                final double r = rho - sigma * freq_ / (v0 + kappa * theta * term);
                final double angle = (r * freq_ < 0.0) ? Math.PI / 12.0 * Math.signum(freq_) : 0.0;
                tanPhi_ = Math.tan(angle);
                break;
            }
            default:
                throw new LibraryException("AP_Helper: unknown control variate " + cpxLog);
            }
        }

        public AP_Helper(final double term, final double fwd, final double strike, final ComplexLogFormula cpxLog,
                final AnalyticHestonEngine engine) {
            this(term, fwd, strike, cpxLog, engine, -0.5);
        }

        /**
         * Integrand value at frequency {@code u}. Mirrors C++ {@code AP_Helper::operator()(Real u)}.
         */
        @Override
        public double op(final double u) {
            QL.require(engine_.addOnTerm(u, term_, 1).equals(Complex.ZERO) && engine_.addOnTerm(u, term_, 2)
                    .equals(Complex.ZERO), "only Heston model is supported");

            if ( cpxLog_ == ComplexLogFormula.AngledContour || cpxLog_ == ComplexLogFormula.AngledContourNoCV
                    || cpxLog_ == ComplexLogFormula.AsymptoticChF ) {

                final Complex h_u = new Complex(u, u * tanPhi_ - alpha_);
                final Complex hPrime = h_u.sub(Complex.I);

                Complex phiBS = Complex.ZERO;
                if ( cpxLog_ == ComplexLogFormula.AngledContour ) {
                    final Complex hpHp = hPrime.mul(hPrime);
                    final Complex iHp = new Complex(-hPrime.imag(), hPrime.real());
                    phiBS = hpHp.add(iHp).mul(-0.5 * vAvg_ * term_).exp();
                } else if ( cpxLog_ == ComplexLogFormula.AsymptoticChF ) {
                    final Complex arg = new Complex(1.0, tanPhi_).mul(u).mul(phi_).add(psi_);
                    phiBS = arg.exp();
                }

                // factor = exp(i*u*freq) * (1, tanPhi) * (phiBS - chF(hPrime, t)) / (h_u * hPrime)
                final Complex expI = new Complex(0.0, u * freq_).exp();
                final Complex onePlusITan = new Complex(1.0, tanPhi_);
                final Complex chfDiff = phiBS.sub(engine_.chF(hPrime, term_));
                final Complex denom = h_u.mul(hPrime);
                final Complex inner = expI.mul(onePlusITan).mul(chfDiff).div(denom);

                return JQuantMath.exp(-u * tanPhi_ * freq_) * inner.real() * s_alpha_;
            } else if ( cpxLog_ == ComplexLogFormula.AndersenPiterbarg
                    || cpxLog_ == ComplexLogFormula.AndersenPiterbargOptCV ) {
                final Complex z = new Complex(u, -alpha_);
                final Complex zPrime = new Complex(u, -alpha_ - 1.0);

                // phiBS = exp(-0.5*vAvg*t*(zPrime*zPrime + i*zPrime))
                final Complex zpzp = zPrime.mul(zPrime);
                final Complex izp = new Complex(-zPrime.imag(), zPrime.real());
                final Complex phiBS = zpzp.add(izp).mul(-0.5 * vAvg_ * term_).exp();

                final Complex expI = new Complex(0.0, u * freq_).exp();
                final Complex inner = expI.mul(phiBS.sub(engine_.chF(zPrime, term_))).div(z.mul(zPrime));
                return inner.real() * s_alpha_;
            }
            throw new LibraryException("AP_Helper: unknown control variate " + cpxLog_);
        }

        /**
         * Closed-form control-variate correction added back to the integral result. Mirrors C++
         * {@code AP_Helper::controlVariateValue()}.
         */
        public double controlVariateValue() {
            if ( cpxLog_ == ComplexLogFormula.AngledContour || cpxLog_ == ComplexLogFormula.AndersenPiterbarg
                    || cpxLog_ == ComplexLogFormula.AndersenPiterbargOptCV ) {
                return new org.jquantlib.pricingengines.BlackCalculator(Option.Type.Call, strike_, fwd_,
                        Math.sqrt(vAvg_ * term_), 1.0).value();
            } else if ( cpxLog_ == ComplexLogFormula.AsymptoticChF ) {
                QL.require(alpha_ == -0.5, "alpha must be equal to -0.5");

                final Complex phiFreq = new Complex(phi_.real(), phi_.imag() + freq_);
                final Complex halfPhiFreq = phiFreq.mul(0.5);

                final Complex sinHalf = csin(halfPhiFreq);
                final Complex cosHalf = ccos(halfPhiFreq);

                final Complex ciArg = ExponentialIntegral.Ci(halfPhiFreq.neg());
                final Complex siArg = ExponentialIntegral.Si(halfPhiFreq);

                // -2 * Ci(-halfPhiFreq) * sin(halfPhiFreq)
                final Complex term1 = ciArg.mul(sinHalf).mul(-2.0);
                // cos(halfPhiFreq) * (π + 2*Si(halfPhiFreq))
                final Complex term2 = cosHalf.mul(siArg.mul(2.0).add(Math.PI));

                final Complex bracket = psi_.exp().mul(term1.add(term2));
                return fwd_ - Math.sqrt(strike_ * fwd_) / Math.PI * bracket.real();
            } else if ( cpxLog_ == ComplexLogFormula.AngledContourNoCV ) {
                return ((alpha_ <= 0.0) ? fwd_ : 0.0) - ((alpha_ <= -1.0) ? strike_ : 0.0) - 0.5 * ((alpha_ == 0.0)
                        ? fwd_
                        : 0.0) + 0.5 * ((alpha_ == -1.0) ? strike_ : 0.0);
            }
            throw new LibraryException("AP_Helper.controlVariateValue: unknown control variate " + cpxLog_);
        }
    }

    /**
     * Andersen-Lake (2018) optimal-α shift selector for the Andersen-Piterbarg Fourier-inversion pricer. Mirrors C++
     * {@code AnalyticHestonEngine::OptimalAlpha}.
     *
     * <p>Given the Heston parameters carried by the supplied
     * {@link AnalyticHestonEngine} and a maturity {@code t}, the helper locates the {@code α} value that minimises the
     * integrand peak in the Andersen-Piterbarg / Angled-Contour representation:
     *
     * <pre>
     *   minimise<sub>α</sub> [ ln |χ(α+1, t)| − ln(α(α+1)) + α·ln(F/K) ]
     * </pre>
     *
     * <p>Two admissible intervals exist: {@code α ∈ (0, alphaMax(K))} (call
     * representation) and {@code α ∈ (alphaMin(K), -1)} (put representation). {@link #alphaGreaterZero(double)} /
     * {@link #alphaSmallerMinusOne(double)} return the minimiser and the minimum on each interval, and
     * {@link #operator(double)} picks the global minimum of the two.
     *
     * <p>The boundaries {@code alphaMax(K)} and {@code alphaMin(K)} are the roots of {@code M(k) − t} (Andersen-Lake
     * 2018 eq. (3.7)).
     */
    public static final class OptimalAlpha {

        private final double t_;
        private final double fwd_;
        private final double kappa_;
        private final double theta_;
        private final double sigma_;
        private final double rho_;

        /** Convergence epsilon; C++ {@code 2^-(0.5*Real::digits)} = 2^-26 ≈ 1.49e-8. */
        private final double eps_;

        private final AnalyticHestonEngine enginePtr_;
        private final double km_;
        private final double kp_;
        private int evaluations_ = 0;

        /**
         * @param t         maturity (year fraction)
         * @param enginePtr AnalyticHestonEngine carrying the Heston model and process (must be non-null)
         */
        public OptimalAlpha(final double t, final AnalyticHestonEngine enginePtr) {
            QL.require(enginePtr != null, "pricing engine required");
            this.t_ = t;
            this.enginePtr_ = enginePtr;
            this.fwd_ = enginePtr.process().s0().currentLink().value() * enginePtr.process().dividendYield().currentLink()
                    .discount(t) / enginePtr.process().riskFreeRate().currentLink().discount(t);
            this.kappa_ = enginePtr.model().kappa();
            this.theta_ = enginePtr.model().theta();
            this.sigma_ = enginePtr.model().sigma();
            this.rho_ = enginePtr.model().rho();
            // C++: std::pow(2, -int(0.5*std::numeric_limits<Real>::digits))
            // = 2^-(0.5*53) = 2^-26 ≈ 1.49e-8.
            this.eps_ = JQuantMath.pow(2.0, -26);
            this.km_ = k(0.0, -1);
            this.kp_ = k(0.0, 1);
        }

        /**
         * Brent's algorithm for the minimum of a function on an interval, as in
         * {@code boost::math::tools::brent_find_minima}.
         *
         * @return the position of the minimum and the value there
         */
        private static double[] brentFindMinima(final Ops.DoubleOp f, final double lower, final double upper,
                final int bits) {
            final double tolerance = Math.scalb(1.0, 1 - Math.min(26, bits));
            final double golden = 0.3819660f; // single precision, as in Boost

            double min = lower;
            double max = upper;
            double x = max; // minimum so far
            double w = max; // second best point
            double v = max; // previous value of w
            double fx = f.op(x);
            double fw = fx;
            double fv = fx;
            double delta = 0.0; // the last step
            double delta2 = 0.0; // the step before

            while ( true ) {
                final double mid = (min + max) / 2.0;
                final double fract1 = tolerance * Math.abs(x) + tolerance / 4.0;
                final double fract2 = 2.0 * fract1;
                if ( Math.abs(x - mid) <= fract2 - (max - min) / 2.0 ) {
                    return new double[] { x, fx };
                }

                boolean goldenSection = true;
                if ( Math.abs(delta2) > fract1 ) {
                    // try a parabolic fit
                    final double r = (x - w) * (fx - fv);
                    double q = (x - v) * (fx - fw);
                    double p = (x - v) * q - (x - w) * r;
                    q = 2.0 * (q - r);
                    if ( q > 0.0 ) {
                        p = -p;
                    }
                    q = Math.abs(q);
                    final double td = delta2;
                    delta2 = delta;
                    if ( !(Math.abs(p) >= Math.abs(q * td / 2.0) || p <= q * (min - x) || p >= q * (max - x)) ) {
                        goldenSection = false;
                        delta = p / q;
                        final double u = x + delta;
                        if ( u - min < fract2 || max - u < fract2 ) {
                            delta = mid - x < 0.0 ? -Math.abs(fract1) : Math.abs(fract1);
                        }
                    }
                }
                if ( goldenSection ) {
                    delta2 = x >= mid ? min - x : max - x;
                    delta = golden * delta2;
                }

                final double u = Math.abs(delta) >= fract1
                        ? x + delta
                        : (delta > 0.0 ? x + Math.abs(fract1) : x - Math.abs(fract1));
                final double fu = f.op(u);
                if ( fu <= fx ) {
                    if ( u >= x ) {
                        min = x;
                    } else {
                        max = x;
                    }
                    v = w;
                    w = x;
                    x = u;
                    fv = fw;
                    fw = fx;
                    fx = fu;
                } else {
                    if ( u < x ) {
                        min = u;
                    } else {
                        max = u;
                    }
                    if ( fu <= fw || w == x ) {
                        v = w;
                        w = u;
                        fv = fw;
                        fw = fu;
                    } else if ( fu <= fv || v == x || v == w ) {
                        v = u;
                        fv = fu;
                    }
                }
            }
        }

        /**
         * Upper-bound α for the {@code α > 0} call-representation interval. Mirrors C++
         * {@code OptimalAlpha::alphaMax(strike)}.
         *
         * @param strike option strike (currently unused — mirrors C++ signature)
         */
        public double alphaMax(final double strike) {
            final double eps = 1e-8;
            final Ops.DoubleOp cm = u -> M(u) - t_;

            final double alpha_max;
            final double adx = kappa_ - sigma_ * rho_;
            if ( adx > 0.0 ) {
                final double kp_2pi = k(2.0 * Math.PI, 1);
                alpha_max = new Brent().solve(cm, eps_, 0.5 * (kp_ + kp_2pi), (1.0 + eps) * kp_, (1.0 - eps) * kp_2pi)
                        - 1.0;
            } else if ( adx < 0.0 ) {
                final double tCut = -2.0 / (kappa_ - sigma_ * rho_ * kp_);
                if ( t_ < tCut ) {
                    final double kp_pi = k(Math.PI, 1);
                    alpha_max = new Brent().solve(cm, eps_, 0.5 * (kp_ + kp_pi), (1.0 + eps) * kp_, (1.0 - eps) * kp_pi)
                            - 1.0;
                } else {
                    alpha_max = new Brent().solve(cm, eps_, 0.5 * (1.0 + kp_), 1.0 + eps, (1.0 - eps) * kp_) - 1.0;
                }
            } else {
                final double kp_pi = k(Math.PI, 1);
                alpha_max =
                        new Brent().solve(cm, eps_, 0.5 * (kp_ + kp_pi), (1.0 + eps) * kp_, (1.0 - eps) * kp_pi) - 1.0;
            }
            QL.require(alpha_max >= 0.0, "alpha max must be larger than zero");
            return alpha_max;
        }

        /**
         * Lower-bound α for the {@code α < -1} put-representation interval. Mirrors C++
         * {@code OptimalAlpha::alphaMin(strike)}.
         */
        public double alphaMin(final double strike) {
            final Ops.DoubleOp cm = u -> M(u) - t_;
            final double km_2pi = k(2.0 * Math.PI, -1);
            final double alpha_min =
                    new Brent().solve(cm, eps_, 0.5 * (km_2pi + km_), (1.0 - 1e-8) * km_2pi, (1.0 + 1e-8) * km_) - 1.0;
            QL.require(alpha_min <= -1.0, "alpha min must be smaller than minus one");
            return alpha_min;
        }

        /**
         * Locate the minimum of the saddle-point function on the {@code (eps_, alphaMax)} call-representation interval.
         * Returns the pair {@code {alphaStar, fStar}} where {@code fStar} is the function value at the minimiser.
         * Mirrors C++ {@code alphaGreaterZero(strike)}.
         */
        public double[] alphaGreaterZero(final double strike) {
            final double alpha_max = alphaMax(strike);
            return findMinima(eps_, Math.max(2.0 * eps_, (1.0 - 1e-6) * alpha_max), strike);
        }

        /**
         * Locate the minimum of the saddle-point function on the {@code (alphaMin, -1)} put-representation interval.
         * Returns the pair {@code {alphaStar, fStar}}. Mirrors C++ {@code alphaSmallerMinusOne(strike)}.
         */
        public double[] alphaSmallerMinusOne(final double strike) {
            final double alpha_min = alphaMin(strike);
            return findMinima(Math.min(-1.0 - 1e-6, -1.0 + (1.0 - 1e-6) * (alpha_min + 1.0)), -1.0 - eps_, strike);
        }

        /**
         * Returns the globally optimal α — picking whichever of the two admissible-interval minima ({@code α &lt; -1}
         * put, or {@code α &gt; 0} call) is smaller. Returns the safe fallback {@code -0.5} on any solver failure,
         * mirroring C++. Mirrors C++ {@code operator()(strike)}.
         */
        public double operator(final double strike) {
            try {
                final double[] minusOne = alphaSmallerMinusOne(strike);
                final double[] greaterZero = alphaGreaterZero(strike);
                if ( minusOne[1] < greaterZero[1] ) {
                    return minusOne[0];
                }
                return greaterZero[0];
            } catch ( final RuntimeException e ) {
                return -0.5;
            }
        }

        /** Cumulative evaluations of the 1-D minimisation integrand. */
        public int numberOfEvaluations() {
            return evaluations_;
        }

        /**
         * M(k) — Andersen-Lake (2018) auxiliary function that gives the critical maturity at which the moment
         * generating function ceases to exist. Mirrors C++ {@code OptimalAlpha::M(k)}.
         */
        public double M(final double k) {
            final double beta = kappa_ - sigma_ * rho_ * k;
            if ( k >= km_ && k <= kp_ ) {
                final double D = Math.sqrt(beta * beta - sigma_ * sigma_ * k * (k - 1.0));
                return JQuantMath.log((beta - D) / (beta + D)) / D;
            } else {
                final double D_imag = Math.sqrt(-(beta * beta - sigma_ * sigma_ * k * (k - 1.0)));
                return 2.0 / D_imag * (((beta > 0.0) ? Math.PI : 0.0) - Math.atan(D_imag / beta));
            }
        }

        /**
         * k(x, sgn) — Andersen-Lake (2018) auxiliary, the inverse of M(k) branch corresponding to the requested sign.
         * Mirrors C++ {@code OptimalAlpha::k(x, sgn)}.
         */
        public double k(final double x, final int sgn) {
            final double diff = sigma_ - 2.0 * rho_ * kappa_;
            return (diff + sgn * Math.sqrt(
                    diff * diff + 4.0 * (kappa_ * kappa_ + x * x / (t_ * t_)) * (1.0 - rho_ * rho_))) / (2.0 * sigma_
                    * (1.0 - rho_ * rho_));
        }

        /**
         * 1-D minimisation of the saddle-point function on {@code [lower, upper]}. Mirrors C++
         * {@code findMinima(lower, upper, strike)}, which delegates to
         * {@code boost::math::tools::brent_find_minima}.
         *
         * @return {@code {alphaStar, fStar}} two-element array
         */
        private double[] findMinima(final double lower, final double upper, final double strike) {
            final double freq = JQuantMath.log(fwd_ / strike);
            final Ops.DoubleOp f = alpha -> {
                evaluations_++;
                final Complex z = new Complex(0.0, -(alpha + 1.0));
                return enginePtr_.lnChF(z, t_).real() - JQuantMath.log(alpha * (alpha + 1.0)) + alpha * freq;
            };
            return brentFindMinima(f, lower, upper, 26);
        }
    }

    /**
     * Fourier-integration configurator for {@link AnalyticHestonEngine}.
     *
     * <p>The {@link #calculate(double, Ops.DoubleOp)} entry point maps the
     * algorithm to one of:
     * <ul>
     *   <li>For {@code GaussLaguerre}: integrates the raw integrand on
     *       {@code [0, ∞)} via the {@code e^{-x}} weight. {@code c_inf}
     *       unused.</li>
     *   <li>For {@code GaussLegendre / GaussChebyshev / GaussChebyshev2nd}:
     *       applies {@code integrand1(c_inf, f)} change-of-variable
     *       mapping {@code [-1, 1]} → {@code [0, ∞)}.</li>
     *   <li>For {@code GaussLobatto / GaussKronrod / Simpson / Trapezoid}:
     *       applies {@code integrand2(c_inf, f)} mapping {@code [0, 1]}
     *       → {@code [0, ∞)}.</li>
     *   <li>For {@code DiscreteSimpson / DiscreteTrapezoid}: applies
     *       {@code integrand3(c_inf, f)}.</li>
     *   <li>For {@code ExpSinh}: integrates the scaled integrand on {@code [0, ∞)}.</li>
     * </ul>
     */
    public static final class Integration {

        private final Algorithm algo_;
        private final GaussianQuadrature gaussianQuadrature_;
        private final GaussLaguerreIntegration gaussLaguerre_;
        private final Integrator integrator_;
        private Integration(final Algorithm algo, final GaussianQuadrature gaussianQuadrature,
                final GaussLaguerreIntegration gaussLaguerre, final Integrator integrator) {
            this.algo_ = algo;
            this.gaussianQuadrature_ = gaussianQuadrature;
            this.gaussLaguerre_ = gaussLaguerre;
            this.integrator_ = integrator;
        }

        /** Gauss-Laguerre quadrature on {@code [0, ∞)} (default order 128). */
        public static Integration gaussLaguerre() {
            return gaussLaguerre(128);
        }

        // ---- non-adaptive Gaussian quadrature factories ----------------

        /**
         * Gauss-Laguerre quadrature on {@code [0, ∞)}.
         *
         * @param integrationOrder quadrature order, 1..192 (C++ guard).
         */
        public static Integration gaussLaguerre(final int integrationOrder) {
            QL.require(integrationOrder <= 192, "maximum integraton order (192) exceeded");
            return new Integration(Algorithm.GaussLaguerre, null, new GaussLaguerreIntegration(integrationOrder), null);
        }

        /** Gauss-Legendre quadrature on {@code [-1, 1]} (default order 128). */
        public static Integration gaussLegendre() {
            return gaussLegendre(128);
        }

        /** Gauss-Legendre quadrature on {@code [-1, 1]}. */
        public static Integration gaussLegendre(final int integrationOrder) {
            return new Integration(Algorithm.GaussLegendre, new GaussLegendreIntegration(integrationOrder), null, null);
        }

        /** Gauss-Chebyshev (1st kind) quadrature on {@code [-1, 1]} (default order 128). */
        public static Integration gaussChebyshev() {
            return gaussChebyshev(128);
        }

        /** Gauss-Chebyshev (1st kind) quadrature on {@code [-1, 1]}. */
        public static Integration gaussChebyshev(final int integrationOrder) {
            return new Integration(Algorithm.GaussChebyshev,
                    new GaussianQuadrature(integrationOrder, new GaussChebyshevPolynomial()), null, null);
        }

        /** Gauss-Chebyshev (2nd kind) quadrature on {@code [-1, 1]} (default order 128). */
        public static Integration gaussChebyshev2nd() {
            return gaussChebyshev2nd(128);
        }

        /** Gauss-Chebyshev (2nd kind) quadrature on {@code [-1, 1]}. */
        public static Integration gaussChebyshev2nd(final int integrationOrder) {
            return new Integration(Algorithm.GaussChebyshev2nd,
                    new GaussianQuadrature(integrationOrder, new GaussChebyshev2ndPolynomial()), null, null);
        }

        /**
         * Adaptive Gauss-Lobatto quadrature on a finite interval. Default {@code maxEvaluations=1000},
         * {@code useConvergenceEstimate=false}.
         */
        public static Integration gaussLobatto(final double relTolerance, final double absTolerance) {
            return gaussLobatto(relTolerance, absTolerance, 1000, false);
        }

        // ---- adaptive integrator factories -----------------------------

        /**
         * Adaptive Gauss-Lobatto quadrature on a finite interval. Mirrors C++
         * {@code Integration::gaussLobatto(relTol, absTol, maxEval, useConvergenceEstimate)}.
         *
         * @param relTolerance           relative-error tolerance, may be {@link Constants#NULL_REAL} to skip the
         *                               relative-error gate (matching C++ {@code Null<Real>()}).
         * @param absTolerance           absolute-error tolerance
         * @param maxEvaluations         maximum integrand evaluations
         * @param useConvergenceEstimate whether to refine the absolute tolerance via Gander/Gautschi's estimate
         */
        public static Integration gaussLobatto(final double relTolerance, final double absTolerance,
                final int maxEvaluations, final boolean useConvergenceEstimate) {
            return new Integration(Algorithm.GaussLobatto, null, null,
                    new GaussLobattoIntegral(maxEvaluations, absTolerance, relTolerance, useConvergenceEstimate));
        }

    public static Integration gaussLobatto(final double relTolerance, final double absTolerance,
            final int maxEvaluations) {
        return gaussLobatto(relTolerance, absTolerance, maxEvaluations, false);
    }

        /** Adaptive Gauss-Kronrod integrator. Default {@code maxEvaluations=1000}. */
        public static Integration gaussKronrod(final double absTolerance) {
            return gaussKronrod(absTolerance, 1000);
        }

        /** Adaptive Gauss-Kronrod integrator. */
        public static Integration gaussKronrod(final double absTolerance, final int maxEvaluations) {
            return new Integration(Algorithm.GaussKronrod, null, null,
                    new GaussKronrodAdaptive(absTolerance, maxEvaluations));
        }

        /** Adaptive Simpson's rule. Default {@code maxEvaluations=1000}. */
        public static Integration simpson(final double absTolerance) {
            return simpson(absTolerance, 1000);
        }

        /** Adaptive Simpson's rule. */
        public static Integration simpson(final double absTolerance, final int maxEvaluations) {
            return new Integration(Algorithm.Simpson, null, null, new SimpsonIntegral(absTolerance, maxEvaluations));
        }

        /** Adaptive trapezoid rule. Default {@code maxEvaluations=1000}. */
        public static Integration trapezoid(final double absTolerance) {
            return trapezoid(absTolerance, 1000);
        }

        /** Adaptive trapezoid rule. */
        public static Integration trapezoid(final double absTolerance, final int maxEvaluations) {
            return new Integration(Algorithm.Trapezoid, null, null,
                    new TrapezoidIntegral< TrapezoidIntegral.Default >(TrapezoidIntegral.Default.class, absTolerance,
                            maxEvaluations));
        }

        /** Simpson's rule on a regular grid with 1000 points. */
        public static Integration discreteSimpson() {
            return discreteSimpson(1000);
        }

        /** Simpson's rule on a regular grid with the given number of points. */
        public static Integration discreteSimpson(final int evaluations) {
            return new Integration(Algorithm.DiscreteSimpson, null, null, new DiscreteSimpsonIntegrator(evaluations));
        }

        /** Trapezoid rule on a regular grid with 1000 points. */
        public static Integration discreteTrapezoid() {
            return discreteTrapezoid(1000);
        }

        /** Trapezoid rule on a regular grid with the given number of points. */
        public static Integration discreteTrapezoid(final int evaluations) {
            return new Integration(Algorithm.DiscreteTrapezoid, null, null,
                    new DiscreteTrapezoidIntegrator(evaluations));
        }

        /** Adaptive exp-sinh rule with a relative tolerance of {@code 1e-8}. */
        public static Integration expSinh() {
            return expSinh(1e-8);
        }

        /** Adaptive exp-sinh rule. */
        public static Integration expSinh(final double relTolerance) {
            return new Integration(Algorithm.ExpSinh, null, null, new ExpSinhIntegral(relTolerance));
        }

        /**
         * Andersen-Piterbarg truncation upper bound. Mirrors C++
         * {@code Integration::andersenPiterbargIntegrationLimit(c_inf, epsilon, v0, t)}
         *.
         *
         * <p>Solves both {@code c_inf*u + log(u) + log(eps) = 0} and (when
         * solvable) {@code 0.5*v0*t*u² + log(u) + log(eps) = 0} via Brent; returns the larger of the two roots, falling
         * back to the first root if the second solve fails.
         */
        public static double andersenPiterbargIntegrationLimit(final double c_inf, final double epsilon,
                final double v0, final double t) {
            final double logEpsilon = JQuantMath.log(epsilon);

            final double uMaxGuess = -logEpsilon / c_inf;
            final double uMaxStep = 0.1 * uMaxGuess;

            final Brent brent1 = new Brent();
            final double uMax = brent1.solve(new Ops.DoubleOp() {
                @Override
                public double op(final double u) {
                    return c_inf * u + JQuantMath.log(u) + logEpsilon;
                }
            }, Constants.QL_EPSILON * uMaxGuess, uMaxGuess, uMaxStep);

            try {
                final double v0T2 = 0.5 * v0 * t;
                final double uHatMaxGuess = Math.sqrt(-logEpsilon / v0T2);
                final Brent brent2 = new Brent();
                final double uHatMax = brent2.solve(new Ops.DoubleOp() {
                    @Override
                    public double op(final double u) {
                        return v0T2 * u * u + JQuantMath.log(u) + logEpsilon;
                    }
                }, Constants.QL_EPSILON * uHatMaxGuess, uHatMaxGuess, 0.001 * uHatMaxGuess);
                return Math.max(uMax, uHatMax);
            } catch ( final LibraryException e ) {
                return uMax;
            }
        }

        // ---- query methods --------------------------------------------

        /** Underlying algorithm choice. */
        public Algorithm algorithm() {
            return algo_;
        }

        /**
         * Number of function evaluations used by the most recent {@link #calculate(double, Ops.DoubleOp)} call. For
         * Gaussian quadrature this equals the configured order.
         */
        public int numberOfEvaluations() {
            if ( integrator_ != null ) {
                return integrator_.numberOfEvaluations();
            } else if ( gaussianQuadrature_ != null ) {
                return gaussianQuadrature_.order();
            } else if ( gaussLaguerre_ != null ) {
                return gaussLaguerre_.order();
            } else {
                throw new LibraryException("neither Integrator nor GaussianQuadrature given");
            }
        }

        /**
         * {@code true} iff the algorithm is adaptive (chooses its own abscissae rather than a fixed table). Matches
         * C++.
         */
        public boolean isAdaptiveIntegration() {
            return algo_ == Algorithm.GaussLobatto || algo_ == Algorithm.GaussKronrod || algo_ == Algorithm.Simpson
                    || algo_ == Algorithm.Trapezoid || algo_ == Algorithm.ExpSinh;
        }

        // ---- calculate(...) entry points -------------------------------

        /** Integrates {@code f} from zero to infinity. */
        public double calculate(final double c_inf, final Ops.DoubleOp f) {
            return calculate(c_inf, f, null, 1.0);
        }

        /** Integrates {@code f} from zero to {@code maxBound}, or to infinity for {@link Constants#NULL_REAL}. */
        public double calculate(final double c_inf, final Ops.DoubleOp f, final double maxBound) {
            return calculate(c_inf, f, () -> maxBound, 1.0);
        }

        /** Same as {@link #calculate(double, Ops.DoubleOp, DoubleSupplier, double)} without scaling. */
        public double calculate(final double c_inf, final Ops.DoubleOp f, final DoubleSupplier maxBound) {
            return calculate(c_inf, f, maxBound, 1.0);
        }

        /**
         * Integrates {@code f}.
         *
         * @param c_inf    exponential decay of the integrand, used to map the half line to a finite interval
         * @param maxBound upper limit for the integrations on a finite interval; {@code null} or a value of
         *                 {@link Constants#NULL_REAL} maps the half line instead
         * @param scaling  factor on the argument of {@code f}, only used by {@link Algorithm#ExpSinh}
         */
        public double calculate(final double c_inf, final Ops.DoubleOp f, final DoubleSupplier maxBound,
                final double scaling) {
            switch ( algo_ ) {
            case GaussLaguerre:
                return gaussLaguerre_.op(f);
            case GaussLegendre:
            case GaussChebyshev:
            case GaussChebyshev2nd:
                return gaussianQuadrature_.op(new Integrand1(c_inf, f));
            case ExpSinh:
                return scaling * integrator_.op(x -> f.op(scaling * x), 0.0, Constants.QL_MAX_REAL);
            case Simpson:
            case Trapezoid:
            case GaussLobatto:
            case GaussKronrod:
            case DiscreteSimpson:
            case DiscreteTrapezoid: {
                final double upper = maxBound != null ? maxBound.getAsDouble() : Constants.NULL_REAL;
                if ( upper != Constants.NULL_REAL ) {
                    return integrator_.op(f, 0.0, upper);
                }
                final boolean discrete = algo_ == Algorithm.DiscreteSimpson || algo_ == Algorithm.DiscreteTrapezoid;
                return integrator_.op(discrete ? new Integrand3(c_inf, f) : new Integrand2(c_inf, f), 0.0, 1.0);
            }
            default:
                throw new LibraryException("unknown integration algorithm: " + algo_);
            }
        }

        /**
         * Enumeration of the underlying numerical-integration algorithms. Mirrors C++
         * {@code AnalyticHestonEngine::Integration::Algorithm} exactly.
         */
        public enum Algorithm {
            GaussLobatto, GaussKronrod, Simpson, Trapezoid, DiscreteTrapezoid, DiscreteSimpson, GaussLaguerre,
            GaussLegendre, GaussChebyshev, GaussChebyshev2nd, ExpSinh
        }

        // ---- change-of-variable integrand wrappers ---------------------

        /** {@code integrand1(c_inf, f)(x) = f(-log(0.5-0.5*x)/c_inf) / ((1-x)*c_inf)} on {@code [-1, 1]}. */
        private static final class Integrand1 implements Ops.DoubleOp {
            private final double cInf_;
            private final Ops.DoubleOp f_;

            Integrand1(final double cInf, final Ops.DoubleOp f) {
                this.cInf_ = cInf;
                this.f_ = f;
            }

            @Override
            public double op(final double x) {
                if ( (1.0 - x) * cInf_ > Constants.QL_EPSILON ) {
                    return f_.op(-JQuantMath.log(0.5 - 0.5 * x) / cInf_) / ((1.0 - x) * cInf_);
                } else {
                    return 0.0;
                }
            }
        }

        /** {@code integrand2(c_inf, f)(x) = f(-log(x)/c_inf) / (x*c_inf)} on {@code [0, 1]}. */
        private static final class Integrand2 implements Ops.DoubleOp {
            private final double cInf_;
            private final Ops.DoubleOp f_;

            Integrand2(final double cInf, final Ops.DoubleOp f) {
                this.cInf_ = cInf;
                this.f_ = f;
            }

            @Override
            public double op(final double x) {
                if ( x * cInf_ > Constants.QL_EPSILON ) {
                    return f_.op(-JQuantMath.log(x) / cInf_) / (x * cInf_);
                } else {
                    return 0.0;
                }
            }
        }

        /** {@code integrand3(c_inf, f)(x) = integrand2(c_inf, f)(1-x)}. */
        private static final class Integrand3 implements Ops.DoubleOp {
            private final Integrand2 i2_;

            Integrand3(final double cInf, final Ops.DoubleOp f) {
                this.i2_ = new Integrand2(cInf, f);
            }

            @Override
            public double op(final double x) {
                return i2_.op(1.0 - x);
            }
        }

    }

    /**
     * Internal Fj integrand (j=1, 2) for the Gatheral complex-log formulation. Matches C++
     * {@code AnalyticHestonEngine::Fj_Helper} including the {@code phi==0} l'Hospital limit branches.
     */
    private static final class Fj_Helper implements Ops.DoubleOp {
        private final int j_;
        private final double kappa_;
        private final double theta_;
        private final double sigma_;
        private final double v0_;
        private final ComplexLogFormula cpxLog_;
        private final double term_;
        private final double x_, sx_, dd_;
        private final double sigma2_, rsigma_;
        private final double t0_;
        private final AnalyticHestonEngine engine_;
        /** Counts the branches of the logarithm that the integration has passed. */
        private int b_ = 0;
        private double g_km1_ = 0.0;

        Fj_Helper(final double kappa, final double theta, final double sigma, final double v0, final double s0,
                final double rho, final AnalyticHestonEngine engine, final ComplexLogFormula cpxLog, final double term,
                final double strike, final double ratio, final int j) {
            this.j_ = j;
            this.kappa_ = kappa;
            this.theta_ = theta;
            this.sigma_ = sigma;
            this.v0_ = v0;
            this.cpxLog_ = cpxLog;
            this.term_ = term;
            this.x_ = JQuantMath.log(s0);
            this.sx_ = JQuantMath.log(strike);
            this.dd_ = x_ - JQuantMath.log(ratio);
            this.sigma2_ = sigma * sigma;
            this.rsigma_ = rho * sigma;
            this.t0_ = kappa - ((j == 1) ? rho * sigma : 0.0);
            this.engine_ = engine;
        }

        @Override
        public double op(final double phi) {
            final double rpsig = rsigma_ * phi;
            final Complex t1 = new Complex(t0_, -rpsig);
            // d = sqrt(t1*t1 - sigma2*phi*(-phi, j==1?1:-1))
            final Complex inner = new Complex(-phi, (j_ == 1) ? 1.0 : -1.0).mul(sigma2_ * phi);
            final Complex d = t1.mul(t1).sub(inner).sqrt();
            final Complex ex = d.mul(-term_).exp();
            final Complex addOn = engine_ != null ? engine_.addOnTerm(phi, term_, j_) : Complex.ZERO;

            if ( cpxLog_ == ComplexLogFormula.BranchCorrection ) {
                return branchCorrection(phi, t1, d, ex, addOn);
            }
            QL.require(cpxLog_ == ComplexLogFormula.Gatheral, "unknown complex logarithm formula");

            if ( phi != 0.0 ) {
                if ( sigma_ > 1e-5 ) {
                    // Standard Gatheral path
                    final Complex p = t1.sub(d).div(t1.add(d));
                    // g = log( (1 - p*ex) / (1 - p) )
                    final Complex g = Complex.ONE.sub(p.mul(ex)).div(Complex.ONE.sub(p)).log();
                    // result = exp( v0*(t1-d)*(1-ex)/(sigma2*(1-ex*p))
                    //              + kappa*theta/sigma2 * ( (t1-d)*term - 2g )
                    //              + i*phi*(dd-sx)
                    //              + addOn ).imag() / phi
                    final Complex one_minus_ex = Complex.ONE.sub(ex);
                    final Complex one_minus_exp = Complex.ONE.sub(ex.mul(p));
                    final Complex termA = t1.sub(d).mul(v0_).mul(one_minus_ex).div(one_minus_exp.mul(sigma2_));
                    final Complex termB = t1.sub(d).mul(term_).sub(g.mul(2.0)).mul(kappa_ * theta_ / sigma2_);
                    final Complex termC = new Complex(0.0, phi * (dd_ - sx_));
                    final Complex sum = termA.add(termB).add(termC).add(addOn);
                    return sum.exp().imag() / phi;
                } else {
                    // Small-sigma: avoid p ≈ 1 cancellation
                    final Complex td = new Complex(-phi, (j_ == 1) ? 1.0 : -1.0).mul(phi).div(t1.mul(2.0));
                    final Complex p = td.mul(sigma2_).div(t1.add(d));
                    final Complex g = p.mul(Complex.ONE.sub(ex));
                    final Complex one_minus_ex = Complex.ONE.sub(ex);
                    final Complex one_minus_p_ex = Complex.ONE.sub(p.mul(ex));
                    final Complex termA = td.mul(v0_).mul(one_minus_ex).div(one_minus_p_ex);
                    final Complex termB = td.mul(term_).sub(g.mul(2.0 / sigma2_)).mul(kappa_ * theta_);
                    final Complex termC = new Complex(0.0, phi * (dd_ - sx_));
                    return termA.add(termB).add(termC).add(addOn).exp().imag() / phi;
                }
            } else {
                // l'Hospital limit phi -> 0
                if ( j_ == 1 ) {
                    final double kmr = rsigma_ - kappa_;
                    if ( Math.abs(kmr) > 1e-7 ) {
                        return dd_ - sx_
                                + (JQuantMath.exp(kmr * term_) * kappa_ * theta_ - kappa_ * theta_
                                        * (kmr * term_ + 1.0)) / (
                                2.0 * kmr * kmr) - v0_ * (1.0 - JQuantMath.exp(kmr * term_)) / (2.0 * kmr);
                    } else {
                        // kappa = rho * sigma
                        return dd_ - sx_ + 0.25 * kappa_ * theta_ * term_ * term_ + 0.5 * v0_ * term_;
                    }
                } else {
                    return dd_ - sx_
                            - (JQuantMath.exp(-kappa_ * term_) * kappa_ * theta_ + kappa_ * theta_
                                    * (kappa_ * term_ - 1.0))
                            / (2.0 * kappa_ * kappa_) - v0_ * (1.0 - JQuantMath.exp(-kappa_ * term_)) / (2.0 * kappa_);
                }
            }
        }

        /** Follows the logarithm from one node to the next, so the nodes must come in increasing order. */
        private double branchCorrection(final double phi, final Complex t1, final Complex d, final Complex ex,
                final Complex addOn) {
            final Complex p = t1.add(d).div(t1.sub(d));
            final Complex e = p.log().add(d.mul(term_));

            Complex g;
            if ( JQuantMath.exp(-e.real()) > Constants.QL_EPSILON ) {
                g = Complex.ONE.sub(p.div(ex)).div(Complex.ONE.sub(p)).log();
            } else {
                // approximation for large phi
                g = d.mul(term_).add(p.div(p.sub(1.0)).log());
                if ( g.imag() > Math.PI || g.imag() <= -Math.PI ) {
                    double im = g.imag() % (2.0 * Math.PI);
                    if ( im > Math.PI ) {
                        im -= 2.0 * Math.PI;
                    } else if ( im <= -Math.PI ) {
                        im += 2.0 * Math.PI;
                    }
                    g = new Complex(g.real(), im);
                }
            }

            final double tmp = g.imag() - g_km1_;
            if ( tmp <= -Math.PI ) {
                ++b_;
            } else if ( tmp > Math.PI ) {
                --b_;
            }
            g_km1_ = g.imag();
            g = g.add(new Complex(0.0, 2.0 * b_ * Math.PI));

            final Complex termA = t1.add(d).mul(v0_).mul(ex.sub(1.0)).div(ex.sub(p).mul(sigma2_));
            final Complex termB = t1.add(d).mul(term_).sub(g.mul(2.0)).mul(kappa_ * theta_ / sigma2_);
            return termA.add(termB).add(new Complex(0.0, phi * (dd_ - sx_))).add(addOn).exp().imag() / phi;
        }
    }
}
