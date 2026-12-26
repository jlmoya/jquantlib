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

/*
 Copyright (C) 2026 Colin Alberts

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.pricingengines.vanilla;

import static org.jquantlib.util.DataFormatters.number;

import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;

import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Complex;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.GammaFunction;
import org.jquantlib.math.integrals.FourierIntegration;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.ode.FractionalAdams;
import org.jquantlib.math.ode.FractionalKernelApproximation;
import org.jquantlib.math.ode.RiemannLiouvilleWeights;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.equity.RoughHestonModel;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.time.Date;

/**
 * Engine for European options in the rough Heston model, based on Fourier transform.
 *
 * <p>The characteristic function of the logarithm of the price is that of the Heston model with a fractional Riccati equation in
 * the place of the usual one. {@link Approximation} names the ways to solve it. The price is the integral of Andersen and
 * Piterbarg with the price of Black and Scholes as control variate.
 *
 * <p>References: O. El Euch and M. Rosenbaum, The characteristic function of rough Heston models, Mathematical Finance 29(1),
 * 3-38 (2019); K. Diethelm, N.J. Ford, A.D. Freed, A Predictor-Corrector Approach for the Numerical Solution of Fractional
 * Differential Equations, Nonlinear Dynamics 29, 3-22 (2002); J. Gatheral and R. Radoicic, Rational approximation of the rough
 * Heston solution, International Journal of Theoretical and Applied Finance 22(3), 1950010 (2019); E. Abi Jaber, Lifting the
 * Heston model, Quantitative Finance 19(12), 1995-2013 (2019).
 *
 * <p>Port of {@code QuantLib::AnalyticRoughHestonEngine} (v1.44.1 ql/pricingengines/vanilla/analyticroughhestonengine.{hpp,cpp}).
 */
public class AnalyticRoughHestonEngine
        extends GenericModelEngine< RoughHestonModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    /** How the fractional Riccati equation is solved. */
    public enum Approximation {
        /** The scheme of {@link FractionalAdams}, which is the reference. The effort grows with the square of the time steps. */
        AdamsPredictorCorrector,
        /**
         * A rational function with the right behaviour for short and for long times. It is most precise for strongly negative
         * correlations and loses a few percent towards zero and positive ones.
         */
        Pade,
        /** A sum of exponentials instead of the kernel, which makes the equation a system of usual ones. */
        Lifted
    }

    private static final int INTEGRATION_ORDER = 128;
    private static final int TIME_STEPS = 256;
    private static final int FACTORS = 20;
    private static final double ANDERSEN_PITERBARG_EPSILON = 1e-25;
    private static final double ALPHA = -0.5;

    private final int timeSteps_;
    private final FourierIntegration integration_;
    private final double andersenPiterbargEpsilon_;
    private final double alpha_;
    private final Approximation approximation_;
    private final int nFactors_;

    private int evaluations_ = 0;
    private final Map< Frequency, Complex > chFCache_ = new HashMap<>();

    // these depend on the Hurst exponent, too
    private final Map< Double, LiftedGrid > liftedGridCache_ = new HashMap<>();
    private RiemannLiouvilleWeights unitWeights_;
    private RiemannLiouvilleWeights fractionalWeights_;

    /** Gauss-Laguerre integration of order 128, 256 time steps and the Adams scheme. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model) {
        this(model, INTEGRATION_ORDER);
    }

    /** Gauss-Laguerre integration, 256 time steps and the Adams scheme. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final int integrationOrder) {
        this(model, integrationOrder, TIME_STEPS);
    }

    /** Gauss-Laguerre integration and the Adams scheme. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final int integrationOrder, final int timeSteps) {
        this(model, integrationOrder, timeSteps, Approximation.AdamsPredictorCorrector);
    }

    /** Gauss-Laguerre integration, with 20 exponentials for {@link Approximation#Lifted}. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final int integrationOrder, final int timeSteps,
            final Approximation approximation) {
        this(model, integrationOrder, timeSteps, approximation, FACTORS);
    }

    /**
     * Gauss-Laguerre integration.
     *
     * @param nFactors number of exponentials for {@link Approximation#Lifted}; the others do not use it
     */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final int integrationOrder, final int timeSteps,
            final Approximation approximation, final int nFactors) {
        this(model, FourierIntegration.gaussLaguerre(integrationOrder), timeSteps, ANDERSEN_PITERBARG_EPSILON, ALPHA,
                approximation, nFactors);
    }

    /** Any integration, with 256 time steps and the Adams scheme. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration) {
        this(model, integration, TIME_STEPS);
    }

    /** Any integration, with the Adams scheme. */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration,
            final int timeSteps) {
        this(model, integration, timeSteps, ANDERSEN_PITERBARG_EPSILON);
    }

    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration,
            final int timeSteps, final double andersenPiterbargEpsilon) {
        this(model, integration, timeSteps, andersenPiterbargEpsilon, ALPHA);
    }

    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration,
            final int timeSteps, final double andersenPiterbargEpsilon, final double alpha) {
        this(model, integration, timeSteps, andersenPiterbargEpsilon, alpha, Approximation.AdamsPredictorCorrector);
    }

    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration,
            final int timeSteps, final double andersenPiterbargEpsilon, final double alpha,
            final Approximation approximation) {
        this(model, integration, timeSteps, andersenPiterbargEpsilon, alpha, approximation, FACTORS);
    }

    /**
     * Full control over the Fourier integration.
     *
     * @param andersenPiterbargEpsilon accuracy that decides where the integration ends
     * @param alpha                    exponent that dampens the payoff; the moments are finite for {@code -1 < alpha < 0}
     * @param nFactors                 number of exponentials for {@link Approximation#Lifted}; the others do not use it
     */
    public AnalyticRoughHestonEngine(final RoughHestonModel model, final FourierIntegration integration,
            final int timeSteps, final double andersenPiterbargEpsilon, final double alpha,
            final Approximation approximation, final int nFactors) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        QL.require(timeSteps > 0, "at least one time step required");
        if ( !(alpha > -1.0 && alpha < 0.0) ) {
            throw new LibraryException("alpha (" + number(alpha) + ") must be in (-1, 0)");
        }
        QL.require(nFactors > 0, "at least one lifted factor required");
        this.timeSteps_ = timeSteps;
        this.integration_ = integration;
        this.andersenPiterbargEpsilon_ = andersenPiterbargEpsilon;
        this.alpha_ = alpha;
        this.approximation_ = approximation;
        this.nFactors_ = nFactors;
    }

    @Override
    public void update() {
        chFCache_.clear();
        liftedGridCache_.clear();
        unitWeights_ = null;
        fractionalWeights_ = null;
        super.update();
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl arguments = (OneAssetOption.ArgumentsImpl) arguments_;
        QL.require(arguments.exercise.type() == Exercise.Type.European, "not an European option");
        QL.require(arguments.payoff instanceof PlainVanillaPayoff, "non plain vanilla payoff given");
        ((OneAssetOption.ResultsImpl) results_).value = priceVanillaPayoff((PlainVanillaPayoff) arguments.payoff,
                arguments.exercise.lastDate());
    }

    public double priceVanillaPayoff(final PlainVanillaPayoff payoff, final Date maturity) {
        final HestonProcess process = model().process();
        final double fwd = process.s0().currentLink().value() * process.dividendYield().currentLink().discount(maturity)
                / process.riskFreeRate().currentLink().discount(maturity);
        return priceVanillaPayoff(payoff, process.riskFreeRate().currentLink().timeFromReference(maturity), fwd);
    }

    public double priceVanillaPayoff(final PlainVanillaPayoff payoff, final double maturity) {
        QL.require(maturity > 0.0, "maturity must be positive");
        final HestonProcess process = model().process();
        final double fwd = process.s0().currentLink().value() * process.dividendYield().currentLink().discount(maturity)
                / process.riskFreeRate().currentLink().discount(maturity);
        return priceVanillaPayoff(payoff, maturity, fwd);
    }

    private double priceVanillaPayoff(final PlainVanillaPayoff payoff, final double maturity, final double fwd) {
        QL.require(maturity > 0.0, "maturity must be positive");
        QL.require(model().process().s0().currentLink().value() > 0.0, "negative or null underlying given");

        final double dr = model().process().riskFreeRate().currentLink().discount(maturity);
        final double strike = payoff.strike();
        final double sigma = model().sigma();
        final double rho = model().rho();
        final double v0 = model().v0();
        final double a = order();

        evaluations_ = 0;

        // Estimated decay of the characteristic function on the contour. For a = 1 it is that of the Heston engine. The change of
        // the scale for a < 1 is a heuristic of C++.
        final double c_inf = Math.sqrt(1.0 - rho * rho) / sigma
                * (v0 * JQuantMath.pow(maturity, 1.0 - a) / new GammaFunction().value(2.0 - a)
                        + model().kappa() * model().theta() * maturity);
        final double epsilon = andersenPiterbargEpsilon_ * Math.PI / (Math.sqrt(strike * fwd) * dr);
        final DoubleSupplier uM = () -> FourierIntegration.andersenPiterbargIntegrationLimit(c_inf, epsilon, v0, maturity);

        final AP_Helper cvHelper = new AP_Helper(maturity, fwd, strike);
        final double cvValue = cvHelper.controlVariateValue();
        final double scalingFactor = CppMath.max(0.25,
                CppMath.min(1000.0, 0.25 / Math.sqrt(0.5 * cvHelper.vAvg_ * maturity)));
        final double h_cv = fwd / Math.PI * integration_.calculate(c_inf, cvHelper, uM, scalingFactor);
        evaluations_ += integration_.numberOfEvaluations();

        return switch ( payoff.optionType() ) {
        case Call -> (cvValue + h_cv) * dr;
        case Put -> (cvValue + h_cv - (fwd - strike)) * dr;
        default -> throw new LibraryException("unknown option type");
        };
    }

    /** How often the last price asked for the integrand. */
    public int numberOfEvaluations() {
        return evaluations_;
    }

    /** {@code E[exp(i z ln(S_t / F_t))]}, the characteristic function of the logarithm of the price over the forward price. */
    public Complex chF(final Complex z, final double t) {
        final Frequency key = new Frequency(z.real() + 0.0, z.imag() + 0.0, t);
        Complex value = chFCache_.get(key);
        if ( value == null ) {
            value = lnChF(z, t).exp();
            chFCache_.put(key, value);
        }
        return value;
    }

    /** The logarithm of {@link #chF}. */
    public Complex lnChF(final Complex z, final double t) {
        return switch ( approximation_ ) {
        case AdamsPredictorCorrector -> integrated(solveAdamsRiccati(z, t), t);
        case Pade -> {
            final PadeCoefficients c = padeCoefficients(z);
            final double dt = t / timeSteps_;
            final Complex[] h = new Complex[timeSteps_ + 1];
            for ( int j = 0; j <= timeSteps_; ++j ) {
                h[j] = c.value(model().sigma() * JQuantMath.pow(j * dt, order()));
            }
            yield integrated(h, t);
        }
        case Lifted -> {
            final LiftedSolution s = solveLiftedRiccati(z, t);
            yield s.fIntegral.mul(model().v0()).add(s.psiIntegral.mul(model().kappa() * model().theta()));
        }
        };
    }

    /** The solution {@code h(z, t)} of the fractional Riccati equation. */
    public Complex riccatiSolution(final Complex z, final double t) {
        QL.require(t > 0.0, "maturity must be positive");
        return switch ( approximation_ ) {
        case AdamsPredictorCorrector -> solveAdamsRiccati(z, t)[timeSteps_];
        case Pade -> padeCoefficients(z).value(model().sigma() * JQuantMath.pow(t, order()));
        case Lifted -> solveLiftedRiccati(z, t).psi;
        };
    }

    /** The order of the fractional equation. */
    private double order() {
        return model().hurst() + 0.5;
    }

    /** {@code kappa theta I^1 h + v0 I^(1 - a) h} for the values {@code h} on the time grid up to {@code t}. */
    private Complex integrated(final Complex[] h, final double t) {
        final double dt = t / timeSteps_;
        if ( unitWeights_ == null ) {
            unitWeights_ = new RiemannLiouvilleWeights(1.0, timeSteps_);
        }
        final double alpha = 1.0 - order();
        if ( fractionalWeights_ == null || fractionalWeights_.alpha() != alpha ) {
            fractionalWeights_ = new RiemannLiouvilleWeights(alpha, timeSteps_);
        }
        return unitWeights_.integrate(h, dt).mul(model().kappa() * model().theta())
                .add(fractionalWeights_.integrate(h, dt).mul(model().v0()));
    }

    private Complex[] solveAdamsRiccati(final Complex z, final double t) {
        final RiccatiCoefficients c = new RiccatiCoefficients(model(), z);
        return new FractionalAdams(order()).solveComplex((s, h) -> c.value(h), Complex.ZERO, t, timeSteps_);
    }

    /** A point at which the characteristic function was calculated. */
    private record Frequency(double re, double im, double t) {
    }

    /** The right hand side {@code c0 + c1 h + c2 h^2} of the Riccati equation. */
    private static final class RiccatiCoefficients {

        private final Complex c0;
        private final Complex c1;
        private final Complex c2;

        private RiccatiCoefficients(final RoughHestonModel model, final Complex z) {
            final double sigma = model.sigma();
            c0 = z.mul(-0.5).mul(z.add(Complex.I));
            c1 = Complex.I.mul(model.rho() * sigma).mul(z).sub(model.kappa());
            c2 = Complex.real(0.5 * sigma * sigma);
        }

        private Complex value(final Complex h) {
            return c0.add(c1.add(c2.mul(h)).mul(h));
        }
    }

    /** {@code (p1 y + p2 y^2 + p3 y^3) / (1 + q1 y + q2 y^2 + q3 y^3)} with {@code y = sigma t^a}. */
    private record PadeCoefficients(Complex p1, Complex p2, Complex p3, Complex q1, Complex q2, Complex q3) {

        private Complex value(final double y) {
            final Complex numerator = p1.add(p2.add(p3.mul(y)).mul(y)).mul(y);
            final Complex denominator = q1.add(q2.add(q3.mul(y)).mul(y)).mul(y).add(1.0);
            return numerator.div(denominator);
        }
    }

    /**
     * The (3, 3) approximation of Gatheral and Radoicic. It has the first terms of the series for short times and those for long
     * times, where the solution tends to a root of the quadratic function.
     */
    private PadeCoefficients padeCoefficients(final Complex z) {
        final double sigma = model().sigma();
        final double a = order();
        final RiccatiCoefficients rc = new RiccatiCoefficients(model(), z);

        // at z = 0 and z = -i the solution is zero at all times, and the system below has none
        if ( rc.c0.abs() < 1e-14 ) {
            return new PadeCoefficients(Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ZERO);
        }

        // 1 / Gamma(x) is zero at the poles, so the coefficients for long times stay finite for a to one
        final GammaFunction g = new GammaFunction();

        // short times: h = sum b_k t^(k a) and beta_k = b_k / sigma^k
        final Complex b1 = rc.c0.mul(1.0 / g.value(1.0 + a));
        final Complex b2 = rc.c1.mul(b1).mul(g.value(1.0 + a) / g.value(1.0 + 2.0 * a));
        final Complex b3 = rc.c1.mul(b2).add(b1.mul(rc.c2.real()).mul(b1))
                .mul(g.value(1.0 + 2.0 * a) / g.value(1.0 + 3.0 * a));
        final Complex beta1 = b1.div(sigma);
        final Complex beta2 = b2.div(sigma * sigma);
        final Complex beta3 = b3.div(sigma * sigma * sigma);

        // long times: h = sum gamma_k y^(-k), from the attracting root of the quadratic function
        final Complex w = Complex.real(model().kappa() / sigma).sub(Complex.I.mul(z.mul(model().rho())));
        final Complex A = z.mul(z.add(Complex.I)).add(w.mul(w)).sqrt();
        // where both roots are the same the approximation is not reliable
        if ( !(A.abs() > 1e-8) ) {
            throw new LibraryException("Pade approximation is singular at z = " + text(z)
                    + "; use the Adams predictor-corrector engine for this contour point");
        }
        final Complex gamma0 = w.sub(A).div(sigma);
        final Complex gamma1 = gamma0.neg().mul(1.0 / g.value(1.0 - a)).div(A);
        final Complex gamma2 = gamma0.mul(1.0 / g.value(1.0 - 2.0 * a)).div(A.mul(A))
                .add(gamma1.mul(0.5 * sigma).mul(gamma1).div(A));

        final Complex det = det3(gamma0, gamma1, gamma2, beta1.neg(), gamma0, gamma1, beta2.neg(), beta1.neg(), gamma0);
        if ( !(det.abs() > 1e-12) ) {
            throw new LibraryException("Pade denominator system is ill-conditioned at z = " + text(z)
                    + "; use the Adams predictor-corrector engine for this contour point");
        }
        final Complex q1 = det3(beta1, gamma1, gamma2, beta2, gamma0, gamma1, beta3, beta1.neg(), gamma0).div(det);
        final Complex q2 = det3(gamma0, beta1, gamma2, beta1.neg(), beta2, gamma1, beta2.neg(), beta3, gamma0).div(det);
        final Complex q3 = det3(gamma0, gamma1, beta1, beta1.neg(), gamma0, beta2, beta2.neg(), beta1.neg(), beta3).div(det);
        return new PadeCoefficients(beta1, beta2.add(beta1.mul(q1)), beta3.add(beta2.mul(q1)).add(beta1.mul(q2)), q1, q2, q3);
    }

    private static Complex det3(final Complex a11, final Complex a12, final Complex a13, final Complex a21,
            final Complex a22, final Complex a23, final Complex a31, final Complex a32, final Complex a33) {
        return a11.mul(a22.mul(a33).sub(a23.mul(a32)))
                .sub(a12.mul(a21.mul(a33).sub(a23.mul(a31))))
                .add(a13.mul(a21.mul(a32).sub(a22.mul(a31))));
    }

    private static String text(final Complex z) {
        return "(" + number(z.real()) + "," + number(z.imag()) + ")";
    }

    private LiftedGrid liftedGrid(final double t) {
        LiftedGrid grid = liftedGridCache_.get(t);
        if ( grid == null ) {
            grid = new LiftedGrid(new FractionalKernelApproximation(order(), nFactors_, t), t / timeSteps_);
            liftedGridCache_.put(t, grid);
        }
        return grid;
    }

    /**
     * The factors {@code psi_i} of the lifted model, whose sum with the weights {@code c_i} solves the Riccati equation. Their
     * linear part {@code -x_i psi_i} is integrated exactly, and the function {@code F} of the equation as linear over the step.
     */
    private LiftedSolution solveLiftedRiccati(final Complex z, final double t) {
        final LiftedGrid g = liftedGrid(t);
        final RiccatiCoefficients c = new RiccatiCoefficients(model(), z);
        final int n = g.c.length;
        final double dt = t / timeSteps_;

        final double[] re = new double[n];
        final double[] im = new double[n];
        Complex psi = Complex.ZERO;
        Complex f = c.value(psi);
        Complex fIntegral = Complex.ZERO;
        Complex psiIntegral = Complex.ZERO;

        for ( int k = 0; k < timeSteps_; ++k ) {
            // the factors decay and answer to a constant F
            double predictedRe = g.cASum * f.real();
            double predictedIm = g.cASum * f.imag();
            for ( int i = 0; i < n; ++i ) {
                predictedRe += g.cExpDt[i] * re[i];
                predictedIm += g.cExpDt[i] * im[i];
            }
            final Complex fPredicted = c.value(new Complex(predictedRe, predictedIm));

            double stepRe = 0.0;
            double stepIm = 0.0;
            double nextRe = 0.0;
            double nextIm = 0.0;
            for ( int i = 0; i < n; ++i ) {
                stepRe += g.cA[i] * re[i];
                stepIm += g.cA[i] * im[i];
                re[i] = g.expDt[i] * re[i] + g.w0[i] * f.real() + g.w1[i] * fPredicted.real();
                im[i] = g.expDt[i] * im[i] + g.w0[i] * f.imag() + g.w1[i] * fPredicted.imag();
                nextRe += g.c[i] * re[i];
                nextIm += g.c[i] * im[i];
            }
            psi = new Complex(nextRe, nextIm);
            final Complex fNext = c.value(psi);

            fIntegral = fIntegral.add(f.add(fNext).mul(0.5 * dt));
            psiIntegral = psiIntegral.add(
                    new Complex(stepRe, stepIm).add(f.mul(g.cP)).add(fNext.sub(f).mul(g.cQ)));
            f = fNext;
        }
        return new LiftedSolution(psi, fIntegral, psiIntegral);
    }

    /** The solution at the end, and the integrals over {@code F} and over the solution. */
    private record LiftedSolution(Complex psi, Complex fIntegral, Complex psiIntegral) {
    }

    /** What the lifted equation needs for a maturity. It does not depend on the frequency. */
    private static final class LiftedGrid {

        private final double[] c;
        /** {@code exp(-x_i dt)}, also with the factor {@code c_i}. */
        private final double[] expDt;
        private final double[] cExpDt;
        /** The weights of {@code F} at the start and at the end of a step. */
        private final double[] w0;
        private final double[] w1;
        /** {@code c_i (1 - exp(-x_i dt)) / x_i} and the sum: the weights of the factors and of a constant {@code F}. */
        private final double[] cA;
        private final double cASum;
        /** The weights of {@code F} at the start and of its change in the integral over the solution. */
        private final double cP;
        private final double cQ;

        private LiftedGrid(final FractionalKernelApproximation kernel, final double dt) {
            final int n = kernel.size();
            final Array weights = kernel.weights();
            final Array rates = kernel.rates();
            c = new double[n];
            expDt = new double[n];
            cExpDt = new double[n];
            w0 = new double[n];
            w1 = new double[n];
            cA = new double[n];
            double sumA = 0.0;
            double sumP = 0.0;
            double sumQ = 0.0;
            for ( int i = 0; i < n; ++i ) {
                final double theta = rates.get(i) * dt;
                final double p1 = phiFunction(1, theta);
                final double p2 = phiFunction(2, theta);
                final double p3 = phiFunction(3, theta);
                c[i] = weights.get(i);
                expDt[i] = JQuantMath.exp(-theta);
                cExpDt[i] = c[i] * expDt[i];
                w0[i] = dt * (p1 - p2);
                w1[i] = dt * p2;
                cA[i] = c[i] * dt * p1;
                sumA += cA[i];
                sumP += c[i] * dt * dt * p2;
                sumQ += c[i] * dt * dt * p3;
            }
            cASum = sumA;
            cP = sumP;
            cQ = sumQ;
        }

        /** {@code sum (-theta)^m / (m + p)!}. The closed forms cancel for small {@code theta}. */
        private static double phiFunction(final int p, final double theta) {
            if ( theta < 1.0 ) {
                double term = 1.0;
                for ( int k = 2; k <= p; ++k ) {
                    term /= k;
                }
                double sum = term;
                for ( int m = 1; m < 24; ++m ) {
                    term *= -theta / (m + p);
                    sum += term;
                    if ( Math.abs(term) <= 1e-18 * Math.abs(sum) ) {
                        break;
                    }
                }
                return sum;
            }
            final double e = Math.expm1(-theta);
            return switch ( p ) {
            case 1 -> -e / theta;
            case 2 -> (theta + e) / (theta * theta);
            default -> (0.5 * theta * theta - theta - e) / (theta * theta * theta);
            };
        }
    }

    /** The integrand of Andersen and Piterbarg with the price of Black and Scholes as control variate. */
    private final class AP_Helper implements Ops.DoubleOp {

        private final double term_;
        private final double fwd_;
        private final double strike_;
        private final double freq_;
        private final double s_alpha_;
        private final double vAvg_;

        private AP_Helper(final double term, final double fwd, final double strike) {
            this.term_ = term;
            this.fwd_ = fwd;
            this.strike_ = strike;
            this.freq_ = JQuantMath.log(fwd / strike);
            this.s_alpha_ = JQuantMath.exp(alpha_ * freq_);

            final double moment = chF(new Complex(0.0, alpha_), term).real();
            QL.require(moment > 0.0, "invalid characteristic function value; try to increase the number of fractional Riccati "
                    + "time steps");
            this.vAvg_ = -8.0 * JQuantMath.log(moment) / term;
        }

        @Override
        public double op(final double u) {
            final Complex z = new Complex(u, -alpha_);
            final Complex zPrime = new Complex(u, -alpha_ - 1.0);
            final Complex phiBS = zPrime.mul(zPrime).add(new Complex(-zPrime.imag(), zPrime.real()))
                    .mul(-0.5 * vAvg_ * term_).exp();

            // The Adams scheme grows without bound where its steps are too long for the frequency. The true function is not above
            // one and falls exponentially, so these values are taken for zero.
            Complex phi = chF(zPrime, term_);
            if ( !Double.isFinite(phi.real()) || !Double.isFinite(phi.imag()) || phi.abs2() > 1.0 ) {
                phi = Complex.ZERO;
            }
            return new Complex(0.0, u * freq_).exp().mul(phiBS.sub(phi)).div(z.mul(zPrime)).real() * s_alpha_;
        }

        private double controlVariateValue() {
            return new BlackCalculator(Option.Type.Call, strike_, fwd_, Math.sqrt(vAvg_ * term_)).value();
        }
    }
}
