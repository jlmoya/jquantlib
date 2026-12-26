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
 * SVI-interpolated smile section.
 *
 * <p>Mirrors C++ QuantLib v1.42.1
 * {@code ql/experimental/volatility/sviinterpolatedsmilesection.{hpp,cpp}}. Calibrates an {@link SviInterpolation} to a
 * set of market strike/volatility pairs and exposes the calibrated surface as a {@link SmileSection}.
 *
 * <p>A Java class has one base class, so the section holds the lazy object that C++ derives it from.
 *
 * <p>Phase 4f WI-1.
 */
public class SviInterpolatedSmileSection extends SmileSection {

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

    // SVI initial / fixed parameters
    private final double a0_, b0_, sigma0_, rho0_, m0_;

    private final boolean isAFixed_, isBFixed_, isSigmaFixed_, isRhoFixed_, isMFixed_;
    private final boolean vegaWeighted_;

    private final EndCriteria endCriteria_;
    private final OptimizationMethod method_;

    private final Calculation calculation_ = new Calculation();
    /** A field, as the observers are held weakly. */
    private final Observer forwarder_ = this::notifyObservers;

    /** The calibrated SVI interpolation (recreated each calculate()). */
    private SviInterpolation sviInterpolation_;

    public SviInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double a, final double b, final double sigma, final double rho, final double m,
            final boolean isAFixed, final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed,
            final boolean isMFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, true);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double a, final double b, final double sigma, final double rho, final double m,
            final boolean isAFixed, final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed,
            final boolean isMFixed, final boolean vegaWeighted) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, null);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double a, final double b, final double sigma, final double rho, final double m,
            final boolean isAFixed, final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed,
            final boolean isMFixed, final boolean vegaWeighted, final EndCriteria endCriteria) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, endCriteria, null);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility, final List< Handle< Quote > > vols,
            final double a, final double b, final double sigma, final double rho, final double m,
            final boolean isAFixed, final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed,
            final boolean isMFixed, final boolean vegaWeighted, final EndCriteria endCriteria,
            final OptimizationMethod method) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, endCriteria, method,
                new Actual365Fixed());
    }

    /** All market data are quotes. */
    public SviInterpolatedSmileSection(final Date optionDate, final Handle< Quote > forward, final double[] strikes,
            final boolean hasFloatingStrikes, final Handle< Quote > atmVolatility,
            final List< Handle< Quote > > vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria, final OptimizationMethod method,
            final DayCounter dc) {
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
        this.a0_ = a;
        this.b0_ = b;
        this.sigma0_ = sigma;
        this.rho0_ = rho;
        this.m0_ = m;
        this.isAFixed_ = isAFixed;
        this.isBFixed_ = isBFixed;
        this.isSigmaFixed_ = isSigmaFixed;
        this.isRhoFixed_ = isRhoFixed;
        this.isMFixed_ = isMFixed;
        this.vegaWeighted_ = vegaWeighted;
        this.endCriteria_ = endCriteria;
        this.method_ = method;

        calculation_.addObserver(forwarder_);
        forward_.addObserver(this);
        atmVolatility_.addObserver(this);
        for ( final Handle< Quote > vol : volHandles_ )
            vol.addObserver(this);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, true);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed,
            final boolean vegaWeighted) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, null);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, endCriteria, null);
    }

    public SviInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria, final OptimizationMethod method) {
        this(optionDate, forward, strikes, hasFloatingStrikes, atmVolatility, vols, a, b, sigma, rho, m, isAFixed,
                isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted, endCriteria, method,
                new Actual365Fixed());
    }

    /** No quotes. */
    public SviInterpolatedSmileSection(final Date optionDate, final double forward, final double[] strikes,
            final boolean hasFloatingStrikes, final double atmVolatility, final double[] vols, final double a,
            final double b, final double sigma, final double rho, final double m, final boolean isAFixed,
            final boolean isBFixed, final boolean isSigmaFixed, final boolean isRhoFixed, final boolean isMFixed,
            final boolean vegaWeighted, final EndCriteria endCriteria, final OptimizationMethod method,
            final DayCounter dc) {
        this(optionDate, quote(forward), strikes, hasFloatingStrikes, quote(atmVolatility), quotes(vols), a,
                b, sigma, rho, m, isAFixed, isBFixed, isSigmaFixed, isRhoFixed, isMFixed, vegaWeighted,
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
            SviInterpolatedSmileSection.this.performCalculations();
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
        sviInterpolation_.update();
    }

    private void createInterpolation() {
        final Array vx = new Array(actualStrikes_);
        final Array vy = new Array(vols_);
        sviInterpolation_ = new SviInterpolation(vx, vy, exerciseTime(), forwardValue_, a0_, b0_, sigma0_, rho0_, m0_,
                isAFixed_, isBFixed_, isSigmaFixed_, isRhoFixed_, isMFixed_, vegaWeighted_, endCriteria_, method_);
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
        return sviInterpolation_.op(strike, true);
    }

    @Override
    protected double varianceImpl(final double strike) {
        calculation_.run();
        final double v = sviInterpolation_.op(strike, true);
        return v * v * exerciseTime();
    }

    public double a() {
        calculation_.run();
        return sviInterpolation_.a();
    }

    public double b() {
        calculation_.run();
        return sviInterpolation_.b();
    }

    public double sigma() {
        calculation_.run();
        return sviInterpolation_.sigma();
    }

    public double rho() {
        calculation_.run();
        return sviInterpolation_.rho();
    }

    public double m() {
        calculation_.run();
        return sviInterpolation_.m();
    }

    public double rmsError() {
        calculation_.run();
        return sviInterpolation_.rmsError();
    }

    public double maxError() {
        calculation_.run();
        return sviInterpolation_.maxError();
    }

    public EndCriteria.Type endCriteria() {
        calculation_.run();
        return sviInterpolation_.endCriteria();
    }
}
