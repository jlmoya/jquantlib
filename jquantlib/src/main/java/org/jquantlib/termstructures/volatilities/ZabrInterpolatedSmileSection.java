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
 Copyright (C) 2014 Peter Caspers
 Copyright (C) 2026 Aaditya Panikath

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.volatility.ZabrInterpolation;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.time.Date;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ZABR-interpolated smile section — calibrates a ZABR model to a set of
 * market strike/volatility pairs via the existing {@link ZabrInterpolation}
 * optimizer and exposes the calibrated surface as a {@link SmileSection}.
 *
 * <p>The C++ class is a template over the evaluation, which is an argument of the constructor here. With quotes, the
 * section follows them: the fit is made again when it is needed after one of them has changed, and quotes without a
 * value are left out.
 */
public class ZabrInterpolatedSmileSection extends SmileSection {

    // ------------------------------------------------------------------
    // Fields (mirror C++ private members)
    // ------------------------------------------------------------------

    /** Evaluation flavor — propagated through to consumer code. */
    private final ZabrSmileSection.Evaluation evaluation_;

    private final Handle< Quote > forward_;
    private final Handle< Quote > atmVolatility_;
    private final List< Handle< Quote > > volHandles_;

    /** Relative to the forward if {@link #hasFloatingStrikes_}. */
    private final double[] strikes_;
    private final boolean hasFloatingStrikes_;

    // the market of the last calculation, with the strikes of the valid quotes only
    private double forwardValue_;
    private double[] actualStrikes_;
    private double[] vols_;

    // ZABR initial / fixed parameters (5 = {alpha, beta, nu, rho, gamma}).
    private final double alpha0_;
    private final double beta0_;
    private final double nu0_;
    private final double rho0_;
    private final double gamma0_;

    private final boolean isAlphaFixed_;
    private final boolean isBetaFixed_;
    private final boolean isNuFixed_;
    private final boolean isRhoFixed_;
    private final boolean isGammaFixed_;
    private final boolean vegaWeighted_;

    private final EndCriteria endCriteria_;
    private final OptimizationMethod method_;

    // ------------------------------------------------------------------
    // Lazy state
    // ------------------------------------------------------------------

    private final Calculation calculation_ = new Calculation();
    /** A field, as the observers are held weakly. */
    private final Observer forwarder_ = this::notifyObservers;

    /** Calibrated ZABR interpolation; recreated each calculate(). */
    private ZabrInterpolation zabrInterpolation_;

    // ------------------------------------------------------------------
    // Constructors
    // ------------------------------------------------------------------

    /** All market data are quotes; short-maturity lognormal evaluation. */
    public ZabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double alpha, final double beta, final double nu, final double rho, final double gamma,
            final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed,
            final boolean isGammaFixed, final boolean vegaWeighted, final EndCriteria endCriteria,
            final OptimizationMethod method, final DayCounter dc) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta,
                nu, rho, gamma, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, isGammaFixed, vegaWeighted,
                endCriteria, method, dc, ZabrSmileSection.Evaluation.ShortMaturityLognormal);
    }

    /**
     * All market data are quotes.
     *
     * @param optionDate         expiry date of this smile slice
     * @param forward            current forward rate
     * @param strikes            market strikes (absolute or floating offsets)
     * @param hasFloatingStrikes true if strikes are relative offsets from forward
     * @param atmVolatility      ATM volatility
     * @param vols               market volatilities (same length as strikes)
     * @param alpha              ZABR alpha initial value
     * @param beta               ZABR beta initial value
     * @param nu                 ZABR nu initial value
     * @param rho                ZABR rho initial value
     * @param gamma              ZABR gamma initial value
     * @param isAlphaFixed       fix alpha during calibration
     * @param isBetaFixed        fix beta during calibration
     * @param isNuFixed          fix nu during calibration
     * @param isRhoFixed         fix rho during calibration
     * @param isGammaFixed       fix gamma during calibration
     * @param vegaWeighted       use vega-weighted calibration
     * @param endCriteria        calibration stopping criterion (null = default)
     * @param method             optimization method (null = default)
     * @param dc                 day counter for time conversion
     * @param evaluation         how the model gives the volatilities
     */
    public ZabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double alpha, final double beta, final double nu, final double rho, final double gamma,
            final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed,
            final boolean isGammaFixed, final boolean vegaWeighted, final EndCriteria endCriteria,
            final OptimizationMethod method, final DayCounter dc, final ZabrSmileSection.Evaluation evaluation) {

        super(optionDate, dc == null ? new Actual365Fixed() : dc, new Date());
        QL.require(strikes.length >= vols.size(), "%d strikes for %d volatilities", strikes.length, vols.size());
        QL.require(evaluation != null, "evaluation must not be null");

        this.evaluation_ = evaluation;
        this.forward_ = forward;
        this.atmVolatility_ = atmVolatility;
        this.volHandles_ = List.copyOf(vols);
        this.hasFloatingStrikes_ = hasFloatingStrikes;
        this.strikes_ = strikes.clone();
        this.alpha0_ = alpha;
        this.beta0_ = beta;
        this.nu0_ = nu;
        this.rho0_ = rho;
        this.gamma0_ = gamma;
        this.isAlphaFixed_ = isAlphaFixed;
        this.isBetaFixed_ = isBetaFixed;
        this.isNuFixed_ = isNuFixed;
        this.isRhoFixed_ = isRhoFixed;
        this.isGammaFixed_ = isGammaFixed;
        this.vegaWeighted_ = vegaWeighted;
        this.endCriteria_ = endCriteria;
        this.method_ = method;

        calculation_.addObserver(forwarder_);
        forward_.addObserver(this);
        atmVolatility_.addObserver(this);
        for ( final Handle< Quote > vol : volHandles_ ) {
            vol.addObserver(this);
        }
    }

    /** No quotes; short-maturity lognormal evaluation. */
    public ZabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final double gamma, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed, final boolean isGammaFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria, final OptimizationMethod method,
            final DayCounter dc) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta,
                nu, rho, gamma, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, isGammaFixed, vegaWeighted,
                endCriteria, method, dc, ZabrSmileSection.Evaluation.ShortMaturityLognormal);
    }

    /** No quotes. */
    public ZabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final double gamma, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed, final boolean isGammaFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria, final OptimizationMethod method,
            final DayCounter dc, final ZabrSmileSection.Evaluation evaluation) {
        this(optionDate, quote(forward), strikes, hasFloatingStrikes, quote(atmVolatility), quotes(vols), alpha,
                beta, nu, rho, gamma, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, isGammaFixed, vegaWeighted,
                endCriteria, method, dc, evaluation);
    }

    /**
     * Convenience constructor — default ZABR initial guesses (NULL_REAL),
     * all parameters free, vegaWeighted=true, default EndCriteria /
     * OptimizationMethod, Actual365Fixed, lognormal evaluation.
     */
    public ZabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final double atmVolatility, final double[] vols) {
        this(optionDate, forward, strikes, false, atmVolatility, vols, Constants.NULL_REAL, Constants.NULL_REAL,
                Constants.NULL_REAL, Constants.NULL_REAL, Constants.NULL_REAL, false, false, false, false, false, true,
                null, null, new Actual365Fixed(), ZabrSmileSection.Evaluation.ShortMaturityLognormal);
    }

    private static Handle< Quote > quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static List< Handle< Quote > > quotes(final double[] values) {
        final List< Handle< Quote > > quotes = new ArrayList<>();
        for ( final double value : values ) {
            quotes.add(quote(value));
        }
        return quotes;
    }

    // ------------------------------------------------------------------
    // LazyObject interface
    // ------------------------------------------------------------------

    /** C++ derives the section from LazyObject too. */
    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            ZabrInterpolatedSmileSection.this.performCalculations();
        }

        void run() {
            calculate();
        }
    }

    @Override
    public void update() {
        calculation_.update();
        super.update();
    }

    public boolean isCalculated() {
        return calculation_.isCalculated();
    }

    public void recalculate() {
        calculation_.recalculate();
    }

    public void freeze() {
        calculation_.freeze();
    }

    public void unfreeze() {
        calculation_.unfreeze();
    }

    public void alwaysForwardNotifications() {
        calculation_.alwaysForwardNotifications();
    }

    public void forwardFirstNotificationOnly() {
        calculation_.forwardFirstNotificationOnly();
    }

    private void performCalculations() {
        forwardValue_ = forward_.currentLink().value();
        final int n = volHandles_.size();
        actualStrikes_ = new double[n];
        vols_ = new double[n];
        int valid = 0;
        for ( int i = 0; i < n; ++i ) {
            final Quote vol = volHandles_.get(i).currentLink();
            if ( !vol.isValid() ) {
                continue;
            }
            actualStrikes_[valid] = hasFloatingStrikes_ ? forwardValue_ + strikes_[i] : strikes_[i];
            vols_[valid] = hasFloatingStrikes_ ? atmVolatility_.currentLink().value() + vol.value() : vol.value();
            ++valid;
        }
        actualStrikes_ = Arrays.copyOf(actualStrikes_, valid);
        vols_ = Arrays.copyOf(vols_, valid);
        createInterpolation();
        zabrInterpolation_.update();
    }

    /**
     * Builds a fresh {@link ZabrInterpolation} from {@code actualStrikes_}
     * and {@code vols_}. Mirrors C++ {@code createInterpolation()}.
     */
    private void createInterpolation() {
        final Array vx = new Array(actualStrikes_);
        final Array vy = new Array(vols_);
        zabrInterpolation_ = new ZabrInterpolation(vx, vy, exerciseTime(), forwardValue_, alpha0_, beta0_, nu0_, rho0_,
                gamma0_, isAlphaFixed_, isBetaFixed_, isNuFixed_, isRhoFixed_, isGammaFixed_, vegaWeighted_,
                endCriteria_, method_, 0.0020, false, 50, evaluation_);
    }

    // ------------------------------------------------------------------
    // SmileSection interface
    // ------------------------------------------------------------------

    @Override
    public double minStrike() {
        calculation_.run();
        return actualStrikes_[0];
    }

    @Override
    public double maxStrike() {
        calculation_.run();
        return actualStrikes_[actualStrikes_.length - 1];
    }

    @Override
    public double atmLevel() {
        calculation_.run();
        return forwardValue_;
    }

    @Override
    protected double volatilityImpl(final double strike) {
        calculation_.run();
        return zabrInterpolation_.op(strike, true);
    }

    @Override
    protected double varianceImpl(final double strike) {
        calculation_.run();
        final double v = zabrInterpolation_.op(strike, true);
        return v * v * exerciseTime();
    }

    // ------------------------------------------------------------------
    // Inspectors (mirror C++ inline accessors)
    // ------------------------------------------------------------------

    /** Calibrated ZABR alpha. */
    public double alpha() {
        calculation_.run();
        return zabrInterpolation_.alpha();
    }

    /** Calibrated ZABR beta. */
    public double beta() {
        calculation_.run();
        return zabrInterpolation_.beta();
    }

    /** Calibrated ZABR nu. */
    public double nu() {
        calculation_.run();
        return zabrInterpolation_.nu();
    }

    /** Calibrated ZABR rho. */
    public double rho() {
        calculation_.run();
        return zabrInterpolation_.rho();
    }

    /** Calibrated ZABR gamma. */
    public double gamma() {
        calculation_.run();
        return zabrInterpolation_.gamma();
    }

    /** RMS error of the calibration. */
    public double rmsError() {
        calculation_.run();
        return zabrInterpolation_.rmsError();
    }

    /** Max point-wise error of the calibration. */
    public double maxError() {
        calculation_.run();
        return zabrInterpolation_.maxError();
    }

    /** End-criteria outcome of the calibration optimizer. */
    public EndCriteria.Type endCriteria() {
        calculation_.run();
        return zabrInterpolation_.endCriteria();
    }

    /** Evaluation flavor (matches the C++ template parameter). */
    public ZabrSmileSection.Evaluation evaluation() {
        return evaluation_;
    }
}
