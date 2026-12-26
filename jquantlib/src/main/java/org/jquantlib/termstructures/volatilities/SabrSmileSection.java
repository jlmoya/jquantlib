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
*/

/*
 Copyright (C) 2006 Mario Pucci
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.CppMath;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.time.Date;

import static org.jquantlib.util.DataFormatters.rate;

/**
 * A smile section with a SABR volatility, {@code ql/termstructures/volatility/sabrsmilesection.{hpp,cpp}} of C++
 * v1.44.1. The parameters are alpha, beta, nu and rho; strikes below 0.00001 less the shift count as that.
 *
 * @author JQuantLib migration contributors
 */
public class SabrSmileSection extends SmileSection {

    private final double alpha_;
    private final double beta_;
    private final double nu_;
    private final double rho_;
    private final double forward_;
    private final double shift_;
    private final Sabr sabr_ = new Sabr();

    public SabrSmileSection(final double timeToExpiry, final double forward, final double[] sabrParameters) {
        this(timeToExpiry, forward, sabrParameters, 0.0);
    }

    public SabrSmileSection(final double timeToExpiry, final double forward, final double[] sabrParameters,
            final double shift) {
        this(timeToExpiry, forward, sabrParameters, shift, VolatilityType.ShiftedLognormal);
    }

    public SabrSmileSection(final double timeToExpiry, final double forward, final double[] sabrParameters,
            final double shift, final VolatilityType volatilityType) {
        super(timeToExpiry, null, volatilityType, shift);
        this.forward_ = forward;
        this.shift_ = shift;
        QL.require(sabrParameters.length >= 4, "alpha, beta, nu and rho needed");
        this.alpha_ = sabrParameters[0];
        this.beta_ = sabrParameters[1];
        this.nu_ = sabrParameters[2];
        this.rho_ = sabrParameters[3];
        validate();
    }

    public SabrSmileSection(final Date d, final double forward, final double[] sabrParameters) {
        this(d, forward, sabrParameters, new Date());
    }

    public SabrSmileSection(final Date d, final double forward, final double[] sabrParameters,
            final Date referenceDate) {
        this(d, forward, sabrParameters, referenceDate, new Actual365Fixed());
    }

    public SabrSmileSection(final Date d, final double forward, final double[] sabrParameters,
            final Date referenceDate, final DayCounter dc) {
        this(d, forward, sabrParameters, referenceDate, dc, 0.0);
    }

    public SabrSmileSection(final Date d, final double forward, final double[] sabrParameters,
            final Date referenceDate, final DayCounter dc, final double shift) {
        this(d, forward, sabrParameters, referenceDate, dc, shift, VolatilityType.ShiftedLognormal);
    }

    /** @param referenceDate if it is null or empty, the section moves with the evaluation date */
    public SabrSmileSection(final Date d, final double forward, final double[] sabrParameters,
            final Date referenceDate, final DayCounter dc, final double shift, final VolatilityType volatilityType) {
        super(d, dc == null ? new Actual365Fixed() : dc, referenceDate == null ? new Date() : referenceDate,
                volatilityType, shift);
        this.forward_ = forward;
        this.shift_ = shift;
        QL.require(sabrParameters.length >= 4, "alpha, beta, nu and rho needed");
        this.alpha_ = sabrParameters[0];
        this.beta_ = sabrParameters[1];
        this.nu_ = sabrParameters[2];
        this.rho_ = sabrParameters[3];
        validate();
    }

    private void validate() {
        if ( !(forward_ + shift_ > 0.0) ) {
            throw new LibraryException("at the money forward rate + shift must be positive: " + rate(forward_)
                    + " with shift " + rate(shift_) + " not allowed");
        }
        sabr_.validateSabrParameters(alpha_, beta_, nu_, rho_);
    }

    @Override
    public double minStrike() {
        return -shift_;
    }

    @Override
    public double maxStrike() {
        return Double.MAX_VALUE;
    }

    @Override
    public double atmLevel() {
        return forward_;
    }

    public double alpha() {
        return alpha_;
    }

    public double beta() {
        return beta_;
    }

    public double nu() {
        return nu_;
    }

    public double rho() {
        return rho_;
    }

    @Override
    protected double volatilityImpl(final double strike) {
        return sabr_.unsafeShiftedSabrVolatility(CppMath.max(0.00001 - shift(), strike), forward_, exerciseTime(),
                alpha_, beta_, nu_, rho_, shift_, volatilityType());
    }

    @Override
    protected double varianceImpl(final double strike) {
        final double vol = volatilityImpl(strike);
        return vol * vol * exerciseTime();
    }
}
