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

/*
 Copyright (C) 2003 Ferdinando Ametrano
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2004, 2005 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.processes;

import org.jquantlib.QL;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.*;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;

/**
 * Generalized Black-Scholes stochastic process
 *
 * <p>
 * This class describes the stochastic process governed by
 * <p>
 * {@latex[ dS(t, S) = (r(t) - q(t) - \frac \sigma(t, S)^2}{2}) dt + \sigma dW_t. }
 *
 * @author Richard Gomes
 */
public class GeneralizedBlackScholesProcess extends StochasticProcess1D {

    private final Handle< ? extends Quote > x0;
    private final Handle< YieldTermStructure > riskFreeRate;
    private final Handle< YieldTermStructure > dividendYield;
    private final Handle< BlackVolTermStructure > blackVolatility;
    private final RelinkableHandle< LocalVolTermStructure > localVolatility;
    private final Handle< LocalVolTermStructure > externalLocalVolTS;
    private final boolean hasExternalLocalVol;
    private final boolean forceDiscretization;
    private boolean updated;
    private boolean isStrikeIndependent;

    /**
     * @param discretization is an Object that <b>must</b> implement {@link Discretization}
     *                       <b>and</b> {@link Discretization1D}.
     */
    public GeneralizedBlackScholesProcess(final Handle< ? extends Quote > x0,
            final Handle< YieldTermStructure > dividendTS, final Handle< YieldTermStructure > riskFreeTS,
            final Handle< BlackVolTermStructure > blackVolTS) {
        this(x0, dividendTS, riskFreeTS, blackVolTS, new EulerDiscretization());
    }

    /**
     * Constructor mirroring the v1.42.1 C++ overload at
     * {@code blackscholesprocess.hpp:64} taking an explicit local-vol surface.
     * When supplied, {@link #localVolatility()} returns this surface directly,
     * bypassing the Dupire derivation from the Black-vol surface. Required by
     * the AndreasenHuge family (which has its own local-vol adapter that
     * the Dupire fallback cannot reproduce) and by the barrier-pricing test
     * harness.
     *
     * @param x0          spot quote
     * @param dividendTS  dividend yield curve
     * @param riskFreeTS  risk-free curve
     * @param blackVolTS  Black-vol surface
     * @param localVolTS  explicit local-vol surface (takes precedence over
     *                    Dupire-from-Black derivation in {@link #localVolatility()})
     */
    public GeneralizedBlackScholesProcess(final Handle< ? extends Quote > x0,
            final Handle< YieldTermStructure > dividendTS, final Handle< YieldTermStructure > riskFreeTS,
            final Handle< BlackVolTermStructure > blackVolTS,
            final Handle< LocalVolTermStructure > localVolTS) {
        this(x0, dividendTS, riskFreeTS, blackVolTS, new EulerDiscretization(), localVolTS, false);
    }

    /**
     * @param discretization is an Object that <b>must</b> implement {@link Discretization}
     *                       <b>and</b> {@link Discretization1D}.
     */
    public GeneralizedBlackScholesProcess(final Handle< ? extends Quote > x0,
            final Handle< YieldTermStructure > dividendTS, final Handle< YieldTermStructure > riskFreeTS,
            final Handle< BlackVolTermStructure > blackVolTS,
            final StochasticProcess1D.Discretization1D discretization) {
        this(x0, dividendTS, riskFreeTS, blackVolTS, discretization, false);
    }

    /**
     * @param forceDiscretization whether to use the discretization even where the step is known exactly, that is, for a
     *                            volatility that does not depend on the strike
     */
    public GeneralizedBlackScholesProcess(final Handle< ? extends Quote > x0,
            final Handle< YieldTermStructure > dividendTS, final Handle< YieldTermStructure > riskFreeTS,
            final Handle< BlackVolTermStructure > blackVolTS,
            final StochasticProcess1D.Discretization1D discretization, final boolean forceDiscretization) {
        this(x0, dividendTS, riskFreeTS, blackVolTS, discretization, null, forceDiscretization);
    }

    /**
     * Internal ctor that combines the discretization and explicit-local-vol
     * overloads. {@code externalLocalVolTS == null} matches the historical
     * (Dupire-fallback) behaviour; non-null pins {@link #localVolatility()}
     * to the supplied surface.
     */
    private GeneralizedBlackScholesProcess(final Handle< ? extends Quote > x0,
            final Handle< YieldTermStructure > dividendTS, final Handle< YieldTermStructure > riskFreeTS,
            final Handle< BlackVolTermStructure > blackVolTS,
            final StochasticProcess1D.Discretization1D discretization,
            final Handle< LocalVolTermStructure > externalLocalVolTS, final boolean forceDiscretization) {
        super(discretization);
        this.forceDiscretization = forceDiscretization;
        this.localVolatility = new RelinkableHandle< LocalVolTermStructure >();
        this.externalLocalVolTS = externalLocalVolTS;
        this.hasExternalLocalVol = (externalLocalVolTS != null);

        this.x0 = x0;
        this.riskFreeRate = riskFreeTS;
        this.dividendYield = dividendTS;
        this.blackVolatility = blackVolTS;
        this.updated = false;

        this.x0.addObserver(this);
        this.riskFreeRate.addObserver(this);
        this.dividendYield.addObserver(this);
        this.blackVolatility.addObserver(this);
        if ( hasExternalLocalVol ) {
            this.externalLocalVolTS.addObserver(this);
        }
    }

    public final Handle< ? extends Quote > stateVariable() {
        return x0;
    }

    public final Handle< YieldTermStructure > dividendYield() {
        return dividendYield;
    }

    public final Handle< YieldTermStructure > riskFreeRate() {
        return riskFreeRate;
    }

    public final Handle< BlackVolTermStructure > blackVolatility() {
        return blackVolatility;
    }

    public final Handle< LocalVolTermStructure > localVolatility() {
        // Mirror C++ v1.42.1 blackscholesprocess.cpp:180-182 — if an external
        // local-vol surface was supplied at construction, return it directly
        // (bypasses the Dupire-from-Black derivation below).
        if ( hasExternalLocalVol ) {
            return externalLocalVolTS;
        }
        if ( !updated ) {
            isStrikeIndependent = true;
            final Class< ? extends BlackVolTermStructure > klass = blackVolatility.currentLink().getClass();

            // constant Black vol?
            if ( BlackConstantVol.class.isAssignableFrom(klass) ) {
                // ok, the local volatility is constant too.
                final BlackConstantVol constVol = (BlackConstantVol) blackVolatility.currentLink();
                localVolatility.linkTo(new LocalConstantVol(constVol.referenceDate(),
                        constVol.blackVol(/*@Time*/0.0, /*@Real*/x0.currentLink().value()), constVol.dayCounter()));
                updated = true;
                return localVolatility;
            }

            // ok, so it's not constant. Maybe it's strike-independent?
            if ( BlackVarianceCurve.class.isAssignableFrom(klass) ) {
                final Handle< BlackVarianceCurve > volCurve = new Handle< BlackVarianceCurve >(
                        (BlackVarianceCurve) blackVolatility().currentLink());
                localVolatility.linkTo(new LocalVolCurve(volCurve));
                updated = true;
                return localVolatility;
            }

            // ok, so it's strike-dependent. Never mind — fall back to the
            // generic LocalVolSurface (Dupire-from-Black-vol). Matches C++
            // v1.42.1 ql/processes/blackscholesprocess.cpp:213-217 which uses
            // LocalVolSurface as the catch-all branch (no exception).
            localVolatility.linkTo(new LocalVolSurface(blackVolatility, riskFreeRate, dividendYield, x0));
            updated = true;
            isStrikeIndependent = false;
            return localVolatility;
        } else
            return localVolatility;
    }

    //
    // implements StochasticProcess1D
    //

    @Override
    public/* @Real */double x0() {
        return x0.currentLink().value();
    }

    @Override
    public /* @Drift */ double drift(final/* @Time */double t, final/* @Real */double x) {
        /* @Diffusion */
        final double sigma = diffusion(t, x);
        // we could be more anticipatory if we know the right dt
        // for which the drift will be used
        /* @Time */
        final double t1 = t + 0.0001;
        final YieldTermStructure yts = riskFreeRate.currentLink();
        /* @Rate */
        final double r = yts.forwardRate(t, t1, Compounding.Continuous, Frequency.NoFrequency, true).rate();

        final YieldTermStructure divTs = dividendYield.currentLink();
        final double d = divTs.forwardRate(t, t1, Compounding.Continuous, Frequency.NoFrequency, true).rate();
        return r - d - 0.5 * sigma * sigma;
    }

    @Override
    public/* @Diffusion */double diffusion(final/* @Time */double t, final/* @Real */double x) {
        /* @Volatility */
        final double vol = localVolatility().currentLink().localVol(t, x, true);
        return vol;
    }

    /** Whether the volatility does not depend on the strike, so that a step of the process is known exactly. */
    private boolean isStepExact() {
        localVolatility(); // sets isStrikeIndependent
        return isStrikeIndependent && !forceDiscretization;
    }

    /** The difference of the interest rate and the dividend yield over the step, times its length. */
    private double carry(final /* @Time */ double t0, final /* @Time */ double dt) {
        final double r = riskFreeRate.currentLink()
                .forwardRate(t0, t0 + dt, Compounding.Continuous, Frequency.NoFrequency, true).rate();
        final double q = dividendYield.currentLink()
                .forwardRate(t0, t0 + dt, Compounding.Continuous, Frequency.NoFrequency, true).rate();
        return (r - q) * dt;
    }

    /** Only known where the step is exact; the discretization describes the logarithm of the asset value. */
    @Override
    public /* @Expectation */ double expectation(final /* @Time */ double t0, final /* @Real */ double x0,
            final /* @Time */ double dt) {
        QL.require(isStepExact(), "not implemented");
        return x0 * JQuantMath.exp(carry(t0, dt));
    }

    @Override
    public /* @StdDev */ double stdDeviation(final /* @Time */ double t0, final /* @Real */ double x0,
            final /* @Time */ double dt) {
        return isStepExact() ? Math.sqrt(variance(t0, x0, dt)) : super.stdDeviation(t0, x0, dt);
    }

    @Override
    public /* @Variance */ double variance(final /* @Time */ double t0, final /* @Real */ double x0,
            final /* @Time */ double dt) {
        if ( isStepExact() ) {
            final BlackVolTermStructure volatility = blackVolatility.currentLink();
            return volatility.blackVariance(t0 + dt, 0.01) - volatility.blackVariance(t0, 0.01);
        }
        return super.variance(t0, x0, dt);
    }

    @Override
    public /* @Real */ double evolve(final /* @Time */ double t0, final /* @Real */ double x0,
            final /* @Time */ double dt, final double dw) {
        if ( isStepExact() ) {
            final double var = variance(t0, x0, dt);
            return apply(x0, Math.sqrt(var) * dw + (carry(t0, dt) - 0.5 * var));
        }
        return apply(x0, discretization1D.driftDiscretization(this, t0, x0, dt) + stdDeviation(t0, x0, dt) * dw);
    }

    @Override
    public final/* @Real */double apply(final/* @Real */double x0, final/* @Time */double dx) {
        // result = x0 * e^dx
        final double result = x0 * JQuantMath.exp(dx);
        return result;
    }

    @Override
    public final/* @Time */double time(final Date d) {
        final YieldTermStructure yts = riskFreeRate.currentLink();
        return yts.dayCounter().yearFraction(yts.referenceDate(), d);
    }

    //
    // implements Observer
    //

    @Override
    public final void update() {
        updated = false;
        super.update();
    }

}
