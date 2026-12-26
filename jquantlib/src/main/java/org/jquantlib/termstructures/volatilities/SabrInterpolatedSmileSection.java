/*
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2006 François du Vignaud
 Copyright (C) 2015 Peter Caspers
 Copyright (C) 2026 JQuantLib migration contributors (Java port)

 This source code is released under the BSD License.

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
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2006 François du Vignaud
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.model.VolatilityType;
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
 * SABR-interpolated smile section.
 *
 * <p>Fits a SABR model to strike/volatility pairs and gives the volatilities of the fit. With quotes, the section
 * follows them: the fit is made again when it is needed after one of them has changed, and quotes without a value are
 * left out.
 *
 * @author JQuantLib migration contributors
 */
public class SabrInterpolatedSmileSection extends SmileSection {

    // -----------------------------------------------------------------------
    // Fields (mirror C++ private members)
    // -----------------------------------------------------------------------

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

    // SABR initial / fixed parameters
    private final double alpha0_;
    private final double beta0_;
    private final double nu0_;
    private final double rho0_;

    private final boolean isAlphaFixed_;
    private final boolean isBetaFixed_;
    private final boolean isNuFixed_;
    private final boolean isRhoFixed_;
    private final boolean vegaWeighted_;

    private final EndCriteria endCriteria_;
    private final OptimizationMethod method_;

    // -----------------------------------------------------------------------
    // Lazy state (set by performCalculations())
    // -----------------------------------------------------------------------

    private final Calculation calculation_ = new Calculation();
    /** A field, as the observers are held weakly. */
    private final Observer forwarder_ = this::notifyObservers;

    /** The calibrated SABR interpolation object (recreated each calculate()). */
    private SABRInterpolation sabrInterpolation_;

    // -----------------------------------------------------------------------
    // Constructors
    // -----------------------------------------------------------------------

    /**
     * All market data are quotes.
     *
     * @param optionDate         expiry date of this smile slice
     * @param forward            current forward rate
     * @param strikes            market strikes (absolute or floating offsets)
     * @param hasFloatingStrikes true if strikes are relative offsets from forward
     * @param atmVolatility      ATM volatility
     * @param vols               market volatilities (same length as strikes)
     * @param alpha              SABR alpha initial value
     * @param beta               SABR beta initial value
     * @param nu                 SABR nu initial value
     * @param rho                SABR rho initial value
     * @param isAlphaFixed       fix alpha during calibration
     * @param isBetaFixed        fix beta during calibration
     * @param isNuFixed          fix nu during calibration
     * @param isRhoFixed         fix rho during calibration
     * @param vegaWeighted       use vega-weighted calibration
     * @param endCriteria        calibration stopping criterion (null = default)
     * @param method             optimization method (null = default)
     * @param dc                 day counter for time conversion
     * @param shift              shift for shifted-lognormal SABR (0 = standard)
     */
    public SabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double alpha, final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method, final DayCounter dc, final double shift) {

        super(optionDate, dc == null ? new Actual365Fixed() : dc, new Date(), VolatilityType.ShiftedLognormal, shift);
        QL.require(strikes.length >= vols.size(), "%d strikes for %d volatilities", strikes.length, vols.size());

        this.forward_ = forward;
        this.atmVolatility_ = atmVolatility;
        this.volHandles_ = List.copyOf(vols);
        this.hasFloatingStrikes_ = hasFloatingStrikes;
        this.strikes_ = strikes.clone();
        this.alpha0_ = alpha;
        this.beta0_ = beta;
        this.nu0_ = nu;
        this.rho0_ = rho;
        this.isAlphaFixed_ = isAlphaFixed;
        this.isBetaFixed_ = isBetaFixed;
        this.isNuFixed_ = isNuFixed;
        this.isRhoFixed_ = isRhoFixed;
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

    /** No quotes. */
    public SabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed, final boolean isBetaFixed,
            final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method, final DayCounter dc, final double shift) {
        this(optionDate, quote(forward), strikes, hasFloatingStrikes, quote(atmVolatility), quotes(vols), alpha, beta,
                nu, rho, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, method, dc,
                shift);
    }

    /**
     * Convenience constructor with default SABR initial guesses and settings. Strikes must be absolute
     * (hasFloatingStrikes=false), all parameters free, vegaWeighted=true, default EndCriteria/OptimizationMethod,
     * Actual365Fixed, shift=0.
     */
    public SabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final double atmVolatility, final double[] vols) {
        this(optionDate, forward, strikes, false, atmVolatility, vols, Constants.NULL_REAL, Constants.NULL_REAL,
                Constants.NULL_REAL, Constants.NULL_REAL, false, false, false, false, true, null, null,
                new Actual365Fixed(), 0.0);
    }

    /**
     * Constructor using the same market data as C++ {@code SabrInterpolatedSmileSection} second ctor but with
     * {@code List} arguments (convenience for callers passing List&lt;Rate&gt; from MarkovFunctional's strike-grid).
     *
     * @param optionDate         expiry date
     * @param forward            current forward rate
     * @param strikes            strike list
     * @param hasFloatingStrikes whether strikes are floating offsets from forward
     * @param atmVolatility      ATM volatility
     * @param vols               market volatility list (same length as strikes)
     * @param alpha              initial SABR alpha
     * @param beta               initial SABR beta
     * @param nu                 initial SABR nu
     * @param rho                initial SABR rho
     * @param isAlphaFixed       fix alpha during calibration
     * @param isBetaFixed        fix beta during calibration
     * @param isNuFixed          fix nu during calibration
     * @param isRhoFixed         fix rho during calibration
     * @param vegaWeighted       use vega-weighted calibration
     * @param endCriteria        calibration stopping criterion (null = default)
     * @param method             optimization method (null = default)
     * @param dc                 day counter for time conversion
     * @param shift              SABR shift
     */
    public SabrInterpolatedSmileSection(final Date optionDate, final double forward, final List< Double > strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final List< Double > vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed, final boolean isBetaFixed,
            final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method, final DayCounter dc, final double shift) {
        this(optionDate, forward, toDoubleArray(strikes), hasFloatingStrikes, atmVolatility, toDoubleArray(vols), alpha,
                beta, nu, rho, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, method, dc,
                shift);
    }

    private static double[] toDoubleArray(final List< Double > list) {
        final double[] arr = new double[list.size()];
        for ( int i = 0; i < arr.length; i++ ) {
            arr[i] = list.get(i);
        }
        return arr;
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

    // -----------------------------------------------------------------------
    // LazyObject interface
    // -----------------------------------------------------------------------

    /** C++ derives the section from LazyObject too. */
    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            SabrInterpolatedSmileSection.this.performCalculations();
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
        sabrInterpolation_.update();
    }

    // -----------------------------------------------------------------------
    // SmileSection interface
    // -----------------------------------------------------------------------

    /**
     * Builds a fresh {@link SABRInterpolation} from the pre-computed {@code actualStrikes_} and {@code vols_}. Mirrors
     * C++ {@code SabrInterpolatedSmileSection::createInterpolation()}.
     *
     * <p>C++ passes {@code 0.0020} for {@code errorAccept},
     * {@code false} for {@code useMaxError}, and {@code 50} for {@code maxGuesses} — this matches the defaults of the
     * full-arity {@link SABRInterpolation} constructor.
     */
    private void createInterpolation() {
        final Array vx = new Array(actualStrikes_);
        final Array vy = new Array(vols_);
        sabrInterpolation_ = new SABRInterpolation(vx, vy, exerciseTime(), forwardValue_, alpha0_, beta0_, nu0_, rho0_,
                isAlphaFixed_, isBetaFixed_, isNuFixed_, isRhoFixed_, vegaWeighted_, endCriteria_, method_, 0.0020,
                false, 50, shift());
    }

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
        return sabrInterpolation_.op(strike, true);
    }

    // -----------------------------------------------------------------------
    // Inspectors (mirror C++ inline accessors)
    // -----------------------------------------------------------------------

    @Override
    protected double varianceImpl(final double strike) {
        calculation_.run();
        final double v = sabrInterpolation_.op(strike, true);
        return v * v * exerciseTime();
    }

    /**
     * Calibrated SABR alpha.
     */
    public double alpha() {
        calculation_.run();
        return sabrInterpolation_.alpha();
    }

    /**
     * Calibrated SABR beta.
     */
    public double beta() {
        calculation_.run();
        return sabrInterpolation_.beta();
    }

    /**
     * Calibrated SABR nu (vol of vol).
     */
    public double nu() {
        calculation_.run();
        return sabrInterpolation_.nu();
    }

    /**
     * Calibrated SABR rho (correlation).
     */
    public double rho() {
        calculation_.run();
        return sabrInterpolation_.rho();
    }

    /**
     * Root-mean-square error of the SABR fit.
     */
    public double rmsError() {
        calculation_.run();
        return sabrInterpolation_.rmsError();
    }

    /**
     * Maximum point-wise error of the SABR fit.
     */
    public double maxError() {
        calculation_.run();
        return sabrInterpolation_.maxError();
    }

    /**
     * End-criteria outcome of the calibration optimizer.
     */
    public EndCriteria.Type endCriteria() {
        calculation_.run();
        return sabrInterpolation_.endCriteria();
    }
}
