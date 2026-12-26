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

/*
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.experimental.volatility;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.time.Date;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;

/**
 * No-arbitrage SABR interpolated smile section.
 *
 * <p>{@code ql/experimental/volatility/noarbsabrinterpolatedsmilesection.{hpp,cpp}}. A Java class has one base class, so
 * the section holds the lazy object that C++ derives it from.
 */
public class NoArbSabrInterpolatedSmileSection extends SmileSection {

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

    private final double alpha0_, beta0_, nu0_, rho0_;
    private final boolean isAlphaFixed_, isBetaFixed_, isNuFixed_, isRhoFixed_;
    private final boolean vegaWeighted_;

    private final EndCriteria endCriteria_;
    private final OptimizationMethod method_;

    private final Calculation calculation_ = new Calculation();
    /** A field, as the observers are held weakly. */
    private final Observer forwarder_ = this::notifyObservers;
    private NoArbSabrInterpolation interpolation_;

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed,
            final boolean isRhoFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, true);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed,
            final boolean isRhoFixed, final boolean vegaWeighted) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, null);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed,
            final boolean isRhoFixed, final boolean vegaWeighted, final EndCriteria endCriteria) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, null);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha, final double beta, final double nu,
            final double rho, final boolean isAlphaFixed, final boolean isBetaFixed, final boolean isNuFixed,
            final boolean isRhoFixed, final boolean vegaWeighted, final EndCriteria endCriteria,
            final OptimizationMethod method) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, method,
                new Actual365Fixed());
    }

    /** All market data are quotes. */
    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward,
            final double[] strikes, final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed, final boolean isBetaFixed,
            final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method, final DayCounter dc) {
        super(optionDate, dc == null ? new Actual365Fixed() : dc, new Date());

        QL.require(strikes != null && vols != null, "strikes and vols must not be null");
        QL.require(strikes.length == vols.size(), "strikes (%d) and vols (%d) must have the same length",
                strikes.length, vols.size());
        QL.require(strikes.length >= 1, "at least one strike/vol pair is required");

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
        for ( final Handle< Quote > vol : volHandles_ )
            vol.addObserver(this);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, false);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, true);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed,
            final boolean vegaWeighted) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, null);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, null);
    }

    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed,
            final boolean isBetaFixed, final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, alpha, beta, nu, rho,
                isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted, endCriteria, method,
                new Actual365Fixed());
    }

    /** No quotes. */
    public NoArbSabrInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double alpha,
            final double beta, final double nu, final double rho, final boolean isAlphaFixed, final boolean isBetaFixed,
            final boolean isNuFixed, final boolean isRhoFixed, final boolean vegaWeighted,
            final EndCriteria endCriteria, final OptimizationMethod method, final DayCounter dc) {
        this(optionDate, quote(forward), strikes, hasFloatingStrikes, quote(atmVolatility), quotes(vols),
                alpha, beta, nu, rho, isAlphaFixed, isBetaFixed, isNuFixed, isRhoFixed, vegaWeighted,
                endCriteria, method, dc);
    }

    private static Handle< Quote > quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static List< Handle< Quote > > quotes(final double[] values) {
        final List< Handle< Quote > > quotes = new ArrayList<>();
        for ( final double value : values )
            quotes.add(quote(value));
        return quotes;
    }

    /** C++ derives the section from LazyObject too. */
    private final class Calculation extends LazyObject {

        @Override
        protected void performCalculations() {
            NoArbSabrInterpolatedSmileSection.this.performCalculations();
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
            if ( !vol.isValid() )
                continue;
            actualStrikes_[valid] = hasFloatingStrikes_ ? forwardValue_ + strikes_[i] : strikes_[i];
            vols_[valid] = hasFloatingStrikes_ ? atmVolatility_.currentLink().value() + vol.value() : vol.value();
            ++valid;
        }
        actualStrikes_ = Arrays.copyOf(actualStrikes_, valid);
        vols_ = Arrays.copyOf(vols_, valid);
        createInterpolation();
        interpolation_.update();
    }

    private void createInterpolation() {
        final Array vx = new Array(actualStrikes_);
        final Array vy = new Array(vols_);
        interpolation_ = new NoArbSabrInterpolation(vx, vy, exerciseTime(), forwardValue_, alpha0_, beta0_, nu0_, rho0_,
                isAlphaFixed_, isBetaFixed_, isNuFixed_, isRhoFixed_, vegaWeighted_, endCriteria_, method_);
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
        return interpolation_.op(strike, true);
    }

    @Override
    protected double varianceImpl(final double strike) {
        calculation_.run();
        final double v = interpolation_.op(strike, true);
        return v * v * exerciseTime();
    }

    public double alpha() {
        calculation_.run();
        return interpolation_.alpha();
    }

    public double beta() {
        calculation_.run();
        return interpolation_.beta();
    }

    public double nu() {
        calculation_.run();
        return interpolation_.nu();
    }

    public double rho() {
        calculation_.run();
        return interpolation_.rho();
    }

    public double rmsError() {
        calculation_.run();
        return interpolation_.rmsError();
    }

    public double maxError() {
        calculation_.run();
        return interpolation_.maxError();
    }

    public EndCriteria.Type endCriteria() {
        calculation_.run();
        return interpolation_.endCriteria();
    }
}
